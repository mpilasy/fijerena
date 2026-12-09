package org.njarasoa.fijerena.feature.player.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.xtream.StreamUrlMask
import org.njarasoa.fijerena.core.network.xtream.XtreamLoginPicker
import org.njarasoa.fijerena.core.player.audio.audioOutputLabel
import org.njarasoa.fijerena.core.player.audio.nightAudioGainLabel
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.model.SlowConnection
import org.njarasoa.fijerena.core.player.model.SubtitleStatInfo
import org.njarasoa.fijerena.core.player.model.decoderLabel
import org.njarasoa.fijerena.core.player.model.durationStat
import org.njarasoa.fijerena.core.player.model.formatBitrate
import org.njarasoa.fijerena.core.player.model.formatTime
import org.njarasoa.fijerena.core.player.model.streamMethod
import org.njarasoa.fijerena.core.player.model.subtitleStat
import org.njarasoa.fijerena.core.player.model.subtitleStatInfo
import org.njarasoa.fijerena.core.player.model.videoRangeLabel
import org.njarasoa.fijerena.core.player.network.StreamConnection
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.GroupHeading
import org.njarasoa.fijerena.core.ui.components.SourceBadge
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.rememberConnectionLabel
import org.njarasoa.fijerena.core.ui.components.subtitleFlagsText
import org.njarasoa.fijerena.core.ui.history.LocalSourceShortNames
import org.njarasoa.fijerena.core.ui.performance.AppPerformanceMonitor
import org.njarasoa.fijerena.core.ui.player.streamMethodText
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaAnimation
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.ui.components.buttons.IconAction
import org.njarasoa.fijerena.ui.theme.CinemaBackground
import org.njarasoa.fijerena.ui.theme.CinemaError
import org.njarasoa.fijerena.ui.theme.CinemaSuccess
import org.njarasoa.fijerena.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.ui.theme.CinemaWarning
import org.njarasoa.fijerena.ui.theme.MobileDimensions
import org.njarasoa.fijerena.ui.theme.Spacing

@Composable
fun MobileStatsOverlay(
    metadata: PlayerMetadata,
    onClose: () -> Unit,
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val naText = stringResource(R.string.player_stats_na)
    // Read in composition: the stats loop below runs outside it and formats the value per tick.
    val measuredFpsFormat = stringResource(R.string.player_stats_measured_fps)
    val connection = rememberConnectionLabel()
    val unknownText = stringResource(R.string.player_error_unknown)
    val monoText = stringResource(R.string.audio_channel_mono)
    val stereoText = stringResource(R.string.audio_channel_stereo)
    val channels51Text = stringResource(R.string.audio_channel_5_1)
    val channels71Text = stringResource(R.string.audio_channel_7_1)
    val pcmOutputText = stringResource(R.string.player_stats_output_pcm)
    val passthroughOutputFormat = stringResource(R.string.player_stats_output_passthrough_format)
    val liveTypeText = stringResource(R.string.player_stream_type_live)
    val vodTypeText = stringResource(R.string.player_stream_type_vod)
    val healthyText = stringResource(R.string.player_stats_health_healthy)
    val degradedFormat = stringResource(R.string.player_stats_health_degraded_format)
    val unstableFormat = stringResource(R.string.player_stats_health_unstable_format)

    var videoCodec by remember { mutableStateOf(naText) }
    var videoResolution by remember { mutableStateOf(naText) }
    var videoFrameRate by remember { mutableStateOf(naText) }
    var videoBitrate by remember { mutableStateOf(naText) }

    var audioCodec by remember { mutableStateOf(naText) }
    var audioSampleRate by remember { mutableStateOf(naText) }
    var audioChannels by remember { mutableStateOf(naText) }
    var audioBitrate by remember { mutableStateOf(naText) }
    var audioOutput by remember { mutableStateOf(naText) }
    var videoDecoder by remember { mutableStateOf<String?>(null) }
    var videoRange by remember { mutableStateOf<String?>(null) }
    var subtitle by remember { mutableStateOf(naText) }
    var subtitleInfo by remember { mutableStateOf<SubtitleStatInfo?>(null) }
    val subtitleOffText = stringResource(R.string.player_subtitles_off)
    var audioDecoder by remember { mutableStateOf<String?>(null) }
    val hardwareFormat = stringResource(R.string.player_stats_decoder_hardware_format)
    val softwareFormat = stringResource(R.string.player_stats_decoder_software_format)
    var nightAudioGain by remember { mutableStateOf<String?>(null) }

    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var bufferedPosition by remember { mutableStateOf(0L) }
    var droppedFrames by remember { mutableStateOf(0L) }
    var networkSpeed by remember { mutableStateOf(naText) }
    var bufferHealth by remember { mutableStateOf(0) }

    val serviceTotalFrames by StreamingPlaybackService.getInstance()?.totalFrames?.collectAsStateWithLifecycle(0L)
        ?: remember { mutableStateOf(0L) }

    val serviceRetryCount by StreamingPlaybackService.getInstance()?.streamRetryCount?.collectAsStateWithLifecycle(0)
        ?: remember { mutableStateOf(0) }
    val serviceRebufferCount by StreamingPlaybackService.getInstance()?.rebufferCount?.collectAsStateWithLifecycle(0)
        ?: remember { mutableStateOf(0) }
    // Set while playback rebuffers because the connection can't supply the stream (the slow-connection banner).
    val serviceSlowConnection by StreamingPlaybackService.getInstance()?.slowConnection?.collectAsStateWithLifecycle(null)
        ?: remember { mutableStateOf<SlowConnection?>(null) }
    val serviceRebufferTimeMs by StreamingPlaybackService.getInstance()?.totalRebufferTimeMs?.collectAsStateWithLifecycle(0L)
        ?: remember { mutableStateOf(0L) }
    val serviceBandwidth by StreamingPlaybackService.getInstance()?.bandwidthEstimate?.collectAsStateWithLifecycle(0L)
        ?: remember { mutableStateOf(0L) }
    val serviceQualitySwitches by StreamingPlaybackService.getInstance()?.qualitySwitchCount?.collectAsStateWithLifecycle(0)
        ?: remember { mutableStateOf(0) }
    val serviceMeasuredDroppedFps by StreamingPlaybackService.getInstance()?.measuredDroppedFps?.collectAsStateWithLifecycle(0f)
        ?: remember { mutableStateOf(0f) }
    val streamHealthState by StreamingPlaybackService.getInstance()?.streamHealthState?.collectAsStateWithLifecycle(
        org.njarasoa.fijerena.core.player.network
            .StreamHealthState(),
    )
        ?: remember {
            mutableStateOf(
                org.njarasoa.fijerena.core.player.network
                    .StreamHealthState(),
            )
        }
    val serviceRecentDropRate by StreamingPlaybackService.getInstance()?.recentDropRate?.collectAsStateWithLifecycle(0f)
        ?: remember { mutableStateOf(0f) }
    var streamElapsed by remember { mutableStateOf("0:00") }

    // Process-side health. ExoPlayer's counters cannot see the app starving itself (a GC storm, a
    // heavy background job).
    var heap by remember { mutableStateOf(AppPerformanceMonitor.heapSnapshot()) }
    var uiFramesSkipped by remember { mutableLongStateOf(0L) }
    val jankMonitor = remember { AppPerformanceMonitor.JankMonitor() }
    DisposableEffect(Unit) {
        jankMonitor.start()
        onDispose { jankMonitor.stop() }
    }

    LaunchedEffect(Unit) {
        // Kept across ticks, so an unchanged Tracks instance skips the O(N) group / track scan.
        var lastTracks: androidx.media3.common.Tracks? = null
        var selectedVideoFormat: androidx.media3.common.Format? = null
        var currentVideoBitrate = 0
        var currentAudioBitrate = 0

        while (true) {
            // The service of now at each tick: a new service instance must not leave the states
            // collected at the first composition on the old one.
            val service = StreamingPlaybackService.getInstance()
            if (service != null) {
                val newOutput =
                    service.audioOutputEncoding.value?.let { audioOutputLabel(it, pcmOutputText, passthroughOutputFormat) } ?: naText
                if (newOutput != audioOutput) audioOutput = newOutput
                val newSubtitle =
                    subtitleStat(
                        service.getSubtitleTracks(),
                        metadata.serverSubtitles,
                        metadata.serverSubtitleChosen,
                        subtitleOffText,
                        naText,
                    )
                if (newSubtitle != subtitle) subtitle = newSubtitle
                val newSubtitleInfo =
                    subtitleStatInfo(service.getSubtitleTracks(), metadata.serverSubtitles, metadata.serverSubtitleChosen)
                if (newSubtitleInfo != subtitleInfo) subtitleInfo = newSubtitleInfo
                val newVideoDecoder = service.videoDecoder.value?.let { decoderLabel(it, hardwareFormat, softwareFormat) }
                if (newVideoDecoder != videoDecoder) videoDecoder = newVideoDecoder
                val newAudioDecoder = service.audioDecoder.value?.let { decoderLabel(it, hardwareFormat, softwareFormat) }
                if (newAudioDecoder != audioDecoder) audioDecoder = newAudioDecoder
                val newGain = service.nightAudioGainDb()?.let(::nightAudioGainLabel)
                if (newGain != nightAudioGain) nightAudioGain = newGain
            }
            service?.getPlayer()?.let { p ->
                bufferedPosition = p.bufferedPosition

                val newDroppedFrames = service.droppedFrames.value
                if (newDroppedFrames != droppedFrames) droppedFrames = newDroppedFrames

                val currentPos = p.currentPosition
                position = currentPos
                duration = p.duration
                val buffered = p.bufferedPosition
                val newBufferHealth =
                    if (buffered > currentPos) {
                        ((buffered - currentPos) / 1000).toInt().coerceIn(0, 100)
                    } else {
                        0
                    }
                if (newBufferHealth != bufferHealth) bufferHealth = newBufferHealth

                if (videoResolution == naText || videoResolution == "0 x 0") {
                    val size = p.videoSize
                    if (size.width > 0 && size.height > 0) {
                        videoResolution = "${size.width} x ${size.height}"
                    }
                }

                val tracks = p.currentTracks
                if (tracks !== lastTracks) {
                    lastTracks = tracks
                    selectedVideoFormat = null
                    if (videoRange != null) videoRange = null
                    currentVideoBitrate = 0
                    currentAudioBitrate = 0

                    for (i in 0 until tracks.groups.size) {
                        val group = tracks.groups[i]
                        if (group.isSelected) {
                            for (j in 0 until group.length) {
                                if (group.isTrackSelected(j)) {
                                    val format = group.getTrackFormat(j)
                                    if (group.type == androidx.media3.common.C.TRACK_TYPE_VIDEO) {
                                        selectedVideoFormat = format
                                        val newRange = videoRangeLabel(format)
                                        if (newRange != videoRange) videoRange = newRange
                                        val newCodec = format.sampleMimeType?.substringAfter("/")?.uppercase() ?: unknownText
                                        if (newCodec != videoCodec) videoCodec = newCodec
                                        val newResolution = "${format.width} x ${format.height}"
                                        if (newResolution != videoResolution) videoResolution = newResolution

                                        currentVideoBitrate = format.bitrate
                                        val newVideoBitrate =
                                            if (currentVideoBitrate >
                                                0
                                            ) {
                                                formatBitrate(currentVideoBitrate)
                                            } else {
                                                unknownText
                                            }
                                        if (newVideoBitrate != videoBitrate) videoBitrate = newVideoBitrate
                                    }
                                    if (group.type == androidx.media3.common.C.TRACK_TYPE_AUDIO) {
                                        val newAudioCodec = format.sampleMimeType?.substringAfter("/")?.uppercase() ?: unknownText
                                        if (newAudioCodec != audioCodec) audioCodec = newAudioCodec
                                        val newSampleRate = if (format.sampleRate > 0) "${format.sampleRate / 1000}kHz" else naText
                                        if (newSampleRate != audioSampleRate) audioSampleRate = newSampleRate
                                        val newChannels =
                                            if (format.channelCount > 0) {
                                                when (format.channelCount) {
                                                    1 -> monoText
                                                    2 -> stereoText
                                                    6 -> channels51Text
                                                    8 -> channels71Text
                                                    else -> "${format.channelCount}ch"
                                                }
                                            } else {
                                                naText
                                            }
                                        if (newChannels != audioChannels) audioChannels = newChannels

                                        currentAudioBitrate = format.bitrate
                                        val newAudioBitrate =
                                            if (currentAudioBitrate >
                                                0
                                            ) {
                                                formatBitrate(currentAudioBitrate)
                                            } else {
                                                unknownText
                                            }
                                        if (newAudioBitrate != audioBitrate) audioBitrate = newAudioBitrate
                                    }
                                    break // Found the selected track in this group
                                }
                            }
                        }
                    }
                }

                // The frame rate also depends on the measured-fps signal (the fallback for
                // containers without a static rate), so it is computed every tick, not only when
                // tracks change.
                val fmt = selectedVideoFormat
                val mFps = service.measuredFps.value
                val newFrameRate =
                    if (fmt != null && fmt.frameRate > 0) {
                        "${fmt.frameRate.toInt()} fps"
                    } else if (mFps > 0) {
                        String.format(measuredFpsFormat, String.format(java.util.Locale.US, "%.1f", mFps))
                    } else {
                        naText
                    }
                if (newFrameRate != videoFrameRate) videoFrameRate = newFrameRate

                // What arrives now (the last 10 s), as under "Buffering…". Not Media3's bandwidth estimate
                // (the Bandwidth row): it only updates when a transfer ends, so it stayed above the stream
                // while the stream starved. No bitrate is guessed from it either.
                val receiving = service.receivingBps()
                val newNetworkSpeed = if (receiving > 0) formatBitrate(receiving.toInt()) else naText
                if (newNetworkSpeed != networkSpeed) networkSpeed = newNetworkSpeed
            }

            heap = AppPerformanceMonitor.heapSnapshot()
            uiFramesSkipped = jankMonitor.skippedFrames

            val startTime = service?.streamStartTimeMs?.value ?: 0L
            if (startTime > 0L) {
                val elapsedSec = (android.os.SystemClock.elapsedRealtime() - startTime) / 1000
                val hours = elapsedSec / 3600
                val minutes = (elapsedSec % 3600) / 60
                val seconds = elapsedSec % 60
                streamElapsed =
                    if (hours > 0) {
                        String.format("%d:%02d:%02d", hours, minutes, seconds)
                    } else {
                        String.format("%d:%02d", minutes, seconds)
                    }
            }

            delay(CinemaAnimation.statsUpdateMs)
        }
    }

    // The position and the duration above are polled live, not read off the playback state:
    // PlaybackState.Playing.position is a snapshot from the last ExoPlayer state transition, so in
    // smooth playback it never changes, and a buffering film has no duration in its state.
    val totalFrames = serviceTotalFrames
    val dropRate = if (totalFrames > 0) (droppedFrames.toFloat() / totalFrames * 100) else 0f
    val dropColor =
        when {
            dropRate < 0.5f -> TextTone.Success
            dropRate < 2.0f -> TextTone.Warning
            else -> TextTone.Danger
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize(),
        // Not focusable, no background scrim: gestures pass to the stream underneath.
    ) {
        GlassPanel(
            overVideo = true,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(CinemaSpacing.md)
                    .widthIn(max = MobileDimensions.statsOverlayMaxWidth),
        ) {
            Column(
                modifier =
                    Modifier
                        .padding(CinemaSpacing.md)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(CinemaSpacing.xxs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CinemaText(
                        text = stringResource(R.string.player_stats_title),
                        role = TextRole.Heading,
                        tone = TextTone.Primary,
                        emphasis = true,
                    )
                    IconAction(
                        onClick = onClose,
                        icon = CinemaIcons.Close,
                        label = stringResource(R.string.common_close),
                        buttonSize = MobileDimensions.iconLarge,
                        tone = TextTone.Primary,
                        iconModifier = Modifier.size(MobileDimensions.iconSmall),
                    )
                }

                // The provider's names as sent: everywhere else they are shown cleaned (the tag as a
                // badge, an episode's own name only).
                StatNameRow(stringResource(R.string.player_stats_raw_name), metadata.title)
                metadata.showTitle?.let { StatNameRow(stringResource(R.string.player_stats_raw_series), it) }
                // The source the stream plays from, with its badge short name when that differs.
                metadata.sourceName?.let { name ->
                    StatSourceRow(stringResource(R.string.player_stats_source), name)
                }
                // Shared logins: which of the source's logins this stream plays on.
                XtreamLoginPicker.describe(metadata.streamUrl)?.let { (n, of) ->
                    StatNameRow(stringResource(R.string.player_stats_login), stringResource(R.string.player_stats_login_format, n, of))
                }

                StatNameRow(stringResource(R.string.player_stats_subtitles), subtitle)

                SectionHeader(stringResource(R.string.player_stats_video))
                StatRow(stringResource(R.string.player_stats_codec), videoCodec)
                StatRow(stringResource(R.string.player_stats_range), videoRange ?: naText)
                streamMethod(metadata.streamUrl)?.let { StatRow(stringResource(R.string.player_stats_method), streamMethodText(it)) }
                videoDecoder?.let { StatRow(stringResource(R.string.player_stats_decoder), it) }
                StatRow(stringResource(R.string.player_stats_resolution), videoResolution)
                StatRow(stringResource(R.string.player_stats_frame_rate), videoFrameRate)
                StatRow(stringResource(R.string.player_stats_bitrate), videoBitrate)

                SectionHeader(stringResource(R.string.player_stats_audio))
                StatRow(stringResource(R.string.player_stats_codec), audioCodec)
                audioDecoder?.let { StatRow(stringResource(R.string.player_stats_decoder), it) }
                StatRow(stringResource(R.string.player_stats_sample_rate), audioSampleRate)
                StatRow(stringResource(R.string.player_stats_channels), audioChannels)
                StatRow(stringResource(R.string.player_stats_bitrate), audioBitrate)
                StatRow(stringResource(R.string.player_stats_output), audioOutput)
                nightAudioGain?.let { StatRow(stringResource(R.string.night_audio_title), it) }

                SectionHeader(stringResource(R.string.player_stats_network))
                StatRow(stringResource(R.string.device_info_connection), connection?.let { stringResource(it) } ?: naText)
                StatRow(stringResource(R.string.player_stats_speed), networkSpeed)
                val bwEstimate = serviceBandwidth
                StatRow(stringResource(R.string.player_stats_bandwidth), if (bwEstimate > 0) formatBitrate(bwEstimate.toInt()) else naText)
                // Whether the connection keeps up with this stream: No while the slow-connection rule holds.
                val keepingUp = serviceSlowConnection == null
                StatRowColored(
                    stringResource(R.string.player_stats_keeping_up),
                    stringResource(if (keepingUp) R.string.device_info_yes else R.string.device_info_no),
                    if (keepingUp) TextTone.Success else TextTone.Danger,
                )
                // One line: the seconds ahead, then the position they reach ("41s (to 1:00)").
                StatRow(
                    stringResource(R.string.player_stats_buffer),
                    stringResource(
                        R.string.player_stats_buffer_value_format,
                        stringResource(R.string.player_stats_seconds_unit, bufferHealth),
                        formatTime(bufferedPosition),
                    ),
                )
                val rebuffers = serviceRebufferCount
                val rebufferTimeMs = serviceRebufferTimeMs
                val rebufferColor =
                    when {
                        rebuffers == 0 -> TextTone.Success
                        rebuffers <= 3 -> TextTone.Warning
                        else -> TextTone.Danger
                    }
                StatRowColored(stringResource(R.string.player_stats_rebuffers), "$rebuffers", rebufferColor)
                if (rebufferTimeMs > 0) {
                    StatRowColored(
                        stringResource(R.string.player_stats_rebuf_time),
                        "${rebufferTimeMs / 1000}.${(rebufferTimeMs % 1000) / 100}s",
                        rebufferColor,
                    )
                }
                val qSwitches = serviceQualitySwitches
                if (qSwitches > 0) {
                    StatRow(stringResource(R.string.player_stats_abr_switches), "$qSwitches")
                }

                SectionHeader(stringResource(R.string.player_stats_playback))
                StatRow(stringResource(R.string.player_stats_position), formatTime(position))
                StatRow(stringResource(R.string.player_stats_duration), durationStat(duration, metadata.isLive, liveTypeText, naText))

                SectionHeader(stringResource(R.string.player_stats_performance))
                StatRowColored(stringResource(R.string.player_stats_dropped), "$droppedFrames / $totalFrames", dropColor)
                if (totalFrames > 0) {
                    StatRowColored(
                        stringResource(R.string.player_stats_drop_rate),
                        String.format(java.util.Locale.US, "%.2f%%", dropRate),
                        dropColor,
                    )
                }

                // Short-window rate: the cumulative one above averages a bad burst away against a
                // long clean run.
                val recentDropRate = serviceRecentDropRate
                val recentDropColor =
                    when {
                        recentDropRate < 0.5f -> TextTone.Success
                        recentDropRate < 2.0f -> TextTone.Warning
                        else -> TextTone.Danger
                    }
                StatRowColored(
                    stringResource(R.string.player_stats_drop_rate_recent),
                    String.format(java.util.Locale.US, "%.2f%%", recentDropRate),
                    recentDropColor,
                )

                val currentDropFps = serviceMeasuredDroppedFps
                if (currentDropFps > 0f) {
                    val currentDropColor =
                        when {
                            currentDropFps < 1.0f -> TextTone.Success
                            currentDropFps < 10.0f -> TextTone.Warning
                            else -> TextTone.Danger
                        }
                    StatRowColored(
                        stringResource(R.string.player_stats_drop_rate_per_sec),
                        String.format(java.util.Locale.US, "%.1f fps", currentDropFps),
                        currentDropColor,
                    )
                }

                SectionHeader(stringResource(R.string.player_stats_app))
                val heapColor =
                    when {
                        heap.usedPercent < 60 -> TextTone.Success
                        heap.usedPercent < 85 -> TextTone.Warning
                        else -> TextTone.Danger
                    }
                StatRowColored(
                    stringResource(R.string.player_stats_heap),
                    stringResource(R.string.player_stats_heap_format, heap.usedMb, heap.maxMb, heap.usedPercent),
                    heapColor,
                )
                StatRow(
                    stringResource(R.string.player_stats_gc),
                    stringResource(R.string.player_stats_gc_format, heap.gcCount, heap.gcTimeMs),
                )
                StatRowColored(
                    stringResource(R.string.player_stats_ui_skipped),
                    "$uiFramesSkipped",
                    if (uiFramesSkipped == 0L) TextTone.Success else TextTone.Warning,
                )

                SectionHeader(stringResource(R.string.player_stats_stream))
                StatRow(stringResource(R.string.player_stats_type), if (metadata.isLive) liveTypeText else vodTypeText)
                StatRow(stringResource(R.string.player_stats_retries), "$serviceRetryCount")

                if (metadata.isLive) {
                    val health = streamHealthState
                    val healthText =
                        when {
                            health.isDegraded -> String.format(degradedFormat, health.degradedAttempts)
                            !health.isHealthy -> String.format(unstableFormat, health.recycleAttempts)
                            else -> healthyText
                        }
                    val healthColor =
                        when {
                            health.isDegraded -> TextTone.Danger
                            !health.isHealthy -> TextTone.Warning
                            else -> TextTone.Success
                        }
                    StatRowColored(stringResource(R.string.player_stats_stream_health), healthText, healthColor)
                }

                StatRow(stringResource(R.string.player_stats_uptime), streamElapsed)
                // An Admin sees the stream address as the player opens it, login hidden (as Product X), and the
                // address it connects to after the redirects; others see the end of the address.
                val context = androidx.compose.ui.platform.LocalContext.current
                val admin = remember { AppSettings(context).isAdmin }
                if (admin) {
                    StatNameRow(stringResource(R.string.player_stats_url), StreamUrlMask.of(metadata.streamUrl))
                    val connectedTo by StreamConnection.last.collectAsStateWithLifecycle()
                    connectedTo?.let { StatNameRow(stringResource(R.string.player_stats_connected_to), it) }
                } else {
                    StatRow(stringResource(R.string.player_stats_url), metadata.streamUrl.substringAfterLast("/").take(25))
                }

                SectionHeader(stringResource(R.string.player_stats_device))
                StatRow(stringResource(R.string.player_stats_model), android.os.Build.MODEL)
                StatRow(stringResource(R.string.player_stats_api), "${android.os.Build.VERSION.SDK_INT}")

                // Everything known about the selected subtitle, a section of its own at the bottom.
                subtitleInfo?.let { info ->
                    SectionHeader(stringResource(R.string.player_stats_subtitle))
                    StatNameRow(stringResource(R.string.player_stats_subtitle_label), info.label)
                    info.language?.let { StatNameRow(stringResource(R.string.player_stats_subtitle_language), it) }
                    info.format?.let { StatNameRow(stringResource(R.string.player_stats_subtitle_format), it) }
                    info.flags?.let { StatNameRow(stringResource(R.string.player_stats_subtitle_flags), subtitleFlagsText(it)) }
                }

                val caps =
                    androidx.compose.ui.platform.LocalContext.current.let { context ->
                        remember {
                            org.njarasoa.fijerena.core.player.device.DeviceDetector
                                .detect(context)
                        }
                    }
                CinemaText(
                    text =
                        stringResource(
                            R.string.player_stats_build_format,
                            org.njarasoa.fijerena.BuildConfig.BUILD_TIME,
                            org.njarasoa.fijerena.BuildConfig.GIT_HASH,
                        ),
                    modifier = Modifier.padding(top = Spacing.sm),
                    role = TextRole.Caption,
                    tone = TextTone.Disabled,
                )

                CinemaText(
                    text = stringResource(R.string.player_error_type_label) + caps.deviceType,
                    role = TextRole.Caption,
                    tone = TextTone.Disabled,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    GroupHeading(title, modifier = Modifier.padding(top = Spacing.xxs + Spacing.xxxs))
}

/** A label and a long value (a provider's raw name): the label keeps its width, the value wraps to two lines. */

/** The source as its badge (the short name), then the whole name when the badge shows another. */
@Composable
private fun StatSourceRow(
    label: String,
    name: String,
) {
    val short = LocalSourceShortNames.current.byName[name]?.takeIf { it != name }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
    ) {
        CinemaText(text = label, role = TextRole.BodySmall, tone = TextTone.Secondary)
        Spacer(modifier = Modifier.weight(1f))
        short?.let {
            CinemaText(
                text = name,
                role = TextRole.BodySmall,
                tone = TextTone.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        SourceBadge(name)
    }
}

@Composable
private fun StatNameRow(
    label: String,
    value: String,
    maxLines: Int = 2,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
    ) {
        CinemaText(
            text = label,
            role = TextRole.BodySmall,
            tone = TextTone.Secondary,
        )
        CinemaText(
            text = value,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            role = TextRole.BodySmall,
            tone = TextTone.Primary,
        )
    }
}

@Composable
private fun StatRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        // A gap, and the value takes the rest and wraps: a long value never touches its label.
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
    ) {
        CinemaText(
            text = label,
            role = TextRole.BodySmall,
            tone = TextTone.Secondary,
        )
        CinemaText(
            text = value,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            role = TextRole.BodySmall,
            tone = TextTone.Primary,
        )
    }
}

@Composable
private fun StatRowColored(
    label: String,
    value: String,
    valueTone: TextTone,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        // A gap, and the value takes the rest and wraps: a long value never touches its label.
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
    ) {
        CinemaText(
            text = label,
            role = TextRole.BodySmall,
            tone = TextTone.Secondary,
        )
        CinemaText(
            text = value,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            role = TextRole.BodySmall,
            tone = valueTone,
        )
    }
}
