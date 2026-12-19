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
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.ui.components.buttons.CinemaPrimaryButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * The Skip chip over the playing video: "Skip Intro", "Skip Credits", "Next Episode" and so on
 * ([kind]), at the top right inside the TV-safe margins: the corner of the "Up next" card, in the
 * same panel and button (the two never show together). The player owns its focus ([focus], moved
 * here as the chip appears and taken back when it leaves) and its keys (see PlayerScreen):
 * [onFocusChanged] reports whether focus is on the chip.
 */
@Composable
fun TvSkipChip(
    kind: SkipChipKind,
    focus: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.tvSafeMarginHorizontal, vertical = Spacing.tvSafeMarginVertical),
        contentAlignment = Alignment.TopEnd,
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
