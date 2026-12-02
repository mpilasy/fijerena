package org.njarasoa.fijerena.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The accent colour presets: the stated text colour reads on each tone (WCAG 4.5:1, button text),
 * each tone reads as text on the grounds of the themes it is for, and every theme with every preset
 * keeps readable buttons and focus.
 */
class AccentColoursTest {
    private fun contrast(
        a: Color,
        b: Color,
    ): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun assertReads(
        what: String,
        text: Color,
        ground: Color,
    ) {
        val ratio = contrast(text, ground)
        assertTrue("$what: $ratio", ratio >= MIN_TEXT_CONTRAST)
    }

    @Test
    fun `the text on each preset reads`() {
        AccentColours.presets.forEach { c ->
            assertReads("${c.id} dark", c.dark.onAccent, c.dark.accent)
            assertReads("${c.id} light", c.light.onAccent, c.light.accent)
        }
    }

    @Test
    fun `each dark tone reads on the dark themes' grounds`() {
        val grounds = AllPalettes.filterNot { it.isLight }.flatMap { listOf(it.background, it.surface) }
        AccentColours.presets.forEach { c -> grounds.forEach { assertReads("${c.id} on dark ground", c.dark.accent, it) } }
    }

    @Test
    fun `each light tone reads on the light themes' grounds`() {
        val grounds = AllPalettes.filter { it.isLight }.flatMap { listOf(it.background, it.surface, it.surfaceVariant) }
        AccentColours.presets.forEach { c -> grounds.forEach { assertReads("${c.id} on light ground", c.light.accent, it) } }
    }

    @Test
    fun `every theme with every preset keeps readable buttons and focus`() {
        AllPalettes.forEach { palette ->
            AccentColours.presets.forEach { c ->
                val roles = CinemaColorRoles.from(palette.withAccent(c.id))
                val tone = if (palette.isLight) c.light else c.dark
                assertEquals("${palette.id} ${c.id}", tone.accent, roles.accent)
                assertReads("${palette.id} ${c.id} on accent", roles.onAccent, roles.accent)
                assertReads("${palette.id} ${c.id} on focus", roles.onFocusFill, roles.focusFill)
            }
        }
    }

    @Test
    fun `Theme Default and an unknown id keep the theme's own accent`() {
        assertSame(ForestPalette, ForestPalette.withAccent(AccentColours.THEME_DEFAULT))
        assertSame(ForestPalette, ForestPalette.withAccent("from-a-newer-build"))
        assertEquals(org.njarasoa.fijerena.core.ui.R.string.accent_theme_default, AccentColours.nameRes("from-a-newer-build"))
    }

    @Test
    fun `the choices are Theme Default first, then eight presets with their own ids`() {
        assertEquals(AccentColours.THEME_DEFAULT, AccentColours.ids.first())
        assertEquals(PRESET_COUNT, AccentColours.presets.size)
        assertEquals(AccentColours.ids.size, AccentColours.ids.toSet().size)
    }

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5f
        const val PRESET_COUNT = 8
    }
}
