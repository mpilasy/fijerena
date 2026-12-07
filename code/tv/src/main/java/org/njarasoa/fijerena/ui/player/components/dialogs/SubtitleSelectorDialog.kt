package org.njarasoa.fijerena.ui.player.components.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.njarasoa.fijerena.core.player.domain.subtitleDetail
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.viewmodel.PlaybackViewModel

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
    // Keyed on tracksVersion: a dialog opened before ExoPlayer resolved the tracks would otherwise keep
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
        TvSelectorDialog(
            title = stringResource(R.string.player_select_subtitles),
            emptyText = stringResource(R.string.player_no_subtitles),
            onDismiss = onDismiss,
            options =
                listOf(
                    TvSelectorOption(
                        title = stringResource(R.string.player_subtitles_off),
                        selected = chosen < 0,
                        onSelect = { pick(-1) },
                    ),
                ) +
                    metadata.serverSubtitles.mapIndexed { place, subtitle ->
                        TvSelectorOption(
                            title = subtitle.label,
                            selected = place == chosen,
                            subtitle = subtitle.codec?.uppercase(),
                            onSelect = { pick(place) },
                        )
                    },
        )
        return
    }
    val offOption =
        TvSelectorOption(
            title = stringResource(R.string.player_subtitles_off),
            selected = subtitleTracks.none { it.isSelected },
            onSelect = {
                viewModel.disableSubtitles()
                onDismiss()
            },
        )

    TvSelectorDialog(
        title = stringResource(R.string.player_select_subtitles),
        emptyText = stringResource(R.string.player_no_subtitles),
        onDismiss = onDismiss,
        options =
            listOf(offOption) +
                subtitleTracks.map { track ->
                    TvSelectorOption(
                        title = track.label,
                        selected = track.isSelected,
                        subtitle = subtitleDetail(track),
                        onSelect = {
                            viewModel.selectSubtitleTrack(track.groupIndex, track.trackIndex)
                            onDismiss()
                        },
                    )
                },
    )
}
