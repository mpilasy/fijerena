package org.njarasoa.fijerena.ui.player.components.overlays

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import org.njarasoa.fijerena.ui.components.buttons.CinemaPrimaryButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * The Skip chip over the playing video: "Skip Intro", "Skip Credits", "Next Episode" and so on
 * ([kind]), at the top right inside the TV-safe margins: the corner of the "Up next" card, in the
 * same panel and button (the two never show together). The player owns its focus ([focus], moved
 * here as the chip appears and taken back when it leaves) and its keys (see PlayerScreen):
 * [onFocusChanged] reports whether focus is on the chip. For the Next Episode chip, [nextEpisode]
 * adds its code beside the button and, while the chip has focus, a panel under it with the
 * episode's title and synopsis, as the "Up next" card has.
 */
@Composable
fun TvSkipChip(
    kind: SkipChipKind,
    nextEpisode: EpisodeItem?,
    focus: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.tvSafeMarginHorizontal, vertical = Spacing.tvSafeMarginVertical),
        contentAlignment = Alignment.TopEnd,
    ) {
        var focused by remember { mutableStateOf(false) }
        var stripWidthPx by remember { mutableIntStateOf(0) }
        val title = nextEpisode?.let(::upNextTitle)
        val plot = nextEpisode?.let(::upNextPlot)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            GlassPanel(
                overVideo = true,
                modifier =
                    Modifier
                        .onSizeChanged { stripWidthPx = it.width }
                        .onFocusChanged {
                            focused = it.hasFocus
                            onFocusChanged(it.hasFocus)
                        },
                backgroundAlpha = CinemaAlpha.scrim,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    nextEpisode?.let {
                        CinemaText(
                            text = upNextCode(it),
                            role = TextRole.Label,
                            tone = TextTone.Primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CinemaPrimaryButton(
                        onClick = onClick,
                        text = stringResource(kind.labelRes),
                        modifier = Modifier.focusRequester(focus),
                    )
                }
            }
            AnimatedVisibility(
                visible = focused && (title != null || plot != null),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                TvUpNextDetails(title = title, plot = plot, widthPx = stripWidthPx)
            }
        }
    }
}
