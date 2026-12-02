package org.njarasoa.fijerena.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.ui.components.stillPanelPixel

/**
 * Text on frosted glass reads in every theme (WCAG 4.5:1): the theme's main and secondary text
 * over its still-image tint, over a mid-grey frost and over the lightest and darkest frost the
 * still image can give (its contrast is lowered to [CinemaGlass.STILL_CONTRAST], then a panel
 * makes its colours stronger, [CinemaGlass.STILL_SATURATION], and dims it,
 * [CinemaGlass.STILL_DIM_DARK] or [CinemaGlass.STILL_DIM_LIGHT]), on strong colours too, not only
 * on grey. A sheet frosted on the live blur, over
 * black and over white, too.
 */
class FrostTintContrastTest {
    private fun contrast(
        a: Color,
        b: Color,
    ): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun grey(v: Int) = Color(v, v, v)

    /** The lightest and darkest channel the still image keeps: 255 and 0 moved towards mid-grey. */
    private val stillLight = (128 + 127 * CinemaGlass.STILL_CONTRAST).toInt()
    private val stillDark = (128 - 128 * CinemaGlass.STILL_CONTRAST).toInt()

    /**
     * Colours the still image can hold: each channel at its darkest, its lightest and between, so
     * pure-ish red, green, blue, yellow, cyan and magenta at both ends, the greys and mixes.
     */
    private val stillColours: List<Triple<Int, Int, Int>> by lazy {
        val levels = listOf(stillDark, 80, 128, 180, stillLight)
        levels.flatMap { r -> levels.flatMap { g -> levels.map { b -> Triple(r, g, b) } } }
    }

    @Test
    fun `main and secondary text on a glass panel, a TV card strip or the open rail read over the still image as a panel draws it`() {
        AllPalettes.forEach { palette ->
            val colors = CinemaColorRoles.from(palette)
            val scale = if (colors.isLight) CinemaGlass.STILL_DIM_LIGHT else CinemaGlass.STILL_DIM_DARK
            // The final pixels: saturated, then dimmed (one colour matrix, clamped at the end).
            val pixels =
                stillColours.map { (r, g, b) ->
                    Color(stillPanelPixel(r, g, b, CinemaGlass.STILL_SATURATION, scale, colors.isLight))
                }
            // A glass panel's fill is the glass colour; a TV card strip's and the open rail's, the
            // theme's surface, opaque on the background.
            listOf(
                "glass" to CinemaGlass.stillFrostTint(colors.glass, colors.glass),
                "surface" to CinemaGlass.stillFrostTint(colors.surface.compositeOver(colors.background), colors.glass),
            ).forEach { (fill, tint) ->
                assertTrue("${palette.id} $fill: ${tint.alpha}", tint.alpha <= CinemaGlass.STILL_FROST_ALPHA + ALPHA_STEP)
                pixels.forEachIndexed { i, pixel ->
                    val ground = tint.compositeOver(pixel)
                    listOf("main" to colors.textPrimary, "secondary" to colors.textSecondary).forEach { (what, text) ->
                        val ratio = contrast(text, ground)
                        assertTrue("${palette.id} $fill, $what text over ${stillColours[i]}: $ratio", ratio >= MIN_TEXT_CONTRAST)
                    }
                }
            }
        }
    }

    @Test
    fun `the still image tint is about 0_6 opaque, so the poster shows`() {
        AllPalettes.forEach { palette ->
            val colors = CinemaColorRoles.from(palette)
            val tint = CinemaGlass.stillFrostTint(colors.surface, colors.glass)
            assertEquals(palette.id, CinemaGlass.STILL_FROST_ALPHA, tint.alpha, ALPHA_STEP)
        }
    }

    @Test
    fun `text on a frosted sheet reads over black and white`() {
        AllPalettes.forEach { palette ->
            val colors = CinemaColorRoles.from(palette)
            val tint = CinemaGlass.frostTint(colors.surface, colors.glass)
            listOf(0, 128, 255).forEach { frost ->
                val ratio = contrast(colors.textPrimary, tint.compositeOver(grey(frost)))
                assertTrue("${palette.id} sheet over grey $frost: $ratio", ratio >= MIN_TEXT_CONTRAST)
            }
        }
    }

    @Test
    fun `the bottom bar's icons and labels read over the live blur`() {
        AllPalettes.forEach { palette ->
            val colors = CinemaColorRoles.from(palette)
            // The bar's fill: the raised surface on the background (MobileDockStyle.barContainer).
            val bar = colors.surfaceRaised.compositeOver(colors.background)
            val tint = CinemaGlass.liveFrostTint(bar, colors.glass, CinemaGlass.BAR_FROST_ALPHA)
            assertTrue("${palette.id}: ${tint.alpha}", tint.alpha <= CinemaGlass.BAR_FROST_ALPHA + ALPHA_STEP)
            val ratio = contrast(colors.textPrimary, tint.compositeOver(grey(128)))
            assertTrue("${palette.id} bar over mid-grey: $ratio", ratio >= MIN_TEXT_CONTRAST)
        }
    }

    @Test
    fun `main and secondary text on a sheet or a dialog read over the live blur`() {
        AllPalettes.forEach { palette ->
            val colors = CinemaColorRoles.from(palette)
            // A sheet's and a dialog's fill is the theme's surface (dialogs: surfaceContainerHigh).
            val tint = CinemaGlass.liveFrostTint(colors.surface, colors.glass)
            assertTrue("${palette.id}: ${tint.alpha}", tint.alpha <= CinemaGlass.LIVE_FROST_ALPHA + ALPHA_STEP)
            val ground = tint.compositeOver(grey(128))
            listOf("main" to colors.textPrimary, "secondary" to colors.textSecondary).forEach { (what, text) ->
                val ratio = contrast(text, ground)
                assertTrue("${palette.id} $what text over mid-grey: $ratio", ratio >= MIN_TEXT_CONTRAST)
            }
        }
    }

    @Test
    fun `a frosted fill is as see-through as the glass, never more opaque`() {
        val glass = DeepNightPalette.glassBackground
        val opaque = Color(0xFF202124)
        assertEquals(glass.alpha, CinemaGlass.frostTint(opaque, glass).alpha)
        assertEquals(opaque.copy(alpha = glass.alpha), CinemaGlass.frostTint(opaque, glass))
        val lighter = glass.copy(alpha = glass.alpha / 2)
        assertEquals(lighter, CinemaGlass.frostTint(lighter, glass))
    }

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5f

        // A colour keeps its alpha in 8 bits: 0.7 is stored as 179 / 255.
        const val ALPHA_STEP = 1f / 255f
    }
}
