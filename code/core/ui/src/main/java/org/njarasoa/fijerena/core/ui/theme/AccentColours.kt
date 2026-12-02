package org.njarasoa.fijerena.core.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.ui.R

/** One tone of an [AccentColour]: the accent, and the text and icons on it. */
@Immutable
data class AccentTone(
    val accent: Color,
    val onAccent: Color,
)

/**
 * An accent colour a profile can pick in place of its colour theme's own (the accent colour
 * picker). A light theme needs a deeper tone than a dark theme, so each colour has two tones; the
 * text colour on each is stated, not computed, and AccentColoursTest checks its contrast.
 */
@Immutable
data class AccentColour(
    val id: String,
    @param:StringRes val nameRes: Int,
    /** On a dark theme: a bright tone, black text on it. */
    val dark: AccentTone,
    /** On a light theme: a deep tone that also reads as text on the light grounds, white text on it. */
    val light: AccentTone,
)

object AccentColours {
    /** The colour theme's own accent: the default, and what a profile has until it picks a colour. */
    const val THEME_DEFAULT = AppSettings.DEFAULT_ACCENT_ID

    /** The presets, in picker order (after Theme Default). */
    val presets: List<AccentColour> =
        listOf(
            AccentColour(
                "blue",
                R.string.profile_color_blue,
                dark = AccentTone(Color(0xFF5C9DFF), Color.Black),
                light = AccentTone(Color(0xFF1A5FC8), Color.White),
            ),
            AccentColour(
                "red",
                R.string.profile_color_red,
                dark = AccentTone(Color(0xFFFF6B6B), Color.Black),
                light = AccentTone(Color(0xFFC62828), Color.White),
            ),
            AccentColour(
                "green",
                R.string.profile_color_green,
                dark = AccentTone(Color(0xFF3DD68C), Color.Black),
                light = AccentTone(Color(0xFF1E6E34), Color.White),
            ),
            AccentColour(
                "orange",
                R.string.profile_color_orange,
                dark = AccentTone(Color(0xFFFF9F43), Color.Black),
                light = AccentTone(Color(0xFFB04500), Color.White),
            ),
            AccentColour(
                "gold",
                R.string.accent_colour_gold,
                dark = AccentTone(Color(0xFFFFD43B), Color.Black),
                light = AccentTone(Color(0xFF7A5A00), Color.White),
            ),
            AccentColour(
                "cyan",
                R.string.profile_color_cyan,
                dark = AccentTone(Color(0xFF22D3EE), Color.Black),
                light = AccentTone(Color(0xFF00707E), Color.White),
            ),
            AccentColour(
                "purple",
                R.string.profile_color_purple,
                dark = AccentTone(Color(0xFFB794FF), Color.Black),
                light = AccentTone(Color(0xFF6B3FC4), Color.White),
            ),
            AccentColour(
                "pink",
                R.string.profile_color_pink,
                dark = AccentTone(Color(0xFFFF7EB6), Color.Black),
                light = AccentTone(Color(0xFFB0246C), Color.White),
            ),
        )

    /** The preset [id] names; null for [THEME_DEFAULT] and for an id this build does not know. */
    fun byId(id: String): AccentColour? = presets.firstOrNull { it.id == id }

    /** The picker's choices: Theme Default, then the presets. */
    val ids: List<String> get() = listOf(THEME_DEFAULT) + presets.map { it.id }

    /** The name of the choice [id]: "Theme Default" for the theme's own accent and an unknown id. */
    @StringRes
    fun nameRes(id: String): Int = byId(id)?.nameRes ?: R.string.accent_theme_default
}

/** How much darker the strong accent is than the accent. */
private const val STRONG_SHADE = 0.25f

/** How much lighter the soft accent is than the accent, on a dark theme. */
private const val SOFT_TINT = 0.35f

/**
 * This colour theme with the accent colour [accentId] in place of its own: the accent, its strong
 * and soft steps, the text on it and the accent tint of the glass edge. [AccentColours.THEME_DEFAULT]
 * and an unknown id give the theme unchanged. On a light theme the soft accent is the strong one,
 * as the light themes state it: it marks the current row and the selected tab as text.
 */
fun CinemaThemePalette.withAccent(accentId: String): CinemaThemePalette {
    val colour = AccentColours.byId(accentId) ?: return this
    val tone = if (isLight) colour.light else colour.dark
    val strong = lerp(tone.accent, Color.Black, STRONG_SHADE)
    return copy(
        accent = tone.accent,
        accentDark = strong,
        accentLight = if (isLight) strong else lerp(tone.accent, Color.White, SOFT_TINT),
        onAccentOverride = tone.onAccent,
        // A glass edge tinted with the theme's accent takes the new one; any other edge stays.
        glassBorder = if (glassBorder.copy(alpha = 1f) == accent) tone.accent.copy(alpha = glassBorder.alpha) else glassBorder,
    )
}
