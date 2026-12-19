package org.njarasoa.fijerena.feature.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.njarasoa.fijerena.core.player.domain.subtitleDetail
import org.njarasoa.fijerena.core.player.model.formatTime
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.currentChapterIndex
import org.njarasoa.fijerena.core.ui.components.nightAudioDescription
import org.njarasoa.fijerena.core.ui.components.rememberNightAudioOn
import org.njarasoa.fijerena.core.ui.components.rememberNightAudioSetter
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaCornerRadius
import org.njarasoa.fijerena.core.ui.viewmodel.PlaybackViewModel
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.CinemaRadioRow
import org.njarasoa.fijerena.ui.components.CinemaSwitchRow
import org.njarasoa.fijerena.ui.components.buttons.CinemaDialogActionButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * Shows a row when it is the selected one. A phone in landscape has less height than some lists,
 * and a selected row below the visible part looks as if the list does not have it.
 */
@Composable
internal fun inViewWhen(selected: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        if (selected) requester.bringIntoView()
    }
    return Modifier.bringIntoViewRequester(requester)
}

@Composable
fun AudioTrackSelectorDialog(
    viewModel: PlaybackViewModel,
    onDismiss: () -> Unit,
) {
    // Keyed on tracksVersion: a dialog opened before ExoPlayer resolved the tracks would freeze on
    // an empty list.
    val tracksVersion by viewModel.tracksVersion.collectAsStateWithLifecycle()
    val audioTracks = remember(tracksVersion) { viewModel.getAudioTracks() }
    val nightAudioOn = rememberNightAudioOn()
    val setNightAudio = rememberNightAudioSetter()

    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        // Only Night Audio to set: nothing to "select".
        title = stringResource(if (audioTracks.size > 1) R.string.player_select_audio else R.string.player_audio),
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                CinemaSwitchRow(
                    checked = nightAudioOn,
                    onCheckedChange = setNightAudio,
                    label = stringResource(R.string.night_audio_title),
                    supportingText = nightAudioDescription(),
                )
                if (audioTracks.isEmpty()) {
                    CinemaText(
                        stringResource(R.string.player_no_audio),
                        role = TextRole.Body,
                        tone = TextTone.Inherit,
                    )
                }
                // Night Audio always shows; the tracks only when there is something to choose.
                if (audioTracks.size > 1) {
                    audioTracks.forEach { track ->
                        CinemaRadioRow(
                            selected = track.isSelected,
                            onClick = {
                                viewModel.selectAudioTrack(track.groupIndex, track.trackIndex)
                                onDismiss()
                            },
                            label = track.label,
                            modifier = inViewWhen(track.isSelected),
                            supportingText = stringResource(R.string.player_audio_format_hint, track.channelCount, track.sampleRate / 1000),
                            labelMaxLines = 2,
                        )
                    }
                }
            }
        },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

/**
 * The Subtitles list. [onServerSubtitle]: picks a subtitle from the server's own list (Jellyfin), used
 * when the stream holds no subtitle track of its own (the server burned one in, or sent none): the
 * caller asks the server for the stream again with it.
 */
@Composable
fun SubtitleSelectorDialog(
    viewModel: PlaybackViewModel,
    onDismiss: () -> Unit,
    onServerSubtitle: ((Int) -> Unit)? = null,
) {
    // Keyed on tracksVersion: a dialog opened before ExoPlayer resolved the tracks would freeze on
    // an empty list.
    val tracksVersion by viewModel.tracksVersion.collectAsStateWithLifecycle()
    val subtitleTracks = remember(tracksVersion) { viewModel.getSubtitleTracks() }
    val metadata by viewModel.currentMetadata.collectAsStateWithLifecycle()
    if (subtitleTracks.isEmpty() && metadata.serverSubtitles.isNotEmpty() && onServerSubtitle != null) {
        val chosen = metadata.serverSubtitleChosen
        // Choosing what is already on does not ask the server again.
        val pick: (Int) -> Unit = { index ->
            if (index != chosen) onServerSubtitle(index)
            onDismiss()
        }
        CinemaAlertDialog(
            onDismissRequest = onDismiss,
            title = stringResource(R.string.player_select_subtitles),
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    CinemaRadioRow(
                        selected = chosen < 0,
                        onClick = { pick(-1) },
                        label = stringResource(R.string.common_off),
                    )
                    metadata.serverSubtitles.forEachIndexed { place, subtitle ->
                        CinemaRadioRow(
                            selected = place == chosen,
                            onClick = { pick(place) },
                            label = subtitle.label,
                            modifier = inViewWhen(place == chosen),
                            supportingText = subtitle.codec?.uppercase(),
                            labelMaxLines = 2,
                        )
                    }
                }
            },
            cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
        )
        return
    }
    val hasActiveSubtitle = subtitleTracks.any { it.isSelected }

    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.player_select_subtitles),
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                CinemaRadioRow(
                    selected = !hasActiveSubtitle,
                    onClick = {
                        viewModel.disableSubtitles()
                        onDismiss()
                    },
                    label = stringResource(R.string.common_off),
                )
                subtitleTracks.forEach { track ->
                    CinemaRadioRow(
                        selected = track.isSelected,
                        onClick = {
                            viewModel.selectSubtitleTrack(track.groupIndex, track.trackIndex)
                            onDismiss()
                        },
                        label = track.label,
                        modifier = inViewWhen(track.isSelected),
                        supportingText = subtitleDetail(track),
                        labelMaxLines = 2,
                    )
                }
            }
        },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

@Composable
fun QualitySelectorDialog(
    viewModel: PlaybackViewModel,
    onDismiss: () -> Unit,
) {
    // Keyed on tracksVersion: a dialog opened before ExoPlayer resolved the tracks would freeze on
    // an empty list.
    val tracksVersion by viewModel.tracksVersion.collectAsStateWithLifecycle()
    val videoQualities = remember(tracksVersion) { viewModel.getVideoQualities() }
    val hasManualSelection = videoQualities.any { it.isSelected }

    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.player_select_quality),
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                CinemaRadioRow(
                    selected = !hasManualSelection,
                    onClick = {
                        viewModel.enableAutoQuality()
                        onDismiss()
                    },
                    label = stringResource(R.string.player_quality_auto),
                    supportingText = stringResource(R.string.player_quality_auto_subtitle),
                )
                videoQualities.forEach { quality ->
                    CinemaRadioRow(
                        selected = quality.isSelected,
                        onClick = {
                            viewModel.selectVideoQuality(quality.groupIndex, quality.trackIndex)
                            onDismiss()
                        },
                        label = quality.label,
                        modifier = inViewWhen(quality.isSelected),
                        supportingText =
                            stringResource(
                                R.string.player_quality_dimensions_format,
                                quality.width,
                                quality.height,
                                quality.frameRate.toInt(),
                            ),
                    )
                }
            }
        },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

/**
 * The chapters list, as on TV: each chapter's title and start time, the one playing at [positionMs]
 * marked, a tap seeks to its start. The list is read once, when the dialog opens.
 */
@Composable
fun ChapterSelectorDialog(
    viewModel: PlaybackViewModel,
    positionMs: Long,
    onDismiss: () -> Unit,
) {
    val chapters = remember { viewModel.getChapters() }
    // Marked once, at the position when the dialog opened: the mark does not jump under a finger.
    val currentIndex = remember { currentChapterIndex(chapters, positionMs) }

    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.player_chapters),
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (chapters.isEmpty()) {
                    CinemaText(
                        stringResource(R.string.player_no_chapters),
                        role = TextRole.Body,
                        tone = TextTone.Inherit,
                    )
                }
                chapters.forEachIndexed { index, chapter ->
                    CinemaRadioRow(
                        selected = index == currentIndex,
                        onClick = {
                            viewModel.seekTo(chapter.startTimeMs)
                            onDismiss()
                        },
                        label = chapter.title,
                        modifier = inViewWhen(index == currentIndex),
                        supportingText = formatTime(chapter.startTimeMs),
                        labelMaxLines = 2,
                    )
                }
            }
        },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}
