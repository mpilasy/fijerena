@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.njarasoa.fijerena.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.Center
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.components.EmbeddedPlayerSurface
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.components.awaitStarted
import org.njarasoa.fijerena.core.ui.components.creditsStartMs
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberSceneFrame
import org.njarasoa.fijerena.core.ui.components.rememberSceneTint
import org.njarasoa.fijerena.core.ui.components.rememberSlowConnectionText
import org.njarasoa.fijerena.core.ui.components.showUpNext
import org.njarasoa.fijerena.core.ui.components.skipChipFor
import org.njarasoa.fijerena.core.ui.components.upNextOnEnd
import org.njarasoa.fijerena.core.ui.components.upNextSecondsLeft
import org.njarasoa.fijerena.core.ui.theme.CinemaBackground
import org.njarasoa.fijerena.core.ui.viewmodel.PlaybackViewModel
import org.njarasoa.fijerena.ui.components.HideTvClock
import org.njarasoa.fijerena.ui.components.TOP_OF_HOUR_CLOCK_SCALE
import org.njarasoa.fijerena.ui.components.TvClockPlate
import org.njarasoa.fijerena.ui.components.TvGlassPanel
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.player.components.BufferingContent
import org.njarasoa.fijerena.ui.player.components.EndedContent
import org.njarasoa.fijerena.ui.player.components.ErrorContent
import org.njarasoa.fijerena.ui.player.components.dialogs.AudioTrackSelectorDialog
import org.njarasoa.fijerena.ui.player.components.dialogs.ChapterSelectorDialog
import org.njarasoa.fijerena.ui.player.components.dialogs.QualitySelectorDialog
import org.njarasoa.fijerena.ui.player.components.dialogs.SubtitleSelectorDialog
import org.njarasoa.fijerena.ui.player.components.overlays.TvPlayerControlsOverlay
import org.njarasoa.fijerena.ui.player.components.overlays.TvSkipChip
import org.njarasoa.fijerena.ui.player.components.overlays.TvSlowConnectionBanner
import org.njarasoa.fijerena.ui.player.components.overlays.TvStatsOverlay
import org.njarasoa.fijerena.ui.player.components.overlays.TvTuningOverlay
import org.njarasoa.fijerena.ui.player.components.overlays.TvUpNextOverlay
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.TvMediaTheme

@Composable
fun PlayerScreen(
    viewModel: PlaybackViewModel = viewModel(),
    onBack: () -> Unit = {},
    onNextChannel: () -> Unit = {},
    onPreviousChannel: () -> Unit = {},
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    currentEpgProgram: EpgProgram? = null,
    nextEpgProgram: EpgProgram? = null,
    currentStreamId: String? = null,
    /**
     * Live TV's channel panel (LT3): the preview's own panel, drawn over the video from the right
     * while open. Left or Right opens it when neither it nor the OSD is showing; Back closes it,
     * and focus returns to the player. The panel calls `close` once it has tuned a row. Null (the
     * standalone route, VOD only on TV) leaves Left/Right to the scrub cursor.
     */
    channelPanel: (@Composable (close: () -> Unit) -> Unit)? = null,
    /**
     * Live TV zap feedback (LT5): the channel being tuned, from the zap until it plays — the
     * caller clears it on Playing or Error. Shown as [TvTuningOverlay] in place of the loading
     * spinner. Null = nothing being tuned.
     */
    tuningChannelName: String? = null,
    // The logo of the channel being tuned, in the tuning ring. Null: its name instead.
    tuningLogoUrl: String? = null,
    /**
     * Live TV: the channel the caller gave up on (its load failed, or no picture in 10 s, UX-D2).
     * "<name> is not available right now" shows over the video, and OK goes to the next channel
     * ([onNextChannel]); Back leaves as usual. Null = none.
     */
    unavailableChannelName: String? = null,
    /**
     * Live TV's Guide button on the OSD (GD5): opens the TV Guide on the playing channel. Null (no
     * guide for this source, VOD) leaves the button out.
     */
    onShowGuide: (() -> Unit)? = null,
    // Picks a subtitle from the server's own list when the stream has none of its own (Jellyfin).
    onServerSubtitle: ((Int) -> Unit)? = null,
    nextEpisode: EpisodeItem? = null,
    onPlayNextEpisode: ((EpisodeItem) -> Unit)? = null,
    // Whether the provider lets episodes roll on to [nextEpisode] — Xtream and Jellyfin.
    autoplayNextSupported: Boolean = false,
    upNextState: UpNextState = remember { UpNextState() },
    // Catch-up: called when the stream ends; true when it carries on (a programme still on air was
    // asked for again), so the player stays. Null leaves the player at the end as for a film.
    continueOnEnd: (() -> Boolean)? = null,
    // Catch-up: the OSD's Watch live, to the channel live. Null leaves the button out.
    onWatchLive: (() -> Unit)? = null,
    // Live TV: the OSD's Start over, the programme on air from its start. Null leaves it out.
    onStartOver: (() -> Unit)? = null,
    // Live TV: the OSD's Go back 30 minutes (catch-up). Null leaves the button out.
    onGoBack: (() -> Unit)? = null,
) {
    // Full screen: the controls have their own clock, so the screens' clock goes.
    HideTvClock()
    // Full screen only: the display's refresh rate follows the content's frame rate while the switch is on.
    MatchFrameRateEffect()
    // Over video: dark in every theme (ProvideMediaTheme).
    TvMediaTheme {
        val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
        val currentMetadata by viewModel.currentMetadata.collectAsStateWithLifecycle()
        val controller by viewModel.controller.collectAsStateWithLifecycle()

        val currentPs = playbackState
        val currentMeta = currentMetadata

        val context = LocalContext.current

        val state = rememberPlayerScreenState(context, currentMetadata)
        // The frame on screen, for copying (the wait indicator's scene colour).
        val sceneFrame = rememberSceneFrame()

        // The "Up next" card (see UpNextState) shows over the playing episode near its end; its countdown
        // is the playback time left, so it stops with the video. With no answer, the next episode plays
        // when this one ends, at most UP_NEXT_MAX_UNANSWERED times in a row (see upNextOnEnd).
        val autoplayNext = remember { AppSettings(context.applicationContext).autoplayNextEpisode }
        // Every key is logged only for a Nerd, as in MainActivity: a log line per press adds work on
        // the key path.
        val logKeys = remember { AppSettings(context.applicationContext).isNerdMode }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val upNextDismissed = upNextState.dismissedFor != null && upNextState.dismissedFor == currentStreamId
        // The item's skip segments (intro, recap, credits, preview). With none, nothing below changes. The credits'
        // start brings the "Up next" card forward to it (showUpNext).
        val skipSegments = remember(currentMeta, currentPs::class) { viewModel.getSkipSegments() }
        val outroStart = creditsStartMs(skipSegments, state.liveDuration)
        val upNext =
            nextEpisode?.takeIf {
                onPlayNextEpisode != null &&
                    upNextState.startingFrom == null &&
                    (currentPs is PlaybackState.Playing || currentPs is PlaybackState.Paused) &&
                    showUpNext(
                        autoplayNext,
                        autoplayNextSupported,
                        it,
                        state.livePosition,
                        state.liveDuration,
                        upNextDismissed,
                        outroStart,
                    )
            }
        val upNextVisible = upNext != null
        val upNextFocus = remember { FocusRequester() }
        var upNextFocused by remember { mutableStateOf(false) }
        // Same path as the Next button (TvPlayerScreen's onPlayNextEpisode: awaited finalise, then load).
        val playUpNext: (EpisodeItem) -> Unit = { next ->
            upNextState.dismissedFor = currentStreamId
            upNextState.startingFrom = currentStreamId
            onPlayNextEpisode?.invoke(next)
        }
        // The Skip chip: only while the position is inside a segment, never with the "Up next" card up (it has Play
        // now), never on live. In the credits with a next episode it plays that episode as the card's Play now does
        // (playUpNext: the same path as the OSD's Next button). Not while the full controls or the stats show: they
        // hold the D-pad.
        val nextEpisodePlayable = nextEpisode != null && onPlayNextEpisode != null
        val skipChip =
            if (currentMeta.isLive || upNextState.startingFrom != null || state.showControls || state.showStats ||
                !(currentPs is PlaybackState.Playing || currentPs is PlaybackState.Paused)
            ) {
                null
            } else {
                skipChipFor(skipSegments, state.livePosition, state.liveDuration, nextEpisodePlayable, upNextVisible)
            }
        val skipChipVisible = skipChip != null
        val skipChipFocus = remember { FocusRequester() }
        var skipChipFocused by remember { mutableStateOf(false) }
        val pressSkipChip: () -> Unit = {
            // Pressing the chip is an answer, as a key press is (see upNextOnEnd).
            upNextState.unansweredInARow = 0
            skipChip?.let { chip ->
                if (chip.kind == SkipChipKind.NEXT_EPISODE) {
                    nextEpisode?.let(playUpNext)
                } else {
                    // The same seek as a chapter pick or a scrub commit, so that the progress is saved as for any seek.
                    viewModel.seekTo(chip.targetMs)
                    state.livePosition = chip.targetMs
                }
            }
        }
        // Cancel hides the card for this episode; it plays on and ends as it always has. Focus leaves
        // with the card, so the OSD closes too and focus returns to the player.
        val cancelUpNext: () -> Unit = {
            upNextState.dismissedFor = currentStreamId
            if (upNextFocused) {
                state.showControls = false
                state.showStreamInfo = false
            }
        }

        // A BackHandler, not the onKeyEvent below, so this works both from Screen.Player and inside
        // LiveTvSplitLayout's own BackHandler. A raw onKeyEvent that consumes KEYCODE_BACK does not stop the
        // OnBackPressedDispatcher chain, so an outer BackHandler also fires and can pop twice. BackHandlers
        // stack (the most recently composed wins), so only one runs per press.
        BackHandler {
            when {
                upNextVisible -> {
                    cancelUpNext()
                }

                state.scrubPositionMs != null -> {
                    state.scrubPositionMs = null
                }

                // Inert fallback: Back is taken in onPreviewKeyEvent below while the panel is open.
                state.showChannelPanel -> {
                    state.showChannelPanel = false
                }

                // While a channel tunes (or did not start), Back leaves at once: the banner that
                // tuning holds up must not take the first press (UX-D6).
                tuningChannelName != null || unavailableChannelName != null -> {
                    onBack()
                }

                state.showStats || state.showControls || state.showStreamInfo -> {
                    state.showStats = false
                    state.showControls = false
                    state.showStreamInfo = false
                }

                // The caller decides whether Back stops playback: the standalone route's onBack stops
                // (TvPlayerScreen.kt), while LiveTvSplitLayout's full screen goes back to the dock and keeps playing.
                else -> {
                    onBack()
                }
            }
        }

        PlayerEffects(
            state = state,
            playbackState = playbackState,
            currentMetadata = currentMetadata,
            viewModel = viewModel,
            onNextChannel = onNextChannel,
            onPreviousChannel = onPreviousChannel,
            tuningChannelName = tuningChannelName,
        )

        // Focus the player when no overlay shows, or the "Up next" card while it is up. Keyed on
        // isModalOpen too: a track picker keeps focus while the OSD hides behind it, so focus comes back
        // when it closes. Closing the channel panel lands here too.
        // The Skip chip takes focus the same way while it shows (OK skips), and gives it back to the player when it leaves.
        LaunchedEffect(state.showControls, state.showChannelPanel, upNextVisible, state.isModalOpen, skipChipVisible) {
            if (!upNextVisible) upNextFocused = false
            if (!skipChipVisible) skipChipFocused = false
            val noOverlays = !state.showControls && !state.showChannelPanel
            if (noOverlays && upNextVisible) {
                withFrameMillis {}
                upNextFocus.requestFocus()
            } else if (noOverlays && skipChipVisible && !state.isModalOpen) {
                withFrameMillis {}
                skipChipFocus.requestFocusWithRetry(fallback = state.focusRequester)
            } else if (noOverlays) {
                android.util.Log.d("PlayerScreen", "Requesting focus for main Box")
                state.focusRequester.requestFocus()
            }
        }
        // The card appearing while the OSD is up takes focus too ("Play now"), unless a picker is open.
        LaunchedEffect(upNextVisible) {
            if (upNextVisible && state.showControls && !state.isModalOpen) {
                withFrameMillis {}
                upNextFocus.requestFocus()
            }
        }

        var screenHeightPx by remember { mutableIntStateOf(0) }
        var osdPanelHeightPx by remember { mutableIntStateOf(0) }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .panel(PanelFill.Media)
                    .then(
                        // The player box is focusable only while no controls or menus show, so focus can go to the active
                        // overlay (the channel panel).
                        if (!state.showControls && !state.showChannelPanel) {
                            Modifier
                                .focusRequester(state.focusRequester)
                                .focusable()
                        } else {
                            Modifier
                        },
                    )
                    // onPreviewKeyEvent (top-down, before the focused child), not onKeyEvent (after it). The
                    // Center/Enter reveal moves focus to the play/pause button asynchronously; if that landed before
                    // this press's KeyUp, the button clicked on KeyUp first and suppressNextCenterKeyUp did not run, so
                    // one press opened the OSD and toggled play/pause.
                    .onPreviewKeyEvent { keyEvent ->
                        if (logKeys) {
                            android.util.Log.i(
                                "PlayerScreen",
                                "onPreviewKeyEvent: action=${keyEvent.nativeKeyEvent.action}, code=${keyEvent.nativeKeyEvent.keyCode}",
                            )
                        }
                        // Any key: someone is watching, so the next episodes may start on their own again.
                        if (keyEvent.type == KeyEventType.KeyDown) upNextState.unansweredInARow = 0
                        // Any key while the OSD is up restarts its auto-hide (LT4).
                        if (state.showControls && keyEvent.type == KeyEventType.KeyDown) state.controlsKeyTick++
                        when {
                            // Channel panel open: Back closes it (on KeyUp, so the release does not land on the player). Taken
                            // here, top-down, because a focused row swallows the first Back before BackHandler (CONTRIBUTING.md
                            // → Back on TV). Other keys go on to the panel: the handler below ignores the D-pad and OK while
                            // isModalOpen.
                            state.showChannelPanel && keyEvent.key == Key.Back -> {
                                if (keyEvent.type == KeyEventType.KeyUp) state.showChannelPanel = false
                                true
                            }

                            // "Up next" card up: Back hides it and playback carries on. Taken here,
                            // top-down, because a focused TV Button swallows the first Back before
                            // BackHandler sees it (CONTRIBUTING.md → Back on TV).
                            upNextVisible && keyEvent.key == Key.Back -> {
                                if (keyEvent.type == KeyEventType.KeyUp) cancelUpNext()
                                true
                            }

                            // Focus is on the card: its buttons get the D-pad and OK.
                            upNextVisible && upNextFocused && keyEvent.key in UP_NEXT_CARD_KEYS -> {
                                false
                            }

                            // Focus is on the Skip chip: OK presses it. The D-pad and Back keep their player jobs (scrub, open the
                            // OSD, leave), so the chip never traps them. Not while a scrub cursor shows: OK commits it.
                            skipChipFocused && state.scrubPositionMs == null &&
                                (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter) -> {
                                false
                            }

                            // Error up, OSD hidden: its Retry and Back get the D-pad and OK.
                            playbackState is PlaybackState.Error && !state.showControls && !state.isModalOpen &&
                                keyEvent.key in UP_NEXT_CARD_KEYS -> {
                                false
                            }

                            // A channel that did not start, OSD hidden: OK goes to the next one (UX-D2).
                            unavailableChannelName != null && !state.showControls && !state.isModalOpen &&
                                (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter) -> {
                                if (keyEvent.type == KeyEventType.KeyUp) onNextChannel()
                                true
                            }

                            // Card up, OSD hidden, focus on the player: Down moves onto the card.
                            upNextVisible && !state.showControls && !state.isModalOpen && keyEvent.key == Key.DirectionDown -> {
                                if (keyEvent.type == KeyEventType.KeyDown) upNextFocus.requestFocus()
                                true
                            }

                            else -> {
                                handlePlayerKeyEvent(
                                    keyEvent = keyEvent,
                                    state = state,
                                    viewModel = viewModel,
                                    playbackState = playbackState,
                                    currentMetadata = currentMetadata,
                                    onNextChannel = onNextChannel,
                                    onPreviousChannel = onPreviousChannel,
                                    hasChannelPanel = channelPanel != null,
                                )
                            }
                        }
                    },
        ) {
            // SurfaceView (EmbeddedPlayerSurface's default): SurfaceFlinger composites full-screen video apart
            // from the UI thread, so OSD recomposition never takes frames from it. See LiveTvSplitLayout for
            // why the preview uses a TextureView. While the controls show, the subtitles sit above their
            // bottom panel (with a small gap), not on the title and timeline.
            val osdShown = state.showControls || state.showStreamInfo
            EmbeddedPlayerSurface(
                modifier = Modifier.fillMaxSize().onSizeChanged { screenHeightPx = it.height },
                subtitleBottomInsetPx =
                    if (osdShown && osdPanelHeightPx > 0) osdPanelHeightPx + (screenHeightPx * SUBTITLE_GAP_FRACTION).toInt() else 0,
                // A wait or reconnect keeps the last frame up; a new channel or title starts from black.
                keepLastFrame = true,
                sceneFrame = sceneFrame,
            )

            // Loading/Error overlays (Idle shows nothing).
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Center,
            ) {
                val service = StreamingPlaybackService.getInstance()
                val isRecycling by (service?.isRecyclingFlow ?: kotlinx.coroutines.flow.MutableStateFlow(false))
                    .collectAsStateWithLifecycle()

                // Poll the player often to clear a stuck buffering UI. `currentPosition` does not reset when
                // buffering mid-stream, so compare progress with the previous sample, not with a threshold.
                var isActuallyMoving by remember { mutableStateOf(false) }
                LaunchedEffect(currentPs, isRecycling) {
                    if (currentPs is PlaybackState.Buffering && !isRecycling) {
                        var lastPos = StreamingPlaybackService.getInstance()?.getPlayer()?.currentPosition ?: 0L
                        while (true) {
                            delay(500)
                            val player = StreamingPlaybackService.getInstance()?.getPlayer()
                            val pos = player?.currentPosition ?: 0L
                            val playing = player?.isPlaying == true
                            if (playing || pos > lastPos) {
                                isActuallyMoving = true
                                break
                            }
                            lastPos = pos
                        }
                    } else {
                        isActuallyMoving = false
                    }
                }

                // Natural end of a film/episode (never live TV: Ended is only emitted for !metadata.isLive): leave
                // the player instead of waiting for Back, unless the next episode plays on its own (upNextOnEnd):
                // then it plays at once, once the screen is in the foreground. EndedContent shows until this fires.
                // While a next episode starts, the player still reads Ended (and this screen mounts again): nothing
                // to do until it plays.
                LaunchedEffect(currentPs, currentStreamId) {
                    val startingFrom = upNextState.startingFrom
                    if (startingFrom != null) {
                        if (currentPs !is PlaybackState.Ended && currentStreamId != startingFrom) upNextState.startingFrom = null
                    } else if (currentPs is PlaybackState.Ended && continueOnEnd?.invoke() != true) {
                        val next =
                            upNextOnEnd(
                                autoplayNext,
                                autoplayNextSupported,
                                nextEpisode,
                                upNextDismissed,
                                upNextState.unansweredInARow,
                            )?.takeIf { onPlayNextEpisode != null }
                        if (next != null) {
                            lifecycle.awaitStarted()
                            upNextState.unansweredInARow++
                            playUpNext(next)
                        } else {
                            onBack()
                        }
                    }
                }

                when (val ps = currentPs) {
                    PlaybackState.Idle -> { /* Silent */ }

                    PlaybackState.Buffering -> {
                        // While tuning, the overlay below carries its own spinner.
                        if (!isActuallyMoving && tuningChannelName == null) {
                            // The banner names the stream while it is up; else the badge does.
                            BufferingContent(
                                currentMeta,
                                showBadge = !state.showControls && !state.showStreamInfo,
                                sceneColor = rememberSceneTint(active = true, capture = sceneFrame::captureKept),
                            )
                        }
                    }

                    is PlaybackState.Ended -> {
                        if (upNextState.startingFrom != null) BufferingContent(currentMeta, showBadge = false) else EndedContent(onBack)
                    }

                    is PlaybackState.Error -> {
                        ErrorContent(
                            error = ps,
                            onRetry = { viewModel.playStream(currentMeta) },
                            onBack = onBack,
                        )
                    }

                    else -> { /* Show controls overlay below */ }
                }
            }

            // Zap feedback (LT5): under the banner and the panel, over the picture. A channel that
            // did not start says so in its place (UX-D2).
            when {
                unavailableChannelName != null -> TvTuningOverlay(channelName = unavailableChannelName, unavailable = true)
                tuningChannelName != null -> TvTuningOverlay(channelName = tuningChannelName, logoUrl = tuningLogoUrl)
            }

            // P4: the connection can't keep up with the stream.
            rememberSlowConnectionText()?.let { TvSlowConnectionBanner(text = it) }

            // Stats overlay (double click), shown while showStats is true, in any playbackState (it survives
            // channel switches).
            AnimatedVisibility(
                visible = state.showStats,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                TvStatsOverlay(
                    metadata = currentMeta,
                    onHide = {
                        state.showStats = false
                    },
                    scrollState = state.statsScroll,
                )
            }

            if (state.showAudioTrackSelector) {
                AudioTrackSelectorDialog(
                    viewModel = viewModel,
                    onDismiss = { state.showAudioTrackSelector = false },
                )
            }

            if (state.showSubtitleSelector) {
                SubtitleSelectorDialog(
                    viewModel = viewModel,
                    onDismiss = { state.showSubtitleSelector = false },
                    onServerSubtitle = onServerSubtitle,
                )
            }

            if (state.showQualitySelector) {
                QualitySelectorDialog(
                    viewModel = viewModel,
                    onDismiss = { state.showQualitySelector = false },
                )
            }

            if (state.showChapterSelector) {
                ChapterSelectorDialog(
                    viewModel = viewModel,
                    onDismiss = { state.showChapterSelector = false },
                )
            }

            // Top-of-hour clock: shares TvClockOverlay's plate, at the top left with time only.
            AnimatedVisibility(
                visible = state.showTopOfHourClock && !state.showControls && !state.showStreamInfo && !state.showStats,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                TvClockPlate(
                    showDate = false,
                    alignment = Alignment.TopStart,
                    overVideo = true,
                    sizeScale = TOP_OF_HOUR_CLOCK_SCALE,
                )
            }

            // Controls overlay, declared before the channel panel so that it draws under it on the rare overlap
            // (a zap's showStreamInfo still up when the panel opens). hideTopBars keeps the compact top bars
            // from doubling the panel's tab row then.
            AnimatedVisibility(
                visible = state.showControls || state.showStreamInfo,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                TvPlayerControlsOverlay(
                    playbackState = currentPs,
                    // While a channel tunes (or did not start), the header names that channel, not
                    // the one that played before.
                    metadata = osdMetadata(state.displayedMetadata, tuningChannelName ?: unavailableChannelName, tuningLogoUrl),
                    viewModel = viewModel,
                    livePosition = state.livePosition,
                    liveDuration = state.liveDuration,
                    currentEpgProgram = currentEpgProgram,
                    nextEpgProgram = nextEpgProgram,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    showFullControls = state.showControls,
                    waiting = isStreamWaiting(currentPs, tuningChannelName),
                    hideTopBars = state.showChannelPanel,
                    isNerd = state.isNerd,
                    // Channels (LT4): the same panel Left/Right open; the OSD makes way for it.
                    onShowChannels =
                        channelPanel?.let {
                            {
                                state.showControls = false
                                state.showStreamInfo = false
                                state.showChannelPanel = true
                            }
                        },
                    onShowGuide = onShowGuide,
                    onWatchLive = onWatchLive,
                    onStartOver = onStartOver,
                    onGoBack = onGoBack,
                    onShowAudioTrackSelector = { state.showAudioTrackSelector = true },
                    onShowSubtitleSelector = { state.showSubtitleSelector = true },
                    onShowQualitySelector = { state.showQualitySelector = true },
                    onShowChapterSelector = { state.showChapterSelector = true },
                    // The stats hold the D-pad while they show (handleStatsKey), so the controls make way at once.
                    onShowStats = {
                        state.showStats = !state.showStats
                        if (state.showStats) {
                            state.showControls = false
                            state.showStreamInfo = false
                        }
                    },
                    pickerOpen = state.isModalOpen,
                    scrubPositionMs = state.scrubPositionMs,
                    onScrubStep = { nativeEvent, forward -> stepScrubCursor(state, currentPs, nativeEvent, forward) },
                    onCommitScrub = { commitScrub(state, viewModel) },
                    nextEpisode = nextEpisode,
                    onPlayNextEpisode = onPlayNextEpisode,
                    onPanelHeightChanged = { osdPanelHeightPx = it },
                )
            }

            // The Skip chip, bottom right; above the title and timeline banner while that shows.
            skipChip?.let { chip ->
                TvSkipChip(
                    kind = chip.kind,
                    liftPx = if (osdShown && osdPanelHeightPx > 0) osdPanelHeightPx else 0,
                    focus = skipChipFocus,
                    onFocusChanged = { skipChipFocused = it },
                    onClick = pressSkipChip,
                )
            }

            // Autoplay next episode: the "Up next" card, above the controls.
            upNext?.let { next ->
                TvUpNextOverlay(
                    episode = next,
                    secondsLeft = upNextSecondsLeft(state.livePosition, state.liveDuration),
                    belowClock = state.showControls && !state.showChannelPanel,
                    playNowFocus = upNextFocus,
                    onFocusChanged = { upNextFocused = it },
                    onPlayNow = { playUpNext(next) },
                    onCancel = cancelUpNext,
                )
            }

            // Live TV's channel panel (LT3) — slides in from the right, where the preview docks it.
            channelPanel?.let { panel ->
                AnimatedVisibility(
                    visible = state.showChannelPanel,
                    enter = slideInHorizontally { it },
                    exit = slideOutHorizontally { it },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .panel(PanelFill.Veil)
                                .padding(horizontal = Spacing.tvSafeMarginHorizontal, vertical = Spacing.tvSafeMarginVertical),
                    ) {
                        TvGlassPanel(
                            overVideo = true,
                            modifier =
                                Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxWidth(CHANNEL_PANEL_WIDTH_FRACTION)
                                    .fillMaxHeight()
                                    // Keep focus inside while open: this overlay is in the player's own tree, so a D-pad press past
                                    // its edge would move to what lies behind (CONTRIBUTING.md → In-tree overlays trap focus). Only
                                    // while open: it animates out focused, and a cancelled exit would stop the player taking focus back.
                                    // focusProperties directly before focusGroup, so the exit belongs to the group.
                                    .focusProperties { onExit = { if (state.showChannelPanel) cancelFocusChange() } }
                                    .focusGroup(),
                            backgroundAlpha = CHANNEL_PANEL_BACKGROUND_ALPHA,
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(Spacing.lg)) {
                                panel { state.showChannelPanel = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The metadata the OSD shows. [PlayerScreenState.displayedMetadata] changes only once the new
 * stream plays, so while a live channel tunes ([tuningName]: the channel being tuned, or the one
 * that did not start) the header names that channel with its logo, and drops the old channel's
 * description.
 */
internal fun osdMetadata(
    displayed: PlayerMetadata,
    tuningName: String?,
    tuningLogoUrl: String?,
): PlayerMetadata =
    if (tuningName == null || !displayed.isLive || tuningName == displayed.channelName) {
        displayed
    } else {
        displayed.copy(title = tuningName, channelName = tuningName, logoUrl = tuningLogoUrl, description = null)
    }

/** Space between the lifted subtitles and the controls' panel, as a share of the screen's height. */
private const val SUBTITLE_GAP_FRACTION = 0.02f

/** The full-screen channel panel's share of the width, as the preview docks it. */
private const val CHANNEL_PANEL_WIDTH_FRACTION = 0.34f

/**
 * The panel's surface over video: near-opaque, so its rows read over any picture (at 0.5 a bright
 * frame showed through and the rows' text was lost in it).
 */
private const val CHANNEL_PANEL_BACKGROUND_ALPHA = 0.9f

/** Keys the "Up next" card's buttons, and the error's Retry and Back, get while they hold focus. */
private val UP_NEXT_CARD_KEYS =
    setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter)

/**
 * Autoplay next episode, per playing stream: the one whose "Up next" card was cancelled or used
 * ([dismissedFor] — it stays hidden for that episode), and the one a next episode is starting
 * from ([startingFrom]) until the new one plays. The player keeps reading the old episode, or
 * Ended, until then, which must neither show the card again nor run the end-of-episode logic.
 * [unansweredInARow] counts the episodes that started on their own since the last key press.
 * Held by the route (TvPlayerScreen) because PlayerScreen is re-mounted while the next episode
 * loads.
 */
@Stable
class UpNextState {
    var dismissedFor by mutableStateOf<String?>(null)
    var startingFrom by mutableStateOf<String?>(null)
    var unansweredInARow by mutableIntStateOf(0)
}
