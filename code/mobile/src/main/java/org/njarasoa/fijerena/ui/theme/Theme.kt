package org.njarasoa.fijerena.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import org.njarasoa.fijerena.core.ui.theme.AccentColours
import org.njarasoa.fijerena.core.ui.theme.CinemaBorders
import org.njarasoa.fijerena.core.ui.theme.CinemaColorRoles
import org.njarasoa.fijerena.core.ui.theme.CinemaShapeRoles
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.CinemaThemeHolder
import org.njarasoa.fijerena.core.ui.theme.CinemaThemePalette
import org.njarasoa.fijerena.core.ui.theme.CinemaTypeRoles
import org.njarasoa.fijerena.core.ui.theme.LocalCinemaBorders
import org.njarasoa.fijerena.core.ui.theme.LocalCinemaColors
import org.njarasoa.fijerena.core.ui.theme.LocalCinemaShapes
import org.njarasoa.fijerena.core.ui.theme.LocalCinemaType
import org.njarasoa.fijerena.core.ui.theme.LocalSpacingScale
import org.njarasoa.fijerena.core.ui.theme.LocalUiStyle
import org.njarasoa.fijerena.core.ui.theme.ProvideCinemaTheme
import org.njarasoa.fijerena.core.ui.theme.UiStyle
import org.njarasoa.fijerena.core.ui.theme.UiStyleHolder
import org.njarasoa.fijerena.core.ui.theme.cinemaMaterialColorScheme
import org.njarasoa.fijerena.core.ui.theme.cinemaMaterialShapes
import org.njarasoa.fijerena.core.ui.theme.paletteById
import org.njarasoa.fijerena.core.ui.theme.styleById
import org.njarasoa.fijerena.core.ui.theme.withAccent

/** [CinemaTheme]'s text roles from the phone's typography (which carries the Look and Feel). */
private fun cinemaTypeRoles(typography: Typography) =
    CinemaTypeRoles(
        display = typography.headlineMedium,
        title = typography.titleLarge,
        heading = typography.titleMedium,
        body = typography.bodyMedium,
        bodySmall = typography.bodySmall,
        label = typography.labelLarge,
        caption = typography.labelSmall,
    )

/**
 * [content] drawn in the Look and Feel [style], whatever Look is in use — its type, corners, borders
 * and focus effect: each row of the Look picker shows how that Look would look. Colours stay.
 */
@Composable
fun ProvideLook(
    style: UiStyle,
    content: @Composable () -> Unit,
) {
    val type = remember(style) { cinemaTypeRoles(cinemaTypography(style.type)) }
    CompositionLocalProvider(
        LocalUiStyle provides style,
        LocalSpacingScale provides style.spacing,
        LocalCinemaType provides type,
        LocalCinemaShapes provides remember(style) { CinemaShapeRoles.from(style) },
        LocalCinemaBorders provides remember(style) { CinemaBorders.from(style) },
        content = content,
    )
}

/**
 * [content] in the Look and Feel [styleId] (type, corners) with the accent of the colour theme
 * [themeId]; the other colours stay, so text keeps its contrast: a picker row that shows a UI theme's
 * font and accent.
 */
@Composable
fun ProvideLookAndAccent(
    themeId: String,
    styleId: String,
    content: @Composable () -> Unit,
) {
    val current = CinemaTheme.colors
    val colors =
        remember(themeId, current) {
            val theme = CinemaColorRoles.from(paletteById(themeId))
            current.copy(accent = theme.accent, accentStrong = theme.accentStrong, onAccent = theme.onAccent)
        }
    ProvideLook(styleById(styleId)) {
        CompositionLocalProvider(LocalCinemaColors provides colors, content = content)
    }
}

/**
 * The phone's theme: [CinemaTheme] from the colour theme [themeId] with the accent colour [accentId]
 * and the Look and Feel [styleId], and Material 3 themed from it, so its components follow too.
 */
@Composable
fun FirstVideoPlayerTheme(
    themeId: String = "deep_night",
    styleId: String = "modern",
    accentId: String = AccentColours.THEME_DEFAULT,
    content: @Composable () -> Unit,
) {
    val palette = remember(themeId, accentId) { paletteById(themeId).withAccent(accentId) }
    val style = remember(styleId) { styleById(styleId) }

    // Global holders, so non-composable code (re-export vals) can read them.
    SideEffect {
        CinemaThemeHolder.current = palette
        UiStyleHolder.current = style
    }
    // System-bar icons follow the app's theme, not the system's dark mode: dark icons on a light
    // theme, light icons on a dark one. Set again at each change of orientation: the system sets dark
    // icons while the full-screen player is in landscape and does not set them back.
    val view = LocalView.current
    val orientation = LocalConfiguration.current.orientation
    if (!view.isInEditMode) {
        LaunchedEffect(palette.isLight, orientation) {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = palette.isLight
                    isAppearanceLightNavigationBars = palette.isLight
                }
            }
        }
    }

    ProvideFullTheme(palette, style, content)
}

/**
 * [content] in the colour theme [themeId] with the accent colour [accentId] and the Look and Feel
 * [styleId], with no change to the app's theme: a theme picker shows the chosen theme on itself
 * before the user taps OK.
 */
@Composable
fun PreviewTheme(
    themeId: String,
    styleId: String,
    accentId: String = AccentColours.THEME_DEFAULT,
    content: @Composable () -> Unit,
) {
    ProvideFullTheme(
        remember(themeId, accentId) { paletteById(themeId).withAccent(accentId) },
        remember(styleId) { styleById(styleId) },
        content,
    )
}

@Composable
private fun ProvideFullTheme(
    palette: CinemaThemePalette,
    style: UiStyle,
    content: @Composable () -> Unit,
) {
    val typography = remember(style) { cinemaTypography(style.type) }
    ProvideCinemaTheme(palette, style, remember(typography) { cinemaTypeRoles(typography) }) {
        // The phone's spacing follows the Look's density; the TV keeps the base steps.
        CompositionLocalProvider(LocalSpacingScale provides style.spacing) {
            MaterialTheme(
                colorScheme = remember(palette) { cinemaMaterialColorScheme(CinemaColorRoles.from(palette)) },
                typography = typography,
                shapes = remember(style) { cinemaMaterialShapes(style) },
                content = content,
            )
        }
    }
}
