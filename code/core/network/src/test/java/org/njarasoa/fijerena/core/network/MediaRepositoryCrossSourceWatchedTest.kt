package org.njarasoa.fijerena.core.network

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.xtream.db.WatchStateEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Watched on every copy: a film or an episode completed on one of the profile's Xtream sources
 * shows watched on another source's copy (same TMDB id; for an episode, the same show TMDB id,
 * season and episode number). Against a real in-memory `xtream_v2.db`, so the cross-source SQL runs.
 *
 * Sources: A and B are the profile's Xtream sources, J is the profile's Jellyfin source, and C is an
 * Xtream source the profile does not have. Every test reads through B.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaRepositoryCrossSourceWatchedTest {
    private lateinit var context: Context
    private lateinit var db: XtreamDatabase
    private lateinit var repoB: MediaRepository

    // Room also runs its own queries on other threads (the invalidation tracker): a locked list.
    private val caught = java.util.Collections.synchronizedList(mutableListOf<Pair<String, List<Any?>>>())

    private val providers =
        listOf(
            ProviderEntity(id = A, name = "A", url = "", username = "", type = "XTREAM", providerKey = "a"),
            ProviderEntity(id = B, name = "B", url = "", username = "", type = "XTREAM", providerKey = "b"),
            ProviderEntity(id = C, name = "C", url = "", username = "", type = "XTREAM", providerKey = "c"),
            ProviderEntity(id = J, name = "J", url = "", username = "", type = "JELLYFIN", providerKey = "j"),
        )
    private val profileKeys = setOf("a", "b", "j")

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db =
            Room
                .inMemoryDatabaseBuilder(context, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(RoomDatabase.QueryCallback { sql, args -> caught += sql to args.toList() }, Runnable::run)
                .build()
        repoB = repository(B)
        db.categoryDao().insertAll(
            listOf(A, B, C).flatMap { p ->
                listOf(
                    XtreamCategoryEntity("films", p, "Films", type = XtreamCategoryEntity.TYPE_VOD),
                    XtreamCategoryEntity("shows", p, "Shows", type = XtreamCategoryEntity.TYPE_SERIES),
                )
            },
        )
    }

    @After
    fun tearDown() {
        repoB.close()
        db.close()
    }

    private fun repository(own: Long): MediaRepository {
        val repo =
            MediaRepository(
                context,
                own,
                PROFILE,
                watchStateDao = db.watchStateDao(),
                streamDao = db.streamDao(),
                episodeDao = db.episodeDao(),
                favoriteStateDao = db.favoriteStateDao(),
                categoryDao = db.categoryDao(),
                xtreamDb = lazy { db },
                markSourceIds = { watchMarkSourceIds(own, providers, profileKeys) },
            )
        val provider = mockk<XtreamMediaProvider>(relaxed = true)
        every { provider.capabilities } returns
            ProviderCapabilities(
                supportedContentTypes = setOf(ContentType.MOVIES, ContentType.TV_SHOWS),
                supportsEpg = false,
                supportsSearch = false,
                supportsAuthentication = false,
                supportsProgressSync = false,
                supportsServerUserData = false,
            )
        coEvery { provider.getEpisodeCountsBySeries() } answers {
            db.episodeDao().countEpisodesBySeries(own).mapKeys { it.key.toString() }
        }
        // SeriesId is a value class: mockk passes the String it wraps.
        coEvery { provider.getCachedSeriesDetail(any()) } answers { detail(own, firstArg()) }
        coEvery { provider.getSeriesDetail(any()) } answers { kotlin.Result.success(detail(own, firstArg())) }
        repo.setProvider(provider)
        return repo
    }

    /** [provider]'s stored episodes of [seriesId], as the provider's detail lists them. */
    private fun detail(
        provider: Long,
        seriesId: String,
    ): SeriesDetail =
        SeriesDetail(
            id = seriesId,
            name = "Show $seriesId",
            episodes =
                db
                    .episodeDao()
                    .getEpisodes(provider, seriesId.toInt())
                    .groupBy { (it.season ?: 0).toString() }
                    .mapValues { (_, list) -> list.map { EpisodeItem(it.id, it.episodeNum, it.title, seasonNumber = it.season) } },
        )

    private fun film(
        provider: Long,
        id: Int,
        tmdbId: String?,
    ) = db.streamDao().insertAll(
        listOf(
            XtreamStreamEntity(
                streamId = id,
                providerId = provider,
                type = XtreamStreamEntity.TYPE_VOD,
                num = id,
                name = "Film $id",
                streamType = "movie",
                categoryId = "films",
                tmdbId = tmdbId,
            ),
        ),
    )

    /** Show [id] of [provider] with [episodes] as (episode id, season, number). */
    private fun show(
        provider: Long,
        id: Int,
        tmdbId: String?,
        vararg episodes: Triple<String, Int?, Int>,
    ) {
        db.seriesDao().insertAll(listOf(XtreamSeriesEntity(id, provider, name = "Show $id", categoryId = "shows", tmdbId = tmdbId)))
        db.episodeDao().insertAll(
            episodes.map { (episodeId, season, number) ->
                XtreamEpisodeEntity(episodeId, id, provider, season, number, episodeId, "mp4")
            },
        )
    }

    private fun completed(
        provider: Long,
        itemId: String,
        contentType: String,
        seriesId: Int? = null,
        playedAt: Long? = null,
    ) = runBlocking {
        db.watchStateDao().restoreAll(
            listOf(
                WatchStateEntity(
                    provider,
                    PROFILE,
                    itemId,
                    contentType,
                    itemId,
                    if (contentType == ContentType.MOVIES) "films" else "shows",
                    100L,
                    100L,
                    true,
                    1_000L,
                    playedAt,
                    seriesId = seriesId?.toString(),
                    episodeId = if (seriesId != null) itemId else null,
                ),
            ),
        )
    }

    private fun rowsOf(provider: Long): List<WatchStateEntity> =
        runBlocking {
            db.watchStateDao().getByContentType(provider, PROFILE, ContentType.MOVIES) +
                db.watchStateDao().getByContentType(provider, PROFILE, ContentType.TV_SHOWS)
        }

    /** Episodes of show 200 on B: S1E1, S2E3, S2E4, S3E3. Show 100 on A has the same TMDB id. */
    private fun twoCopiesOfAShow() {
        show(A, 100, "1399", Triple("a-s1e1", 1, 1), Triple("a-s2e3", 2, 3), Triple("a-s2e4", 2, 4), Triple("a-s3e3", 3, 3))
        show(B, 200, "1399", Triple("b-s1e1", 1, 1), Triple("b-s2e3", 2, 3), Triple("b-s2e4", 2, 4), Triple("b-s3e3", 3, 3))
    }

    @Test
    fun `the mark sources are the profile's Xtream sources when this source is one of them`() {
        assertEquals(listOf(A, B), watchMarkSourceIds(B, providers, profileKeys))
        // A source the profile does not have, or a Jellyfin source, reads only its own marks.
        assertEquals(listOf(C), watchMarkSourceIds(C, providers, profileKeys))
        assertEquals(listOf(J), watchMarkSourceIds(J, providers, profileKeys))
        assertEquals(listOf(B), watchMarkSourceIds(B, providers, null))
    }

    @Test
    fun `a film completed on A shows watched on B's copy with the same TMDB id`() {
        film(A, 10, "603")
        film(B, 20, "603")
        film(B, 21, "604")
        completed(A, "10", ContentType.MOVIES)
        assertEquals(setOf("20"), runBlocking { repoB.getSiblingCompletedMovieIds() })
    }

    @Test
    fun `a film with no TMDB id never matches across sources`() {
        film(A, 11, null)
        film(B, 22, null)
        film(A, 12, "700")
        film(B, 23, null)
        completed(A, "11", ContentType.MOVIES)
        completed(A, "12", ContentType.MOVIES)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedMovieIds() })
    }

    @Test
    fun `a film completed on a source the profile does not have does not show watched`() {
        film(C, 30, "550")
        film(B, 24, "550")
        completed(C, "30", ContentType.MOVIES)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedMovieIds() })
    }

    @Test
    fun `a film in a category the profile hides on B gets no mark`() {
        db.categoryDao().insertAll(
            listOf(XtreamCategoryEntity("hidden", B, "Hidden", type = XtreamCategoryEntity.TYPE_VOD, excluded = true)),
        )
        film(A, 13, "800")
        db.streamDao().insertAll(
            listOf(XtreamStreamEntity(25, B, XtreamStreamEntity.TYPE_VOD, 25, "Film 25", "movie", categoryId = "hidden", tmdbId = "800")),
        )
        completed(A, "13", ContentType.MOVIES)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedMovieIds() })
    }

    @Test
    fun `an episode completed on A shows watched for the same season and episode on B`() {
        twoCopiesOfAShow()
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        // S2E4 and S3E3 share one of the two numbers only: no match.
        assertEquals(setOf("b-s2e3"), runBlocking { repoB.getSiblingCompletedEpisodeIds("200") })
    }

    @Test
    fun `a show with no TMDB id never matches across sources`() {
        show(A, 101, null, Triple("a101-s1e1", 1, 1))
        show(B, 201, null, Triple("b201-s1e1", 1, 1))
        show(A, 102, "900", Triple("a102-s1e1", 1, 1))
        show(B, 202, null, Triple("b202-s1e1", 1, 1))
        completed(A, "a101-s1e1", ContentType.TV_SHOWS, seriesId = 101)
        completed(A, "a102-s1e1", ContentType.TV_SHOWS, seriesId = 102)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedEpisodeIds("201") })
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedEpisodeIds("202") })
    }

    @Test
    fun `episodes with no season or episode number never match`() {
        // A panel that sends no season gives NULL; one that sends no episode number gives 0.
        show(A, 103, "901", Triple("a-noseason", null, 5), Triple("a-nonumber", 1, 0))
        show(B, 203, "901", Triple("b-noseason", null, 5), Triple("b-nonumber", 1, 0))
        completed(A, "a-noseason", ContentType.TV_SHOWS, seriesId = 103)
        completed(A, "a-nonumber", ContentType.TV_SHOWS, seriesId = 103)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedEpisodeIds("203") })
        assertEquals(emptyMap<String, Float>(), runBlocking { repoB.getSeriesWatchProgress() })
    }

    @Test
    fun `an episode completed on a source the profile does not have does not show watched`() {
        twoCopiesOfAShow()
        show(C, 300, "1399", Triple("c-s2e4", 2, 4))
        completed(C, "c-s2e4", ContentType.TV_SHOWS, seriesId = 300)
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedEpisodeIds("200") })
        assertEquals(emptyMap<String, Float>(), runBlocking { repoB.getSeriesWatchProgress() })
    }

    @Test
    fun `B's show progress follows the episodes completed on A`() {
        twoCopiesOfAShow()
        completed(A, "a-s1e1", ContentType.TV_SHOWS, seriesId = 100)
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        assertEquals(mapOf("200" to 0.5f), runBlocking { repoB.getSeriesWatchProgress() })
        // Every episode watched on A: B's copy is fully watched too.
        completed(A, "a-s2e4", ContentType.TV_SHOWS, seriesId = 100)
        completed(A, "a-s3e3", ContentType.TV_SHOWS, seriesId = 100)
        assertEquals(mapOf("200" to 1f), runBlocking { repoB.getSeriesWatchProgress() })
        // The show menu's "Mark show unwatched" wording reads the same rule.
        assertEquals(true, runBlocking { repoB.episodesWatchState("200", null) })
    }

    @Test
    fun `B's Up Next skips an episode completed on A`() {
        twoCopiesOfAShow()
        completed(B, "b-s1e1", ContentType.TV_SHOWS, seriesId = 200, playedAt = 5_000L)
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100, playedAt = 6_000L)
        val card = runBlocking { repoB.getContinueWatchingItems() }.single()
        assertEquals(true, card.upNext)
        assertEquals(BrowseTarget.Series(SeriesId("200"), EpisodeId("b-s2e4")), card.target)
    }

    @Test
    fun `reading marks across sources writes nothing, and marking watched on B writes B only`() {
        film(A, 10, "603")
        film(B, 20, "603")
        film(B, 21, "604")
        twoCopiesOfAShow()
        completed(A, "10", ContentType.MOVIES)
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        val before = rowsOf(A)
        runBlocking {
            repoB.getSiblingCompletedMovieIds()
            repoB.getSiblingCompletedEpisodeIds("200")
            repoB.getSeriesWatchProgress()
            repoB.getContinueWatchingItems()
        }
        assertEquals(emptyList<WatchStateEntity>(), rowsOf(B))
        runBlocking {
            repoB.setWatched("21", ContentType.MOVIES, true).getOrThrow()
            repoB.setWatched("b-s2e4", ContentType.TV_SHOWS, true).getOrThrow()
        }
        assertEquals(before, rowsOf(A))
        assertEquals(setOf("21", "b-s2e4"), rowsOf(B).map { it.itemId }.toSet())
    }

    /** Whether [provider]'s row [itemId] is completed; null when it has no row. */
    private fun isCompleted(
        provider: Long,
        itemId: String,
    ): Boolean? = rowsOf(provider).firstOrNull { it.itemId == itemId }?.isCompleted

    @Test
    fun `unwatched on B clears A's mark for the same film and leaves the others`() {
        film(A, 10, "603")
        film(B, 20, "603")
        film(A, 11, "604")
        film(C, 30, "603")
        completed(A, "10", ContentType.MOVIES)
        completed(A, "11", ContentType.MOVIES)
        completed(C, "30", ContentType.MOVIES)
        runBlocking { repoB.setWatched("20", ContentType.MOVIES, false).getOrThrow() }
        assertEquals(false, isCompleted(A, "10"))
        // Only the completed flag changes, as for the pressed source: the position stays.
        assertEquals(100L, rowsOf(A).single { it.itemId == "10" }.positionMs)
        assertEquals(true, isCompleted(A, "11"))
        assertEquals(true, isCompleted(C, "30"))
        assertEquals(emptySet<String>(), runBlocking { repoB.getSiblingCompletedMovieIds() })
    }

    @Test
    fun `unwatched on B clears A's mark for the same season and episode only`() {
        twoCopiesOfAShow()
        show(C, 300, "1399", Triple("c-s2e3", 2, 3))
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        completed(A, "a-s2e4", ContentType.TV_SHOWS, seriesId = 100)
        completed(C, "c-s2e3", ContentType.TV_SHOWS, seriesId = 300)
        runBlocking { repoB.setWatched("b-s2e3", ContentType.TV_SHOWS, false).getOrThrow() }
        assertEquals(false, isCompleted(A, "a-s2e3"))
        assertEquals(true, isCompleted(A, "a-s2e4"))
        assertEquals(true, isCompleted(C, "c-s2e3"))
        assertEquals(setOf("b-s2e4"), runBlocking { repoB.getSiblingCompletedEpisodeIds("200") })
    }

    @Test
    fun `unwatched on B never clears an episode with no season or episode number`() {
        show(A, 103, "901", Triple("a-noseason", null, 5), Triple("a-nonumber", 1, 0))
        show(B, 203, "901", Triple("b-noseason", null, 5), Triple("b-nonumber", 1, 0))
        completed(A, "a-noseason", ContentType.TV_SHOWS, seriesId = 103)
        completed(A, "a-nonumber", ContentType.TV_SHOWS, seriesId = 103)
        runBlocking {
            repoB.setWatched("b-noseason", ContentType.TV_SHOWS, false).getOrThrow()
            repoB.setWatched("b-nonumber", ContentType.TV_SHOWS, false).getOrThrow()
        }
        assertEquals(true, isCompleted(A, "a-noseason"))
        assertEquals(true, isCompleted(A, "a-nonumber"))
    }

    @Test
    fun `unwatched for a season on B clears that season on A`() {
        twoCopiesOfAShow()
        completed(A, "a-s1e1", ContentType.TV_SHOWS, seriesId = 100)
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        completed(A, "a-s2e4", ContentType.TV_SHOWS, seriesId = 100)
        runBlocking { repoB.setEpisodesWatched("200", 2, false).getOrThrow() }
        assertEquals(false, isCompleted(A, "a-s2e3"))
        assertEquals(false, isCompleted(A, "a-s2e4"))
        assertEquals(true, isCompleted(A, "a-s1e1"))
        // The whole show clears the rest.
        runBlocking { repoB.setEpisodesWatched("200", null, false).getOrThrow() }
        assertEquals(false, isCompleted(A, "a-s1e1"))
        assertEquals(emptyMap<String, Float>(), runBlocking { repoB.getSeriesWatchProgress() }.filterValues { it > 0f })
    }

    @Test
    fun `a source outside the profile clears only its own copies`() {
        film(A, 10, "603")
        film(C, 30, "603")
        completed(A, "10", ContentType.MOVIES)
        completed(C, "30", ContentType.MOVIES)
        val repoC = repository(C)
        try {
            runBlocking { repoC.setWatched("30", ContentType.MOVIES, false).getOrThrow() }
        } finally {
            repoC.close()
        }
        assertEquals(false, isCompleted(C, "30"))
        assertEquals(true, isCompleted(A, "10"))
    }

    @Test
    fun `the cross-source queries find their rows through indexes`() {
        film(A, 10, "603")
        film(B, 20, "603")
        twoCopiesOfAShow()
        completed(A, "10", ContentType.MOVIES)
        completed(A, "a-s2e3", ContentType.TV_SHOWS, seriesId = 100)
        val reads =
            listOf<suspend () -> Unit>(
                { repoB.getSiblingCompletedMovieIds() },
                { repoB.getSiblingCompletedEpisodeIds("200") },
                { repoB.getSeriesWatchProgress() },
                // The unwatched group clears, which write the profile's other sources' rows.
                { repoB.setWatched("20", ContentType.MOVIES, false) },
                { repoB.setWatched("b-s2e3", ContentType.TV_SHOWS, false) },
            )
        val scans = mutableListOf<String>()
        val print = System.getenv("FIJERENA_PRINT_PLANS") != null
        for (read in reads) {
            caught.clear()
            runBlocking { read() }
            val statements =
                synchronized(caught) {
                    caught.filter { (sql, _) ->
                        "watch_state w" in sql || "(providerId, itemId) IN" in sql
                    }
                }
            assertTrue("no cross-source statement caught", statements.isNotEmpty())
            for ((sql, args) in statements) {
                val lines =
                    db.openHelper.writableDatabase.query("EXPLAIN QUERY PLAN $sql", args.toTypedArray()).use { cursor ->
                        generateSequence {
                            if (cursor.moveToNext()) {
                                cursor.getString(
                                    cursor.getColumnIndexOrThrow("detail"),
                                )
                            } else {
                                null
                            }
                        }.toList()
                    }
                if (print) println(sql + "\n  " + lines.joinToString("\n  "))
                lines.filter { FULL_SCAN.matches(it) || RANGE_READ.matches(it) }.forEach { scans += it }
            }
        }
        assertTrue(scans.joinToString("\n"), scans.isEmpty())
    }

    private companion object {
        const val A = 1L
        const val B = 2L
        const val C = 3L
        const val J = 4L
        const val PROFILE = "p1"

        // "SCAN x" with no index: a read of every row of a table. "SCAN x USING (COVERING) INDEX"
        // reads an index in order; a CTE or subquery result ("SCAN d", "SCAN done") is not a table.
        val FULL_SCAN =
            Regex("""SCAN (xtream_streams|xtream_series|xtream_episodes|watch_state|s|s1|s2|c|w|e|e2|sib)\b(?!.*(USING|VIRTUAL)).*""")

        // A range on an index where the queries give an equality: every film with a tmdbId in a
        // source, or every episode of a season in a source, read for each match.
        val RANGE_READ = Regex(""".*(tmdbId>\?|episodeNum>\?).*""")
    }
}
