@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.njarasoa.fijerena.feature.contentselection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.parseDisplayTitle
import org.njarasoa.fijerena.core.player.domain.sourceKey
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.elapsedFraction
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CardBadgeLine
import org.njarasoa.fijerena.core.ui.components.CinemaProgressBar
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaThumbnail
import org.njarasoa.fijerena.core.ui.components.SourceBadge
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.ThumbnailContentType
import org.njarasoa.fijerena.core.ui.components.liveTimeLeft
import org.njarasoa.fijerena.core.ui.components.rememberBadgeHeight
import org.njarasoa.fijerena.core.ui.components.rememberNowEpochSecondsState
import org.njarasoa.fijerena.core.ui.home.LiveRowEntry
import org.njarasoa.fijerena.core.ui.theme.CinemaAccent
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaGlassBorder
import org.njarasoa.fijerena.core.ui.theme.CinemaSurface
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTextSecondary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.feature.category.components.RowActionsHint
import org.njarasoa.fijerena.ui.components.cards.TvCard
import org.njarasoa.fijerena.ui.components.cards.TvCardLook
import org.njarasoa.fijerena.ui.components.cards.TvCardLooks
import org.njarasoa.fijerena.ui.components.cards.TvRowTitle
import org.njarasoa.fijerena.ui.components.glassStrip
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.TvDimensions
import org.njarasoa.fijerena.ui.theme.TvFocusTokens
import org.njarasoa.fijerena.ui.theme.CornerRadius as CinemaCornerRadius

/** A row of channel cards on Home: Channels (last watched, then Recent) or Favorite channels. */
@Composable
fun TvLiveRow(
    title: String,
    entries: List<LiveRowEntry>,
    nowPlaying: Map<String, EpgProgram>,
    onEntrySelected: (LiveRowEntry) -> Unit,
    /** Long-press OK or the Menu key on a card: its actions menu. Null: no actions (a child profile's Home). */
    onOpenActions: ((LiveRowEntry) -> Unit)?,
    firstItemFocus: FocusRequester,
    /** See [HomeRow]: the card Back returns to, while it is pending. */
    restoreFocus: FocusRequester? = null,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    itemModifier: (LiveRowEntry) -> Modifier = { Modifier },
    /** Each source's name while the row mixes several: a badge on its cards. */
    sourceNames: Map<Long, String> = emptyMap(),
    /** A card's short state, first on its second line: Gone from source (wanted titles plan). */
    statusOf: (LiveRowEntry) -> String? = { null },
) {
    // One clock for the row, read only in the cards: the time left and the bar move each minute,
    // also when the minute's guide query finds the same programmes.
    val nowEpochSec = rememberNowEpochSecondsState()
    HomeRow(
        title = title,
        items = entries,
        key = { it.item.sourceKey },
        listState = listState,
        firstItemFocus = firstItemFocus,
        restoreFocus = restoreFocus,
        modifier = modifier,
    ) { entry, rowModifier ->
        TvLiveChannelCard(
            entry = entry,
            sourceName = sourceNames[entry.item.providerId],
            status = statusOf(entry),
            now = nowPlaying[entry.item.id],
            nowEpochSec = nowEpochSec.value,
            onClick = { onEntrySelected(entry) },
            onOpenActions = onOpenActions?.let { open -> { open(entry) } },
            modifier = itemModifier(entry).then(rowModifier),
        )
    }
}

@Composable
private fun TvLiveChannelCard(
    entry: LiveRowEntry,
    sourceName: String?,
    status: String?,
    now: EpgProgram?,
    nowEpochSec: Long,
    onClick: () -> Unit,
    onOpenActions: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    TvCard(
        onClick = onClick,
        onLongClick = onOpenActions,
        modifier =
            modifier
                .width(TvDimensions.continueWatchingCardWidth)
                .onFocusChanged { isFocused = it.isFocused }
                .then(onOpenActions?.let { Modifier.openActionsOnMenuKey(it) } ?: Modifier),
        look = TvCardLooks.shelf(),
    ) {
        Column {
            CinemaThumbnail(
                url = entry.item.thumbnailUrl,
                fallbackLetter = entry.item.name.firstOrNull(),
                contentType = ThumbnailContentType.LIVE_TV,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
            )
            if (now == null) {
                // No programme: no bar, but its height, so cards in the row line up.
                Spacer(modifier = Modifier.fillMaxWidth().height(TvDimensions.resumeBarHeight).glassStrip())
            } else {
                CinemaProgressBar(
                    progress = { now.elapsedFraction(nowEpochSec) },
                    modifier = Modifier.fillMaxWidth().height(TvDimensions.resumeBarHeight).glassStrip(),
                )
            }
            Column(modifier = Modifier.fillMaxWidth().glassStrip().padding(Spacing.sm)) {
                val parsedTitle = remember(entry.item.name) { parseDisplayTitle(entry.item.name) }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CinemaText(
                        text =
                            parsedTitle.title.ifBlank {
                                entry.item.name
                            },
                        role = TextRole.Heading,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // The source (Nerd) ends the title line, as on the list rows.
                    sourceName?.let { SourceBadge(it, providerId = entry.item.providerId) }
                    // The row-actions hint, as on the focused list row.
                    if (isFocused && onOpenActions != null) RowActionsHint()
                }
                val lastWatched = if (entry.lastWatched) stringResource(R.string.home_live_last_watched) else null
                val nowLine = now?.let { stringResource(R.string.epg_now_prefix, it.title) }
                // The bar runs to the card's edges under the thumbnail, as the resume bars of Continue
                // Watching do, so no text fits beside it. The time left goes before the title instead,
                // so a long title cannot cut it off.
                val timeLeft = now?.let { liveTimeLeft(it, nowEpochSec) }
                // One line: Home shows no title tags.
                CardBadgeLine(
                    parsed = null,
                    modifier = Modifier.heightIn(min = rememberBadgeHeight()),
                ) {
                    CinemaText(
                        // A line even when empty, so cards in the row line up.
                        text = listOfNotNull(status, lastWatched, timeLeft, nowLine).joinToString(" • "),
                        role = TextRole.BodySmall,
                        tone = TextTone.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
