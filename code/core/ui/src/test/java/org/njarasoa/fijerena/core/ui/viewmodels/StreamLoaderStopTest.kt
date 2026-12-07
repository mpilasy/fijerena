package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import android.content.SharedPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.PlayableStream
import org.njarasoa.fijerena.core.player.model.AudioTrackInfo
import org.njarasoa.fijerena.core.player.model.EngineStream
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.di.AppContainer

/** The source hears of a stop even when the local history write at the stop fails. */
@OptIn(ExperimentalCoroutinesApi::class)
class StreamLoaderStopTest {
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
        every { repository.recentItems(any()) } returns MutableStateFlow(emptyList())
        coEvery { repository.getItems(any(), any()) } returns Result.success(emptyList())
        coEvery { repository.getPlaybackPositionSuspend(any(), any()) } returns null
        coEvery { repository.resolvePlayableStream(any(), any(), any(), any(), any()) } returns
            Result.success(PlayableStream(uri = "http://x/a.ts"))
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed history write still reports the stop to the source`() =
        runBlocking {
            every {
                repository.savePlaybackPosition(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } throws IllegalStateException("disk full")
            val loader =
                StreamLoaderViewModel(
                    context,
                    "a",
                    "Malcolm X",
                    "c1",
                    ContentType.MOVIES,
                    providerId = 1L,
                    engine = MutableStateFlow(EngineStream()),
                )
            withTimeout(5_000) { loader.state.first { it is StreamLoaderViewModel.StreamState.Success } }

            loader.stopPlaybackAwaited(position = 600_000L, duration = 6_000_000L)

            coVerify { repository.onPlaybackStopped("a", 600_000L, 6_000_000L) }
        }

    @Test
    fun `a second save after the player was released reports no stop at 0`() =
        runBlocking {
            val loader =
                StreamLoaderViewModel(
                    context,
                    "a",
                    "A Pure Formality",
                    "c1",
                    ContentType.MOVIES,
                    providerId = 1L,
                    engine = MutableStateFlow(EngineStream()),
                )
            withTimeout(5_000) { loader.state.first { it is StreamLoaderViewModel.StreamState.Success } }

            // Back saves the real position, then leaving the screen saves again with no player.
            loader.stopPlaybackAwaited(position = 2_400_000L, duration = 6_660_000L)
            loader.stopPlaybackAwaited(position = 0L, duration = 0L)

            coVerify(exactly = 1) { repository.onPlaybackStopped("a", any(), any()) }
            coVerify { repository.onPlaybackStopped("a", 2_400_000L, 6_660_000L) }
        }

    @Test
    fun `leaving the player saves no track choice the viewer did not make`() =
        runBlocking {
            // A title left with no subtitle on (or before its tracks loaded) saved Off, and the next
            // play restored it. Picks are saved when they are made, so the exit saves no track.
            val service = mockk<StreamingPlaybackService>(relaxed = true)
            every { service.getPlayer() } returns null
            every { service.getAudioTracks() } returns
                listOf(AudioTrackInfo(0, 0, "en", "English", 2, 48_000, 128_000, isSelected = true))
            every { service.getSubtitleTracks() } returns emptyList()
            mockkObject(StreamingPlaybackService.Companion)
            every { StreamingPlaybackService.getInstance() } returns service
            val loader =
                StreamLoaderViewModel(
                    context,
                    "a",
                    "Malcolm X",
                    "c1",
                    ContentType.MOVIES,
                    providerId = 1L,
                    engine = MutableStateFlow(EngineStream()),
                )
            withTimeout(5_000) { loader.state.first { it is StreamLoaderViewModel.StreamState.Success } }

            finalizeSessionAndAwait(PlaybackState.Paused(position = 600_000L, duration = 6_000_000L), loader)

            verify {
                repository.savePlaybackPosition(
                    "a",
                    any(),
                    any(),
                    any(),
                    600_000L,
                    6_000_000L,
                    audioTrackIndex = null,
                    subtitleTrackIndex = null,
                    episodeId = any(),
                    episodeExtension = any(),
                    seriesId = any(),
                    seriesName = any(),
                )
            }
        }
}
