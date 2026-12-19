package org.njarasoa.fijerena.feature.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.SkipChipKind
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.upNextCode
import org.njarasoa.fijerena.core.ui.components.upNextPlot
import org.njarasoa.fijerena.core.ui.components.upNextTitle
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.ui.components.buttons.CinemaTextButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * The Skip chip over the playing video: "Skip Intro", "Skip Credits", "Next Episode" and so on
 * ([kind]), at the top right: the corner of the "Up next" card, in the same panel (the two never
 * show together). [belowClock] pushes it under the controls' top bar while they are up. For the
 * Next Episode chip, [nextEpisode] adds its code beside the button and a panel under it with the
 * episode's title and synopsis, as the card has.
 */
@Composable
fun MobileSkipChip(
    kind: SkipChipKind,
    nextEpisode: EpisodeItem?,
    belowClock: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(Spacing.md)
                .padding(top = if (belowClock) Spacing.xl else Spacing.none),
        contentAlignment = Alignment.TopEnd,
    ) {
        var stripWidthPx by remember { mutableIntStateOf(0) }
        val title = nextEpisode?.let(::upNextTitle)
        val plot = nextEpisode?.let(::upNextPlot)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            GlassPanel(
                overVideo = true,
                modifier = Modifier.onSizeChanged { stripWidthPx = it.width },
                backgroundAlpha = CinemaAlpha.scrim,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    nextEpisode?.let {
                        CinemaText(
                            text = upNextCode(it),
                            role = TextRole.Label,
                            tone = TextTone.Primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = Spacing.md),
                        )
                    }
                    CinemaTextButton(onClick = onClick) {
                        CinemaText(
                            text = stringResource(kind.labelRes),
                            role = TextRole.Label,
                            tone = TextTone.Inherit,
                        )
                    }
                }
            }
            if (title != null || plot != null) {
                MobileUpNextDetails(title = title, plot = plot, widthPx = stripWidthPx)
            }
        }
    }
}
