package org.njarasoa.fijerena.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.CinemaThemePalette
import org.njarasoa.fijerena.core.ui.theme.LocalCinemaColors

/** Four dots of the palette's colours — a static sample next to a colour theme's name. */
@Composable
fun PaletteSwatches(
    palette: CinemaThemePalette,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.xxs)) {
        listOf(palette.accent, palette.accentLight, palette.orange, palette.surfaceLight).forEach { color ->
            Box(modifier = Modifier.size(CinemaSpacing.md).background(color, CinemaTheme.shapes.identity))
        }
    }
}

/**
 * A dot of [palette]'s accent, [size] wide — the sample of an accent colour. [selected] puts a check
 * mark on it in the accent's own text colour. The name is the row's label, so the dot has no text
 * of its own for a screen reader.
 */
@Composable
fun AccentSwatch(
    palette: CinemaThemePalette,
    selected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val current = CinemaTheme.colors
    val colors = remember(palette, current) { current.copy(accent = palette.accent, onAccent = palette.onAccent) }
    CompositionLocalProvider(LocalCinemaColors provides colors) {
        Box(
            modifier = modifier.size(size).background(CinemaTheme.colors.accent, CinemaTheme.shapes.identity),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                CinemaIcon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tone = TextTone.OnAccent,
                    modifier = Modifier.size(size * CHECK_FRACTION),
                )
            }
        }
    }
}

/** The check mark's share of the swatch's width. */
private const val CHECK_FRACTION = 0.6f
