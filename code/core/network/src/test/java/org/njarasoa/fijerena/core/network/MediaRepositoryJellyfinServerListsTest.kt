package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import io.mockk.Called
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.fixtures.FakeWatchStateDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.PlaybackStatus
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.domain.SeriesId

/**
 * A Jellyfin source after Phase 2 of the Jellyfin merge plan: its server's Recent and Favourites
 * come under local ids with the library of their catalogue row (JellyfinMediaProvider maps them),
 * and the content filters and a child's rules hide them by library, as in the lists. The favourite
 * reads and writes keep working with the local ids.
 */
class MediaRepositoryJellyfinServerListsTest {
    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences

    @Before
    fun setup() {
        clearAllMocks()
        mockkStatic(Looper::class)
        every { Looper.getMainLooper() } returns mockk(relaxed = true)
        mockkConstructor(Handler::class)
        every { anyConstructed<Handler>().postDelayed(any(), any()) } returns true
        every { anyConstructed<Handler>().removeCallbacks(any()) } returns Unit
        every { anyConstructed<Handler>().post(any()) } returns true
        context = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        every { context.getSharedPreferences(any(), any()) } returns prefs
        every { prefs.edit() } returns mockk(relaxed = true)
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getBoolean(any(), any()) } answers { secondArg() }
        every { prefs.getBoolean("child_profile_$KID", any()) } returns true
        mockkObject(XtreamDatabase.Companion)
        every { XtreamDatabase.getInstance(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() = unmockkAll()

    private fun catalogue(): XtreamCategoryDao {
        val dao = mockk<XtreamCategoryDao>(relaxed = true)
        every { dao.getExcludedCategoryIds(P, "VOD") } returns listOf(LIB_LATE)
        every { dao.getVisibleCategoryIds(P, "VOD") } returns listOf(LIB_KIDS)
        return dao
    }

    private fun repository(
        profileId: String,
        provider: MediaProvider,
    ) = MediaRepository(context, P, profileId, watchStateDao = FakeWatchStateDao(), categoryDao = catalogue()).also {
        it.setProvider(provider)
    }

    @Test
    fun `a grown-up's server favourites leave out a hidden library and keep the local ids`() =
        runBlocking {
            val provider = JellyfinLike(favourites = listOf(film("101", LIB_KIDS), film("102", LIB_LATE), film(NEW_FILM, "")))
            val repo = repository(GROWN_UP, provider)

            assertEquals(listOf("101", NEW_FILM), repo.getFavoritesForContentTypeSuspend(ContentType.MOVIES).map { it.id })
            assertTrue(repo.isFavorite("101", ContentType.MOVIES))
            assertTrue(repo.removeFavoriteSuspend("101", ContentType.MOVIES))
            assertEquals(listOf("101" to false), provider.writes)
        }

    @Test
    fun `a child's server Recent keeps only what its libraries show`() =
        runBlocking {
            val provider = JellyfinLike(recent = listOf(film("101", LIB_KIDS), film("102", LIB_LATE), film(NEW_FILM, "")))
            val repo = repository(KID, provider)

            // An item with no catalogue row has no known library: it stays out for a child.
            assertEquals(listOf("101"), repo.getRecentItemsSuspend(ContentType.MOVIES).map { it.id })
        }

    @Test
    fun `the server's list marks give a film's resume share, a watched film and a show's watched share`() =
        runBlocking {
            val provider =
                JellyfinLike(
                    positions =
                        mapOf(
                            "101" to PlaybackStatus(positionMs = 30 * MINUTE, durationMs = 100 * MINUTE, isCompleted = false),
                            "102" to PlaybackStatus(positionMs = 0L, durationMs = 100 * MINUTE, isCompleted = true),
                            // Barely started: no bar, as for every source.
                            "103" to PlaybackStatus(positionMs = MINUTE / 2, durationMs = 100 * MINUTE, isCompleted = false),
                            "201" to PlaybackStatus(positionMs = 0L, durationMs = 0L, isCompleted = false, playedFraction = 0.4f),
                            "202" to PlaybackStatus(positionMs = 0L, durationMs = 0L, isCompleted = true, playedFraction = 1f),
                            "203" to PlaybackStatus(positionMs = 0L, durationMs = 0L, isCompleted = false, playedFraction = 0f),
                        ),
                )
            val repo = repository(GROWN_UP, provider)

            assertTrue(repo.keepsWatchStateOnServer)
            val marks = repo.getServerListMarks(listOf("101", "102", "103", "201", "202", "203"), ContentType.MOVIES)!!

            assertEquals(mapOf("101" to 0.3f, "201" to 0.4f), marks.progress)
            assertEquals(setOf("102", "202"), marks.watched)
            assertEquals(listOf(listOf("101", "102", "103", "201", "202", "203")), provider.positionReads)
        }

    @Test
    fun `a server that does not answer gives no list marks`() =
        runBlocking {
            val repo = repository(GROWN_UP, JellyfinLike(positionsFail = true))

            assertNull(repo.getServerListMarks(listOf("101"), ContentType.MOVIES))
        }

    @Test
    fun `TV Shows Recent has one row per show, newest first`() =
        runBlocking {
            val provider =
                JellyfinLike(
                    resume = listOf(show("301", playedAt = 30L), show("302", playedAt = 10L)),
                    // The same show from the played list, played later than its resume point.
                    recent = listOf(show("302", playedAt = 40L), show("303", playedAt = 20L)),
                )
            val repo = repository(GROWN_UP, provider)

            assertEquals(listOf("302", "301", "303"), repo.getRecentItemsSuspend(ContentType.TV_SHOWS).map { it.id })
        }

    @Test
    fun `a watched mark on a Jellyfin title goes to the server, and a refused one is a failure`() =
        runBlocking {
            val provider = JellyfinLike()
            val repo = repository(GROWN_UP, provider)

            assertTrue(repo.supportsMarkWatched)
            assertFalse(repo.supportsRemoveFromRecent)
            assertTrue(repo.setWatched("101", ContentType.MOVIES, true).isSuccess)
            assertTrue(repo.setWatched("401", ContentType.TV_SHOWS, false).isSuccess)
            assertEquals(listOf("101" to true, "401" to false), provider.played)

            val refused = repository(GROWN_UP, JellyfinLike(playedFails = true))
            assertTrue(refused.setWatched("101", ContentType.MOVIES, true).isFailure)
        }

    @Test
    fun `a season or a show is marked on the server one episode at a time, and read back from it`() =
        runBlocking {
            val provider =
                JellyfinLike(
                    detail =
                        SeriesDetail(
                            id = "301",
                            name = "Show 301",
                            episodes = mapOf("1" to listOf(episode("401"), episode("402")), "2" to listOf(episode("403"))),
                        ),
                    positions =
                        mapOf(
                            "401" to PlaybackStatus(positionMs = 0L, durationMs = 100 * MINUTE, isCompleted = true),
                            "402" to PlaybackStatus(positionMs = 0L, durationMs = 100 * MINUTE, isCompleted = true),
                            "403" to PlaybackStatus(positionMs = 0L, durationMs = 100 * MINUTE, isCompleted = false),
                        ),
                )
            val repo = repository(GROWN_UP, provider)

            assertTrue(repo.setEpisodesWatched("301", 1, true).isSuccess)
            assertEquals(listOf("401" to true, "402" to true), provider.played)
            assertEquals(true, repo.episodesWatchState("301", 1))
            assertEquals(false, repo.episodesWatchState("301", null))

            val refused = repository(GROWN_UP, JellyfinLike(detail = provider.detail, playedFails = true))
            assertTrue(refused.setEpisodesWatched("301", null, true).isFailure)
        }

    @Test
    fun `Continue Watching has the server's cards, newest first, without a hidden library`() =
        runBlocking {
            val provider =
                JellyfinLike(
                    continueWatching =
                        listOf(
                            card("301", ContentType.TV_SHOWS, LIB_KIDS, 30L),
                            card("101", ContentType.MOVIES, LIB_LATE, 20L),
                            card("102", ContentType.MOVIES, LIB_KIDS, 10L),
                        ),
                )
            val repo = repository(GROWN_UP, provider)

            assertEquals(listOf("301", "102"), repo.getContinueWatchingItems().map { it.id })
        }

    @Test
    fun `a slow server leaves Continue Watching without its cards, in a bounded time`() =
        runTest {
            val repo = repository(GROWN_UP, JellyfinLike(continueWatchingHangs = true))

            assertEquals(emptyList<Any>(), repo.getContinueWatchingItems())
        }

    @Test
    fun `a Jellyfin film's track choice stays on the device and comes back with the server's position`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val provider =
                JellyfinLike(position = PlaybackStatus(positionMs = 10 * MINUTE, durationMs = 100 * MINUTE, isCompleted = false))
            val repo = repository(GROWN_UP, provider)

            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 10 * MINUTE, 100 * MINUTE, 2, 3)
            repo.awaitPendingWrites()
            val saved = repo.getPlaybackPositionSuspend("101", ContentType.MOVIES)!!
            assertEquals(2, saved.audioTrackIndex)
            assertEquals(3, saved.subtitleTrackIndex)
            assertEquals(10 * MINUTE, saved.playbackPosition)

            // A later save that names only the audio keeps the subtitle choice, as on Xtream.
            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 20 * MINUTE, 100 * MINUTE, audioTrackIndex = 1)
            repo.awaitPendingWrites()
            val again = repo.getPlaybackPositionSuspend("101", ContentType.MOVIES)!!
            assertEquals(1 to 3, again.audioTrackIndex to again.subtitleTrackIndex)
        }

    @Test
    fun `a Jellyfin episode with no choice of its own takes its show's last choice`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val repo = repository(GROWN_UP, JellyfinLike())

            repo.savePlaybackPosition(
                "401",
                "Episode 401",
                LIB_KIDS,
                ContentType.TV_SHOWS,
                5 * MINUTE,
                40 * MINUTE,
                audioTrackIndex = 1,
                subtitleTrackIndex = 4,
                episodeId = EpisodeId("401"),
                seriesId = SeriesId("301"),
            )
            repo.awaitPendingWrites()

            assertEquals(1 to 4, repo.getSeriesTrackPrefs(SeriesId("301"), ContentType.TV_SHOWS))
            assertNull(repo.getPlaybackPositionSuspend("402", ContentType.TV_SHOWS)?.audioTrackIndex)
            assertNull(repo.getSeriesTrackPrefs(SeriesId("302"), ContentType.TV_SHOWS))
        }

    @Test
    fun `a Jellyfin track choice makes no progress row for Recent or Continue Watching`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val watchState = FakeWatchStateDao()
            val repo =
                MediaRepository(context, P, GROWN_UP, watchStateDao = watchState, categoryDao = catalogue()).also {
                    it.setProvider(JellyfinLike())
                }

            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 10 * MINUTE, 100 * MINUTE, 2, 3)
            repo.awaitPendingWrites()

            assertEquals(emptyList<Any>(), watchState.getByContentType(P, GROWN_UP, ContentType.MOVIES))
            assertEquals(emptyList<Any>(), repo.getRecentItemsFromWatchState(ContentType.MOVIES))
            assertEquals(emptyList<Any>(), repo.getContinueWatchingItems())
        }

    @Test
    fun `a Jellyfin play writes no history row here, only the list's current marker`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val watchState = FakeWatchStateDao()
            val repo =
                MediaRepository(context, P, GROWN_UP, watchStateDao = watchState, categoryDao = catalogue()).also {
                    it.setProvider(JellyfinLike())
                }

            repo.saveLastPlayedItem(LIB_KIDS, "101", "Film 101", ContentType.MOVIES)
            repo.awaitPendingWrites()

            // The settings export reads watch_state: the server's history must not go there.
            assertEquals(emptyList<Any>(), watchState.getAll(P, GROWN_UP))
            assertEquals("101", repo.getLastItemId(ContentType.MOVIES))
        }

    @Test
    fun `a Jellyfin track pick is queued for live sync only when the choice changes`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val queued = mutableListOf<Pair<String, String>>()
            val repo =
                MediaRepository(
                    context,
                    P,
                    GROWN_UP,
                    watchStateDao = FakeWatchStateDao(),
                    categoryDao = catalogue(),
                    queueTrackChoice = { itemId, slot -> queued += itemId to slot },
                ).also { it.setProvider(JellyfinLike()) }

            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 10 * MINUTE, 100 * MINUTE, 2, 3)
            repo.awaitPendingWrites()
            assertEquals(listOf("101" to ContentType.MOVIES), queued)

            // The player saves the restored choice again at each start, and the progress saves name no track.
            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 11 * MINUTE, 100 * MINUTE, 2, 3)
            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 12 * MINUTE, 100 * MINUTE)
            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 13 * MINUTE, 100 * MINUTE, audioTrackIndex = 2)
            repo.awaitPendingWrites()
            assertEquals(1, queued.size)

            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 14 * MINUTE, 100 * MINUTE, subtitleTrackIndex = -1)
            repo.awaitPendingWrites()
            assertEquals(2, queued.size)
            assertEquals(
                2 to -1,
                repo.getPlaybackPositionSuspend("101", ContentType.MOVIES)!!.let {
                    it.audioTrackIndex to
                        it.subtitleTrackIndex
                },
            )
        }

    @Test
    fun `a Jellyfin episode pick queues the episode and its show's fallback`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val queued = mutableListOf<Pair<String, String>>()
            val repo =
                MediaRepository(
                    context,
                    P,
                    GROWN_UP,
                    watchStateDao = FakeWatchStateDao(),
                    categoryDao = catalogue(),
                    queueTrackChoice = { itemId, slot -> queued += itemId to slot },
                ).also { it.setProvider(JellyfinLike()) }

            repo.savePlaybackPosition(
                "401",
                "Episode 401",
                LIB_KIDS,
                ContentType.TV_SHOWS,
                5 * MINUTE,
                40 * MINUTE,
                audioTrackIndex = 1,
                episodeId = EpisodeId("401"),
                seriesId = SeriesId("301"),
            )
            repo.awaitPendingWrites()

            assertEquals(
                listOf("401" to ContentType.TV_SHOWS, "301" to ServerTrackChoices.seriesSlot(ContentType.TV_SHOWS)),
                queued,
            )
        }

    @Test
    fun `a Jellyfin track pick makes no server call`() =
        runBlocking {
            every { context.getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
            val server = mockk<MediaProvider>(relaxed = true)
            val repo =
                MediaRepository(
                    context,
                    P,
                    GROWN_UP,
                    watchStateDao = FakeWatchStateDao(),
                    categoryDao = catalogue(),
                    queueTrackChoice = { _, _ -> },
                ).also { it.setProvider(JellyfinLike(server = server)) }

            repo.savePlaybackPosition("101", "Film 101", LIB_KIDS, ContentType.MOVIES, 10 * MINUTE, 100 * MINUTE, 2, 3)
            repo.awaitPendingWrites()

            verify { server wasNot Called }
        }

    /** A server-backed source with a local catalogue: its lists and favourite writes, the rest a relaxed mock. */
    private class JellyfinLike(
        val favourites: List<MediaItem> = emptyList(),
        val recent: List<MediaItem> = emptyList(),
        val resume: List<MediaItem> = emptyList(),
        val positions: Map<String, PlaybackStatus> = emptyMap(),
        val positionsFail: Boolean = false,
        val detail: SeriesDetail? = null,
        val playedFails: Boolean = false,
        val continueWatching: List<ContinueWatchingItem> = emptyList(),
        val continueWatchingHangs: Boolean = false,
        val position: PlaybackStatus? = null,
        server: MediaProvider = mockk(relaxed = true),
    ) : MediaProvider by server,
        TmdbCatalogueFeatures by mockk(relaxed = true) {
        val writes = mutableListOf<Pair<String, Boolean>>()
        val positionReads = mutableListOf<List<String>>()
        val played = mutableListOf<Pair<String, Boolean>>()

        override val capabilities =
            ProviderCapabilities(
                supportedContentTypes = setOf(ContentType.MOVIES, ContentType.TV_SHOWS),
                supportsEpg = false,
                supportsSearch = true,
                supportsAuthentication = true,
                supportsProgressSync = true,
                supportsServerUserData = true,
            )

        override suspend fun getFavoriteItems(contentType: String): kotlin.Result<List<MediaItem>> = kotlin.Result.success(favourites)

        override suspend fun getResumeItems(contentType: String): kotlin.Result<List<MediaItem>> = kotlin.Result.success(resume)

        override suspend fun getPlaybackPositions(itemIds: List<String>): kotlin.Result<Map<String, PlaybackStatus>> {
            positionReads += itemIds
            return if (positionsFail) kotlin.Result.failure(java.io.IOException("down")) else kotlin.Result.success(positions)
        }

        override suspend fun getRecentlyPlayed(contentType: String): kotlin.Result<List<MediaItem>> = kotlin.Result.success(recent)

        override suspend fun setPlayed(
            itemId: String,
            played: Boolean,
        ): kotlin.Result<Unit> {
            if (playedFails) return kotlin.Result.failure(java.io.IOException("down"))
            this.played += itemId to played
            return kotlin.Result.success(Unit)
        }

        override suspend fun getSeriesDetail(seriesId: SeriesId): kotlin.Result<SeriesDetail> =
            detail?.let { kotlin.Result.success(it) } ?: kotlin.Result.failure(NoSuchElementException(seriesId.raw))

        override suspend fun getPlaybackPosition(itemId: String): PlaybackStatus? = position

        override suspend fun getContinueWatching(): kotlin.Result<List<ContinueWatchingItem>> {
            if (continueWatchingHangs) awaitCancellation()
            return kotlin.Result.success(continueWatching)
        }

        override suspend fun setFavorite(
            itemId: String,
            isFavorite: Boolean,
        ): kotlin.Result<Unit> {
            writes += itemId to isFavorite
            return kotlin.Result.success(Unit)
        }
    }

    private companion object {
        const val P = 3L
        const val KID = "kid"
        const val GROWN_UP = "grown-up"
        const val LIB_KIDS = "f0000000000000000000000000000004"
        const val LIB_LATE = "f0000000000000000000000000000002"
        const val NEW_FILM = "5e6f7081000000000000000000000005"

        const val MINUTE = 60_000L

        fun episode(id: String) = EpisodeItem(id = id, episodeNumber = id.toInt() % 100, title = "Episode $id")

        fun card(
            id: String,
            contentType: String,
            library: String,
            playedAt: Long,
        ) = ContinueWatchingItem(
            id = id,
            name = "Title $id",
            subtitle = null,
            contentType = contentType,
            categoryId = library,
            thumbnailUrl = null,
            progress = 0.5f,
            remainingMs = MINUTE,
            target = if (contentType == ContentType.MOVIES) BrowseTarget.Movie(id) else BrowseTarget.Series(SeriesId(id)),
            providerId = P,
            lastPlayedAt = playedAt,
        )

        fun show(
            id: String,
            playedAt: Long,
        ) = MediaItem(
            id = id,
            name = "Show $id",
            mediaType = MediaType.SERIES,
            categoryId = LIB_KIDS,
            providerId = P,
            lastPlayedAt = playedAt,
        )

        fun film(
            id: String,
            library: String,
        ) = MediaItem(id = id, name = "Film $id", mediaType = MediaType.MOVIE, categoryId = library, providerId = P)
    }
}
