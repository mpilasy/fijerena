package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeFavoriteStateDao
import org.njarasoa.fijerena.core.network.fixtures.FakeWatchStateDao
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities

/**
 * A source that keeps favourites on its server (Jellyfin): the quick reads ([MediaRepository.isFavorite],
 * [MediaRepository.getFavoriteItemIds]) answer from the server's list as last read, and the
 * suspend writes change the server and that copy. Before, they read this device's list, which a
 * Jellyfin favourite is never in, so a list showed no star and its star wrote to the device only.
 */
class MediaRepositoryServerFavoritesTest {
    private lateinit var provider: FakeServerProvider
    private lateinit var repository: MediaRepository

    @Before
    fun setup() {
        mockkStatic(Looper::class)
        every { Looper.getMainLooper() } returns mockk(relaxed = true)
        val context = mockk<Context>(relaxed = true)
        every { context.getSharedPreferences(any(), any()) } returns mockk<SharedPreferences>(relaxed = true)
        provider = FakeServerProvider(listOf(film("a")))
        repository =
            MediaRepository(
                context,
                1L,
                ProfileEntity.DEFAULT_ID,
                watchStateDao = FakeWatchStateDao(),
                favoriteStateDao = FakeFavoriteStateDao(),
                streamDao = mockk(relaxed = true),
                episodeDao = mockk(relaxed = true),
                // The server's favourites go through the content filters too: none here.
                categoryDao = mockk(relaxed = true),
            )
        repository.setProvider(provider)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `the quick reads answer from the server's list once it is read`() =
        runBlocking {
            assertTrue(repository.keepsFavoritesOnServer)
            assertFalse(repository.isFavorite("a", MOVIES))

            repository.loadServerFavorites(MOVIES)

            assertTrue(repository.isFavorite("a", MOVIES))
            assertEquals(setOf("a"), repository.getFavoriteItemIds(MOVIES))
        }

    @Test
    fun `the suspend writes go to the server and change the copy`() =
        runBlocking {
            repository.loadServerFavorites(MOVIES)

            assertTrue(repository.addFavoriteSuspend("b", "Film b", "", MOVIES))
            assertTrue(repository.removeFavoriteSuspend("a", MOVIES))

            assertEquals(listOf("b" to true, "a" to false), provider.writes)
            assertEquals(setOf("b"), repository.getFavoriteItemIds(MOVIES))
        }

    @Test
    fun `a failed server write leaves the copy as it was`() =
        runBlocking {
            provider.failWrites = true
            repository.loadServerFavorites(MOVIES)

            assertFalse(repository.addFavoriteSuspend("b", "Film b", "", MOVIES))

            assertEquals(setOf("a"), repository.getFavoriteItemIds(MOVIES))
        }

    @Test
    fun `a write before the list is read makes no partial copy`() =
        runBlocking {
            repository.addFavoriteSuspend("b", "Film b", "", MOVIES)
            provider.favorites = listOf(film("a"), film("b"))

            repository.loadServerFavorites(MOVIES)

            assertEquals(1, provider.listReads)
            assertEquals(setOf("a", "b"), repository.getFavoriteItemIds(MOVIES))
        }

    @Test
    fun `the list is read once`() =
        runBlocking {
            repository.loadServerFavorites(MOVIES)
            repository.loadServerFavorites(MOVIES)

            assertEquals(1, provider.listReads)
        }

    /** A server-backed source: its favourites list and writes, the rest a relaxed mock. */
    private class FakeServerProvider(
        var favorites: List<MediaItem>,
    ) : MediaProvider by mockk(relaxed = true) {
        var failWrites = false
        var listReads = 0
        val writes = mutableListOf<Pair<String, Boolean>>()

        override val capabilities = capabilities(serverUserData = true)

        override suspend fun getFavoriteItems(contentType: String): kotlin.Result<List<MediaItem>> {
            listReads++
            return kotlin.Result.success(favorites)
        }

        override suspend fun setFavorite(
            itemId: String,
            isFavorite: Boolean,
        ): kotlin.Result<Unit> {
            writes += itemId to isFavorite
            return if (failWrites) kotlin.Result.failure(Exception("offline")) else kotlin.Result.success(Unit)
        }
    }

    private companion object {
        const val MOVIES = ContentType.MOVIES

        fun film(id: String) = MediaItem(id = id, name = "Film $id", mediaType = MediaType.MOVIE, categoryId = "", providerId = 1L)

        fun capabilities(serverUserData: Boolean) =
            ProviderCapabilities(
                supportedContentTypes = setOf(ContentType.MOVIES),
                supportsEpg = false,
                supportsSearch = false,
                supportsAuthentication = false,
                supportsProgressSync = false,
                supportsServerUserData = serverUserData,
            )
    }
}
