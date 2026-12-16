package org.njarasoa.fijerena.core.ui.sync

import android.app.Application
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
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
import org.njarasoa.fijerena.core.network.sync.SyncServerMove
import java.io.IOException

/**
 * [SyncManager]'s socket lifecycle against a fake socket factory ([SyncApi.openSocket]) on a
 * virtual clock.
 *
 * F-12: with a server whose HTTP API works but whose WebSocket doesn't (a reverse proxy that
 * doesn't upgrade), the socket reconnected every 5 s forever, each time with a full sync pass —
 * the pass succeeded, so the shared retry delay kept resetting. F-26: a half-open socket is failed
 * by OkHttp's protocol pings (SyncApiSocketTest) and must then reconnect through the same backoff.
 * See the rock solid stability resilience plan → F-12, F-26.
 */
class SyncManagerSocketTest {
    private val dispatcher = StandardTestDispatcher()
    private val scheduler = dispatcher.scheduler
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val store = mockk<SyncAccountStore>(relaxed = true)
    private val engine = mockk<SyncEngine>()
    private val api = mockk<SyncApi>()

    /** Every socket opened, with the virtual time it was opened at. */
    private val sockets = mutableListOf<Pair<WebSocket, Long>>()
    private lateinit var listener: WebSocketListener
    private lateinit var manager: SyncManager

    /** Set, the network stays blocked (just after a wake) until it completes. */
    private var networkOpens: CompletableDeferred<Unit>? = null
    private var link: SyncAccountStore.Link? = SyncAccountStore.Link("https://sync.test", "acc", "dev", "token", ByteArray(32))
    private var moveFollow: SyncServerMove.Follow? = null

    @Before
    fun setup() {
        every { store.link } answers { link }
        every { store.moveFollow } answers { moveFollow }
        every { store.unlink() } answers { link = null }
        every { store.cursor } returns 0
        every { engine.isLinked } answers { link != null }
        coEvery { engine.syncNow(any()) } returns SyncEngine.Outcome(0, 0, 0, false)
        coEvery { api.devices(any(), any()) } returns emptyList()
        every { api.openSocket(any(), any(), any()) } answers {
            listener = thirdArg()
            mockk<WebSocket>(relaxed = true).also { sockets += it to scheduler.currentTime }
        }
        manager = SyncManager(mockk<Application>(relaxed = true), scope, store, engine, api, awaitNetwork = { networkOpens?.await() })
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun advance(ms: Long) {
        scheduler.advanceTimeBy(ms)
        scheduler.runCurrent()
    }

    private fun failLatest() = listener.onFailure(sockets.last().first, IOException("502 from the proxy"), null)

    @Test
    fun `after a wake the socket and the pass wait until Android opens the network`() {
        networkOpens = CompletableDeferred()
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(0, sockets.size)
        coVerify(exactly = 0) { engine.syncNow(any()) }

        networkOpens!!.complete(Unit)
        scheduler.runCurrent()
        assertEquals(1, sockets.size)
        coVerify(exactly = 1) { engine.syncNow(any()) }
    }

    @Test
    fun `a socket that keeps failing reconnects with a doubling delay, and passes only once a minute`() {
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(1, sockets.size)

        for (expected in listOf(5_000L, 10_000L, 20_000L, 40_000L)) {
            val failedAt = scheduler.currentTime
            val before = sockets.size
            failLatest()
            advance(expected - 1)
            assertEquals("no reconnect before $expected ms", before, sockets.size)
            advance(1)
            assertEquals("reconnect after $expected ms", before + 1, sockets.size)
            assertEquals(failedAt + expected, sockets.last().second)
        }
        // The pass the foreground asked for, then one a minute while the socket is down (75 s
        // here): reconnects don't request one (the server's head, sent when a socket opens,
        // triggers the catch-up). F-12's pass every 5 s stays gone.
        coVerify(exactly = 2) { engine.syncNow(any()) }
    }

    @Test
    fun `while the socket is down a pass runs every minute, until it opens`() {
        manager.onForeground()
        scheduler.runCurrent()
        failLatest()
        advance(SyncManager.POLL_WHILE_DISCONNECTED_MS)
        coVerify(exactly = 2) { engine.syncNow(any()) }
        assertEquals(false, manager.status.value.connected)

        // The reconnect (after 5 s) opened a socket long ago; it opens now: polling stops.
        listener.onOpen(sockets.last().first, mockk<Response>(relaxed = true))
        assertEquals(true, manager.status.value.connected)
        advance(3 * SyncManager.POLL_WHILE_DISCONNECTED_MS)
        coVerify(exactly = 2) { engine.syncNow(any()) }
    }

    @Test
    fun `no pass every minute once the app is in the background`() {
        manager.onForeground()
        scheduler.runCurrent()
        failLatest()
        manager.onBackground()
        scheduler.runCurrent()
        advance(3 * SyncManager.POLL_WHILE_DISCONNECTED_MS)
        // The foreground pass and the background flush only.
        coVerify(exactly = 2) { engine.syncNow(any()) }
    }

    @Test
    fun `Reconnect now opens a socket at once, without waiting`() {
        manager.onForeground()
        scheduler.runCurrent()
        repeat(3) {
            failLatest()
            advance(60_000L)
        }
        val before = sockets.size
        failLatest()
        assertEquals(true, manager.status.value.reconnectAt != null)

        manager.reconnectNow()
        scheduler.runCurrent()

        assertEquals(before + 1, sockets.size)
        assertEquals(null, manager.status.value.reconnectAt)
    }

    @Test
    fun `the reconnect delay stops growing at five minutes`() {
        manager.onForeground()
        scheduler.runCurrent()
        val gaps =
            List(9) {
                val failedAt = scheduler.currentTime
                failLatest()
                advance(5 * 60_000L)
                sockets.last().second - failedAt
            }
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 80_000L, 160_000L, 300_000L, 300_000L, 300_000L), gaps)
    }

    @Test
    fun `a socket that opens resets the delay, pings, and stops pinging once it fails`() {
        manager.onForeground()
        scheduler.runCurrent()
        failLatest()
        advance(5_000)
        failLatest()
        advance(10_000)
        assertEquals(3, sockets.size)

        val open = sockets.last().first
        listener.onOpen(open, mockk<Response>(relaxed = true))
        advance(30_000)
        verify(exactly = 1) { open.send("ping") }

        // The socket dies without a close (what a missed protocol pong turns into): back to 5 s.
        val failedAt = scheduler.currentTime
        failLatest()
        advance(5_000)
        assertEquals(4, sockets.size)
        assertEquals(failedAt + 5_000, sockets.last().second)
        advance(60_000)
        verify(exactly = 1) { open.send("ping") }
    }

    @Test
    fun `a failure from a socket already replaced is ignored`() {
        manager.onForeground()
        scheduler.runCurrent()
        val first = sockets.single().first
        manager.onBackground()
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(2, sockets.size)

        listener.onFailure(first, IOException("late failure of the old socket"), null)
        advance(10 * 60_000L)

        assertEquals(2, sockets.size)
        verify { first.close(1000, any()) }
    }

    @Test
    fun `closing with 4001 triggers a pass that turns sync off, raises the notice, and stops all future calls`() {
        manager.onForeground()
        scheduler.runCurrent()
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "device revoked", revoked = true)
        listener.onClosed(sockets.last().first, 4001, "device revoked")
        scheduler.runCurrent()
        advance(10 * 60_000L)

        verify(exactly = 1) { store.unlink() }
        assertFalse(manager.status.value.linked)
        assertTrue(manager.status.value.removedFromGroup)
        assertEquals(1, sockets.size)

        // Later foreground/background transitions open no socket and run no sync pass.
        manager.onBackground()
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(1, sockets.size)
        coVerify(exactly = 2) { engine.syncNow(any()) }

        // Acknowledging clears the one-time notice flag.
        manager.acknowledgeRemoved()
        assertFalse(manager.status.value.removedFromGroup)
    }

    @Test
    fun `re-pairing clears an unshown removed notice`() {
        manager.onForeground()
        scheduler.runCurrent()
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "device revoked", revoked = true)
        manager.requestSync(0)
        scheduler.runCurrent()
        assertTrue(manager.status.value.removedFromGroup)

        coEvery { engine.syncNow(any()) } returns SyncEngine.Outcome(0, 0, 0, false)
        link = SyncAccountStore.Link("https://sync.test", "acc2", "dev2", "new-token", ByteArray(32))
        manager.onLinkChanged()
        scheduler.runCurrent()

        assertTrue(manager.status.value.linked)
        assertFalse(manager.status.value.removedFromGroup)
    }

    @Test
    fun `a revoked pass during whileLeaving does not unlink or show a removed notice`() {
        manager.onForeground()
        scheduler.runCurrent()
        val oldSocket = sockets.single().first
        val leaveEntered = CompletableDeferred<Unit>()
        val finishLeave = CompletableDeferred<Unit>()
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "device revoked", revoked = true)

        val leaveJob =
            scope.launch {
                manager.whileLeaving {
                    leaveEntered.complete(Unit)
                    finishLeave.await()
                }
            }
        scheduler.runCurrent()
        assertTrue(leaveEntered.isCompleted)

        listener.onClosed(oldSocket, 4001, "device revoked")
        manager.requestSync(0)
        scheduler.runCurrent()
        finishLeave.complete(Unit)
        scheduler.runCurrent()
        assertTrue(leaveJob.isCompleted)

        verify(exactly = 0) { store.unlink() }
        assertTrue(manager.status.value.linked)
        assertFalse(manager.status.value.removedFromGroup)
    }

    @Test
    fun `a revoked pass during a server move or with a stale token never wipes the link`() {
        manager.onForeground()
        scheduler.runCurrent()
        val oldSocket = sockets.single().first

        // Case 1: 4001 triggers a pass while follow() is still running (before switchServer commits).
        moveFollow = SyncServerMove.Follow(serverUrl = "https://sync-new.test", code = "acc.move", moveSeq = 10L)
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "device revoked", revoked = true)
        listener.onClosed(oldSocket, 4001, "device revoked")
        scheduler.runCurrent()
        verify(exactly = 0) { store.unlink() }
        assertTrue(manager.status.value.linked)
        assertFalse(manager.status.value.removedFromGroup)

        // Case 2: a pass started with the old token gets revoked 401 after the link switched to a new token.
        moveFollow = null
        coEvery { engine.syncNow(any()) } answers {
            link = SyncAccountStore.Link("https://sync-new.test", "acc2", "dev2", "new-token", ByteArray(32))
            throw SyncApiException(401, "device revoked", revoked = true)
        }
        manager.requestSync(0)
        scheduler.runCurrent()
        verify(exactly = 0) { store.unlink() }
        assertEquals("new-token", link?.deviceToken)
        assertFalse(manager.status.value.removedFromGroup)
    }

    @Test
    fun `closing with 4001 account deleted stops reconnecting without showing a removed notice`() {
        manager.onForeground()
        scheduler.runCurrent()
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "invalid or revoked device token", revoked = false)
        listener.onClosed(sockets.last().first, 4001, "account deleted")
        scheduler.runCurrent()
        advance(10 * 60_000L)

        verify(exactly = 0) { store.unlink() }
        assertFalse(manager.status.value.removedFromGroup)
        assertEquals(1, sockets.size)
    }

    @Test
    fun `no reconnect once in the background`() {
        manager.onForeground()
        scheduler.runCurrent()
        manager.onBackground()
        failLatest()
        advance(10 * 60_000L)
        assertEquals(1, sockets.size)
    }

    @Test
    fun `a sync pass with a confirmed revoked 401 turns sync off, while a plain 401 keeps the link`() {
        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "unknown token", revoked = false)
        manager.onForeground()
        scheduler.runCurrent()
        verify(exactly = 0) { store.unlink() }
        assertTrue(manager.status.value.linked)

        coEvery { engine.syncNow(any()) } throws SyncApiException(401, "device revoked", revoked = true)
        manager.requestSync(0)
        scheduler.runCurrent()
        verify(exactly = 1) { store.unlink() }
        assertFalse(manager.status.value.linked)
        assertTrue(manager.status.value.removedFromGroup)
    }

    @Test
    fun `a reconnect that the app leaves for the background as it starts opens no socket`() {
        manager.onForeground()
        scheduler.runCurrent()
        val link = store.link
        // The reconnect has seen the foreground; the app goes to the background before the socket opens.
        var leave = true
        // Once only: the sync pass that onBackground asks for reads the link too.
        every { store.link } answers {
            if (leave) {
                leave = false
                manager.onBackground()
            }
            link
        }
        failLatest()
        advance(5_000)

        assertEquals(1, sockets.size)
    }

    @Test
    fun `two foreground signals never open two sockets`() {
        manager.onForeground()
        manager.onForeground()
        scheduler.runCurrent()
        assertEquals(1, sockets.size)
    }
}
