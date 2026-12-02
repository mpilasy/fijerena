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
import kotlinx.coroutines.delay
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * The Live TV list loads its Now lines again when the first programme on them ends, so it does not
 * show old programmes after an hour (browse polish plan, Phase 1).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingReloadTest {
    private val main = UnconfinedTestDispatcher()
    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<SharedPreferences>(relaxed = true)
    private val container = mockk<AppContainer>(relaxed = true)
    private val providers = mockk<ProviderRepository>(relaxed = true)
    private val repo =
        mockk<MediaRepository>(relaxed = true).also {
            every { it.getProviderId() } returns A
            every { it.isConnected() } returns true
            every { it.recentItems(any()) } returns MutableStateFlow(emptyList())
        }
    private val channel = MediaItem(id = "10", name = "News", mediaType = MediaType.LIVE_CHANNEL, categoryId = "c1", providerId = A)

    private fun programme(
        id: String,
        start: Long,
        end: Long,
    ) = EpgProgram(id = id, title = "Programme $id", start = "$start", end = "$end")

    @Before
    fun setup() {
        Dispatchers.setMain(main)
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns prefs
        mockkObject(AppContainer.Companion)
        every { AppContainer.getInstance(any()) } returns container
        every { container.providerRepository } returns providers
        coEvery { providers.profileSourcesList(any()) } returns listOf(ProviderEntity(id = A, name = "Alpha", url = "", username = ""))
        coEvery { container.getMediaRepository(A) } returns repo
        coEvery { container.getStoredDataRepository(A) } returns repo
        coEvery { repo.getFilteredCategories(ContentType.LIVE_TV) } returns Result.success(listOf(MediaCategory(id = "c1", name = "News")))
        // The list opens on Recent, which holds the channel.
        coEvery { repo.refreshRecentItems(ContentType.LIVE_TV) } returns listOf(channel)
    }

    @After
    fun tearDown() {
        store.clear()
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                created.forEach {
                    it.viewModelScope.coroutineContext.job
                        .join()
                }
            }
        }
        unmockkAll()
        Dispatchers.resetMain()
    }

    private val store = ViewModelStore()
    private val created = mutableListOf<CategoryViewModel>()

    private fun liveList(): CategoryViewModel =
        ViewModelProvider
            .create(store, CategoryViewModelFactory(context, ContentType.LIVE_TV))["live${created.size}", CategoryViewModel::class]
            .also { created += it }

    private fun nowSec() = System.currentTimeMillis() / 1000

    @Test
    fun `when the programme on air ends, the Now lines load again`() {
        val now = nowSec()
        // The end is 60 s away on the real clock, so a slow first load (a busy machine) still finds the
        // programme on air; the test clock then moves past it.
        val ending = programme("a", now - 600, now + 60)
        val next = programme("b", now + 60, now + 3_600)
        coEvery { repo.getNowPlayingFromIndex(any()) } returnsMany listOf(mapOf("10" to ending), mapOf("10" to next))
        val vm = liveList()
        runBlocking { withTimeout(TIMEOUT_MS) { vm.nowPlaying.first { it.isNotEmpty() } } }
        assertEquals(ending, vm.nowPlaying.value["$A/10"])

        // The wait starts after the first load returns from its own thread, so move the test clock
        // in steps until the reload is done; a single step can come before the wait starts.
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                while (vm.nowPlaying.value["$A/10"] != next) {
                    main.scheduler.advanceTimeBy(120_000)
                    main.scheduler.runCurrent()
                    delay(20)
                }
            }
        }

        coVerify(exactly = 2) { repo.getNowPlayingFromIndex(any()) }
        assertEquals(next, vm.nowPlaying.value["$A/10"])
    }

    @Test
    fun `with no programme found, nothing loads again`() {
        coEvery { repo.getNowPlayingFromIndex(any()) } returns emptyMap()
        val vm = liveList()
        runBlocking { withTimeout(TIMEOUT_MS) { vm.uiState.first { it is CategoryViewModel.UiState.Success && !it.streamsLoading } } }
        coVerify(timeout = TIMEOUT_MS, exactly = 1) { repo.getNowPlayingFromIndex(any()) }

        main.scheduler.advanceTimeBy(2 * 3_600_000L)
        main.scheduler.runCurrent()

        coVerify(exactly = 1) { repo.getNowPlayingFromIndex(any()) }
    }

    @Test
    fun `the wait runs to the first end among the programmes on air`() {
        val now = 1_000L
        val programmes = listOf(programme("a", 0, now + 1_800), programme("b", 0, now + 600), programme("c", 0, now + 3_600))

        assertEquals(600_000L + 1_000L, nowPlayingReloadDelayMs(programmes, now))
    }

    @Test
    fun `ended programmes and an empty list give no wait`() {
        val now = 1_000L

        assertNull(nowPlayingReloadDelayMs(emptyList(), now))
        assertNull(nowPlayingReloadDelayMs(listOf(programme("a", 0, now), programme("b", 0, 0)), now))
        assertEquals(60_000L + 1_000L, nowPlayingReloadDelayMs(listOf(programme("a", 0, now - 5), programme("b", 0, now + 60)), now))
    }

    private companion object {
        const val A = 1L
        const val TIMEOUT_MS = 5_000L
    }
}
