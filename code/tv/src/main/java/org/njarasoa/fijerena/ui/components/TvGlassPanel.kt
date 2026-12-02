package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.glassFill
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.cornerShape
import org.njarasoa.fijerena.ui.theme.CornerRadius
import org.njarasoa.fijerena.ui.theme.TvDimensions

/** The shared GlassPanel with the TV's large corner radius; [overVideo] as for [GlassPanel]. */
@Composable
fun TvGlassPanel(
    modifier: Modifier = Modifier,
    backgroundAlpha: Float = 1f,
    overVideo: Boolean = false,
    content: @Composable () -> Unit,
) {
    GlassPanel(
        modifier = modifier,
        backgroundAlpha = backgroundAlpha,
        panelShape = cornerShape(CornerRadius.large),
        overVideo = overVideo,
        content = content,
    )
}

/**
 * The look of [TvGlassPanel] on this node, without its clip: for a panel whose focused buttons
 * scale and glow past its edge (the detail pages' info panel, [TvDetailHero]).
 */
@Composable
fun Modifier.glassPanelFill(): Modifier {
    val shape = cornerShape(CornerRadius.large)
    return glassFill(shape, CinemaTheme.colors.glass).border(CinemaSpacing.xxxs / 2, CinemaTheme.colors.glassBorder, shape)
}

/**
 * A list pane on glass (the category list): the glass colour (frosted over a backdrop image,
 * [glassFill]) in the chip corner, and an edge that catches the light in its middle.
 */
@Composable
fun Modifier.glassPane(): Modifier {
    val shape = CinemaTheme.shapes.chip
    val edge = CinemaTheme.colors.glassBorder
    val shine = CinemaTheme.colors.textPrimary.copy(alpha = CinemaAlpha.ghost)
    val brush = remember(edge, shine) { Brush.verticalGradient(listOf(edge, shine, edge)) }
    return glassFill(shape, CinemaTheme.colors.glass).border(TvDimensions.borderDefault, brush, shape)
}

/**
 * The text strip of a card on a Home shelf (its title and facts, under the art): frosted glass
 * over a backdrop image ([glassFill]), else the card's own surface colour. The card clips it to
 * its corners, and its focus scale scales the strip with the art.
 */
@Composable
fun Modifier.glassStrip(): Modifier = glassFill(RectangleShape, CinemaTheme.colors.surface)

/**
 * A card on glass over video (the player's stats): the glass colour (video cannot be frosted), a
 * faint accent edge, the card corner.
 */
@Composable
fun Modifier.glassCard(): Modifier {
    val shape = CinemaTheme.shapes.card
    return background(CinemaTheme.colors.glass, shape)
        .border(TvDimensions.borderDefault, CinemaTheme.colors.accent.copy(alpha = CinemaAlpha.scrim), shape)
}
