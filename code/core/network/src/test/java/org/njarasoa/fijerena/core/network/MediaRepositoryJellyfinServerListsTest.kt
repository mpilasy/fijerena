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

    /** A server-backed source with a local catalogue: its lists and favourite writes, the rest a relaxed mock. */
    private class JellyfinLike(
        val favourites: List<MediaItem> = emptyList(),
        val recent: List<MediaItem> = emptyList(),
    ) : MediaProvider by mockk(relaxed = true),
        TmdbCatalogueFeatures by mockk(relaxed = true) {
        val writes = mutableListOf<Pair<String, Boolean>>()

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

        override suspend fun getResumeItems(contentType: String): kotlin.Result<List<MediaItem>> = kotlin.Result.success(emptyList())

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

        fun film(
            id: String,
            library: String,
        ) = MediaItem(id = id, name = "Film $id", mediaType = MediaType.MOVIE, categoryId = library, providerId = P)
    }
}
