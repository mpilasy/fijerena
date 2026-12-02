package org.njarasoa.fijerena.core.network.xtream.db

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
 * Every DAO query on `xtream_streams` and `xtream_series` still finds its rows through an index
 * since v34 dropped `(providerId, type)` and `(providerId)` (the catalogue footprint plan, Phase 1):
 * each call runs on a real SQLite with the Room schema, its SQL is caught with a query callback, and
 * its `EXPLAIN QUERY PLAN` must not scan either table. Set FIJERENA_PRINT_PLANS to print the plans.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogueQueryPlanTest {
    private lateinit var db: XtreamDatabase

    // Room also runs its own queries on other threads (the invalidation tracker): a locked list.
    private val caught = java.util.Collections.synchronizedList(mutableListOf<Pair<String, List<Any?>>>())

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(RoomDatabase.QueryCallback { sql, args -> caught += sql to args.toList() }, Runnable::run)
                .build()
        db.streamDao().insertAll((1..60).map { stream(it) })
        db.seriesDao().insertAll((1..60).map { series(it) })
    }

    @After
    fun tearDown() = db.close()

    /** Each DAO call that reads or changes the two tables, by name. */
    private fun calls(): Map<String, () -> Unit> {
        val s = db.streamDao()
        val r = db.seriesDao()
        val c = db.categoryDao()
        val e = db.episodeDao()
        val n = db.newEpisodeDao()
        val j = db.jellyfinCatalogueDao()
        val ids = listOf(1, 2, 3)
        return linkedMapOf<String, () -> Unit>(
            "getStreamsByCategory" to { s.getStreamsByCategory(P, VOD, "c1") },
            "getAllStreams" to { s.getAllStreams(P, VOD) },
            "getAllStreamsIncludingExcluded" to { s.getAllStreamsIncludingExcluded(P, VOD) },
            "getLiveChannelRows" to { s.getLiveChannelRows(P) },
            "getLiveChannelKeyRows" to { s.getLiveChannelKeyRows(P, 10, 0) },
            "getLiveChannelRowsByIds" to { s.getLiveChannelRowsByIds(P, ids) },
            "liveChannelCount" to { s.liveChannelCount(P) },
            "getStreamById" to { s.getStreamById(P, 1) },
            "getByTmdbId" to { s.getByTmdbId(P, VOD, "t1", 0) },
            "getSiblingCompletedStreamIds" to {
                runBlocking {
                    s.getSiblingCompletedStreamIds(
                        P,
                        listOf(P, P2),
                        "default",
                        "MOVIES",
                        VOD,
                    )
                }
            },
            "clearGroupCompletion" to { runBlocking { s.clearGroupCompletion(P, listOf(P, P2), "default", "MOVIES", VOD, "1", 0L) } },
            "deleteAll" to { s.deleteAll(P, "NONE") },
            "hasStreams" to { s.hasStreams(P, VOD) },
            "getStreamIds" to { s.getStreamIds(P, VOD) },
            "getStreamIdsInCategories" to { s.getStreamIdsInCategories(P, VOD, listOf("c1")) },
            "getStreamSyncState" to { s.getStreamSyncState(P, VOD) },
            "updateNum" to { s.updateNum(P, VOD, 1, 1) },
            "getDetailCaches" to { s.getDetailCaches(P, VOD, ids) },
            "getIconsByIds" to { s.getIconsByIds(P, VOD, ids) },
            "getRatingsByIds" to { s.getRatingsByIds(P, VOD, ids) },
            "getArchiveDaysByIds" to { s.getArchiveDaysByIds(P, ids) },
            "deleteByIds" to { s.deleteByIds(P, VOD, listOf(999)) },
            "matchNames" to { s.matchNames(P, "film*") },
            "clearAllowed" to { s.clearAllowed(P) },
            "setAllowed" to { s.setAllowed(P, VOD, ids) },
            "searchByFts" to { s.searchByFts(P, VOD, "film*", false) },
            "countExcludedByFts" to { s.countExcludedByFts(P, VOD, "film*") },
            "deleteByCategoryId" to { s.deleteByCategoryId(P, VOD, "none") },
            "countStreams" to { s.countStreams(P, VOD) },
            "streamAndExcludedCounts" to { s.streamAndExcludedCounts(P, VOD) },
            "updateDescription" to { s.updateDescription(P, 1, VOD, "d") },
            "updateVodMetadata" to { s.updateVodMetadata(P, 1, VOD, null, null, null, null, null, null, null, null) },
            "updateDetailCache" to { s.updateDetailCache(P, 1, VOD, null, null, null, 0L) },
            "series.getSeriesByCategory" to { r.getSeriesByCategory(P, "c1") },
            "series.getAllSeries" to { r.getAllSeries(P) },
            "series.getSeriesById" to { r.getSeriesById(P, 1) },
            "series.getByTmdbId" to { r.getByTmdbId(P, "t1", 0) },
            "series.deleteAll" to { r.deleteAll(999L) },
            "series.getSeriesIds" to { r.getSeriesIds(P) },
            "series.getSeriesIdsInCategories" to { r.getSeriesIdsInCategories(P, listOf("c1")) },
            "series.getDetailCaches" to { r.getDetailCaches(P, ids) },
            "series.getSeriesHashes" to { r.getSeriesHashes(P) },
            "series.getRatingsByIds" to { r.getRatingsByIds(P, ids) },
            "series.getCoversByIds" to { r.getCoversByIds(P, ids) },
            "series.deleteByIds" to { r.deleteByIds(P, listOf(999)) },
            "series.matchNames" to { r.matchNames(P, "show*") },
            "series.clearAllowed" to { r.clearAllowed(P) },
            "series.setAllowed" to { r.setAllowed(P, ids) },
            "series.searchByFts" to { r.searchByFts(P, "show*", false) },
            "series.countExcludedByFts" to { r.countExcludedByFts(P, "show*") },
            "series.deleteByCategoryId" to { r.deleteByCategoryId(P, "none") },
            "series.countSeries" to { r.countSeries(P) },
            "series.hasSeries" to { r.hasSeries(P) },
            "series.updateDetailCache" to { r.updateDetailCache(P, 1, null, null, 0L) },
            "series.updateEpisodesFetchedAt" to { r.updateEpisodesFetchedAt(P, 1, 0L) },
            "category.getCategories" to { c.getCategories(P, VOD) },
            "category.getStreamCategoryIds" to { c.getStreamCategoryIds(P, VOD, ids) },
            "category.getSeriesCategoryIds" to { c.getSeriesCategoryIds(P, ids) },
            "category.getAllowedItemIds" to { c.getAllowedItemIds(P, "SERIES") },
            "category.getAllowedCategoryIds" to { c.getAllowedCategoryIds(P, "SERIES") },
            "episode.getSiblingCompletedEpisodeIds" to { runBlocking { e.getSiblingCompletedEpisodeIds(P, listOf(P, P2), "default", 1) } },
            "episode.getSiblingCompletedCountsBySeries" to
                { runBlocking { e.getSiblingCompletedCountsBySeries(P, listOf(P, P2), "default") } },
            "episode.clearGroupCompletion" to { runBlocking { e.clearGroupCompletion(P, listOf(P, P2), "default", "1", 0L) } },
            "newEpisode.getCheckStates" to { n.getCheckStates(P, ids) },
            "newEpisode.deleteOfGoneShows" to { n.deleteOfGoneShows(P) },
            "jellyfin.streamSlots" to { j.streamSlots(P, VOD, ids) },
            "jellyfin.seriesSlots" to { j.seriesSlots(P, ids) },
            "jellyfin.streamRows" to { j.streamRows(P, VOD, ids) },
            "jellyfin.seriesRows" to { j.seriesRows(P, ids) },
            "jellyfin.streamsAfter" to { j.streamsAfter(P, VOD, 0, 10) },
            "jellyfin.seriesAfter" to { j.seriesAfter(P, 0, 10) },
            "jellyfin.moveStreams" to { j.moveStreams(P, VOD, listOf(999), "c1") },
            "jellyfin.moveSeries" to { j.moveSeries(P, listOf(999), "c1") },
            "jellyfin.deleteSeries" to { j.deleteSeries(P, listOf(999)) },
            "jellyfin.countRows" to { j.countRows(P) },
        )
    }

    /** The plan lines of each statement [call] runs that reads `xtream_streams` or `xtream_series`. */
    private fun plans(call: () -> Unit): List<String> {
        caught.clear()
        call()
        val statements = synchronized(caught) { caught.filter { (sql, _) -> CATALOGUE.containsMatchIn(sql) } }
        caught.clear()
        val raw = db.openHelper.writableDatabase
        return statements.flatMap { (sql, args) ->
            raw.query("EXPLAIN QUERY PLAN $sql", args.toTypedArray()).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(cursor.getColumnIndexOrThrow("detail")) else null }.toList()
            }
        }
    }

    @Test
    fun `no DAO query scans the streams or series table`() {
        assertTrue(FULL_SCAN.matches("SCAN s") && !FULL_SCAN.matches("SCAN s USING INDEX x (providerId=?)"))
        val scans = mutableListOf<String>()
        val print = System.getenv("FIJERENA_PRINT_PLANS") != null
        for ((name, call) in calls()) {
            val lines = plans(call)
            if (print) println("$name:\n  " + lines.joinToString("\n  "))
            lines.filter { FULL_SCAN.matches(it) }.forEach { scans += "$name: $it" }
        }
        assertTrue(scans.joinToString("\n"), scans.isEmpty())
    }

    @Test
    fun `every stream and series DAO method is in the list`() {
        val listed = calls().keys.map { it.substringAfter('.') }.toSet()
        val queries =
            listOf(XtreamStreamDao::class.java, XtreamSeriesDao::class.java)
                .flatMap { dao ->
                    dao.declaredMethods.map { it.name }
                }.filterNot { it in WRITES_OR_PREFIX_ONLY || '$' in it }
                .toSet()
        assertEquals(emptySet<String>(), queries - listed)
    }

    private fun stream(id: Int) =
        XtreamStreamEntity(
            streamId = id,
            providerId = P,
            type = if (id % 2 == 0) VOD else XtreamStreamEntity.TYPE_LIVE,
            num = id,
            name = "Film $id",
            streamType = "movie",
            streamIcon = "https://image.example.invalid/t/p/w600/$id.jpg",
            categoryId = "c${id % 5}",
            tmdbId = "t${id % 7}",
        )

    private fun series(id: Int) =
        XtreamSeriesEntity(
            seriesId = id,
            providerId = P,
            name = "Show $id",
            cover = "https://image.example.invalid/t/p/w342/$id.jpg",
            categoryId = "c${id % 5}",
            tmdbId = "t${id % 7}",
        )

    private companion object {
        const val P = 4L
        const val P2 = 5L
        const val VOD = XtreamStreamEntity.TYPE_VOD
        val CATALOGUE = Regex("""\bxtream_(streams|series)\b(?!_fts)""")

        // "SCAN s" or "SCAN xtream_streams": a read of every row. "SCAN … USING (COVERING) INDEX"
        // reads an index in order, and the search tables are virtual ("VIRTUAL TABLE INDEX").
        val FULL_SCAN = Regex("""SCAN (xtream_streams|xtream_series|s|s1|s2|c|sib)\b(?!.*(USING|VIRTUAL)).*""")

        // Writes plan nothing to check (insert by primary key), and the start queries read
        // catalogue_image_prefix by its primary key.
        val WRITES_OR_PREFIX_ONLY =
            setOf(
                "insertStoredRows",
                "insertAll",
                "insertKeepingDetailCache",
                "updateNums",
                "imagePrefix",
                "insertImagePrefix",
                "askImagePrefixChange",
                "offerImagePrefix",
                "writeImagePrefix",
            )
    }
}
