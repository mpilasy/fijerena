package org.njarasoa.fijerena.core.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.model.StreamMethod
import org.njarasoa.fijerena.core.ui.R

/** The Stats overlay text of a [StreamMethod]: "Transcode (VideoRangeTypeNotSupported)". */
@Composable
fun streamMethodText(method: StreamMethod): String {
    val name =
        stringResource(
            when (method.kind) {
                StreamMethod.Kind.DIRECT_PLAY -> R.string.player_stats_method_direct_play
                StreamMethod.Kind.DIRECT_STREAM -> R.string.player_stats_method_direct_stream
                StreamMethod.Kind.TRANSCODE -> R.string.player_stats_method_transcode
            },
        )
    return method.reasons?.let { stringResource(R.string.player_stats_method_reasons_format, name, it) } ?: name
}
