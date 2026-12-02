package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every guide DAO query finds its airings and texts through an index since v21 (the guide
 * database footprint plan): each call runs on a real SQLite with the Room schema, its SQL is caught
 * with a query callback, and its `EXPLAIN QUERY PLAN` must not scan `epg_programme` (alias p or
 * p2). Set FIJERENA_PRINT_PLANS to print the plans.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideQueryPlanTest {
    private lateinit var db: EpgIndexDatabase

    // Room also runs its own queries on other threads (the invalidation tracker): a locked list.
    private val caught = java.util.Collections.synchronizedList(mutableListOf<Pair<String, List<Any?>>>())

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, EpgIndexDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(RoomDatabase.QueryCallback { sql, args -> caught += sql to args.toList() }, Runnable::run)
                .build()
        val channels = (1..40).map { TestChannel("ch$it", "Channel $it", sourceId = 1L + it % 2) }
        val airings =
            channels.flatMap { c ->
                (0 until 30).map { i ->
                    TestAiring(c.xmltvId, "Show ${i % 7}", 1000L + i * 100, 1100L + i * 100, c.sourceId, "About ${i % 5}")
                }
            }
        db.writeGuide(channels, airings)
        // Statistics as on a device after a refresh, so the planner weighs the real indexes.
        db.openHelper.writableDatabase.execSQL("ANALYZE")
    }

    @After
    fun tearDown() = db.close()

    private fun calls(): Map<String, () -> Unit> {
        val d = db.epgIndexDao()
        val ids = listOf("ch1", "ch2", "ch3")
        val sources = listOf(1L, 2L)
        return linkedMapOf<String, () -> Unit>(
            "searchByTitleFts" to { runBlocking { d.searchByTitleFts("show*", sources, 0, Long.MAX_VALUE) } },
            "searchByTitleLike" to { runBlocking { d.searchByTitleLike("show", sources, 0, Long.MAX_VALUE) } },
            "searchByTextLike" to { runBlocking { d.searchByTextLike("about", sources, 0, Long.MAX_VALUE) } },
            "searchByTitleFtsPaged" to { load(d.searchByTitleFtsPaged("show*", sources, 0, Long.MAX_VALUE)) },
            "getPagedNowPlaying" to { load(d.getPagedNowPlaying(1500, sources)) },
            "getProgrammesForChannels" to { runBlocking { d.getProgrammesForChannels(ids, sources, 1000, 2000) } },
            "getProgrammesInWindow" to { runBlocking { d.getProgrammesInWindow(ids, sources, 1000, 2000) } },
            "getLatestEndForChannels" to { runBlocking { d.getLatestEndForChannels(ids, sources) } },
            "getNowPlayingForChannels" to { runBlocking { d.getNowPlayingForChannels(ids, sources, 1500) } },
            "clipOverlaps" to { runBlocking { d.clipOverlaps(1) } },
            "clipOverlapsStaging" to { runBlocking { d.clipOverlapsStaging(1) } },
            "deleteUnusedTexts" to { runBlocking { d.deleteUnusedTexts() } },
            "countProgrammesOfSource" to { runBlocking { d.countProgrammesOfSource(1) } },
            "getLatestProgrammeEndTimeForSource" to { runBlocking { d.getLatestProgrammeEndTimeForSource(1) } },
            "countStaleProgrammes" to { runBlocking { d.countStaleProgrammes(1200) } },
            "deleteProgrammesOnChannels" to { runBlocking { d.deleteProgrammesOnChannels(9, listOf(1, 2)) } },
            "deleteProgrammesOfSourceUpTo" to { runBlocking { d.deleteProgrammesOfSourceUpTo(9, 5) } },
            "getIndexedSourceIds" to { runBlocking { d.getIndexedSourceIds() } },
            "cleanBatch" to {
                IncrementalFts.cleanBatch(db.openHelper.writableDatabase, FtsProgress(FtsProgress.Phase.CLEAN, listOf(1L), 0, 0))
            },
        )
    }

    private fun load(source: PagingSource<Int, *>) {
        runBlocking { source.load(PagingSource.LoadParams.Refresh(null, 20, false)) }
    }

    /** The plan lines of each statement [call] runs that reads the airings. */
    private fun plans(call: () -> Unit): List<String> {
        caught.clear()
        call()
        val statements = synchronized(caught) { caught.filter { (sql, _) -> GUIDE.containsMatchIn(sql) && !sql.startsWith("EXPLAIN") } }
        caught.clear()
        val raw = db.openHelper.writableDatabase
        return statements.flatMap { (sql, args) ->
            raw.query("EXPLAIN QUERY PLAN $sql", args.toTypedArray()).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(cursor.getColumnIndexOrThrow("detail")) else null }.toList()
            }
        }
    }

    @Test
    fun `no guide query scans the airings`() {
        val scans = mutableListOf<String>()
        val print = System.getenv("FIJERENA_PRINT_PLANS") != null
        for ((name, call) in calls()) {
            val lines = plans(call)
            assertTrue("$name ran no guide statement", lines.isNotEmpty())
            if (print) println("$name:\n  " + lines.joinToString("\n  "))
            // A subquery that the plan reads as a co-routine (alias p over at most 500 rows) is not the table.
            val coRoutines = lines.mapNotNull { it.removePrefix("CO-ROUTINE ").takeIf { name -> name != it } }.toSet()
            lines.filter { FULL_SCAN.matches(it) && it.removePrefix("SCAN ") !in coRoutines }.forEach { scans += "$name: $it" }
        }
        assertEquals(emptyList<String>(), scans)
    }

    @Test
    fun `search starts from the index, and the TV Guide page from the asked channels`() {
        val fts = plans { runBlocking { db.epgIndexDao().searchByTitleFts("show*", listOf(1L), 0, Long.MAX_VALUE) } }
        assertTrue(fts.joinToString("\n"), fts.any { it.contains("VIRTUAL TABLE INDEX") })
        assertTrue(fts.joinToString("\n"), fts.any { it.contains("USING INDEX idx_programme_text") })
        val page = plans { runBlocking { db.epgIndexDao().getProgrammesInWindow(listOf("ch1"), listOf(1L), 1000, 2000) } }
        assertTrue(page.joinToString("\n"), page.any { it.contains("USING INDEX idx_programme_dedup (source_id=? AND channel_ref=?") })
    }

    private companion object {
        val GUIDE = Regex("""\bepg_programme(_staging)?\b""")

        // "SCAN p" or "SCAN epg_programme": a read of every airing. A covering index scan of a
        // whole source ("SEARCH … USING INDEX") is not one.
        val FULL_SCAN = Regex("""^SCAN (epg_programme|p|p2|n)( USING (COVERING )?INDEX \S+)?$""")
    }
}
