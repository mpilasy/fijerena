package org.njarasoa.fijerena.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.PanelCorner
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.PanelOutline
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.panelOutline
import org.njarasoa.fijerena.ui.theme.Spacing

/** A remote key, as its chip in [TvKeyHints] names it. */
enum class KeyLabel(
    @param:StringRes val label: Int,
) {
    OK(R.string.key_hint_ok),
    OK_AGAIN(R.string.key_hint_ok_again),
    HOLD_OK(R.string.key_hint_hold_ok),
    LEFT(R.string.key_hint_left),
    CHANNEL_UP_DOWN(R.string.key_hint_channel_up_down),
}

/** One hint of [TvKeyHints]: the [key] and what it does on the screen ([action], a word). */
@Immutable
data class KeyHint(
    val key: KeyLabel,
    @param:StringRes val action: Int,
)

/**
 * One line of remote key hints, "[OK] Watch  [◀] Categories  [Hold OK] Options", at the end of its
 * line. Each key is in a small chip, as a key cap, and its word is in the secondary tone. TV only.
 *
 * Put it in the screen's column under the list, after any [TvUndoBar], as the bar: the list takes
 * the rest of the column (`Modifier.weight(1f)`), so the hints never cover a row. Callers give it
 * no alignment or padding. A screen with no column inside the safe margins (Episodes, whose hero
 * goes to the edges) puts it at its bottom end with the margins, and ends its list above it. Give
 * a screen only the hints that are true there.
 *
 * It is never focusable, and it reads as one description. With [visible] false (no row to act on,
 * an Undo bar that takes Hold OK, edit mode) it keeps its room, so the list does not move, and
 * shows nothing. It also shows nothing while [TvNoticeHost] shows a message, which is at the
 * bottom of the screen too.
 */
@Composable
fun TvKeyHints(
    hints: List<KeyHint>,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    val shown = visible && LocalTvNotice.current.text == null
    val texts = hints.map { stringResource(it.key.label) to stringResource(it.action) }
    val description = texts.joinToString(", ") { (key, action) -> "$key $action" }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm)
                .drawWithContent { if (shown) drawContent() }
                .clearAndSetSemantics { if (shown) contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        texts.forEach { (key, action) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CinemaText(
                    text = key,
                    modifier =
                        Modifier
                            .panel(PanelFill.Raised, PanelCorner.Control)
                            .panelOutline(PanelOutline.Hairline, PanelCorner.Control)
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xxxs),
                    role = TextRole.Label,
                    emphasis = true,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    keepCase = true,
                )
                CinemaText(
                    text = action,
                    role = TextRole.Label,
                    tone = TextTone.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
