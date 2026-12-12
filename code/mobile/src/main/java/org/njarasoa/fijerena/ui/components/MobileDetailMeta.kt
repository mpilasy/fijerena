package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.njarasoa.fijerena.core.player.model.formatRating
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaCornerRadius
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTextSecondary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.cornerShape
import org.njarasoa.fijerena.core.ui.utils.TmdbPageLink
import org.njarasoa.fijerena.core.ui.utils.openExternalUrl
import org.njarasoa.fijerena.ui.theme.MobileDimensions

/**
 * One plain-text fact in a dot-separated detail meta line — see
 * the ui ux transitions flow uplift plan, Phase 4 (3b).
 */
@Composable
fun MetaText(text: String) {
    CinemaText(text = text, role = TextRole.Heading)
}

/**
 * One small outlined fact in a detail meta line (content rating, resolution) — outlined rather
 * than filled, so a one-letter rating ("R") reads as a badge, not a grey dot (phone UI audit, P4).
 */
@Composable
fun MetaBadge(text: String) {
    CinemaText(
        text = text,
        role = TextRole.Label,
        tone = TextTone.Secondary,
        modifier =
            Modifier
                .border(
                    width = CinemaTheme.borders.hairline,
                    color = CinemaTheme.colors.textPrimary.copy(alpha = CinemaAlpha.textLow),
                    shape = cornerShape(CinemaCornerRadius.small),
                ).padding(horizontal = CinemaSpacing.sm, vertical = CinemaSpacing.xxs),
    )
}

/**
 * A rating for a meta line: "8.2/10" when it's a number, the provider's own text otherwise.
 * Plain text, no star — a star is the favourite button's icon (as on TV, phone UI audit P4).
 */
@Composable
fun ratingOutOfTen(rating: String): String {
    val value = formatRating(rating)
    return if (value.toDoubleOrNull() != null) stringResource(R.string.details_rating_out_of_ten, value) else value
}

/**
 * A detail screen's facts, joined by dots. Wraps onto a second line rather than running off the
 * edge of a narrow phone (phone UI audit, #3). A fact that starts a line has no dot before it.
 */
@Composable
fun MetaLine(
    segments: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
) {
    val gap = CinemaSpacing.sm
    val lineGap = CinemaSpacing.xs
    Layout(
        modifier = modifier,
        content = {
            segments.forEach { it() }
            repeat((segments.size - 1).coerceAtLeast(0)) {
                CinemaText(text = "•", role = TextRole.Heading, tone = TextTone.Secondary)
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val facts = measurables.take(segments.size).map { it.measure(loose) }
        val dots = measurables.drop(segments.size).map { it.measure(loose) }
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val spots = metaLineSpots(facts.map { it.width }, dots.firstOrNull()?.width ?: 0, gap.roundToPx(), maxWidth)
        val lineHeights = IntArray((spots.maxOfOrNull { it.line } ?: -1) + 1)
        spots.forEachIndexed { i, spot ->
            val dotHeight = if (spot.dotX != null) dots[i - 1].height else 0
            lineHeights[spot.line] = maxOf(lineHeights[spot.line], facts[i].height, dotHeight)
        }
        val lineTops = lineHeights.runningFold(0) { top, h -> top + h + lineGap.roundToPx() }
        val width = spots.mapIndexed { i, spot -> spot.x + facts[i].width }.maxOrNull() ?: 0
        val height = if (lineHeights.isEmpty()) 0 else lineTops[lineHeights.size] - lineGap.roundToPx()
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            spots.forEachIndexed { i, spot ->
                val top = lineTops[spot.line]
                val lineHeight = lineHeights[spot.line]
                facts[i].place(spot.x, top + (lineHeight - facts[i].height) / 2)
                spot.dotX?.let { dots[i - 1].place(it, top + (lineHeight - dots[i - 1].height) / 2) }
            }
        }
    }
}

/** Where a [MetaLine] fact goes: its [line], its [x], and the x of the dot before it (null: no dot). */
internal data class MetaSpot(
    val line: Int,
    val x: Int,
    val dotX: Int?,
)

/**
 * Places facts of [widths] on lines of [maxWidth], a dot of [dotWidth] and a [gap] each side between
 * two facts on the same line. A fact that does not fit starts the next line, without a dot.
 */
internal fun metaLineSpots(
    widths: List<Int>,
    dotWidth: Int,
    gap: Int,
    maxWidth: Int,
): List<MetaSpot> {
    var line = 0
    var end = 0
    return widths.mapIndexed { i, w ->
        val dotX = end + gap
        val x = dotX + dotWidth + gap
        if (i == 0) {
            end = w
            MetaSpot(0, 0, null)
        } else if (x + w <= maxWidth) {
            end = x + w
            MetaSpot(line, x, dotX)
        } else {
            line++
            end = w
            MetaSpot(line, 0, null)
        }
    }
}

/**
 * One line of a details screen's Overview tab: the label in a fixed column so every value starts
 * at the same place (as TV's TvDetailRow, phone UI audit #2). [value] is free-form for the
 * stream-name picker.
 */
@Composable
fun MobileDetailRow(
    label: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        CinemaText(text = label, tone = TextTone.Secondary, modifier = Modifier.width(DETAIL_LABEL_WIDTH))
        Spacer(Modifier.width(CinemaSpacing.sm))
        value()
    }
}

/** [MobileDetailRow] with plain text for its value. */
@Composable
fun MobileDetailRow(
    label: String,
    value: String,
) {
    MobileDetailRow(label = label) {
        CinemaText(text = value)
    }
}

/**
 * The Overview tab's "Category: 4k ›" — a row like the others with the category as a link to its
 * list, not a full-width button (phone UI audit, #2). Tall enough for a thumb.
 */
@Composable
fun MobileCategoryLinkRow(
    categoryName: String,
    onClick: () -> Unit,
) {
    MobileDetailLinkRow(
        label = stringResource(R.string.details_label_category),
        value = categoryName,
        onClickLabel = null,
        onClick = onClick,
    )
}

/**
 * The Details tab's "TMDB: themoviedb.org/movie/123 ›", for every profile: a tap opens the title's
 * TMDB page. Without a TMDB id, a Nerd sees "TMDB: None" and other profiles see no row.
 */
@Composable
fun MobileTmdbLinkRow(
    tmdbId: String?,
    isShow: Boolean,
) {
    val context = LocalContext.current
    val link = remember(tmdbId, isShow) { TmdbPageLink.of(tmdbId, isShow) }
    if (link != null) {
        MobileDetailLinkRow(
            label = stringResource(R.string.details_label_tmdb),
            value = link.shownUrl,
            onClickLabel = stringResource(R.string.details_tmdb_open),
            onClick = { openExternalUrl(context, link.url) },
        )
    } else if (LocalNerd.current) {
        MobileDetailRow(label = stringResource(R.string.details_label_tmdb), value = stringResource(R.string.details_tmdb_none))
    }
}

/** A [MobileDetailRow] whose [value] is a link: the whole row takes the tap, tall enough for a thumb. */
@Composable
private fun MobileDetailLinkRow(
    label: String,
    value: String,
    onClickLabel: String?,
    onClick: () -> Unit,
) {
    MobileDetailRow(
        label = label,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                .defaultMinSize(minHeight = MobileDimensions.iconXLarge)
                .padding(vertical = CinemaSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CinemaText(text = value, tone = TextTone.Primary, modifier = Modifier.weight(1f, fill = false))
            CinemaIcon(
                imageVector = CinemaIcons.KeyboardArrowRight,
                contentDescription = null,
                tone = TextTone.Accent,
                modifier = Modifier.size(MobileDimensions.iconSmall),
            )
        }
    }
}

/** Wide enough for "Langue originale :"; the value wraps in its own column. */
private val DETAIL_LABEL_WIDTH = MobileDimensions.detailLabelWidth

/** Synopsis cut to [collapsedLines] lines; tap to expand or collapse. */
@Composable
fun ExpandablePlot(
    plot: String,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 3,
) {
    var expanded by rememberSaveable(plot) { mutableStateOf(false) }
    var overflows by remember(plot) { mutableStateOf(false) }
    CinemaText(
        text = plot,
        maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (!expanded) overflows = result.hasVisualOverflow
        },
        modifier =
            if (overflows || expanded) {
                modifier.clickable { expanded = !expanded }
            } else {
                modifier
            },
    )
}
