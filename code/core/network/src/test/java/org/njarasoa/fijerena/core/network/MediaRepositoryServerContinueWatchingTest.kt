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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.fixtures.FakeWatchStateDao
import org.njarasoa.fijerena.core.network.jellyfin.withoutToken
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.SeriesId

/**
 * A Jellyfin source's Continue Watching cards on Home: the server's last good answer, kept on the
 * device per source and profile, shows at once; the server's new answer replaces it however late
 * it comes; a failed read keeps it; a watched mark and a play's stop change it.
 */
class MediaRepositoryServerContinueWatchingTest {
    private lateinit var context: Context

    // Each preferences file by name, as on the device.
    private val files = HashMap<String, FakeSharedPreferences>()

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
        every { context.getSharedPreferences(any(), any()) } answers { files.getOrPut(firstArg()) { FakeSharedPreferences() } }
        mockkObject(XtreamDatabase.Companion)
        every { XtreamDatabase.getInstance(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() = unmockkAll()

    private fun repository(
        provider: MediaProvider,
        profileId: String = ProfileEntity.DEFAULT_ID,
        providerId: Long = P,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    ) = MediaRepository(
        context,
        providerId,
        profileId,
        watchStateDao = FakeWatchStateDao(),
        categoryDao = mockk<XtreamCategoryDao>(relaxed = true),
        serverCardsDispatcher = dispatcher,
    ).also { it.setProvider(provider) }

    /** Keeps [cards] as the server's last answer for [profileId] on [providerId]. */
    private fun keep(
        vararg cards: ContinueWatchingItem,
        profileId: String = ProfileEntity.DEFAULT_ID,
        providerId: Long = P,
    ) = runBlocking {
        repository(Server(cards.toList()), profileId, providerId).getContinueWatchingItems()
    }

    /** The cards a new load shows at once, the server not answering. */
    private fun shownAtOnce(
        profileId: String = ProfileEntity.DEFAULT_ID,
        providerId: Long = P,
    ): List<String> =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                repository(Server(hangs = true), profileId, providerId).continueWatchingItems().first().map { it.id }
            }
        }

    @Test
    fun `a server slower than the old time limit still ends with its cards in the row`() =
        runTest {
            val server = Server(listOf(film("101", playedAt = 20L)), delayMs = 60_000L)
            val repo = repository(server, dispatcher = StandardTestDispatcher(testScheduler))

            val shelves = repo.continueWatchingItems().toList()

            assertEquals(listOf(emptyList(), listOf("101")), shelves.map { shelf -> shelf.map { it.id } })
            assertTrue(testScheduler.currentTime >= 60_000L)
        }

    @Test
    fun `a cold start shows the kept cards at once, newest first`() {
        keep(film("101", playedAt = 20L), show("301", episode = "401", playedAt = 30L))

        assertEquals(listOf("301", "101"), shownAtOnce())
    }

    @Test
    fun `a kept card keeps what draws it and opens its title`() {
        val card = show("301", episode = "401", playedAt = 30L)
        keep(card)

        val shown = runBlocking { withTimeout(TIMEOUT_MS) { repository(Server(hangs = true)).continueWatchingItems().first() } }

        assertEquals(listOf(card), shown)
    }

    @Test
    fun `a server error keeps the kept cards`() {
        keep(film("101", playedAt = 20L))

        val shelves = runBlocking { repository(Server(fails = true)).continueWatchingItems().toList() }

        assertEquals(listOf(listOf("101")), shelves.map { shelf -> shelf.map { it.id } })
        assertEquals(listOf("101"), shownAtOnce())
    }

    @Test
    fun `a fresh answer replaces the kept cards, and a card the server no longer lists goes`() {
        keep(film("101", playedAt = 20L), film("102", playedAt = 10L))

        val shelves = runBlocking { repository(Server(listOf(film("102", playedAt = 40L)))).continueWatchingItems().toList() }

        assertEquals(listOf(listOf("101", "102"), listOf("102")), shelves.map { shelf -> shelf.map { it.id } })
        assertEquals(listOf("102"), shownAtOnce())
    }

    @Test
    fun `the same answer as the kept cards changes nothing`() {
        keep(film("101", playedAt = 20L))

        val shelves = runBlocking { repository(Server(listOf(film("101", playedAt = 20L)))).continueWatchingItems().toList() }

        assertEquals(1, shelves.size)
    }

    @Test
    fun `a title marked watched leaves the kept cards at once, then the server is read again`() =
        runBlocking {
            keep(film("101", playedAt = 20L), show("301", episode = "401", playedAt = 30L), film("102", playedAt = 10L))
            // The server's next answer waits until the gate opens.
            val gate = CompletableDeferred<Unit>()
            val repo = repository(Server(listOf(film("102", playedAt = 10L), film("103", playedAt = 5L)), gate = gate))

            assertTrue(repo.setWatched("101", ContentType.MOVIES, true).isSuccess)
            // An episode marked watched takes its show's card with it.
            assertTrue(repo.setWatched("401", ContentType.TV_SHOWS, true).isSuccess)

            assertEquals(listOf("102"), shownAtOnce())
            gate.complete(Unit)
            awaitShown(listOf("102", "103"))
        }

    @Test
    fun `a title marked unwatched reads the server again`() =
        runBlocking {
            keep(film("102", playedAt = 10L))
            val server = Server(listOf(film("101", playedAt = 20L), film("102", playedAt = 10L)))
            val repo = repository(server)

            assertTrue(repo.setWatched("101", ContentType.MOVIES, false).isSuccess)

            awaitShown(listOf("101", "102"))
        }

    @Test
    fun `a play's stop reads the server again, with the new position`() =
        runBlocking {
            keep(film("101", playedAt = 20L, progress = 0.2f))
            val server = Server(listOf(film("101", playedAt = 50L, progress = 0.6f)))
            val repo = repository(server)

            repo.onPlaybackStopped("101", 60 * MINUTE, 100 * MINUTE)

            withTimeout(TIMEOUT_MS) {
                while (shownCards().single().progress != 0.6f) delay(10)
            }
        }

    @Test
    fun `the kept cards are per profile and per source, and go with the source`() {
        keep(film("101", playedAt = 20L))
        keep(film("102", playedAt = 20L), profileId = OTHER_PROFILE)

        assertEquals(listOf("101"), shownAtOnce())
        assertEquals(listOf("102"), shownAtOnce(profileId = OTHER_PROFILE))
        assertEquals(emptyList<String>(), shownAtOnce(providerId = OTHER_SOURCE))

        // Removing the source clears its media_cache files (ProviderRepository.clearProviderWatchState).
        files
            .getValue("media_cache_$P")
            .edit()
            .clear()
            .commit()
        files
            .getValue(MediaRepository.profileCacheName(P, OTHER_PROFILE))
            .edit()
            .clear()
            .commit()
        assertEquals(emptyList<String>(), shownAtOnce())
        assertEquals(emptyList<String>(), shownAtOnce(profileId = OTHER_PROFILE))
    }

    @Test
    fun `deleting the Default profile removes its kept cards`() {
        keep(film("101", playedAt = 20L))

        MediaRepository.clearDefaultProfile(files.getValue("media_cache_$P"))

        assertFalse(files.getValue("media_cache_$P").contains(ServerContinueWatching.KEY))
        assertEquals(emptyList<String>(), shownAtOnce())
    }

    @Test
    fun `a card's image address has no token`() {
        assertEquals(
            "https://jf.example/Items/1/Images/Primary?maxHeight=400",
            withoutToken("https://jf.example/Items/1/Images/Primary?maxHeight=400&api_key=secret"),
        )
        assertEquals(
            "https://jf.example/Items/1/Images/Primary?tag=t",
            withoutToken("https://jf.example/Items/1/Images/Primary?api_key=secret&tag=t"),
        )
    }

    private fun shownCards(): List<ContinueWatchingItem> =
        runBlocking { withTimeout(TIMEOUT_MS) { repository(Server(hangs = true)).continueWatchingItems().first() } }

    private suspend fun awaitShown(ids: List<String>) {
        withTimeout(TIMEOUT_MS) {
            while (shownCards().map { it.id } != ids) delay(10)
        }
    }

    /** A Jellyfin-like source: its server's Continue Watching cards and watched marks, the rest a relaxed mock. */
    private class Server(
        val cards: List<ContinueWatchingItem> = emptyList(),
        val hangs: Boolean = false,
        val fails: Boolean = false,
        val delayMs: Long = 0L,
        val gate: CompletableDeferred<Unit>? = null,
    ) : MediaProvider by mockk(relaxed = true),
        TmdbCatalogueFeatures by mockk(relaxed = true) {
        override val capabilities =
            ProviderCapabilities(
                supportedContentTypes = setOf(ContentType.MOVIES, ContentType.TV_SHOWS),
                supportsEpg = false,
                supportsSearch = true,
                supportsAuthentication = true,
                supportsProgressSync = true,
                supportsServerUserData = true,
            )

        override suspend fun getContinueWatching(): kotlin.Result<List<ContinueWatchingItem>> {
            if (hangs) awaitCancellation()
            gate?.await()
            if (delayMs > 0) delay(delayMs)
            return if (fails) kotlin.Result.failure(java.io.IOException("down")) else kotlin.Result.success(cards)
        }

        override suspend fun setPlayed(
            itemId: String,
            played: Boolean,
        ): kotlin.Result<Unit> = kotlin.Result.success(Unit)
    }

    private companion object {
        const val P = 3L
        const val OTHER_SOURCE = 4L
        const val OTHER_PROFILE = "other"
        const val MINUTE = 60_000L
        const val TIMEOUT_MS = 5_000L

        fun film(
            id: String,
            playedAt: Long,
            progress: Float = 0.5f,
        ) = ContinueWatchingItem(
            id = id,
            name = "Film $id",
            subtitle = null,
            contentType = ContentType.MOVIES,
            categoryId = "library",
            thumbnailUrl = "https://jf.example/Items/$id/Images/Primary?maxHeight=400",
            progress = progress,
            remainingMs = 10 * MINUTE,
            target = BrowseTarget.Movie(id),
            providerId = P,
            lastPlayedAt = playedAt,
        )

        fun show(
            id: String,
            episode: String,
            playedAt: Long,
        ) = ContinueWatchingItem(
            id = id,
            name = "Show $id",
            subtitle = "Episode $episode",
            contentType = ContentType.TV_SHOWS,
            categoryId = "library",
            thumbnailUrl = null,
            progress = 0.25f,
            remainingMs = 30 * MINUTE,
            target = BrowseTarget.Series(SeriesId(id), EpisodeId(episode)),
            providerId = P,
            lastPlayedAt = playedAt,
        )
    }
}
