package org.njarasoa.fijerena.feature.player.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.ui.components.buttons.CinemaTextButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * The Skip chip over the playing video: "Skip Intro", "Skip Credits", "Next Episode" and so on
 * ([kind]), at the bottom right. [liftPx] raises it above the controls' bottom panel while that
 * shows, so that it never sits under the seek bar.
 */
@Composable
fun MobileSkipChip(
    kind: SkipChipKind,
    liftPx: Int,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(Spacing.md)
                .padding(bottom = with(LocalDensity.current) { liftPx.toDp() }),
        contentAlignment = Alignment.BottomEnd,
    ) {
        GlassPanel(overVideo = true, backgroundAlpha = CinemaAlpha.scrim) {
            CinemaTextButton(onClick = onClick) {
                CinemaText(
                    text = stringResource(kind.labelRes),
                    role = TextRole.Label,
                    tone = TextTone.Inherit,
                )
            }
        }
    }
}
