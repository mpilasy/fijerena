@file:OptIn(ExperimentalMaterial3Api::class)

package org.njarasoa.fijerena.feature.player

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.player.api.XtreamStreamUrl
import org.njarasoa.fijerena.core.player.config.PlayerConfigFactory
import org.njarasoa.fijerena.core.player.domain.CatchupWindow
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.model.formatTime
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.BufferingDetails
import org.njarasoa.fijerena.core.ui.components.CinemaSpinner
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.EmbeddedPlayerSurface
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.ImmutableCatchupDays
import org.njarasoa.fijerena.core.ui.components.ImmutableMediaList
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.PlayerWait
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.awaitStarted
import org.njarasoa.fijerena.core.ui.components.creditsStartMs
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberSceneFrame
import org.njarasoa.fijerena.core.ui.components.rememberSceneTint
import org.njarasoa.fijerena.core.ui.components.rememberSlowConnectionText
import org.njarasoa.fijerena.core.ui.components.showUpNext
import org.njarasoa.fijerena.core.ui.components.skipChipFor
import org.njarasoa.fijerena.core.ui.components.textStyleOf
import org.njarasoa.fijerena.core.ui.components.upNextOnEnd
import org.njarasoa.fijerena.core.ui.components.upNextSecondsLeft
import org.njarasoa.fijerena.core.ui.components.waitKindOf
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.image.ImageCache
import org.njarasoa.fijerena.core.ui.sync.RemoteStopEffect
import org.njarasoa.fijerena.core.ui.theme.CinemaAnimation
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.ProvideMediaTheme
import org.njarasoa.fijerena.core.ui.theme.WaitStyle
import org.njarasoa.fijerena.core.ui.viewmodel.PlaybackViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SendItem
import org.njarasoa.fijerena.core.ui.viewmodels.StreamLoaderViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.StreamLoaderViewModelFactory
import org.njarasoa.fijerena.core.ui.viewmodels.applyStartTracks
import org.njarasoa.fijerena.core.ui.viewmodels.finalizeSession
import org.njarasoa.fijerena.core.ui.viewmodels.finalizeSessionAndAwait
import org.njarasoa.fijerena.core.ui.viewmodels.rememberStableRecentOrder
import org.njarasoa.fijerena.feature.player.components.AudioTrackSelectorDialog
import org.njarasoa.fijerena.feature.player.components.ChannelToast
import org.njarasoa.fijerena.feature.player.components.ChapterSelectorDialog
import org.njarasoa.fijerena.feature.player.components.ErrorOverlay
import org.njarasoa.fijerena.feature.player.components.LoadingScreen
import org.njarasoa.fijerena.feature.player.components.MobileChannelListSheet
import org.njarasoa.fijerena.feature.player.components.MobileControlsOverlay
import org.njarasoa.fijerena.feature.player.components.MobileSkipChip
import org.njarasoa.fijerena.feature.player.components.MobileStatsOverlay
import org.njarasoa.fijerena.feature.player.components.MobileUpNextOverlay
import org.njarasoa.fijerena.feature.player.components.QualitySelectorDialog
import org.njarasoa.fijerena.feature.player.components.SlowConnectionBanner
import org.njarasoa.fijerena.feature.player.components.SubtitleSelectorDialog
import org.njarasoa.fijerena.ui.components.HideMobileClock
import org.njarasoa.fijerena.ui.components.LocalSendToTv
import org.njarasoa.fijerena.ui.components.MobileErrorState
import org.njarasoa.fijerena.ui.components.RequestOrientation

private const val POST_FIRST_PLAY_BUFFERING_SPINNER_DELAY_MS = 3_000L

/** Space between the lifted subtitles and the controls' panel, as a share of the screen's height. */
private const val SUBTITLE_GAP_FRACTION = 0.02f

/**
 * Nav-route wrapper: creates the ViewModels (a fresh [StreamLoaderViewModel] per back-stack entry,
 * the Activity-scoped [PlaybackViewModel] that MainActivity shares for PiP) and delegates to
 * [MobilePlayerContent]. Used by every destination that goes straight to full-screen playback. The
 * Live TV dock (`MobileCategoryListScreen`) calls [MobilePlayerContent] with its own ViewModel
 * pair, so promoting never opens a second engine connection.
 */
@Composable
fun MobilePlayerScreen(
    streamId: String,
    streamName: String,
    categoryId: String,
    contentType: String,
    onBack: () -> Unit,
    /** Leaves the player for the Live TV tab's root — after a remote Stop from another device of the sync group. */
    onHome: () -> Unit,
    episodeId: String? = null,
    episodeExtension: String? = null,
    seriesId: String? = null,
    seriesName: String? = null,
    startFromBeginning: Boolean = false,
    // Catch-up: this archive window of channel [streamId], the programme [programTitle]; null
    // plays the stream itself. See the catchup plan.
    catchup: CatchupWindow? = null,
    programTitle: String? = null,
    // Catch-up's Watch live: leaves for the channel live.
    onWatchLive: () -> Unit = {},
    // The source the stream plays from (the route's).
    providerId: Long = 0L,
    // Send to TV: start here rather than at the watch row.
    startPositionMs: Long? = null,
    loaderViewModel: StreamLoaderViewModel =
        viewModel(
            factory =
                StreamLoaderViewModelFactory(
                    context = LocalContext.current,
                    initialStreamId = streamId,
                    initialStreamName = streamName,
                    categoryId = categoryId,
                    contentType = contentType,
                    episodeId = episodeId,
                    episodeExtension = episodeExtension,
                    seriesId = seriesId,
                    seriesName = seriesName,
                    startFromBeginning = startFromBeginning,
                    catchup = catchup,
                    programTitle = programTitle,
                    providerId = providerId,
                    startPositionMs = startPositionMs,
                ),
        ),
) {
    val activity = LocalActivity.current

    // Activity-scoped, so MainActivity shares it for PiP.
    val activityScopedViewModel: PlaybackViewModel =
        viewModel(
            viewModelStoreOwner = (activity as? ViewModelStoreOwner) ?: LocalLifecycleOwner.current as ViewModelStoreOwner,
        )

    // The standalone full-screen route: unlike the dock's promoted view, leaving it ends the watch
    // session, so finalise and stop on dispose (as TV's TvPlayerScreen.kt does). Set when catch-up
    // has saved, stopped the player and left (Back, Watch live): the next screen (often the
    // channel's dock) starts on the same player at once, so this one must not stop it.
    var handedOff by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (!handedOff && !activityScopedViewModel.isInPictureInPictureMode.value) {
                finalizeSession(activityScopedViewModel.playbackState.value, loaderViewModel)
                activityScopedViewModel.stop()
            }
        }
    }

    // Another device of the sync group stopped this playback: the explicit Back path below, but
    // landing on the Live TV tab's root. See the live sync now playing plan → Remote Stop.
    RemoteStopEffect {
        finalizeSessionAndAwait(activityScopedViewModel.playbackState.value, loaderViewModel)
        activityScopedViewModel.stop()
        onHome()
    }

    val scope = rememberCoroutineScope()
    val sendToTv = LocalSendToTv.current

    // Catch-up of a programme still on air: the panel's answer stops at the moment of the request
    // (panel-a), so at its end ask again and carry on, until the full window is asked for. See the
    // catchup plan, Phase 2.
    var catchupAskedAtSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val continueCatchup: (() -> Boolean)? =
        catchup?.let { window ->
            {
                val ended = activityScopedViewModel.playbackState.value as? PlaybackState.Ended
                val more = ended != null && ended.duration > 0L && catchupAskedAtSec < window.startEpochSec + window.durationSec
                if (more) {
                    catchupAskedAtSec = System.currentTimeMillis() / 1000
                    activityScopedViewModel.playStream(activityScopedViewModel.currentMetadata.value, ended.duration)
                }
                more
            }
        }

    // Leaving catch-up (Back, Watch live): save the session and stop the player, then [then]. Stop
    // now, not through the view model's coroutine, which can land after the dock has started its
    // stream on the same player.
    val leaveCatchup: (then: () -> Unit) -> Unit = { then ->
        scope.launch {
            finalizeSessionAndAwait(activityScopedViewModel.playbackState.value, loaderViewModel)
            StreamingPlaybackService.getInstance()?.stop()
            handedOff = true
            then()
        }
    }

    // System Back on catch-up hands the player on too: left to the nav host, this screen's dispose
    // would stop the dock that starts on the same player. Declared before the content, so its own
    // Back handlers win.
    BackHandler(enabled = catchup != null && !handedOff) { leaveCatchup(onBack) }

    MobilePlayerContent(
        viewModel = activityScopedViewModel,
        loaderViewModel = loaderViewModel,
        contentType = contentType,
        isCatchup = catchup != null,
        handedOff = { handedOff },
        continueOnEnd = continueCatchup,
        onWatchLive = catchup?.let { { leaveCatchup(onWatchLive) } },
        onSendToTv =
            sendToTv?.takeIf { catchup == null && it.canSend(providerId) }?.let { controller ->
                {
                    val success = loaderViewModel.state.value as? StreamLoaderViewModel.StreamState.Success
                    val sendId = success?.streamId ?: streamId
                    val sendName = success?.streamName ?: streamName
                    val sendSeries = success?.seriesName ?: seriesName
                    controller.send(
                        SendItem(
                            providerId = providerId,
                            streamId = sendId,
                            streamName = sendName,
                            categoryId = categoryId,
                            contentType = contentType,
                            episodeId = loaderViewModel.currentEpisodeId,
                            episodeExtension = loaderViewModel.currentEpisodeExtension,
                            seriesId = seriesId,
                            seriesName = sendSeries,
                            title = sendSeries?.takeIf { it.isNotBlank() } ?: sendName,
                            subtitle = sendName.takeIf { sendSeries != null },
                        ),
                    ) {
                        // Stops here first and frees a one-connection source (ST-D14); the watch position is saved as on Back.
                        val state = activityScopedViewModel.playbackState.value
                        val position =
                            when (state) {
                                is PlaybackState.Playing -> state.position
                                is PlaybackState.Paused -> state.position
                                else -> null
                            }
                        finalizeSessionAndAwait(state, loaderViewModel)
                        activityScopedViewModel.stop()
                        onBack()
                        position
                    }
                }
            },
        onBack = {
            if (catchup != null) {
                leaveCatchup(onBack)
            } else {
                // Awaited: this Back path goes straight to episode selection, whose watch-history
                // read can otherwise win the race against the write and pick the wrong resume
                // season. See finalizeSessionAndAwait's KDoc and the episode selection fragility
                // plan.
                scope.launch {
                    finalizeSessionAndAwait(activityScopedViewModel.playbackState.value, loaderViewModel)
                    activityScopedViewModel.stop()
                    onBack()
                }
            }
        },
    )
}

/**
 * The full-screen player UI (touch controls, gestures, overlays, PiP). Takes its
 * [PlaybackViewModel] / [StreamLoaderViewModel] as parameters, so callers can share one engine
 * connection between the dock and full screen, as TV's `PlayerScreen` / `TvPlayerScreen` split
 * does.
 */
@Composable
fun MobilePlayerContent(
    viewModel: PlaybackViewModel,
    loaderViewModel: StreamLoaderViewModel,
    contentType: String,
    onBack: () -> Unit,
    // Catch-up: a live channel's archive played like a film (VOD buffering, no favourite).
    isCatchup: Boolean = false,
    // Catch-up: called when the stream ends; true when it carries on (see MobilePlayerScreen).
    continueOnEnd: (() -> Boolean)? = null,
    // Catch-up: the controls' Watch live. Null leaves the button out.
    onWatchLive: (() -> Unit)? = null,
    // Send to TV: this item, from the phone's position. Null leaves it out.
    onSendToTv: (() -> Unit)? = null,
    // Live TV: the controls' Start over, the programme on air from its start. Null leaves it out.
    onStartOver: (() -> Unit)? = null,
    // Live TV: the controls' Go back 30 minutes (catch-up). Null leaves it out.
    onGoBack: (() -> Unit)? = null,
    // True once the player has been handed to another screen (Watch live, Start over): leaving
    // this one must then not pause or stop it.
    handedOff: () -> Boolean = { false },
) {
    // Full screen and picture-in-picture: no screen clock, the controls show their own.
    HideMobileClock()
    // Over video: dark in every theme (ProvideMediaTheme).
    ProvideMediaTheme {
        val context = LocalContext.current
        val resources = LocalResources.current
        val activity = context as? Activity
        val appSettings = remember { AppSettings(context.applicationContext) }
        val lifecycleOwner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        // The frame on screen, for copying (the wait indicator's scene colour).
        val sceneFrame = rememberSceneFrame()

        // Pause on background, and stop after a timeout.
        DisposableEffect(lifecycleOwner) {
            val observer =
                LifecycleEventObserver { _, event ->
                    when (event) {
                        // ON_STOP, not ON_PAUSE — see onAppStopped's kdoc.
                        Lifecycle.Event.ON_STOP -> {
                            if (!handedOff()) viewModel.onAppStopped()
                        }

                        Lifecycle.Event.ON_RESUME -> {
                            viewModel.onAppResumed()
                        }

                        else -> {}
                    }
                }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        // Force landscape in the full-screen player, even with auto-rotate off. SENSOR_LANDSCAPE
        // still follows the sensor between the two landscape sides; it never goes portrait.
        RequestOrientation(activity, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)

        // Immersive in the full-screen player: the system bars hide, also while the controls show;
        // an edge swipe brings them back for a moment. Leaving (or shrinking back to the dock)
        // shows them again.
        DisposableEffect(activity) {
            val controller = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        val streamState by loaderViewModel.state.collectAsStateWithLifecycle()

        // The last successful stream, so a channel change keeps the player UI and the old frame
        // through Loading instead of a black full-screen spinner (as TV's TvPlayerScreen). Effects
        // that drive playback still key off the live streamState; only the final `when` uses
        // displayState. Cleared on Error: else the next switch's Loading would fall back to the
        // stale frame from before the error.
        var lastSuccessState by remember { mutableStateOf<StreamLoaderViewModel.StreamState.Success?>(null) }
        when (streamState) {
            is StreamLoaderViewModel.StreamState.Success -> {
                lastSuccessState = streamState as StreamLoaderViewModel.StreamState.Success
            }

            is StreamLoaderViewModel.StreamState.Error -> {
                lastSuccessState = null
            }

            else -> {}
        }
        val displayState: StreamLoaderViewModel.StreamState =
            if (streamState is StreamLoaderViewModel.StreamState.Loading && lastSuccessState != null) {
                lastSuccessState!!
            } else {
                streamState
            }

        var showChannelToast by remember { mutableStateOf(false) }
        // Bumped on each showChannelToast trigger, so the auto-hide effect restarts its delay when
        // a second switch lands while the first toast shows (showChannelToast stays true across
        // both).
        var channelToastTick by remember { mutableStateOf(0) }
        // Whether the stream-start effect has run once: its first run (mount, or promote to full
        // screen) stays silent; each later run is a real channel switch and shows the toast.
        var hasHandledFirstStream by remember { mutableStateOf(false) }
        var showCategoryOverlay by remember { mutableStateOf(false) }
        var showLastWatchedOverlay by remember { mutableStateOf(false) }
        var showControls by remember { mutableStateOf(true) }
        var showStats by remember { mutableStateOf(false) }
        // For lifting the subtitles above the controls' bottom panel while it shows.
        var screenHeightPx by remember { mutableIntStateOf(0) }
        var controlsPanelHeightPx by remember { mutableIntStateOf(0) }

        // Back closes an open channel panel first, as on TV; without this it left the player
        // altogether. See the rock solid stability resilience plan → F-19.
        BackHandler(enabled = showCategoryOverlay || showLastWatchedOverlay) {
            showCategoryOverlay = false
            showLastWatchedOverlay = false
        }

        // Double-tap seek pill (2a): side -1 (rewind, left 40%), +1 (forward, right 40%), 0 hidden.
        // A burst of taps in one direction adds up (10 s, 20 s, 30 s...) in one pill;
        // seekRippleTick restarts the auto-hide delay on each tap. While the pill shows, one tap on
        // a side seeks again.
        var seekRippleSide by remember { mutableStateOf(0) }
        var seekRippleSeconds by remember { mutableStateOf(0) }
        var seekRippleTargetMs by remember { mutableLongStateOf(0L) }
        var seekRippleTick by remember { mutableStateOf(0) }
        val haptic = LocalHapticFeedback.current
        var hasStartedPlaying by remember { mutableStateOf(false) }
        var showRecoverySpinner by remember { mutableStateOf(false) }
        // True until the stream on screen (this one, or the channel just zapped to) shows its first
        // picture: the controls' Play/Pause row has nothing to act on until then.
        var newStreamStarting by remember { mutableStateOf(true) }
        // Full-screen video shows no posters: free the decoded ones while it plays.
        LaunchedEffect(Unit) { ImageCache.clearMemory(context) }
        LaunchedEffect(Unit) {
            StreamingPlaybackService.awaitInstanceOrNull()?.newStreamStarting?.collect { newStreamStarting = it }
        }

        // The flyout offers channels to switch to, so the playing one is filtered out below (the
        // dock's panel keeps it, highlighted). Held in display order, so watching past the delay
        // does not re-sort an open list.
        val publishedRecentStreams by loaderViewModel.recentItems.collectAsStateWithLifecycle()
        val recentStreams = rememberStableRecentOrder(publishedRecentStreams)

        val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
        val currentMetadata by viewModel.currentMetadata.collectAsStateWithLifecycle()
        val isInPipMode by viewModel.isInPictureInPictureMode.collectAsStateWithLifecycle()
        val seekTarget by viewModel.seekTarget.collectAsStateWithLifecycle()

        // PiP auto-enter only for live video that plays. Anything else leaves the app normally on
        // Home or app switch.
        LaunchedEffect(playbackState::class, currentMetadata.isLive) {
            val ps = playbackState
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val isPlaying = ps is PlaybackState.Playing || ps is PlaybackState.Buffering
                activity?.setPictureInPictureParams(
                    android.app.PictureInPictureParams
                        .Builder()
                        .setAutoEnterEnabled(isPlaying && currentMetadata.isLive)
                        .build(),
                )
            }
        }

        // Polled position, for smooth VOD timer updates.
        var livePosition by remember { mutableLongStateOf(0L) }
        var liveDuration by remember { mutableLongStateOf(0L) }

        // Local copies of the delegated properties, for smart casts.
        val currentPs = playbackState
        val currentMeta = currentMetadata

        // Also while the player buffers after a seek: it then reports the seek target as its
        // position, so the polled position is there already when the target clears.
        val seeking = seekTarget != null
        val polling =
            currentPs is PlaybackState.Playing || currentPs is PlaybackState.Paused || (seeking && currentPs is PlaybackState.Buffering)
        LaunchedEffect(currentPs, seeking) {
            if (currentPs is PlaybackState.Error) {
                android.util.Log.e("MobilePlayerScreen", "Playback Error: ${currentPs.message}")
            }
            if (polling) {
                while (true) {
                    StreamingPlaybackService.getInstance()?.getPlayer()?.let { player ->
                        livePosition = player.currentPosition
                        liveDuration = player.duration.coerceAtLeast(0L)
                    }
                    delay(500L)
                }
            }
        }
        // The seek bar and the time show where a seek goes at once, not the old place until the
        // player gets there.
        val shownPosition = seekTarget ?: livePosition

        // The "Up next" card shows over the playing episode near its end (see showUpNext); its
        // countdown is the playback time left, so it stops with the video. With no answer, the next
        // episode plays when this one ends, at most UP_NEXT_MAX_UNANSWERED times in a row (see
        // upNextOnEnd).
        // Per playing stream: the one whose card was cancelled or used (hidden for that episode),
        // and the one the next episode starts from, until the new one plays (the player reads the
        // old episode, or Ended, until then). And the episodes that started on their own since the
        // last touch.
        val shownSuccess = displayState as? StreamLoaderViewModel.StreamState.Success
        val autoplayNext = remember { appSettings.autoplayNextEpisode }
        var upNextDismissedFor by remember { mutableStateOf<String?>(null) }
        var upNextStartingFrom by remember { mutableStateOf<String?>(null) }
        var upNextUnanswered by remember { mutableIntStateOf(0) }
        val upNextDismissed = upNextDismissedFor != null && upNextDismissedFor == shownSuccess?.streamId
        // The item's skip segments (intro, recap, credits, preview). With none, nothing below changes. The credits'
        // start brings the "Up next" card forward to it (showUpNext).
        val skipSegments = remember(currentMeta, currentPs::class) { viewModel.getSkipSegments() }
        val outroStart = creditsStartMs(skipSegments, liveDuration)
        // Hidden in picture-in-picture (nothing there to tap); the episode still rolls on at its end.
        val upNext =
            shownSuccess?.nextEpisode?.takeIf {
                !isInPipMode &&
                    upNextStartingFrom == null &&
                    (currentPs is PlaybackState.Playing || currentPs is PlaybackState.Paused) &&
                    showUpNext(
                        autoplayNext,
                        shownSuccess.supportsAutoplayNext,
                        it,
                        livePosition,
                        liveDuration,
                        upNextDismissed,
                        outroStart,
                    )
            }
        val playUpNext: (EpisodeItem) -> Unit = { next ->
            upNextDismissedFor = shownSuccess?.streamId
            upNextStartingFrom = shownSuccess?.streamId
            // Same path as the Next button: awaited finalise (the current episode is saved), then
            // load the next one.
            scope.launch {
                finalizeSessionAndAwait(viewModel.playbackState.value, loaderViewModel)
                loaderViewModel.playNextEpisode(next)
            }
        }
        // Cancel (or Back) hides the card for this episode; it plays on and ends as it always has.
        val cancelUpNext: () -> Unit = { upNextDismissedFor = shownSuccess?.streamId }
        BackHandler(enabled = upNext != null) { cancelUpNext() }

        // The next episode is playing: forget the one it started from, and its stale position.
        LaunchedEffect(currentPs, shownSuccess?.streamId) {
            val startingFrom = upNextStartingFrom
            if (startingFrom != null && currentPs !is PlaybackState.Ended && shownSuccess?.streamId != startingFrom) {
                upNextStartingFrom = null
                livePosition = 0L
                liveDuration = 0L
            }
        }

        // Natural end of a film or episode (never live: Ended is only emitted for VOD). Leave the
        // player rather than sit on a frozen frame with no controls (Ended draws nothing below),
        // unless the next episode plays on its own (upNextOnEnd): then it plays at once, once the
        // app is at least STARTED (which PiP is).
        LaunchedEffect(currentPs) {
            if (currentPs is PlaybackState.Ended && upNextStartingFrom == null && continueOnEnd?.invoke() != true) {
                val next =
                    upNextOnEnd(
                        autoplayNext,
                        shownSuccess?.supportsAutoplayNext == true,
                        shownSuccess?.nextEpisode,
                        upNextDismissed,
                        upNextUnanswered,
                    )
                if (next != null) {
                    lifecycleOwner.lifecycle.awaitStarted()
                    upNextUnanswered++
                    playUpNext(next)
                } else {
                    onBack()
                }
            }
        }

        LaunchedEffect(showChannelToast, channelToastTick) {
            if (showChannelToast) {
                delay(CinemaAnimation.toastDismissMs)
                showChannelToast = false
            }
        }

        LaunchedEffect(seekRippleSide, seekRippleTick) {
            if (seekRippleSide != 0) {
                delay(CinemaAnimation.seekRippleDismissMs)
                seekRippleSide = 0
                seekRippleSeconds = 0
            }
        }

        var showAudioTrackSelector by remember { mutableStateOf(false) }
        var showSubtitleSelector by remember { mutableStateOf(false) }
        var showQualitySelector by remember { mutableStateOf(false) }
        var showChapterSelector by remember { mutableStateOf(false) }

        // When video first plays, the centre spinner goes.
        LaunchedEffect(currentPs) {
            if (currentPs is PlaybackState.Playing) {
                hasStartedPlaying = true
            }

            if (currentPs is PlaybackState.Buffering) {
                delay(POST_FIRST_PLAY_BUFFERING_SPINNER_DELAY_MS)
                showRecoverySpinner = true
            } else {
                showRecoverySpinner = false
            }
        }

        // Save the playback position and track choices. Collected from the service's process-wide
        // flow, not a listener on one instance: after a cold start this screen composes before the
        // service exists. Composition-scoped, not lifecycle-gated, so PiP keeps saving. See the
        // next level rock solid resilience plan, R-04.
        LaunchedEffect(loaderViewModel) {
            StreamingPlaybackService.positionSaves.collect { save ->
                loaderViewModel.recordHistory(
                    save.positionMs,
                    save.durationMs,
                    save.isPaused,
                    save.audioTrackIndex,
                    save.subtitleTrackIndex,
                )
            }
        }

        LaunchedEffect(showControls) {
            if (showControls && !showStats) {
                delay(CinemaAnimation.controlsAutoHideMobileMs)
                showControls = false
            }
        }

        LaunchedEffect(contentType) {
            val playerContentType =
                when (contentType) {
                    // Catch-up plays a live channel's archive like a film.
                    ContentType.LIVE_TV -> if (isCatchup) PlayerConfigFactory.ContentType.VOD else PlayerConfigFactory.ContentType.LIVE_TV

                    ContentType.MOVIES, ContentType.TV_SHOWS -> PlayerConfigFactory.ContentType.VOD

                    else -> PlayerConfigFactory.ContentType.VOD
                }
            StreamingPlaybackService.awaitInstanceOrNull()?.setContentType(playerContentType)
        }

        val currentStreamId = (streamState as? StreamLoaderViewModel.StreamState.Success)?.streamId
        LaunchedEffect(currentStreamId) {
            val state = streamState
            if (state is StreamLoaderViewModel.StreamState.Success) {
                // Promoting a playing docked preview re-runs this effect with nothing changed: do
                // not call playStream() again, or the stream restarts.
                val alreadyPlayingThis =
                    XtreamStreamUrl.sameStream(viewModel.currentMetadata.value.streamUrl, state.streamUrl) &&
                        viewModel.playbackState.value !is PlaybackState.Idle &&
                        viewModel.playbackState.value !is PlaybackState.Error

                // The toast does not depend on alreadyPlayingThis: on the dock's promoted view the
                // dock already calls playStream() for the new channel, so alreadyPlayingThis is
                // true on every switch. Only the first run (mount or promote) stays silent.
                if (hasHandledFirstStream) {
                    showChannelToast = true
                    channelToastTick++
                }
                hasHandledFirstStream = true

                if (!alreadyPlayingThis) {
                    val metadata =
                        PlayerMetadata(
                            title = state.streamName,
                            channelName = appSettings.providerName,
                            description = state.description,
                            streamUrl = state.streamUrl,
                            isLive = state.isLive,
                            headers = state.streamHeaders,
                            showTitle = state.seriesName,
                            episodeLabel = state.episodeLabel,
                            logoUrl = state.logoUrl,
                            programTitle = state.currentEpgProgram?.title,
                            catchupLabel = state.catchupLabel,
                            sourceName = state.sourceName,
                            preferredAudioLanguages = state.preferredAudioLanguages,
                            serverSubtitles = state.subtitleOptions,
                            serverSubtitleChosen = state.chosenSubtitle,
                            sidecarSubtitles = state.sidecarSubtitles,
                            deviceOnly = state.deviceOnly,
                            chapters = state.chapters,
                            skipSegments = state.skipSegments,
                        )
                    viewModel.playStream(metadata, state.resumePosition)
                    // The saved track choices, else the profile's track languages, once the tracks are known.
                    applyStartTracks(state, viewModel.playbackState, loaderViewModel.state)
                }
            }
        }

        // The series name, episode label, TMDB logo and synopsis resolve after the effect above
        // started playback, almost always with them still null. Patch them into the OSD metadata as
        // they land, without touching playback (see PlaybackViewModel.updateMetadata).
        val enrichedState = streamState as? StreamLoaderViewModel.StreamState.Success
        LaunchedEffect(
            enrichedState?.seriesName,
            enrichedState?.episodeLabel,
            enrichedState?.logoUrl,
            enrichedState?.description,
            enrichedState?.currentEpgProgram?.title,
        ) {
            if (enrichedState != null) {
                viewModel.updateMetadata(enrichedState.streamUrl) {
                    it.copy(
                        showTitle = enrichedState.seriesName,
                        episodeLabel = enrichedState.episodeLabel,
                        logoUrl = enrichedState.logoUrl,
                        description = enrichedState.description,
                        programTitle = enrichedState.currentEpgProgram?.title,
                    )
                }
            }
        }

        when (val state = displayState) {
            is StreamLoaderViewModel.StreamState.Loading -> {
                LoadingScreen(waitKindOf(contentType, isCatchup))
            }

            is StreamLoaderViewModel.StreamState.Error -> {
                MobileErrorState(
                    message = state.message,
                    onRetry = { loaderViewModel.retryLastLoad() },
                    title = stringResource(R.string.player_error),
                    retryLabel = stringResource(R.string.player_retry),
                    onBack = onBack,
                    backLabel = stringResource(R.string.player_back),
                )
            }

            is StreamLoaderViewModel.StreamState.Success -> {
                val isLiveContent = state.isLive
                // Buffering counts too: without it a tap flipped showControls but the overlay
                // stayed invisible while buffering. Idle / Error / Ended stay out: nothing to
                // control yet.
                val controlsVisible =
                    !isInPipMode && showControls && !showStats &&
                        (
                            currentPs is PlaybackState.Playing ||
                                currentPs is PlaybackState.Paused ||
                                currentPs is PlaybackState.Buffering
                        )
                // One 10 s step on side (-1 back, 1 forward). The pill counts only a step the player
                // took, and shows where the burst goes.
                val seekBy: (Int) -> Unit = { side ->
                    viewModel.seekRelative(side * SEEK_STEP_MS)?.let { target ->
                        seekRippleSeconds = seekBurstSeconds(seekRippleSide, seekRippleSeconds, side)
                        seekRippleSide = side
                        seekRippleTargetMs = target
                        seekRippleTick++
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .panel(PanelFill.Media)
                            // Any touch, on the video or on a control: someone is watching, so the
                            // next episodes may start on their own again. The Initial pass sees it
                            // before the controls take it.
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    upNextUnanswered = 0
                                }
                            }.then(
                                if (isInPipMode) {
                                    Modifier
                                } else {
                                    // While the seek pill shows, one tap on a side seeks again at
                                    // once (YouTube style), without the double-tap wait and without
                                    // toggling the controls. The key change restarts the detector
                                    // when the pill comes and goes.
                                    Modifier.pointerInput(showStats, isLiveContent, seekRippleSide != 0) {
                                        if (seekRippleSide != 0) {
                                            detectTapGestures(
                                                onTap = { offset ->
                                                    val side = seekTapSide(offset.x, size.width.toFloat())
                                                    if (side != 0 && !showStats && !isLiveContent) {
                                                        seekBy(side)
                                                    } else if (!showStats) {
                                                        showControls = !showControls
                                                    }
                                                },
                                            )
                                        } else {
                                            detectTapGestures(
                                                onTap = {
                                                    if (!showStats) showControls = !showControls
                                                },
                                                // Double-tap is a 10 s relative seek (2a), as in
                                                // every mobile video player, not pause / resume (a
                                                // single tap and the centre button do that). The
                                                // left 40% rewinds, the right 40% seeks forward,
                                                // the centre 20% does nothing.
                                                onDoubleTap = { offset ->
                                                    val side = seekTapSide(offset.x, size.width.toFloat())
                                                    if (side != 0 && !showStats && !isLiveContent) seekBy(side)
                                                },
                                            )
                                        }
                                    }
                                },
                            ).then(
                                if (isInPipMode || !isLiveContent) {
                                    Modifier
                                } else {
                                    Modifier.pointerInput(state.categoryStreams, showStats) {
                                        var verticalAccumulator = 0f
                                        var horizontalAccumulator = 0f
                                        var hasFiredVerticalThisGesture = false
                                        var hasFiredHorizontalThisGesture = false
                                        var startedInEdge = false
                                        // In dp, not px, so the distance is the same on every screen.
                                        val swipePx = CHANNEL_SWIPE_THRESHOLD.toPx()
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                // A drag from the outer 10 % of an edge is the system's
                                                // (back, notification shade, home) or a stray edge touch.
                                                startedInEdge =
                                                    startsInChannelSwipeEdge(
                                                        start.x,
                                                        start.y,
                                                        size.width.toFloat(),
                                                        size.height.toFloat(),
                                                    )
                                                verticalAccumulator = 0f
                                                horizontalAccumulator = 0f
                                                hasFiredVerticalThisGesture = false
                                                hasFiredHorizontalThisGesture = false
                                            },
                                            onDragEnd = {
                                                hasFiredVerticalThisGesture = false
                                                hasFiredHorizontalThisGesture = false
                                            },
                                            onDragCancel = {
                                                hasFiredVerticalThisGesture = false
                                                hasFiredHorizontalThisGesture = false
                                            },
                                            onDrag = { change, dragAmount ->
                                                // With either drawer open, a vertical scroll in it
                                                // must scroll the list, not skip channels.
                                                if (showStats || showCategoryOverlay || showLastWatchedOverlay) return@detectDragGestures
                                                if (startedInEdge) return@detectDragGestures
                                                change.consume()
                                                verticalAccumulator += dragAmount.y
                                                horizontalAccumulator += dragAmount.x
                                                if (!hasFiredVerticalThisGesture && kotlin.math.abs(verticalAccumulator) > swipePx) {
                                                    hasFiredVerticalThisGesture = true
                                                    if (verticalAccumulator < 0) {
                                                        loaderViewModel.nextChannel()
                                                    } else {
                                                        loaderViewModel.prevChannel()
                                                    }
                                                    verticalAccumulator = 0f
                                                }
                                                if (!hasFiredHorizontalThisGesture && kotlin.math.abs(horizontalAccumulator) > swipePx) {
                                                    hasFiredHorizontalThisGesture = true
                                                    when {
                                                        horizontalAccumulator > 0 && !showLastWatchedOverlay -> {
                                                            showCategoryOverlay = true
                                                        }

                                                        horizontalAccumulator < 0 && !showCategoryOverlay -> {
                                                            showLastWatchedOverlay = true
                                                        }

                                                        horizontalAccumulator > 0 && showLastWatchedOverlay -> {
                                                            showLastWatchedOverlay = false
                                                        }

                                                        horizontalAccumulator < 0 && showCategoryOverlay -> {
                                                            showCategoryOverlay = false
                                                        }
                                                    }
                                                    horizontalAccumulator = 0f
                                                }
                                            },
                                        )
                                    }
                                },
                            ),
                ) {
                    // SurfaceView (EmbeddedPlayerSurface's default): SurfaceFlinger composites
                    // full-screen video apart from the UI thread, so overlay recomposition never
                    // takes frames from the video. The dock needs the opposite (TextureView, see
                    // MobileCategoryListScreen). While the controls show, the subtitles sit above
                    // their bottom panel.
                    EmbeddedPlayerSurface(
                        modifier = Modifier.fillMaxSize().onSizeChanged { screenHeightPx = it.height },
                        subtitleBottomInsetPx =
                            if (controlsVisible && controlsPanelHeightPx > 0) {
                                controlsPanelHeightPx + (screenHeightPx * SUBTITLE_GAP_FRACTION).toInt()
                            } else {
                                0
                            },
                        // A wait or reconnect keeps the last frame up; a new channel or title starts from black.
                        keepLastFrame = true,
                        sceneFrame = sceneFrame,
                    )

                    // Reset PiP auto-enter when leaving the full-screen player. Finalise and stop
                    // are NOT done here: this composable is shared by the standalone route (which
                    // does that) and the dock's promoted view (where leaving means shrinking back
                    // to the dock, and the stream plays on). See MobilePlayerScreen's own
                    // DisposableEffect.
                    DisposableEffect(Unit) {
                        onDispose {
                            if (viewModel.isInPictureInPictureMode.value) return@onDispose

                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                activity?.setPictureInPictureParams(
                                    android.app.PictureInPictureParams
                                        .Builder()
                                        .setAutoEnterEnabled(false)
                                        .build(),
                                )
                            }
                        }
                    }

                    // P4: the connection can't keep up with the stream.
                    if (!isInPipMode) rememberSlowConnectionText()?.let { SlowConnectionBanner(text = it) }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (currentPs) {
                            PlaybackState.Buffering -> {
                                if (!hasStartedPlaying || showRecoverySpinner) {
                                    // The controls' top bar names the stream while it is up; else the badge
                                    // does. Always centred; while the controls are up, smaller and without the
                                    // details, and their Play/Pause row moves down under it. A Nerd sees what
                                    // the wait is made of (as on TV).
                                    PlayerWait(
                                        metadata = currentMeta,
                                        showBadge = !isInPipMode && !controlsVisible,
                                        showDetails = LocalNerd.current && !isInPipMode && !controlsVisible,
                                        badgeLogoHeight = WaitStyle.compactBadgeLogoHeight,
                                        badgeModifier = Modifier.padding(CinemaSpacing.lg),
                                        size =
                                            when {
                                                isInPipMode -> WaitStyle.compactIndicatorSize
                                                controlsVisible -> WaitStyle.liftedIndicatorSize
                                                else -> WaitStyle.indicatorSize
                                            },
                                        sceneColor = rememberSceneTint(active = true, capture = sceneFrame::captureKept),
                                    )
                                }
                            }

                            is PlaybackState.Error -> {
                                ErrorOverlay(
                                    error = currentPs,
                                    nerd = LocalNerd.current,
                                    onRetry = { viewModel.playStream(currentMeta) },
                                    onBack = onBack,
                                )
                            }

                            else -> { /* Playing or paused */ }
                        }
                    }

                    // Touch controls overlay (see controlsVisible above for when it shows).
                    AnimatedVisibility(
                        visible = controlsVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        MobileControlsOverlay(
                            playbackState = currentPs,
                            // Before the first picture the Play/Pause row is hidden; in a wait after it, the
                            // row moves down under the indicator.
                            starting = newStreamStarting,
                            waiting = currentPs is PlaybackState.Buffering && (!hasStartedPlaying || showRecoverySpinner),
                            metadata = currentMeta,
                            viewModel = viewModel,
                            isLive = isLiveContent,
                            isFavorite = state.isFavorite,
                            livePosition = shownPosition,
                            liveDuration = liveDuration,
                            currentEpgProgram = state.currentEpgProgram,
                            nextEpgProgram = state.nextEpgProgram,
                            onPlayPause = {
                                if (currentPs is PlaybackState.Paused) {
                                    viewModel.resume()
                                } else {
                                    viewModel.pause()
                                }
                            },
                            onFastForward = if (!isLiveContent) ({ viewModel.seekRelative(300_000L) }) else null,
                            onRewind = if (!isLiveContent) ({ viewModel.seekRelative(-60_000L) }) else null,
                            // Finalise and stop are the caller's (see the DisposableEffect note
                            // above).
                            onBack = onBack,
                            onStats = { showStats = true },
                            onAudioTrack = { showAudioTrackSelector = true },
                            onSubtitle = { showSubtitleSelector = true },
                            onQuality = { showQualitySelector = true },
                            onChapters = { showChapterSelector = true },
                            // Not on catch-up: the favourite would be the channel, under the programme's name.
                            onToggleFavorite =
                                if (isCatchup) {
                                    null
                                } else {
                                    { loaderViewModel.toggleFavorite() }
                                },
                            onWatchLive = onWatchLive,
                            onSendToTv = onSendToTv,
                            onStartOver = onStartOver,
                            onGoBack = onGoBack,
                            nextEpisode = state.nextEpisode,
                            onPlayNextEpisode = { nextEp ->
                                // Awaited: playNextEpisode() sets the loader's state to Loading in
                                // its own coroutine, which races an unawaited finalizeSession()'s
                                // read of that state. See finalizeSessionAndAwait's KDoc and the
                                // episode selection fragility plan.
                                scope.launch {
                                    finalizeSessionAndAwait(viewModel.playbackState.value, loaderViewModel)
                                    loaderViewModel.playNextEpisode(nextEp)
                                }
                            },
                            onPanelHeightChanged = { controlsPanelHeightPx = it },
                        )
                    }

                    // Autoplay next episode: the "Up next" card.
                    upNext?.let { next ->
                        MobileUpNextOverlay(
                            episode = next,
                            secondsLeft = upNextSecondsLeft(livePosition, liveDuration),
                            belowClock = showControls,
                            onPlayNow = { playUpNext(next) },
                            onCancel = cancelUpNext,
                        )
                    }

                    // The Skip chip, top right where the "Up next" card sits: only while the position is inside a
                    // segment, never with the "Up next" card up (it has Play now), never on live, and not while the controls show (they have their own Next button, and the chip would
                    // cover their clock). In the credits with
                    // a next episode it plays that episode as the card's Play now does (playUpNext: the same path as
                    // the controls' Next button).
                    val skipChip =
                        if (isLiveContent || isInPipMode || showStats || controlsVisible || upNextStartingFrom != null ||
                            !(currentPs is PlaybackState.Playing || currentPs is PlaybackState.Paused)
                        ) {
                            null
                        } else {
                            skipChipFor(skipSegments, shownPosition, liveDuration, state.nextEpisode != null, upNext != null)
                        }
                    skipChip?.let { chip ->
                        MobileSkipChip(
                            kind = chip.kind,
                            nextEpisode = state.nextEpisode.takeIf { chip.kind == SkipChipKind.NEXT_EPISODE },
                            onClick = {
                                // Pressing the chip is an answer, as a touch is (see upNextOnEnd).
                                upNextUnanswered = 0
                                if (chip.kind == SkipChipKind.NEXT_EPISODE) {
                                    state.nextEpisode?.let(playUpNext)
                                } else {
                                    // The same seek as a chapter pick, so that the progress is saved as for any seek.
                                    viewModel.seekTo(chip.targetMs)
                                }
                            },
                        )
                    }

                    AnimatedVisibility(
                        visible = !isInPipMode && showStats,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        MobileStatsOverlay(
                            metadata = currentMeta,
                            onClose = { showStats = false },
                        )
                    }
                }

                // Category streams panel, slides in from the left.
                AnimatedVisibility(
                    visible = !isInPipMode && showCategoryOverlay,
                    enter = slideInHorizontally { -it },
                    exit = slideOutHorizontally { -it },
                ) {
                    val categoryStreams = remember(state.categoryStreams) { ImmutableMediaList(state.categoryStreams) }
                    // Asked while the panel is open only: channels that keep an archive get a catch-up badge.
                    val categoryCatchupDays by produceState(ImmutableCatchupDays(), categoryStreams) {
                        value = ImmutableCatchupDays(loaderViewModel.catchupDays(categoryStreams))
                    }
                    MobileChannelListSheet(
                        title = stringResource(R.string.player_category_channels),
                        streams = categoryStreams,
                        panelAlignment = Alignment.CenterStart,
                        currentStreamId = state.streamId,
                        catchupDays = categoryCatchupDays,
                        onSelect = { item ->
                            // Finalise the current session before the new one starts.
                            finalizeSession(viewModel.playbackState.value, loaderViewModel)

                            showCategoryOverlay = false
                            loaderViewModel.loadStream(item)
                        },
                        onDismiss = { showCategoryOverlay = false },
                    )
                }

                // Last watched panel, slides in from the right.
                AnimatedVisibility(
                    visible = !isInPipMode && showLastWatchedOverlay,
                    enter = slideInHorizontally { it },
                    exit = slideOutHorizontally { it },
                ) {
                    val otherRecentStreams =
                        remember(recentStreams, state.streamId) {
                            ImmutableMediaList(recentStreams.filter { it.id != state.streamId })
                        }
                    val recentCatchupDays by produceState(ImmutableCatchupDays(), otherRecentStreams) {
                        value = ImmutableCatchupDays(loaderViewModel.catchupDays(otherRecentStreams))
                    }
                    MobileChannelListSheet(
                        title = stringResource(R.string.category_recent_label),
                        streams = otherRecentStreams,
                        panelAlignment = Alignment.CenterEnd,
                        catchupDays = recentCatchupDays,
                        onSelect = { item ->
                            // Finalise the current session before the new one starts.
                            finalizeSession(viewModel.playbackState.value, loaderViewModel)

                            showLastWatchedOverlay = false
                            loaderViewModel.loadStream(item)
                        },
                        onDismiss = { showLastWatchedOverlay = false },
                    )
                }

                // Channel / programme info toast. Not while a channel panel is open:
                // MobileChannelListSheet already highlights the current channel (as TV's
                // PlayerScreen).
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = !isInPipMode && showChannelToast,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        ChannelToast(
                            channelName = state.streamName,
                            currentEpgProgram = state.currentEpgProgram,
                        )
                    }

                    // A small spinner over the frozen frame while a new stream resolves (loader
                    // still Loading). The Buffering overlay only covers ExoPlayer's buffering after
                    // playStream(), so the gap before it would show nothing.
                    AnimatedVisibility(
                        visible = !isInPipMode && streamState is StreamLoaderViewModel.StreamState.Loading,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        CinemaSpinner()
                    }

                    // Double-tap seek pill (2a), on the tapped side; it fades out
                    // CinemaAnimation.seekRippleDismissMs after the last tap of a burst. Under the
                    // burst's seconds, larger, is the time it goes to.
                    AnimatedVisibility(
                        visible = !isInPipMode && seekRippleSide != 0,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(if (seekRippleSide < 0) Alignment.CenterStart else Alignment.CenterEnd),
                    ) {
                        GlassPanel(
                            overVideo = true,
                            modifier = Modifier.padding(horizontal = CinemaSpacing.xl),
                            panelShape = CinemaTheme.shapes.control,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = CinemaSpacing.lg, vertical = CinemaSpacing.md),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val countFormat =
                                    if (seekRippleSide < 0) R.string.player_seek_rewind_format else R.string.player_seek_forward_format
                                CinemaText(
                                    text = stringResource(countFormat, seekRippleSeconds),
                                    role = TextRole.Title,
                                    tone = TextTone.Primary,
                                )
                                CinemaText(
                                    text =
                                        stringResource(
                                            R.string.player_seek_target_format,
                                            formatTime(seekRippleTargetMs),
                                            formatTime(liveDuration),
                                        ),
                                    role = TextRole.Display,
                                    tone = TextTone.Primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Selector dialogs, outside the clickable Box.
                if (showAudioTrackSelector) {
                    AudioTrackSelectorDialog(
                        viewModel = viewModel,
                        onDismiss = { showAudioTrackSelector = false },
                    )
                }

                if (showSubtitleSelector) {
                    SubtitleSelectorDialog(
                        viewModel = viewModel,
                        onDismiss = { showSubtitleSelector = false },
                        onServerSubtitle = { index -> loaderViewModel.reloadWithSubtitle(index) },
                    )
                }

                if (showQualitySelector) {
                    QualitySelectorDialog(
                        viewModel = viewModel,
                        onDismiss = { showQualitySelector = false },
                    )
                }

                if (showChapterSelector) {
                    ChapterSelectorDialog(
                        viewModel = viewModel,
                        positionMs = shownPosition,
                        onDismiss = { showChapterSelector = false },
                    )
                }
            }
        }
    }
}
