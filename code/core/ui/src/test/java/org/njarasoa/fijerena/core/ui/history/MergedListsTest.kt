package org.njarasoa.fijerena.core.ui.history

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.RecentCategory
import org.njarasoa.fijerena.core.network.RecentRemoval
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * Recent, Continue Watching, favourites and Recent Categories across the profile's sources
 * (the multi-source search history plan → Phase 4).
 */
class MergedListsTest {
    private fun row(
        id: String,
        source: Long,
        playedAt: Long,
        name: String = "n$id",
    ) = MediaItem(
        id = id,
        name = name,
        mediaType = MediaType.MOVIE,
        categoryId = "c",
        providerId = source,
        lastPlayedAt = playedAt,
    )

    private fun repo(source: Long): MediaRepository =
        mockk<MediaRepository>(relaxed = true).also { every { it.getProviderId() } returns source }

    private fun lists(vararg repos: MediaRepository) =
        MergedLists(
            repos.map {
                MergedLists.Source(it.getProviderId(), "S${it.getProviderId()}", it)
            },
        )

    @Test
    fun `recent is every source's own list, newest first`() {
        val a = repo(A)
        val b = repo(B)
        // Each source has already taken its own Recent size: A three rows, B two.
        coEvery { a.getRecentItemsSuspend(ContentType.MOVIES) } returns
            listOf(row("a1", A, 50), row("a2", A, 40), row("a3", A, 10))
        coEvery { b.getRecentItemsSuspend(ContentType.MOVIES) } returns
            listOf(row("b2", B, 45), row("b1", B, 30))

        val merged = runBlocking { lists(a, b).recent(ContentType.MOVIES) }

        assertEquals(listOf("a1", "b2", "a2", "b1", "a3"), merged.map { it.id })
        assertEquals(listOf(A, B, A, B, A), merged.map { it.providerId })
    }

    @Test
    fun `a tag keeps each source's favourites that have it, and the tags are one sorted list`() {
        val a = repo(A)
        val b = repo(B)
        coEvery { a.getFavoritesForContentTypeSuspend(ContentType.LIVE_TV) } returns listOf(row("x", A, 0, "BBC"), row("y", A, 0, "CNN"))
        coEvery { b.getFavoritesForContentTypeSuspend(ContentType.LIVE_TV) } returns listOf(row("x", B, 0, "Arte"))
        every { a.getFavoriteItemIdsWithTag(ContentType.LIVE_TV, "News") } returns setOf("y")
        every { b.getFavoriteItemIdsWithTag(ContentType.LIVE_TV, "News") } returns setOf("x")
        every { a.getFavoriteTagsInUse(ContentType.LIVE_TV) } returns setOf("News", "kids")
        every { b.getFavoriteTagsInUse(ContentType.LIVE_TV) } returns setOf("news", "Arts")
        val merged = lists(a, b)

        val tagged = runBlocking { merged.favorites(ContentType.LIVE_TV, "News") }

        assertEquals(listOf(B to "x", A to "y"), tagged.map { it.providerId to it.id })
        assertEquals(3, runBlocking { merged.favorites(ContentType.LIVE_TV, null) }.size)
        assertEquals(3, merged.favoriteTagsInUse(ContentType.LIVE_TV).size)
        assertEquals("Arts", merged.favoriteTagsInUse(ContentType.LIVE_TV).first())
    }

    @Test
    fun `one source's recent is shown as it comes`() {
        val a = repo(A)
        val ownOrder = listOf(row("x", A, 1), row("y", A, 99))
        coEvery { a.getRecentItemsSuspend(ContentType.LIVE_TV) } returns ownOrder

        assertEquals(ownOrder, runBlocking { lists(a).recent(ContentType.LIVE_TV) })
    }

    @Test
    fun `the published recent waits for every source, then follows each of them`() {
        val a = repo(A)
        val b = repo(B)
        val aRecent = MutableStateFlow<List<MediaItem>?>(listOf(row("a1", A, 10)))
        val bRecent = MutableStateFlow<List<MediaItem>?>(null)
        every { a.recentItems(ContentType.LIVE_TV) } returns aRecent
        every { b.recentItems(ContentType.LIVE_TV) } returns bRecent
        val merged = lists(a, b)

        runBlocking {
            assertNull(merged.recentItems(ContentType.LIVE_TV).first())
            // A change on B (a play, a live sync) shows in the merged list.
            bRecent.value = listOf(row("b1", B, 20))
            assertEquals(listOf("b1", "a1"), merged.recentItems(ContentType.LIVE_TV).first()?.map { it.id })
        }
    }

    @Test
    fun `a removal and its undo go to the row's own source`() {
        val a = repo(A)
        val b = repo(B)
        val removal = RecentRemoval(ContentType.MOVIES, emptyList(), B)
        coEvery { b.removeFromRecent("x", ContentType.MOVIES, null) } returns removal
        val merged = lists(a, b)

        runBlocking {
            assertEquals(removal, merged.removeFromRecent(B, "x", ContentType.MOVIES))
            merged.restoreRecent(removal)
        }

        coVerify(exactly = 1) { b.removeFromRecent("x", ContentType.MOVIES, null) }
        coVerify(exactly = 1) { b.restoreRecent(removal) }
        coVerify(exactly = 0) { a.removeFromRecent(any(), any(), any()) }
        coVerify(exactly = 0) { a.restoreRecent(any()) }
    }

    @Test
    fun `a row with no source acts on the screen's own`() {
        val a = repo(A)
        val b = repo(B)

        runBlocking { lists(a, b).removeFromRecent(0L, "x", ContentType.LIVE_TV) }

        coVerify(exactly = 1) { a.removeFromRecent("x", ContentType.LIVE_TV, null) }
        coVerify(exactly = 0) { b.removeFromRecent(any(), any(), any()) }
    }

    @Test
    fun `clear recent clears every source of the profile`() {
        val a = repo(A)
        val b = repo(B)
        coEvery { a.clearRecent(ContentType.TV_SHOWS) } returns false
        coEvery { b.clearRecent(ContentType.TV_SHOWS) } returns true

        assertTrue(runBlocking { lists(a, b).clearRecent(ContentType.TV_SHOWS) })

        coVerify(exactly = 1) { a.clearRecent(ContentType.TV_SHOWS) }
        coVerify(exactly = 1) { b.clearRecent(ContentType.TV_SHOWS) }
    }

    @Test
    fun `a source whose read fails is left out, the others still show`() {
        val a = repo(A)
        val b = repo(B)
        coEvery { a.getFavoritesForContentTypeSuspend(ContentType.MOVIES) } returns listOf(row("a1", A, 0, name = "Zulu"))
        coEvery { b.getFavoritesForContentTypeSuspend(ContentType.MOVIES) } throws IllegalStateException("closed")

        assertEquals(listOf("a1"), runBlocking { lists(a, b).favorites(ContentType.MOVIES) }.map { it.id })
    }

    @Test
    fun `favourites are by name across sources, the same id on both kept twice`() {
        val a = repo(A)
        val b = repo(B)
        coEvery { a.getFavoritesForContentTypeSuspend(ContentType.LIVE_TV) } returns
            listOf(row("1", A, 0, name = "alpha"), row("2", A, 0, name = "Charlie"))
        coEvery { b.getFavoritesForContentTypeSuspend(ContentType.LIVE_TV) } returns
            listOf(row("1", B, 0, name = "Bravo"))

        val merged = runBlocking { lists(a, b).favorites(ContentType.LIVE_TV) }

        assertEquals(listOf("alpha", "Bravo", "Charlie"), merged.map { it.name })
        assertEquals(listOf(A, B, A), merged.map { it.providerId })
    }

    @Test
    fun `continue watching is newest first across sources, at most the limit`() {
        fun card(
            id: String,
            source: Long,
            playedAt: Long,
        ) = ContinueWatchingItem(
            id,
            id,
            null,
            ContentType.MOVIES,
            "c",
            null,
            0.5f,
            0L,
            BrowseTarget.Movie(id),
            providerId = source,
            lastPlayedAt = playedAt,
        )

        val merged =
            MergedLists.mergeContinueWatching(
                listOf(listOf(card("a1", A, 5), card("a2", A, 1)), listOf(card("b1", B, 9), card("b2", B, 3))),
                limit = 3,
            )

        assertEquals(listOf("b1", "a1", "b2"), merged.map { it.id })
    }

    @Test
    fun `continue watching shows a late server's cards when they come, and a failed other source has none`() {
        fun card(
            id: String,
            source: Long,
            playedAt: Long,
        ) = ContinueWatchingItem(
            id,
            id,
            null,
            ContentType.MOVIES,
            "c",
            null,
            0.5f,
            0L,
            BrowseTarget.Movie(id),
            providerId = source,
            lastPlayedAt = playedAt,
        )
        val a = repo(A)
        val jellyfin = repo(B)
        val broken = repo(C)
        every { a.continueWatchingItems(any()) } returns flowOf(listOf(card("a1", A, 5)))
        // The kept card at once, then the server's answer, later.
        every { jellyfin.continueWatchingItems(any()) } returns
            flow {
                emit(listOf(card("kept", B, 9)))
                delay(50)
                emit(listOf(card("fresh", B, 1)))
            }
        every { broken.continueWatchingItems(any()) } returns flow { throw java.io.IOException("unreadable") }

        val shelves = runBlocking { lists(a, jellyfin, broken).continueWatching().toList() }

        assertEquals(listOf(listOf("kept", "a1"), listOf("a1", "fresh")), shelves.map { shelf -> shelf.map { it.id } })
    }

    @Test
    fun `recent categories are newest first, each with its source`() {
        val merged =
            MergedLists.mergeRecentCategories(
                listOf(
                    A to
                        listOf(
                            RecentCategory("10", "News", ContentType.LIVE_TV, 100),
                            RecentCategory("11", "Kids", ContentType.LIVE_TV, 20),
                        ),
                    B to listOf(RecentCategory("10", "Sport", ContentType.LIVE_TV, 50)),
                ),
            )

        assertEquals(listOf("News", "Sport", "Kids"), merged.map { it.category.categoryName })
        assertEquals(listOf(A, B, A), merged.map { it.providerId })
    }

    @Test
    fun `the last channel watched is the newest of the sources' own, on its source`() {
        // Phase 5: each source remembers its own last channel; the one played last wins.
        val a = repo(A)
        val b = repo(B)
        every { a.getLastItemId(ContentType.LIVE_TV) } returns "7"
        every { b.getLastItemId(ContentType.LIVE_TV) } returns "7"
        coEvery { a.getRecentItemsSuspend(ContentType.LIVE_TV) } returns listOf(row("7", A, 10), row("9", A, 5))
        coEvery { b.getRecentItemsSuspend(ContentType.LIVE_TV) } returns listOf(row("7", B, 40))

        val last = runBlocking { lists(a, b).lastWatchedChannel() }

        assertEquals("7", last?.id)
        assertEquals(B, last?.providerId)
    }

    @Test
    fun `a last channel that left its Recent or is a separator doesn't count`() {
        val separator = row("s", B, 99, name = "#### NEWS ####")

        val last =
            MergedLists.newestLastWatched(
                listOf("gone" to listOf(row("1", A, 50)), "s" to listOf(separator), "2" to listOf(row("2", C, 20))),
            )

        assertEquals(C, last?.providerId)
        assertNull(MergedLists.newestLastWatched(listOf(null to listOf(row("1", A, 50)))))
    }

    @Test
    fun `source names are given only when the lists mix sources`() {
        assertEquals(mapOf(A to "S$A", B to "S$B"), lists(repo(A), repo(B)).sourceNames)
        assertTrue(lists(repo(A)).sourceNames.isEmpty())
        assertFalse(lists(repo(A)).sourceNames.containsKey(A))
    }

    @Test
    fun `other copies of a title come from every source, each with its source, only the item itself left out`() {
        val a = repo(A)
        val b = repo(B)
        // The screen's own source leaves the item out; another source keeps its copy under the same id.
        coEvery { a.getAlternateStreams("7", TMDB, ContentType.MOVIES) } returns listOf(row("9", 0L, 0))
        coEvery { b.getAlternateStreams("", TMDB, ContentType.MOVIES) } returns listOf(row("7", 0L, 0), row("8", 0L, 0))

        val copies = runBlocking { lists(a, b).alternateStreams("7", TMDB, ContentType.MOVIES) }

        assertEquals(listOf(A to "9", B to "7", B to "8"), copies.map { it.providerId to it.id })
        coVerify(exactly = 0) { a.getAlternateStreams("", any(), any()) }
        coVerify(exactly = 0) { b.getAlternateStreams("7", any(), any()) }
    }

    @Test
    fun `a source whose other copies can't be read is left out`() {
        val a = repo(A)
        val b = repo(B)
        coEvery { a.getAlternateStreams(any(), any(), any()) } throws IllegalStateException("offline")
        coEvery { b.getAlternateStreams(any(), any(), any()) } returns listOf(row("4", 0L, 0))

        val copies = runBlocking { lists(a, b).alternateStreams("7", TMDB, ContentType.TV_SHOWS) }

        assertEquals(listOf(B to "4"), copies.map { it.providerId to it.id })
    }

    // A container whose profile has [sources], in its order, each with a repository from [repos].
    private fun container(
        sources: List<ProviderEntity>,
        repos: Map<Long, MediaRepository>,
    ): AppContainer {
        val providers = mockk<ProviderRepository>(relaxed = true)
        coEvery { providers.profileSourcesList(any()) } returns sources
        val container = mockk<AppContainer>()
        every { container.providerRepository } returns providers
        repos.forEach { (id, repo) -> coEvery { container.getStoredDataRepository(id) } returns repo }
        return container
    }

    private fun entity(
        id: Long,
        type: String,
    ) = ProviderEntity(id = id, name = "S$id", url = "", username = "", type = type)

    @Test
    fun `a Jellyfin source joins the catalogue lists, not the live ones, and may be the primary`() {
        val jellyfin = repo(A)
        val xtream = repo(B)
        val m3u = repo(C)
        val container =
            container(
                listOf(entity(A, "JELLYFIN"), entity(B, "XTREAM"), entity(C, "REMOTE_M3U")),
                mapOf(A to jellyfin, B to xtream, C to m3u),
            )

        runBlocking {
            assertEquals(listOf(A, B), MergedLists.sourceIds(container))
            assertEquals(listOf(B), MergedLists.sourceIds(container, live = true))
            assertEquals(A, MergedLists.browsingProviderId(container, 0L))
            assertEquals(B, MergedLists.browsingProviderId(container, 0L, live = true))

            val catalogue = MergedLists.withOthers(container, jellyfin)
            assertEquals(listOf(A, B), catalogue.sources.map { it.providerId })
            assertEquals(mapOf(A to "S$A", B to "S$B"), catalogue.sourceNames)

            val live = MergedLists.withOthers(container, xtream, live = true)
            assertEquals(listOf(B), live.sources.map { it.providerId })
            assertTrue(live.sourceNames.isEmpty())
        }
    }

    @Test
    fun `a source without a local catalogue keeps its lists to itself`() {
        val m3u = repo(C)
        val container = container(listOf(entity(B, "XTREAM"), entity(C, "REMOTE_M3U")), mapOf(B to repo(B), C to m3u))

        val lists = runBlocking { MergedLists.withOthers(container, m3u) }

        assertEquals(listOf(C), lists.sources.map { it.providerId })
    }

    @Test
    fun `channel lists leave out a source with no live TV, film lists keep it`() {
        val jellyfin = repo(A)
        val xtream = repo(B)
        coEvery { jellyfin.getRecentItemsSuspend(any()) } returns listOf(row("j1", A, 90))
        coEvery { xtream.getRecentItemsSuspend(any()) } returns listOf(row("x1", B, 10))
        every { xtream.recentItems(ContentType.LIVE_TV) } returns MutableStateFlow(listOf(row("x1", B, 10)))
        val lists =
            MergedLists(
                listOf(
                    MergedLists.Source(A, "Jelly", jellyfin, hasLiveTv = false),
                    MergedLists.Source(B, "Xtream", xtream),
                ),
            )

        runBlocking {
            assertEquals(listOf("j1", "x1"), lists.recent(ContentType.MOVIES).map { it.id })
            assertEquals(listOf("x1"), lists.recent(ContentType.LIVE_TV).map { it.id })
            assertEquals(listOf("x1"), lists.recentItems(ContentType.LIVE_TV).first { it != null }?.map { it.id })
        }
        coVerify(exactly = 0) { jellyfin.getRecentItemsSuspend(ContentType.LIVE_TV) }
        verify(exactly = 0) { jellyfin.recentItems(ContentType.LIVE_TV) }
    }

    private companion object {
        const val TMDB = "603"
        const val A = 3L
        const val B = 8L
        const val C = 11L
    }
}
