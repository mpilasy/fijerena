package org.njarasoa.fijerena.core.ui.sync

import android.app.Application
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.sync.SyncAccountStore
import org.njarasoa.fijerena.core.network.sync.SyncApi
import org.njarasoa.fijerena.core.network.sync.SyncApiException
import org.njarasoa.fijerena.core.network.sync.SyncEngine
import org.njarasoa.fijerena.core.player.model.NowPlayingSnapshot
import org.njarasoa.fijerena.core.ui.sync.SyncManager.PendingPush
import java.io.IOException

/**
 * The background sync ping plan: a device records when a person used it (the foreground's start and
 * end, and now and then while something plays), and a catalogue or EPG job makes one push-only call,
 * at most every 3 hours, never in the foreground.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncManagerPingTest {
    private val dispatcher = StandardTestDispatcher()
    private val scheduler = dispatcher.scheduler
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val store = mockk<SyncAccountStore>(relaxed = true)
    private val engine = mockk<SyncEngine>()
    private val api = mockk<SyncApi>()
    private val nowPlaying = MutableStateFlow<NowPlayingSnapshot?>(null)

    /** The activity records written: device id and time. */
    private val activity = mutableListOf<Pair<String, Long>>()
    private var clockNow = 10 * HOUR
    private var storedPing = 0L
    private lateinit var manager: SyncManager

    @Before
    fun setup() {
        every { store.link } returns SyncAccountStore.Link("https://sync.test", "acc", "dev", "token", ByteArray(32))
        every { store.lastPingAt } answers { storedPing }
        every { store.lastPingAt = any() } answers { storedPing = firstArg() }
        every { engine.isLinked } returns true
        coEvery { engine.syncNow(any()) } returns SyncEngine.Outcome(0, 0, 0, false)
        coEvery { engine.pushPendingOnly() } returns 0
        coEvery { api.devices(any(), any()) } returns emptyList()
        every { api.openSocket(any(), any(), any()) } returns mockk(relaxed = true)
        manager =
            SyncManager(
                mockk<Application>(relaxed = true),
                scope,
                store,
                engine,
                api,
                nowPlaying = nowPlaying,
                pendingPush = { PendingPush.WATCH_ONLY },
                awaitNetwork = {},
                recordActivity = { id, at -> activity += id to at },
                clock = { clockNow },
            )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `the foreground records a use at its start and at its end, and the end goes out with the flush`() {
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(listOf("dev" to clockNow), activity)

        clockNow += 90 * 60_000L
        manager.onBackground()
        scheduler.runCurrent()
        assertEquals(listOf("dev" to 10 * HOUR, "dev" to clockNow), activity)
        coVerify(atLeast = 1) { engine.syncNow(any()) }
    }

    @Test
    fun `while something plays a use is recorded at most every 5 minutes`() {
        manager.onForeground()
        scheduler.runCurrent()
        activity.clear()
        nowPlaying.value = NowPlayingSnapshot(title = "A film", paused = false)

        // A position save every 10 s for 12 minutes.
        for (i in 1..72) {
            clockNow += 10_000L
            manager.onLocalChange()
            scheduler.runCurrent()
        }

        assertEquals(2, activity.size)
        assertTrue(activity[1].second - activity[0].second >= 5 * 60_000L)
    }

    @Test
    fun `when playback stops the use is recorded at that time`() {
        manager.onForeground()
        manager.watchPlayback()
        scheduler.runCurrent()
        nowPlaying.value = NowPlayingSnapshot(title = "A film", paused = false)
        scheduler.runCurrent()
        activity.clear()
        clockNow += 3 * 60_000L

        nowPlaying.value = NowPlayingSnapshot(title = "A film", paused = true)
        scheduler.runCurrent()

        assertEquals(listOf("dev" to clockNow), activity)
    }

    @Test
    fun `a pause is not a use`() {
        manager.onForeground()
        scheduler.runCurrent()
        activity.clear()
        nowPlaying.value = NowPlayingSnapshot(title = "A film", paused = true)
        clockNow += HOUR

        manager.onLocalChange()
        scheduler.runCurrent()

        assertTrue(activity.isEmpty())
    }

    @Test
    fun `a ping with nothing pending asks for the device list, and the next one waits 3 hours`() =
        runTest {
            assertTrue(manager.pingOnce())
            coVerify(exactly = 1) { api.devices("https://sync.test", "token") }
            assertEquals(clockNow, storedPing)

            clockNow += 2 * HOUR
            assertFalse(manager.pingOnce())
            clockNow += HOUR + 1
            assertTrue(manager.pingOnce())
            coVerify(exactly = 2) { api.devices(any(), any()) }
        }

    @Test
    fun `a ping that pushed records makes no second call`() =
        runTest {
            coEvery { engine.pushPendingOnly() } returns 2

            assertTrue(manager.pingOnce())

            coVerify(exactly = 0) { api.devices(any(), any()) }
        }

    @Test
    fun `no ping in the foreground, unlinked, or while the engine holds back`() =
        runTest {
            manager.onForeground()
            scheduler.runCurrent()
            assertFalse(manager.pingOnce())
            manager.onBackground()
            scheduler.runCurrent()

            every { engine.isLinked } returns false
            assertFalse(manager.pingOnce())

            every { engine.isLinked } returns true
            coEvery { engine.pushPendingOnly() } returns null
            assertFalse(manager.pingOnce())
            assertEquals(0L, storedPing)
        }

    @Test
    fun `a failed ping returns false, keeps the time, and a refused token is recorded`() =
        runTest {
            coEvery { engine.pushPendingOnly() } throws IOException("no route")
            assertFalse(manager.pingOnce())
            assertEquals(0L, storedPing)

            coEvery { engine.pushPendingOnly() } throws SyncApiException(401, "Device token refused")
            assertFalse(manager.pingOnce())
            verify { store.lastError = any() }
            verify(exactly = 0) { store.unlink() }
        }

    @Test
    fun `a ping that gets a confirmed revoked 401 turns sync off`() =
        runTest {
            var currentLink: SyncAccountStore.Link? =
                SyncAccountStore.Link("https://sync.test", "acc", "dev", "token", ByteArray(32))
            every { store.link } answers { currentLink }
            every { store.unlink() } answers { currentLink = null }
            every { store.moveFollow } returns null
            every { engine.isLinked } answers { currentLink != null }
            coEvery { engine.pushPendingOnly() } throws SyncApiException(401, "device revoked", revoked = true)

            assertFalse(manager.pingOnce())
            verify(exactly = 1) { store.unlink() }
            assertFalse(manager.status.value.linked)
            assertTrue(manager.status.value.removedFromGroup)
        }

    @Test
    fun `a clock set back does not block the ping`() =
        runTest {
            storedPing = clockNow + 5 * HOUR

            assertTrue(manager.pingOnce())
        }

    private companion object {
        const val HOUR = 60 * 60_000L
    }
}
