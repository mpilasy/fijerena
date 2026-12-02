package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Measures the guide import and the guide queries on a large guide, on the JVM. Runs only when
 * FIJERENA_EPG_BENCH_DIR names a folder with XMLTV files called `source_<id>.xml`; the database
 * is written there as `bench.db`, for `dbstat` after the run. It prints the time of each step,
 * the highest Java heap seen, and the median time of each query. Robolectric's SQLite is not the
 * one the app uses (Requery), so the numbers compare two builds, not devices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EpgIndexBenchmarkTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = System.getenv("FIJERENA_EPG_BENCH_DIR")?.let(::File)
    private lateinit var db: EpgIndexDatabase
    private val noPlayback = PlaybackPause(isPlaying = { false })

    @Before
    fun setup() {
        assumeTrue(dir?.isDirectory == true)
        val file = File(dir, "bench.db")
        listOf("", "-wal", "-shm").forEach { File(file.path + it).delete() }
        db =
            Room
                .databaseBuilder(context, EpgIndexDatabase::class.java, file.path)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .allowMainThreadQueries()
                .build()
        mockkObject(EpgIndexDatabase.Companion)
        every { EpgIndexDatabase.getInstance(any()) } returns db
    }

    @After
    fun tearDown() {
        unmockkAll()
        if (::db.isInitialized) db.close()
    }

    private val sources get() =
        dir!!
            .listFiles { f -> f.name.matches(Regex("source_\\d+\\.xml")) }!!
            .sortedBy { it.name }
            .map {
                it.name
                    .removePrefix("source_")
                    .removeSuffix(".xml")
                    .toLong() to it
            }

    private inline fun step(
        name: String,
        block: () -> Unit,
    ) {
        val start = System.nanoTime()
        block()
        println("BENCH step $name: ${(System.nanoTime() - start) / 1_000_000} ms")
    }

    private suspend fun refresh(
        indexer: EpgIndexer,
        staged: Boolean,
    ) {
        indexer.beginBulkIngestion(staged)
        if (staged) indexer.clearStaging()
        for ((id, file) in sources) {
            val maxIdBefore = if (staged) 0 else indexer.maxProgrammeId()
            val stats =
                file.inputStream().buffered(1 shl 16).use {
                    indexer.ingestFromStream(it, sourceId = id, batchSize = EpgIndexer.BATCH_SIZE_TV, useStaging = staged)
                }
            if (!staged) indexer.deleteProgrammesNotRewritten(id, maxIdBefore)
            indexer.clipOverlaps(id, staged)
            println("BENCH source $id: ${stats.channelsIngested} channels, ${stats.programmesIngested} programmes")
        }
        if (staged) {
            indexer.swapAndIndexIncrementally(sources.map { it.first }, noPlayback, onWaiting = {}, onSwapped = {})
        } else {
            indexer.rebuildFtsAndUpdateState()
        }
        indexer.endBulkIngestion(staged)
        indexer.incrementalVacuum(noPlayback)
    }

    @Test
    fun benchmark() =
        runBlocking {
            val indexer = EpgIndexer.getInstance(context)
            val runtime = Runtime.getRuntime()
            System.gc()
            val baseHeap = runtime.totalMemory() - runtime.freeMemory()
            val peakHeap =
                java.util.concurrent.atomic
                    .AtomicLong(baseHeap)
            val sampling =
                java.util.concurrent.atomic
                    .AtomicBoolean(true)
            val sampler =
                Thread {
                    while (sampling.get()) {
                        peakHeap.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory(), ::maxOf)
                        Thread.sleep(10)
                    }
                }.apply { start() }

            step("first import (staged)") { refresh(indexer, staged = true) }
            step("second refresh (staged)") { refresh(indexer, staged = true) }
            step("third refresh (direct)") { refresh(indexer, staged = false) }
            sampling.set(false)
            sampler.join()
            println("BENCH heap: base ${baseHeap / 1_048_576} MB, peak ${peakHeap.get() / 1_048_576} MB")

            queries()
        }

    private fun strings(sql: String): List<String> =
        db.openHelper.readableDatabase
            .query(sql)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    private suspend fun timed(
        name: String,
        runs: Int,
        block: suspend () -> Int,
    ) {
        var rows = 0
        val times =
            (1..runs).map {
                val start = System.nanoTime()
                rows = block()
                (System.nanoTime() - start) / 1000
            }
        println("BENCH query $name: median ${times.sorted()[runs / 2] / 1000.0} ms, $rows rows")
    }

    private suspend fun queries() {
        val dao = db.epgIndexDao()
        val ids = sources.map { it.first }
        val now = System.currentTimeMillis() / 1000
        val fifty = strings("SELECT xmltv_id FROM epg_channel ORDER BY xmltv_id LIMIT 50 OFFSET 1000")
        val twoHundred = strings("SELECT xmltv_id FROM epg_channel ORDER BY xmltv_id LIMIT 200 OFFSET 2000")
        timed("grid window (50 channels, 4 h)", 20) { dao.getProgrammesInWindow(fifty, ids, now - 3600, now + 3 * 3600).size }
        timed("latest end (50 channels)", 20) { if (dao.getLatestEndForChannels(fifty, ids) == null) 0 else 1 }
        timed("now playing (200 channels)", 20) { dao.getNowPlayingForChannels(twoHundred, ids, now).size }
        timed("channels in a past window (50 channels, day -3)", 20) {
            dao.getProgrammesForChannels(fifty, ids, now - 3 * 86400, now - 2 * 86400).size
        }
        for (query in listOf("news*", "football*", "\"premier league\"*", "archaeologist*", "volcano")) {
            timed("fts $query", 10) { dao.searchByTitleFts(query, ids, now, Long.MAX_VALUE).size }
        }
        timed("fts past window football (sports lookup)", 10) {
            dao.searchByTitleFts("\"football\"", ids, now - 2 * 86400, now - 86400).size
        }
        timed("title like news (index stale)", 5) { dao.searchByTitleLike("news", ids, now, Long.MAX_VALUE).size }
        timed("text like archaeologist (source pending)", 5) { dao.searchByTextLike("archaeologist", ids, now, Long.MAX_VALUE).size }
    }
}
