package org.njarasoa.fijerena.feature.player.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * ([kind]), at the top right: the corner of the "Up next" card, in the same panel (the two never
 * show together). [belowClock] pushes it under the controls' top bar while they are up.
 */
@Composable
fun MobileSkipChip(
    kind: SkipChipKind,
    belowClock: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(Spacing.md)
                .padding(top = if (belowClock) Spacing.xl else Spacing.none),
        contentAlignment = Alignment.TopEnd,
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
