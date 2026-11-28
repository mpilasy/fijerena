package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.player.domain.MovieDetail
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * The film and show pages read and write a favourite through the repository's suspend calls,
 * which go to the server where the source keeps favourites there (Jellyfin), and show the state
 * read back. The plain calls kept a Jellyfin favourite on the device only: its Favourites list,
 * read from the server, never showed it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailsFavoriteTest {
    private val created = mutableListOf<ViewModel>()
    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<SharedPreferences>(relaxed = true)
    private val container = mockk<AppContainer>(relaxed = true)
    private val repository = mockk<MediaRepository>(relaxed = true)

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns prefs
        mockkObject(AppContainer.Companion)
        every { AppContainer.getInstance(any()) } returns container
        coEvery { container.getMediaRepository(any()) } returns repository
        coEvery { container.providerRepository.getProviderById(any()) } returns null
        every { repository.getProviderId() } returns 1L
        coEvery { repository.getFilteredCategories(any()) } returns Result.success(emptyList())
        coEvery { repository.getPlaybackPositionSuspend(any(), any()) } returns null
        coEvery { repository.getSiblingCompletedMovieIds() } returns emptySet()
    }

    @After
    fun tearDown() {
        val jobs = created.map { it.viewModelScope.coroutineContext.job }
        runBlocking { withTimeout(5_000L) { jobs.forEach { it.cancelAndJoin() } } }
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `the film page's star writes through the suspend call and shows the state read back`() =
        runBlocking {
            coEvery { repository.getMovieDetail(ID) } returns Result.success(MovieDetail(id = ID, name = "Film"))
            coEvery { repository.getFilteredCategories(any()) } returns Result.success(emptyList())
            coEvery { repository.isFavoriteSuspend(ID, "MOVIES") } returns false
            val viewModel =
                MovieDetailsViewModelFactory(context, ID, "c1", "Film").create(MovieDetailsViewModel::class.java).also(created::add)
            awaitFilm(viewModel) { !it.isFavorite }

            coEvery { repository.isFavoriteSuspend(ID, "MOVIES") } returns true
            viewModel.toggleFavorite("Film")

            awaitFilm(viewModel) { it.isFavorite }
            coVerify { repository.addFavoriteSuspend(ID, "Film", "c1", "MOVIES") }
            verify(exactly = 0) { repository.addFavorite(any(), any(), any(), any()) }
        }

    @Test
    fun `a failed server write leaves the film's star as it was`() =
        runBlocking {
            coEvery { repository.getMovieDetail(ID) } returns Result.success(MovieDetail(id = ID, name = "Film"))
            coEvery { repository.getFilteredCategories(any()) } returns Result.success(emptyList())
            coEvery { repository.isFavoriteSuspend(ID, "MOVIES") } returns false
            coEvery { repository.addFavoriteSuspend(any(), any(), any(), any()) } returns false
            val viewModel =
                MovieDetailsViewModelFactory(context, ID, "c1", "Film").create(MovieDetailsViewModel::class.java).also(created::add)
            awaitFilm(viewModel) { !it.isFavorite }

            viewModel.toggleFavorite("Film")

            coVerify(timeout = TIMEOUT_MS) { repository.addFavoriteSuspend(ID, "Film", "c1", "MOVIES") }
            coVerify(timeout = TIMEOUT_MS, exactly = 2) { repository.isFavoriteSuspend(ID, "MOVIES") }
            awaitFilm(viewModel) { !it.isFavorite }
        }

    @Test
    fun `the show page's star writes through the suspend call and shows the state read back`() =
        runBlocking {
            coEvery { repository.getCachedSeriesDetail(any()) } returns null
            coEvery { repository.getSeriesDetail(any()) } returns Result.success(SeriesDetail(id = ID, name = "Show"))
            coEvery { repository.isFavoriteSuspend(ID, "TV_SHOWS") } returns true
            val viewModel =
                SeriesDetailsViewModelFactory(context, ID, "c1", "Show").create(SeriesDetailsViewModel::class.java).also(created::add)
            awaitShow(viewModel) { it.isFavorite }

            coEvery { repository.isFavoriteSuspend(ID, "TV_SHOWS") } returns false
            viewModel.toggleFavorite("Show")

            awaitShow(viewModel) { !it.isFavorite }
            coVerify { repository.removeFavoriteSuspend(ID, "TV_SHOWS") }
            verify(exactly = 0) { repository.removeFavorite(any(), any()) }
        }

    private suspend fun awaitFilm(
        viewModel: MovieDetailsViewModel,
        done: (MovieDetailsViewModel.UiState.Success) -> Boolean,
    ) = withTimeout(TIMEOUT_MS) {
        while (true) {
            val state = viewModel.uiState.value
            if (state is MovieDetailsViewModel.UiState.Success && done(state)) break
            delay(10)
        }
    }

    private suspend fun awaitShow(
        viewModel: SeriesDetailsViewModel,
        done: (SeriesDetailsViewModel.UiState.Success) -> Boolean,
    ) = withTimeout(TIMEOUT_MS) {
        while (true) {
            val state = viewModel.uiState.value
            if (state is SeriesDetailsViewModel.UiState.Success && done(state)) break
            delay(10)
        }
    }

    private companion object {
        const val ID = "item1"
        const val TIMEOUT_MS = 5_000L
    }
}
