package org.njarasoa.fijerena.feature.player.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.parseDisplayTitle
import org.njarasoa.fijerena.core.player.domain.playerEpisodeName
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.model.formatEpochTime
import org.njarasoa.fijerena.core.player.model.formatTime
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.AdaptiveLogoImage
import org.njarasoa.fijerena.core.ui.components.BadgeKind
import org.njarasoa.fijerena.core.ui.components.BadgedTitle
import org.njarasoa.fijerena.core.ui.components.CinemaBadge
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaProgressBar
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.PanelCorner
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberNightAudioOn
import org.njarasoa.fijerena.core.ui.components.textStyleOf
import org.njarasoa.fijerena.core.ui.theme.CinemaAccent
import org.njarasoa.fijerena.core.ui.theme.CinemaAccentLight
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaSurface
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.WaitStyle
import org.njarasoa.fijerena.core.ui.viewmodel.PlaybackViewModel
import org.njarasoa.fijerena.ui.components.CinemaSlider
import org.njarasoa.fijerena.ui.components.CinemaTooltip
import org.njarasoa.fijerena.ui.components.MobileClockText
import org.njarasoa.fijerena.ui.components.buttons.CinemaIconButton
import org.njarasoa.fijerena.ui.components.buttons.IconAction
import org.njarasoa.fijerena.ui.theme.CinemaBackground
import org.njarasoa.fijerena.ui.theme.CinemaLive
import org.njarasoa.fijerena.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.ui.theme.MobileDimensions
import org.njarasoa.fijerena.ui.theme.Spacing
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileControlsOverlay(
    playbackState: PlaybackState,
    metadata: PlayerMetadata,
    viewModel: PlaybackViewModel,
    isLive: Boolean,
    isFavorite: Boolean,
    livePosition: Long,
    liveDuration: Long,
    currentEpgProgram: EpgProgram? = null,
    nextEpgProgram: EpgProgram? = null,
    onPlayPause: () -> Unit,
    onBack: () -> Unit,
    onStats: () -> Unit,
    onAudioTrack: () -> Unit,
    onSubtitle: () -> Unit,
    onQuality: () -> Unit,
    // Opens the chapters list. The button shows only when the playing item has chapters.
    onChapters: () -> Unit = {},
    // Null leaves the favourite button out (catch-up: it would be the channel's).
    onToggleFavorite: (() -> Unit)?,
    onFastForward: (() -> Unit)? = null,
    onRewind: (() -> Unit)? = null,
    nextEpisode: EpisodeItem? = null,
    onPlayNextEpisode: ((EpisodeItem) -> Unit)? = null,
    // Catch-up: Watch live, first in the row. Null leaves it out.
    onWatchLive: (() -> Unit)? = null,
    // Live TV: Start over, the programme on air from its start (catch-up). Null leaves it out.
    onStartOver: (() -> Unit)? = null,
    // Live TV: Go back 30 minutes, from the channel's archive when the guide has no programme on
    // air (catch-up). Null leaves it out. Never offered with [onStartOver].
    onGoBack: (() -> Unit)? = null,
    // Send this item to a TV of the sync group. Null leaves it out (catch-up, or no TV).
    onSendToTv: (() -> Unit)? = null,
    // The bottom panel's height in px, for the player to lift the subtitles above it.
    onPanelHeightChanged: (Int) -> Unit = {},
    // The player's wait indicator is up in the centre: the Play/Pause row moves down under it.
    waiting: Boolean = false,
    // The stream has not shown its first picture yet: no Play/Pause row (nothing to pause or seek).
    starting: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current

    // Keyed on tracksVersion, not only metadata: metadata is set at playStream(), usually before
    // ExoPlayer resolves tracks, and on Live TV it may never change again, so the counts would stay
    // 0 and hide the audio, subtitle and quality buttons.
    val tracksVersion by viewModel.tracksVersion.collectAsStateWithLifecycle()
    val nightAudioOn = rememberNightAudioOn()
    // A Jellyfin transcode has no text tracks in the stream, but the server lists the film's subtitles:
    // the button stays, so one can be chosen (or turned off) with a reload.
    val subtitleTrackCount =
        remember(metadata, tracksVersion) { maxOf(viewModel.getSubtitleTracks().size, metadata.serverSubtitles.size) }
    val qualityCount = remember(metadata, tracksVersion) { viewModel.getVideoQualities().size }

    var videoCodec by remember { mutableStateOf<String?>(null) }
    var videoResolution by remember { mutableStateOf<String?>(null) }

    // The info popover (title and synopsis) is off by default: mobile players do not keep a
    // synopsis on screen during playback, and an info icon keeps it clear of the transport
    // controls.
    var showInfo by remember { mutableStateOf(false) }

    LaunchedEffect(playbackState, metadata.streamUrl) {
        if (playbackState is PlaybackState.Playing || playbackState is PlaybackState.Buffering) {
            // Check every second: tracks can take time to load.
            while (true) {
                StreamingPlaybackService.getInstance()?.getPlayer()?.let { p ->
                    val tracks = p.currentTracks
                    for (i in 0 until tracks.groups.size) {
                        val group = tracks.groups[i]
                        if (group.isSelected && group.type == androidx.media3.common.C.TRACK_TYPE_VIDEO) {
                            for (j in 0 until group.length) {
                                if (group.isTrackSelected(j)) {
                                    val format = group.getTrackFormat(j)
                                    videoCodec = format.sampleMimeType?.substringAfter("/")?.uppercase()
                                    videoResolution =
                                        if (format.width > 0 && format.height > 0) "${format.width}x${format.height}" else null
                                    break
                                }
                            }
                        }
                    }
                }
                if (videoCodec != null && videoResolution != null) break
                delay(1000)
            }
        } else {
            videoCodec = null
            videoResolution = null
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .panel(PanelFill.Osd)
                // look-ok: a whole-screen tap catcher over the video
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { },
    ) {
        // The top bar, transport controls and bottom bar stack in one full-height Column; the
        // transport region takes the leftover space via weight(1f), so it never eats into either
        // bar, however tall the bottom bar gets (for example Live TV's EPG block). The logo at the
        // top left: while it shows, a film's or a series' title row stays empty, as the logo names
        // it.
        val logoUrl = metadata.logoUrl
        var logoFailed by remember(logoUrl) { mutableStateOf(false) }
        val logoShown = logoUrl != null && !logoFailed
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: the title's logo art (a film or a series) or the channel's logo (Live TV),
            // the resolution / codec line, and the clock. The title sits in the bottom panel, above
            // the seek bar. Padded clear of a display cutout; the system bars hide while the player
            // shows (see MobilePlayerContent).
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        // A scrim that fades out below the text, so it reads over a bright frame.
                        .panel(PanelFill.OsdTop)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                        .padding(start = CinemaSpacing.md, end = CinemaSpacing.md, top = CinemaSpacing.md, bottom = CinemaSpacing.xl),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(horizontal = CinemaSpacing.xs),
                ) {
                    // Nothing when there is no logo or it does not load: the title row names it.
                    if (logoUrl != null && !logoFailed) {
                        val name = if (isLive) metadata.title else metadata.showTitle ?: metadata.title
                        AdaptiveLogoImage(
                            logoUrl = logoUrl,
                            contentDescription = parseDisplayTitle(name).title,
                            modifier = Modifier.height(MobileDimensions.osdLogoHeight),
                            onError = { logoFailed = true },
                        )
                        // An episode: its number and name under the show's logo.
                        val episodeLine =
                            metadata.showTitle?.let {
                                val episodeName = playerEpisodeName(metadata.title).takeIf { episode -> episode.isNotBlank() }
                                listOfNotNull(metadata.episodeLabel, episodeName).joinToString(" · ")
                            }
                        if (!episodeLine.isNullOrBlank()) {
                            CinemaText(
                                text = episodeLine,
                                role = TextRole.Body,
                                tone = TextTone.Secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (videoResolution != null || videoCodec != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = Spacing.xxxs),
                        ) {
                            if (videoResolution != null) {
                                CinemaText(
                                    text = videoResolution!!,
                                    role = TextRole.Caption,
                                    tone = TextTone.Accent,
                                    emphasis = true,
                                )
                            }
                            if (videoCodec != null) {
                                CinemaBadge(
                                    text = videoCodec!!,
                                    kind = BadgeKind.OnMedia,
                                    role = TextRole.Caption,
                                )
                            }
                        }
                    }
                }
                // Clock: it ticks itself, so only this leaf recomposes each second.
                MobileClockText(tone = TextTone.OnMedia)
            }

            // Rewind | Play/Pause | FastForward, bare icons over the video as in every mobile
            // player, centred in the space between the top and bottom bars. Nothing else shares
            // this space, so nothing can push or clip it.
            val rowDrop by animateDpAsState(if (waiting) WaitStyle.controlsDrop else Dp.Hairline, label = "row drop")
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (!starting) {
                    Row(
                        modifier = Modifier.offset(y = rowDrop),
                        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.xxl),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onRewind != null) {
                            IconAction(
                                onClick = onRewind,
                                icon = CinemaIcons.FastRewind,
                                label = stringResource(R.string.player_rewind_1min_description),
                                buttonSize = MobileDimensions.iconPlayContainer,
                                tone = TextTone.OnMedia,
                                iconModifier = Modifier.size(MobileDimensions.iconLarge),
                            )
                        }
                        IconAction(
                            onClick = onPlayPause,
                            icon =
                                if (playbackState is PlaybackState.Paused) {
                                    CinemaIcons.PlayArrow
                                } else {
                                    CinemaIcons.Pause
                                },
                            label =
                                stringResource(
                                    if (playbackState is PlaybackState.Paused) R.string.player_play else R.string.player_pause,
                                ),
                            buttonSize = MobileDimensions.iconPlayContainer,
                            tone = TextTone.OnMedia,
                            iconModifier = Modifier.size(MobileDimensions.iconPlayIcon),
                        )
                        if (onFastForward != null) {
                            IconAction(
                                onClick = onFastForward,
                                icon = CinemaIcons.FastForward,
                                label = stringResource(R.string.player_fast_forward_5min_description),
                                buttonSize = MobileDimensions.iconPlayContainer,
                                tone = TextTone.OnMedia,
                                iconModifier = Modifier.size(MobileDimensions.iconLarge),
                            )
                        }
                    }
                }
            }

            // Bottom bar: the title (with "Ends at" on VOD), the scrubber and time row (live: Now
            // and Next), then a compact icon row: a slim strip, not a tall stack. Its height goes
            // to the player, which lifts the subtitles above it.
            GlassPanel(
                overVideo = true,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        // A scrim behind the glass, so the title and the times read over a bright frame.
                        .panel(PanelFill.OsdBottom)
                        .onSizeChanged { onPanelHeightChanged(it.height) },
                backgroundAlpha = CinemaAlpha.osdPanel,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(horizontal = CinemaSpacing.md, vertical = CinemaSpacing.xs),
                ) {
                    val position = livePosition
                    val duration = liveDuration
                    val hasSeekBar = !isLive && duration > 0

                    // The title, one line. VOD: the film, or "Show · S01E02 · Episode". Live:
                    // LIVE · the channel name.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isLive) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(MobileDimensions.liveDotSize)
                                            .panel(PanelFill.Live, PanelCorner.Identity),
                                )
                                CinemaText(
                                    text = stringResource(R.string.player_live),
                                    role = TextRole.Label,
                                    tone = TextTone.Primary,
                                )
                                BadgedTitle(
                                    raw = metadata.title,
                                    role = TextRole.Heading,
                                    tone = TextTone.Primary,
                                    modifier = Modifier.weight(1f, fill = false).padding(start = Spacing.xxs),
                                )
                            } else if (metadata.catchupLabel != null) {
                                // Catch-up: CATCH-UP · the programme · its channel and day, time.
                                CinemaIcon(
                                    imageVector = CinemaIcons.Replay,
                                    contentDescription = null,
                                    tone = TextTone.AccentSoft,
                                    modifier = Modifier.size(MobileDimensions.iconSmall),
                                )
                                CinemaText(
                                    text = stringResource(R.string.player_catchup),
                                    role = TextRole.Label,
                                    tone = TextTone.Primary,
                                )
                                BadgedTitle(
                                    raw = metadata.title,
                                    role = TextRole.Heading,
                                    tone = TextTone.Primary,
                                    modifier = Modifier.weight(1f, fill = false).padding(start = Spacing.xxs),
                                )
                                CinemaText(
                                    text = "· ${metadata.catchupLabel}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                    role = TextRole.Heading,
                                    tone = TextTone.Primary,
                                )
                            } else if (!logoShown) {
                                // Some providers' episode titles embed the show name and number
                                // ("A+ - Silo (2023) (US) - S03E01 - Who Are You?"): only the
                                // episode's own name shows, none when the title is only the show
                                // and the number.
                                val episodeLine =
                                    metadata.showTitle?.let {
                                        val episodeName = playerEpisodeName(metadata.title).takeIf { name -> name.isNotBlank() }
                                        listOfNotNull(metadata.episodeLabel, episodeName).joinToString(" · ")
                                    }
                                BadgedTitle(
                                    raw = metadata.showTitle ?: metadata.title,
                                    role = TextRole.Heading,
                                    tone = TextTone.Primary,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (!episodeLine.isNullOrBlank()) {
                                    CinemaText(
                                        text = "· $episodeLine",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                        role = TextRole.Heading,
                                        tone = TextTone.Primary,
                                    )
                                }
                            }
                        }
                        if (hasSeekBar) {
                            CinemaText(
                                text =
                                    stringResource(
                                        R.string.movie_ends_at_format,
                                        org.njarasoa.fijerena.core.ui.theme.TimeFormat
                                            .formatClockTime(Date(System.currentTimeMillis() + (duration - position))),
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                role = TextRole.BodySmall,
                                tone = TextTone.Secondary,
                            )
                        }
                    }

                    if (hasSeekBar) {
                        var isSeeking by remember { mutableStateOf(false) }
                        var seekPosition by remember { mutableStateOf(0f) }
                        var lastHapticSecond by remember { mutableStateOf(-1L) }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CinemaText(
                                text = formatTime(position),
                                role = TextRole.BodySmall,
                                tone = TextTone.Primary,
                            )
                            CinemaSlider(
                                value = if (isSeeking) seekPosition else position.toFloat() / duration.toFloat(),
                                onValueChange = { newValue ->
                                    isSeeking = true
                                    seekPosition = newValue
                                    // One tick per second crossed while dragging, not per pixel:
                                    // Slider fires onValueChange all through a drag.
                                    val newSecond = (newValue * duration).toLong() / 1000
                                    if (newSecond != lastHapticSecond) {
                                        lastHapticSecond = newSecond
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onValueChangeFinished = {
                                    val newPositionMs = (seekPosition * duration).toLong()
                                    viewModel.seekTo(newPositionMs)
                                    isSeeking = false
                                },
                                modifier = Modifier.weight(1f).padding(horizontal = CinemaSpacing.xs),
                            )
                            CinemaText(
                                text = formatTime(duration),
                                role = TextRole.BodySmall,
                                tone = TextTone.Primary,
                            )
                        }
                    } else if (isLive && currentEpgProgram != null) {
                        // Live: Now with its times and the programme's progress, then Next, one
                        // line each, so the bottom bar stays compact.
                        Column(modifier = Modifier.padding(top = Spacing.xxs, bottom = Spacing.xs)) {
                            val epgContext = LocalContext.current
                            val nowStart = formatEpochTime(epgContext, currentEpgProgram.startTime)
                            val nowEnd = formatEpochTime(epgContext, currentEpgProgram.endTime)
                            CinemaText(
                                text = stringResource(R.string.player_now_playing_format, currentEpgProgram.title, nowStart, nowEnd),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                role = TextRole.BodySmall,
                                tone = TextTone.Primary,
                            )
                            // Programme progress, keyed on livePosition, so there is no untracked
                            // System.currentTimeMillis() read.
                            val nowEpoch = remember(livePosition) { System.currentTimeMillis() / 1000 }
                            val epgProgress =
                                if (currentEpgProgram.duration > 0) {
                                    ((nowEpoch - currentEpgProgram.startTime).toFloat() / currentEpgProgram.duration.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            CinemaProgressBar(
                                progress = { epgProgress },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = Spacing.xxs)
                                        .height(Spacing.xxxs),
                            )
                            if (nextEpgProgram != null) {
                                CinemaText(
                                    text =
                                        stringResource(
                                            R.string.player_up_next_format,
                                            nextEpgProgram.title,
                                            formatEpochTime(epgContext, nextEpgProgram.startTime),
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    role = TextRole.BodySmall,
                                    tone = TextTone.Secondary,
                                )
                            }
                        }
                    }

                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onWatchLive != null) {
                            CinemaIconButton(
                                onClick = onWatchLive,
                                icon = {
                                    CinemaIcon(
                                        CinemaIcons.LiveTv,
                                        stringResource(R.string.player_osd_watch_live),
                                        tone = TextTone.Primary,
                                    )
                                },
                            )
                        }

                        if (onStartOver != null) {
                            CinemaIconButton(
                                onClick = onStartOver,
                                icon = {
                                    CinemaIcon(
                                        CinemaIcons.Replay,
                                        stringResource(R.string.player_osd_start_over),
                                        tone = TextTone.Primary,
                                    )
                                },
                            )
                        }

                        // Go back 30 minutes: in Start over's place, when the guide has no programme on air.
                        if (onGoBack != null) {
                            val goBackLabel = stringResource(R.string.player_osd_go_back_30)
                            CinemaTooltip(label = goBackLabel) {
                                CinemaIconButton(
                                    onClick = onGoBack,
                                    icon = { CinemaIcon(CinemaIcons.Replay30, goBackLabel, tone = TextTone.Primary) },
                                )
                            }
                        }

                        if (onSendToTv != null) {
                            CinemaIconButton(
                                onClick = onSendToTv,
                                icon = {
                                    CinemaIcon(CinemaIcons.Tv, stringResource(R.string.send_to_tv_action), tone = TextTone.Primary)
                                },
                            )
                        }

                        val chapters = remember(metadata, tracksVersion) { viewModel.getChapters() }
                        if (chapters.isNotEmpty()) {
                            val chaptersLabel = stringResource(R.string.player_chapters)
                            CinemaTooltip(label = chaptersLabel) {
                                CinemaIconButton(
                                    onClick = onChapters,
                                    icon = { CinemaIcon(CinemaIcons.List, chaptersLabel, tone = TextTone.Primary) },
                                )
                            }
                        }

                        CinemaIconButton(
                            onClick = onAudioTrack,
                            icon = {
                                Box {
                                    CinemaIcon(CinemaIcons.VolumeUp, stringResource(R.string.player_audio), tone = TextTone.Primary)
                                    if (nightAudioOn) {
                                        // The dot says Night Audio is on (NA-D8).
                                        Box(
                                            modifier =
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(MobileDimensions.liveDotSize)
                                                    .panel(PanelFill.Accent, PanelCorner.Identity),
                                        )
                                    }
                                }
                            },
                        )

                        if (subtitleTrackCount > 0) {
                            CinemaIconButton(
                                onClick = onSubtitle,
                                icon = {
                                    CinemaIcon(
                                        CinemaIcons.Subtitles,
                                        stringResource(R.string.player_subtitles),
                                        tone = TextTone.Primary,
                                    )
                                },
                            )
                        }

                        if (qualityCount > 1) {
                            CinemaIconButton(
                                onClick = onQuality,
                                icon = {
                                    CinemaIcon(CinemaIcons.Tune, stringResource(R.string.player_quality), tone = TextTone.Primary)
                                },
                            )
                        }

                        if (onToggleFavorite != null) {
                            CinemaIconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleFavorite()
                                },
                                icon = {
                                    CinemaIcon(
                                        imageVector = if (isFavorite) CinemaIcons.Star else CinemaIcons.StarBorder,
                                        contentDescription =
                                            stringResource(
                                                if (isFavorite) R.string.favorite_remove else R.string.favorite_add,
                                            ),
                                        tone = if (isFavorite) TextTone.Accent else TextTone.Primary,
                                    )
                                },
                            )
                        }

                        CinemaIconButton(
                            onClick = onStats,
                            icon = {
                                CinemaIcon(CinemaIcons.BarChart, stringResource(R.string.player_stats), tone = TextTone.Primary)
                            },
                        )

                        if (!metadata.description.isNullOrBlank()) {
                            CinemaIconButton(
                                onClick = { showInfo = true },
                                icon = {
                                    CinemaIcon(CinemaIcons.Info, stringResource(R.string.player_info), tone = TextTone.Primary)
                                },
                            )
                        }

                        // Next episode button: TV show episodes only, from 80% in, when a next
                        // episode exists.
                        val progressRatio = if (liveDuration > 0) livePosition.toFloat() / liveDuration.toFloat() else 0f
                        val isOver80Percent = progressRatio >= 0.80f
                        if (isOver80Percent && nextEpisode != null && onPlayNextEpisode != null) {
                            CinemaIconButton(
                                onClick = { onPlayNextEpisode(nextEpisode) },
                                icon = {
                                    CinemaIcon(
                                        CinemaIcons.SkipNext,
                                        contentDescription = stringResource(R.string.player_next_episode),
                                        tone = TextTone.Primary,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        // Info popover: title and synopsis, on demand. A full-screen scrim behind the card closes
        // it on tap. It is the LAST child of the outer Box, so it is on top and takes that tap
        // before the play / pause toggle underneath.
        if (showInfo) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .panel(PanelFill.Scrim)
                        // look-ok: a whole-screen tap catcher over the video
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showInfo = false },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .widthIn(max = MobileDimensions.statsOverlayMaxWidth * 1.5f)
                            .padding(CinemaSpacing.xl)
                            .panel(PanelFill.MediaCard, PanelCorner.Card)
                            .padding(CinemaSpacing.lg),
                ) {
                    Column {
                        BadgedTitle(
                            raw = metadata.title,
                            role = TextRole.Heading,
                            tone = TextTone.Primary,
                        )
                        metadata.description?.let { description ->
                            CinemaText(
                                text = description,
                                modifier = Modifier.padding(top = CinemaSpacing.sm),
                                role = TextRole.Body,
                                tone = TextTone.Primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
