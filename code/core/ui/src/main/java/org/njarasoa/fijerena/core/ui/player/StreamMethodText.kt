package org.njarasoa.fijerena.core.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.model.StreamMethod
import org.njarasoa.fijerena.core.ui.R
import java.util.Locale

/**
 * The Stats overlay text of a [StreamMethod]: "Transcode, limit 12 Mbps (ContainerBitrateExceedsLimit)".
 * The limit comes before the reasons, so a cut line still shows it.
 */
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
    val withLimit =
        method.limitBitsPerSecond?.let { stringResource(R.string.player_stats_method_limit_format, name, limitMbps(it)) } ?: name
    return method.reasons?.let { stringResource(R.string.player_stats_method_reasons_format, withLimit, it) } ?: withLimit
}

/** "15 Mbps", or "2.5 Mbps" below 10 Mbps. */
internal fun limitMbps(bitsPerSecond: Long): String {
    val mbps = bitsPerSecond / 1_000_000.0
    val format = if (mbps < 10) "%.1f Mbps" else "%.0f Mbps"
    return String.format(Locale.US, format, mbps)
}
