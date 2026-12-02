package org.njarasoa.fijerena.core.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import org.njarasoa.fijerena.core.ui.theme.CinemaCornerRadius
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.cornerShape

/**
 * Frosted glass surface: the theme's glass colour over a blurred view of the backdrop behind the
 * panel ([glassFill]; the method depends on the device, see [GlassFrostMode]), with the theme's
 * glass edge. Over a backdrop without an image the panel shows the glass colour only.
 *
 * [overVideo]: the panel is over a playing video (player controls, Up Next, the channel toast).
 * Video cannot be frosted, so the panel keeps the glass colour. [backgroundAlpha] makes the glass
 * colour lighter.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    backgroundAlpha: Float = 1f,
    panelShape: Shape = cornerShape(CinemaCornerRadius.large),
    overVideo: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = CinemaTheme.colors
    val shape = panelShape
    val bg =
        remember(palette.glass, backgroundAlpha) {
            if (backgroundAlpha < 1f) {
                palette.glass.copy(alpha = palette.glass.alpha * backgroundAlpha)
            } else {
                palette.glass
            }
        }

    Box(
        modifier =
            modifier
                .clip(shape)
                .glassFill(shape, bg, if (overVideo) GlassOver.Video else GlassOver.Backdrop)
                .border(
                    width = CinemaSpacing.xxxs / 2,
                    color = palette.glassBorder,
                    shape = shape,
                ),
    ) {
        content()
    }
}
