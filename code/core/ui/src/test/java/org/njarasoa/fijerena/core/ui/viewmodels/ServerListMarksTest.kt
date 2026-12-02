package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.ListMarks
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.WatchedItem
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * The progress bars and watched checks of a source that keeps watch state on its server
 * (Jellyfin): one batched read of the server per source and list load, after the rows show, and a
 * slow server holds up neither the rows nor the other sources' bars.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerListMarksTest {
    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<SharedPreferences>(relaxed = true)
    private val container = mockk<AppContainer>(relaxed = true)
    private val providers = mockk<ProviderRepository>(relaxed = true)
    private val xtream = repo(X)
    private val jellyfin = repo(J).also { every { it.keepsWatchStateOnServer } returns true }

    private fun repo(source: Long): MediaRepository =
        mockk<MediaRepository>(relaxed = true).also {
            every { it.getProviderId() } returns source
            every { it.isConnected() } returns true
            every { it.recentItems(any()) } returns MutableStateFlow(emptyList())
        }

    private fun movie(
        id: String,
        source: Long,
    ) = MediaItem(
        id = id,
        name = "Film $id",
        mediaType = MediaType.MOVIE,
        categoryId = "lib",
        providerId = source,
        lastPlayedAt = id.toLong(),
    )

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns prefs
        mockkObject(AppContainer.Companion)
        every { AppContainer.getInstance(any()) } returns container
        every { container.providerRepository } returns providers
        coEvery { providers.profileSourcesList(any()) } returns
            listOf(
                ProviderEntity(id = J, name = "Jelly", url = "", username = "", type = "JELLYFIN"),
                ProviderEntity(id = X, name = "Xtream", url = "", username = ""),
            )
        coEvery { container.getMediaRepository(J) } returns jellyfin
        coEvery { container.getStoredDataRepository(J) } returns jellyfin
        coEvery { container.getStoredDataRepository(X) } returns xtream
        coEvery { jellyfin.getFilteredCategories(ContentType.MOVIES) } returns
            Result.success(listOf(MediaCategory(id = "lib", name = "Films")))
        coEvery { xtream.getFilteredCategories(ContentType.MOVIES) } returns Result.success(emptyList())
        coEvery { jellyfin.refreshRecentItems(ContentType.MOVIES) } returns listOf(movie("20", J))
        coEvery { xtream.refreshRecentItems(ContentType.MOVIES) } returns listOf(movie("10", X))
        coEvery { xtream.getPlaybackPositions(any(), ContentType.MOVIES) } returns
            mapOf("10" to WatchedItem("10", "Film 10", "lib", ContentType.MOVIES, playbackPosition = 50 * MINUTE, duration = 100 * MINUTE))
    }

    @After
    fun tearDown() {
        store.clear()
        await {
            created.forEach {
                it.viewModelScope.coroutineContext.job
                    .join()
            }
        }
        unmockkAll()
        Dispatchers.resetMain()
    }

    private val store = ViewModelStore()
    private val created = mutableListOf<CategoryViewModel>()

    private fun section(): CategoryViewModel =
        ViewModelProvider
            .create(store, CategoryViewModelFactory(context, ContentType.MOVIES))["section${created.size}", CategoryViewModel::class]
            .also { created += it }

    private fun <T> await(read: suspend () -> T): T = runBlocking { withTimeout(TIMEOUT_MS) { read() } }

    private fun CategoryViewModel.success(predicate: (CategoryViewModel.UiState.Success) -> Boolean) =
        await { uiState.first { it is CategoryViewModel.UiState.Success && predicate(it) } as CategoryViewModel.UiState.Success }

    @Test
    fun `a Jellyfin library's rows get the server's bars and checks from one read`() {
        coEvery { jellyfin.getItems("lib", ContentType.MOVIES) } returns
            Result.success(listOf(movie("21", J), movie("22", J), movie("23", J)))
        coEvery { jellyfin.getServerListMarks(listOf("21", "22", "23"), ContentType.MOVIES) } returns
            ListMarks(progress = mapOf("21" to 0.5f), watched = setOf("22"))
        val vm = section()
        vm.success { it.selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID && !it.streamsLoading }

        vm.loadStreams("lib", J)
        vm.success { it.selectedCategoryId == "lib" && !it.streamsLoading }

        assertEquals(0.5f, await { vm.watchProgress.first { "$J/21" in it } }["$J/21"])
        assertEquals(setOf("$J/22"), await { vm.watchedIds.first { it.isNotEmpty() } })
        // One batched read for all the rows (a second refresh of the same list may read again), never one per row.
        coVerify(atLeast = 1) { jellyfin.getServerListMarks(listOf("21", "22", "23"), ContentType.MOVIES) }
        coVerify(exactly = 0) { jellyfin.getServerListMarks(match { it.size == 1 && it.first() in setOf("21", "22", "23") }, any()) }
        coVerify(exactly = 0) { xtream.getServerListMarks(any(), any()) }
    }

    @Test
    fun `a slow server holds up neither the rows nor the other source's bars`() {
        coEvery { jellyfin.getServerListMarks(any(), any()) } coAnswers { awaitCancellation() }

        val vm = section()
        val recent = vm.success { it.selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID && !it.streamsLoading }

        assertEquals(listOf(J to "20", X to "10"), recent.streams.orEmpty().map { it.providerId to it.id })
        val progress = await { vm.watchProgress.first { "$X/10" in it } }
        assertEquals(0.5f, progress["$X/10"])
        assertFalse("$J/20" in progress)
    }

    @Test
    fun `a server that fails shows no bars for its rows`() {
        coEvery { jellyfin.getServerListMarks(any(), any()) } returns null

        val vm = section()
        vm.success { it.selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID && !it.streamsLoading }

        val progress = await { vm.watchProgress.first { "$X/10" in it } }
        coVerify(timeout = TIMEOUT_MS) { jellyfin.getServerListMarks(listOf("20"), ContentType.MOVIES) }
        assertEquals(setOf("$X/10"), vm.watchProgress.value.keys)
        assertFalse("$J/20" in progress)
    }

    @Test
    fun `Remove from Recent follows the row's source, not the list's`() {
        // The list is built around the Jellyfin source here; an Xtream row in it can still leave Recent.
        every { jellyfin.supportsRemoveFromRecent } returns false
        every { xtream.supportsRemoveFromRecent } returns true
        val vm = section()
        vm.success { it.selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID && !it.streamsLoading }

        assertFalse(vm.canRemoveFromRecent(J))
        assertTrue(vm.canRemoveFromRecent(X))
    }

    private companion object {
        const val J = 1L
        const val X = 2L
        const val MINUTE = 60_000L
        const val TIMEOUT_MS = 5_000L
    }
}
