package org.njarasoa.fijerena.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The frosted glass values, in one place (`GlassFrost` in the components uses them).
 *
 * A glass surface shows a blurred view of what is behind it, under the theme's glass colour
 * ([CinemaColorRoles.glass]) and edge ([CinemaColorRoles.glassBorder]). Two methods:
 * - Live blur (phone, Android 12+): the GPU blurs what is behind the surface on each frame, also a
 *   list that scrolls under it. [liveBlurRadius].
 * - Still image (phone Android 9 to 11, TV on every version): when the backdrop image changes, a
 *   small copy of it is blurred once on the CPU ([STILL_WIDTH_PX], [STILL_CONTRAST],
 *   [STILL_BLUR_RADIUS_PX]). Each surface draws the part of that copy that is under it.
 */
object CinemaGlass {
    /** The blur radius of the live blur. */
    val liveBlurRadius: Dp = 24.dp

    /** The width of the still image's copy, in pixels. Its height follows the backdrop's shape. */
    const val STILL_WIDTH_PX = 400

    /**
     * How much contrast the still image keeps: each colour moves this far from mid-grey, so a very
     * light or very dark poster does not make the text on the glass hard to read.
     */
    const val STILL_CONTRAST = 0.82f

    /** The blur radius of the still image, in pixels of its small copy (about 115 px on a 1080p screen). */
    const val STILL_BLUR_RADIUS_PX = 24

    /**
     * How long the backdrop must stay the same before its still image is made again: on TV, focus
     * that moves along a row changes the backdrop at each step.
     */
    const val STILL_DEBOUNCE_MS = 300L

    /**
     * The fill of a frosted surface: [fill], but never less see-through than the theme's glass
     * colour [glass]. An opaque sheet becomes as see-through as a glass panel, so the frost shows;
     * a glass panel keeps its own fill. Text on it keeps 4.5:1 (FrostTintContrastTest).
     */
    fun frostTint(
        fill: Color,
        glass: Color,
    ): Color = if (fill.alpha <= glass.alpha) fill else fill.copy(alpha = glass.alpha)

    /**
     * The most opaque the tint over the still image may be, so the poster's colours show. The
     * panels make the image's colours stronger ([STILL_SATURATION]) and dim it ([STILL_DIM_DARK],
     * [STILL_DIM_LIGHT]), so the theme's main and secondary text keep 4.5:1 over its lightest and
     * darkest colours in every theme. FrostTintContrastTest checks it.
     */
    const val STILL_FROST_ALPHA = 0.6f

    /**
     * How much stronger a panel makes the still image's colours (the blur and the lowered contrast
     * make them dull); each pixel keeps its lightness. The backdrop's own wash keeps the image as it
     * is.
     */
    const val STILL_SATURATION = 2.2f

    /**
     * How much of its lightness the still image keeps under a panel in a dark theme, after the
     * saturation: each colour channel is scaled towards black by this much (a grey 232 becomes
     * 104). Graphite sets it. The backdrop's own wash keeps the image as it is.
     */
    const val STILL_DIM_DARK = 0.45f

    /**
     * The same in a light theme, towards white (a grey 23 becomes 162). Meadow sets it.
     */
    const val STILL_DIM_LIGHT = 0.4f

    /** The fill of a surface over the still image: [frostTint], at most [STILL_FROST_ALPHA] opaque. */
    fun stillFrostTint(
        fill: Color,
        glass: Color,
    ): Color {
        val tint = frostTint(fill, glass)
        return if (tint.alpha <= STILL_FROST_ALPHA) tint else tint.copy(alpha = STILL_FROST_ALPHA)
    }

    /**
     * The most opaque the tint over the live blur may be on a sheet or a dialog, so the colours of
     * the list under it show: the lowest value at which the theme's secondary text keeps 4.5:1 on
     * it over mid-grey in every theme (Meadow sets it). FrostTintContrastTest checks it.
     */
    const val LIVE_FROST_ALPHA = 0.7f

    /**
     * The same for the bottom bar, lighter: its icons and labels are all in the theme's main text
     * colour, which keeps 4.5:1 at this value.
     */
    const val BAR_FROST_ALPHA = 0.6f

    /** The fill of a surface over the live blur: [frostTint], at most [maxAlpha] opaque. */
    fun liveFrostTint(
        fill: Color,
        glass: Color,
        maxAlpha: Float = LIVE_FROST_ALPHA,
    ): Color {
        val tint = frostTint(fill, glass)
        return if (tint.alpha <= maxAlpha) tint else tint.copy(alpha = maxAlpha)
    }
}
