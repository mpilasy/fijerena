package org.njarasoa.fijerena.core.network.xmltv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity.Companion.REFRESH_OFF
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors

/**
 * While the app is open, a guide that runs out soon is refreshed: the periodic work can wait for an
 * idle device, which a device in use rarely is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EpgForegroundRefreshTest {
    private val hour = 3_600_000L
    private val now = 1_000_000 * hour

    private fun source(
        ingestedHoursAgo: Long,
        intervalHours: Int = 24,
        lastProgrammes: Int = 1_000,
    ) = EpgSourceEntity(
        url = "http://epg.test/$intervalHours-$ingestedHoursAgo",
        lastIngestedAtMs = now - ingestedHoursAgo * hour,
        lastProgrammes = lastProgrammes,
        refreshIntervalHours = intervalHours,
    )

    /** [EpgRefreshSchedule.isDueInForeground] with the last programme end [endsInHours] from now (null: no programme). */
    private fun isDue(
        source: EpgSourceEntity,
        endsInHours: Long?,
    ): Boolean =
        runBlocking {
            EpgRefreshSchedule.isDueInForeground(source, now, unsetHours = 24) {
                endsInHours?.let { (now + it * hour) / 1000 }
            }
        }

    @Test
    fun `a guide that ends in less than 12 hours is due`() {
        assertTrue(isDue(source(ingestedHoursAgo = 8), endsInHours = 11))
        assertTrue(isDue(source(ingestedHoursAgo = 8), endsInHours = -2))
    }

    @Test
    fun `a guide with plenty left is not due`() {
        assertFalse(isDue(source(ingestedHoursAgo = 8), endsInHours = 13))
        assertFalse(isDue(source(ingestedHoursAgo = 20), endsInHours = 48))
    }

    @Test
    fun `a guide fetched less than 6 hours ago is not due, even when it ends soon`() {
        assertFalse(isDue(source(ingestedHoursAgo = 5), endsInHours = 2))
    }

    @Test
    fun `a guide due by its interval is due without reading the index`() {
        var read = false
        val due =
            runBlocking {
                EpgRefreshSchedule.isDueInForeground(source(ingestedHoursAgo = 30), now, unsetHours = 24) {
                    read = true
                    null
                }
            }

        assertTrue(due)
        assertFalse(read)
    }

    @Test
    fun `a guide with auto-refresh off is due only while never fetched`() {
        assertFalse(isDue(source(ingestedHoursAgo = 100, intervalHours = REFRESH_OFF), endsInHours = 1))
        assertTrue(isDue(source(ingestedHoursAgo = 0, intervalHours = REFRESH_OFF).copy(lastIngestedAtMs = 0L), endsInHours = null))
    }

    @Test
    fun `an index with no programme of a guide that had some is due, a guide with none is not`() {
        assertTrue(isDue(source(ingestedHoursAgo = 8), endsInHours = null))
        assertFalse(isDue(source(ingestedHoursAgo = 8, lastProgrammes = 0), endsInHours = null))
    }

    private class Enqueues {
        var count = 0
        var anyNetwork: Boolean? = null
    }

    private fun refresh(
        due: List<EpgSourceEntity>,
        enqueues: Enqueues,
        clock: () -> Long = { now },
    ) = EpgForegroundRefresh(dueSources = { due }, enqueue = { anyNetwork ->
        enqueues.count++
        enqueues.anyNetwork = anyNetwork
    }, nowMs = clock)

    @Test
    fun `a due guide enqueues the refresh, none due enqueues nothing`() =
        runBlocking {
            val enqueues = Enqueues()
            assertFalse(refresh(emptyList(), enqueues).check())
            assertEquals(0, enqueues.count)

            assertTrue(refresh(listOf(source(ingestedHoursAgo = 8)), enqueues).check())
            assertEquals(1, enqueues.count)
            assertEquals(false, enqueues.anyNetwork)
        }

    @Test
    fun `a guide with no download yet asks for any network`() =
        runBlocking {
            val enqueues = Enqueues()
            val empty = source(ingestedHoursAgo = 0).copy(lastIngestedAtMs = 0L)
            assertTrue(refresh(listOf(source(ingestedHoursAgo = 8), empty), enqueues).check())
            assertEquals(true, enqueues.anyNetwork)
        }

    @Test
    fun `repeated checks enqueue one refresh an hour at most`() =
        runBlocking {
            val enqueues = Enqueues()
            var clock = now
            val refresh = refresh(listOf(source(ingestedHoursAgo = 8)), enqueues) { clock }

            assertTrue(refresh.check())
            clock += 59 * 60_000L
            assertFalse(refresh.check())
            assertEquals(1, enqueues.count)

            clock += 60_000L
            assertTrue(refresh.check())
            assertEquals(2, enqueues.count)
        }

    @Test
    fun `active playback defers foreground refresh without consuming the rate-limit window`() =
        runBlocking {
            val enqueues = Enqueues()
            var playing = true
            var queried = false
            val refresh =
                EpgForegroundRefresh(
                    dueSources = {
                        queried = true
                        listOf(source(ingestedHoursAgo = 8))
                    },
                    enqueue = { anyNetwork ->
                        enqueues.count++
                        enqueues.anyNetwork = anyNetwork
                    },
                    isPlaybackActive = { playing },
                    nowMs = { now },
                )

            assertFalse(refresh.check())
            assertFalse(queried)
            assertEquals(0, enqueues.count)

            playing = false
            assertTrue(refresh.check())
            assertTrue(queried)
            assertEquals(1, enqueues.count)
        }

    @Test
    fun `the refresh is one unique work, kept while it waits`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Workers never run here: only the queue is tested. The database work goes on a thread
        // of its own, as Room refuses it on the main thread.
        val config =
            Configuration
                .Builder()
                .setExecutor { }
                .setTaskExecutor(Executors.newSingleThreadExecutor())
                .build()
        WorkManager.initialize(context, config)
        val workManager = WorkManager.getInstance(context)

        repeat(3) { EpgForegroundRefresh.enqueue(workManager) }

        val works = workManager.getWorkInfosForUniqueWork(EpgForegroundRefresh.WORK_NAME).get()
        assertEquals(1, works.size)
        assertFalse(works.single().state == WorkInfo.State.CANCELLED)
        assertFalse(works.single().constraints.requiresDeviceIdle())
        assertEquals(NetworkType.UNMETERED, works.single().constraints.requiredNetworkType)

        // A guide with no download yet: the run that waits for Wi-Fi gives way to one on any network.
        EpgForegroundRefresh.enqueue(workManager, anyNetwork = true)
        val now =
            workManager
                .getWorkInfosForUniqueWork(
                    EpgForegroundRefresh.WORK_NAME,
                ).get()
                .filter { it.state != WorkInfo.State.CANCELLED }
        assertEquals(1, now.size)
        assertEquals(NetworkType.CONNECTED, now.single().constraints.requiredNetworkType)
    }
}
