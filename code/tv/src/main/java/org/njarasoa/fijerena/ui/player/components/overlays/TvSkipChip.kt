package org.njarasoa.fijerena.ui.player.components.overlays

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.ui.components.buttons.CinemaPrimaryButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * The Skip chip over the playing video: "Skip Intro", "Skip Credits", "Next Episode" and so on
 * ([kind]), at the bottom right inside the TV-safe margins. [liftPx] raises it above the
 * controls' title and timeline banner while that shows. The player owns its focus ([focus], moved
 * here as the chip appears and taken back when it leaves) and its keys (see PlayerScreen):
 * [onFocusChanged] reports whether focus is on the chip.
 */
@Composable
fun TvSkipChip(
    kind: SkipChipKind,
    liftPx: Int,
    focus: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(
                    start = Spacing.tvSafeMarginHorizontal,
                    end = Spacing.tvSafeMarginHorizontal,
                    top = Spacing.tvSafeMarginVertical,
                    bottom = Spacing.tvSafeMarginVertical + with(LocalDensity.current) { liftPx.toDp() },
                ),
        contentAlignment = Alignment.BottomEnd,
    ) {
        GlassPanel(
            overVideo = true,
            modifier = Modifier.onFocusChanged { onFocusChanged(it.hasFocus) },
            backgroundAlpha = CinemaAlpha.scrim,
        ) {
            Box(modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
                CinemaPrimaryButton(
                    onClick = onClick,
                    text = stringResource(kind.labelRes),
                    modifier = Modifier.focusRequester(focus),
                )
            }
        }
    }
}
