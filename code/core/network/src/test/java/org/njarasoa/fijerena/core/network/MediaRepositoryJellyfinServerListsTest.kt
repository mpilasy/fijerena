package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.fixtures.FakeWatchStateDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.PlaybackStatus
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities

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

    /** A server-backed source with a local catalogue: its lists and favourite writes, the rest a relaxed mock. */
    private class JellyfinLike(
        val favourites: List<MediaItem> = emptyList(),
        val recent: List<MediaItem> = emptyList(),
        val resume: List<MediaItem> = emptyList(),
        val positions: Map<String, PlaybackStatus> = emptyMap(),
        val positionsFail: Boolean = false,
    ) : MediaProvider by mockk(relaxed = true),
        TmdbCatalogueFeatures by mockk(relaxed = true) {
        val writes = mutableListOf<Pair<String, Boolean>>()
        val positionReads = mutableListOf<List<String>>()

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
