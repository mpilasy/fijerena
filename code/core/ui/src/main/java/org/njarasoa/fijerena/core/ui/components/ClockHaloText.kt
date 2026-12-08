package org.njarasoa.fijerena.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shadow
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme

/** Blur of the halo behind [ClockHaloText], in px. */
private const val CLOCK_HALO_BLUR = 8f

/** How many halos [ClockHaloText] draws under its text. */
private const val CLOCK_HALO_LAYERS = 3

/**
 * [text] with a soft halo in the theme's background colour, for a clock with no panel behind it.
 * One halo is too faint on white art: the same text drawn again darkens it. Shared by the TV and
 * the phone clock.
 */
@Composable
fun ClockHaloText(
    text: String,
    role: TextRole,
    tone: TextTone,
) {
    val haloColor = CinemaTheme.colors.background
    val style = textStyleOf(role)
    val haloStyle =
        remember(style, haloColor) {
            style.copy(shadow = Shadow(color = haloColor.copy(alpha = CinemaAlpha.textHigh), blurRadius = CLOCK_HALO_BLUR))
        }
    val color = colorOf(tone)
    Box {
        repeat(CLOCK_HALO_LAYERS) {
            // look-ok: CinemaText has no shadow; the halo is the clock's backing
            Text(text = text, style = haloStyle, color = color)
        }
    }
}
