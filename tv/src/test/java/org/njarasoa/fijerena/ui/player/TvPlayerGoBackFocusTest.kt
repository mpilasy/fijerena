package org.njarasoa.fijerena.ui.player

import android.app.Application
import android.content.ComponentName
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.player.viewmodel.PlaybackViewModel
import org.njarasoa.fijerena.testing.FocusWalk
import org.njarasoa.fijerena.testing.left
import org.njarasoa.fijerena.testing.right
import org.njarasoa.fijerena.ui.player.components.overlays.TvPlayerControlsOverlay
import org.njarasoa.fijerena.ui.theme.FirstVideoPlayerTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

/**
 * The live OSD's Go back 30 minutes: in Start over's place in the row, after Guide and before the
 * favourite, so Left and Right walk the row in that order. Focus opens on Channels.
 */
@RunWith(RobolectricTestRunner::class)
class TvPlayerGoBackFocusTest {
    @get:Rule
    val rule =
        androidx.compose.ui.test.junit4
            .createComposeRule()

    private val walk = FocusWalk(rule)

    private fun showLiveControls(goBack: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // No playback service in the test: the view model's bind fails quietly.
        Shadows.shadowOf(app).declareComponentUnbindable(ComponentName(app, StreamingPlaybackService::class.java))
        val viewModel = PlaybackViewModel(app)
        rule.setContent {
            FirstVideoPlayerTheme {
                TvPlayerControlsOverlay(
                    playbackState = PlaybackState.Playing(position = 0L, duration = 0L),
                    metadata =
                        PlayerMetadata(
                            title = "Channel",
                            channelName = "Channel",
                            streamUrl = "http://example.invalid/1.ts",
                            isLive = true,
                        ),
                    viewModel = viewModel,
                    livePosition = 0L,
                    liveDuration = 0L,
                    currentEpgProgram = null,
                    nextEpgProgram = null,
                    isFavorite = false,
                    onToggleFavorite = {},
                    showFullControls = true,
                    onShowChannels = {},
                    onShowGuide = {},
                    onGoBack = if (goBack) ({}) else null,
                    onShowAudioTrackSelector = {},
                    onShowSubtitleSelector = {},
                    onShowQualitySelector = {},
                    onShowChapterSelector = {},
                    onShowStats = {},
                )
            }
        }
    }

    @Test
    fun `Go back 30 minutes sits between Guide and the favourite`() {
        showLiveControls(goBack = true)
        walk.awaitFocused("Channels")

        walk.run(
            right("Guide"),
            right("Go back 30 minutes"),
            right("Add to Favourites"),
            left("Go back 30 minutes"),
            left("Guide"),
        )
    }

    @Test
    fun `no archive action leaves the button out`() {
        showLiveControls(goBack = false)

        rule.onAllNodesWithContentDescription("Go back 30 minutes").assertCountEquals(0)
    }
}
