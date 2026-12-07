package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaThumbnail
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.ThumbnailContentType
import org.njarasoa.fijerena.core.ui.components.TitleLogoOrText
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.LocalUiStyle

/**
 * The film or show page's opening backdrop, shared by [org.njarasoa.fijerena.feature.movie.MobileMovieDetailsScreen]
 * and [org.njarasoa.fijerena.feature.episode.MobileEpisodeSelectionScreen] (TV visual refresh,
 * Phase 5): the full width of the screen ([bleed] beyond the list's side padding), running up
 * under the status bar and the transparent top bar, fading into the page at the bottom, the title
 * large over it (TMDB's logo art, else the title in the Display style). TMDB's landscape art,
 * else the vertical poster centre-cropped. [onCovered] says whether the backdrop has scrolled up
 * under the top bar, so the bar can turn solid and show the title.
 */
@Composable
fun MobileDetailHero(
    title: String,
    backdropUrl: String?,
    posterUrl: String?,
    logoUrl: String?,
    thumbnailContentType: ThumbnailContentType,
    bleed: Dp,
    onCovered: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    rankLine: String? = null,
) {
    val density = LocalDensity.current
    val barBottomPx =
        WindowInsets.statusBars.getTop(density) +
            with(density) {
                LocalUiStyle.current.topBar.height
                    .toPx()
            }
    Box(
        modifier =
            modifier
                .layout { measurable, constraints ->
                    val extra = bleed.roundToPx()
                    val width = constraints.maxWidth + 2 * extra
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
                }.fillMaxWidth()
                .aspectRatio(HERO_ASPECT)
                .onGloballyPositioned { onCovered(it.positionInRoot().y + it.size.height < barBottomPx) },
    ) {
        CinemaThumbnail(
            url = backdropUrl ?: posterUrl,
            fallbackLetter = title.firstOrNull(),
            contentType = thumbnailContentType,
            modifier = Modifier.fillMaxSize(),
        )
        // Dark at the top behind the status bar and the back button, clear through the middle
        // where the art reads, then the page's own background at the very bottom, so the picture
        // fades into the page instead of ending at an edge.
        val c = CinemaTheme.colors
        val scrimBrush =
            remember(c) {
                Brush.verticalGradient(
                    0f to c.background.copy(alpha = CinemaAlpha.imageOverlayLight),
                    0.25f to c.clear,
                    0.5f to c.clear,
                    0.85f to c.background.copy(alpha = CinemaAlpha.imageOverlay),
                    1f to c.background,
                )
            }
        Box(modifier = Modifier.matchParentSize().background(scrimBrush))
        // The title at the bottom left and the chart place flush right, both on the scrim at the poster's foot.
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = bleed, vertical = CinemaSpacing.md),
        ) {
            TitleLogoOrText(contentDescription = title, logoUrl = logoUrl, modifier = Modifier.weight(1f)) {
                CinemaText(text = title, role = TextRole.Display, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (!rankLine.isNullOrBlank()) {
                CinemaText(
                    text = rankLine,
                    role = TextRole.Heading,
                    tone = TextTone.Highlight,
                    textAlign = TextAlign.End,
                    // One line for each chart the title is in: three at most.
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = CinemaSpacing.md),
                )
            }
        }
    }
}

/**
 * The back button's backing on the film or show page while the top bar is clear: a dark disc, so
 * the arrow reads over bright art.
 */
@Composable
fun Modifier.detailBackBacking(): Modifier = background(CinemaTheme.colors.scrim, CinemaTheme.shapes.control)

/** Taller than 16:9, so the picture reaches up under the status bar and the top bar. */
private const val HERO_ASPECT = 4f / 3f
