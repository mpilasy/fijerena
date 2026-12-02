package org.njarasoa.fijerena.feature.settings.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.PanelCorner
import org.njarasoa.fijerena.core.ui.components.PanelOutline
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.panelOutline
import org.njarasoa.fijerena.core.ui.components.panelShape
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.CinemaRadioRow
import org.njarasoa.fijerena.ui.components.buttons.CinemaDialogActionButton
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * Radio-list picker behind a value row: one option per `label to value` pair, [selected] checked.
 * [footer] is drawn under the list (the watch delay's custom field); [preview] is a small static
 * sample at an option's end (a colour theme's colours); [inLook] wraps an option's row (a Look's
 * row drawn in that Look). With [previewIn], a tap only marks an option: the dialog is drawn in
 * that option's theme, and OK saves it ([onSelect]); Cancel keeps the old one. [sourceName] gives
 * an option its source as the badge at the end of its label (a copy of a title); [labelMaxLines]
 * cuts a long label with "…". The list opens scrolled to the saved option, so a long list (the colour
 * themes, the accent colours) shows it without a scroll.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> SettingsPickerDialog(
    title: String,
    options: List<Pair<String, T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    preview: (@Composable (T) -> Unit)? = null,
    inLook: (@Composable (T, @Composable () -> Unit) -> Unit)? = null,
    previewIn: (@Composable (T, @Composable () -> Unit) -> Unit)? = null,
    sourceName: (T) -> String? = { null },
    labelMaxLines: Int = Int.MAX_VALUE,
) {
    var marked by remember { mutableStateOf(selected) }
    val checked = if (previewIn != null) marked else selected
    val saved = remember { selected }
    val savedRow = remember { BringIntoViewRequester() }
    val dialog: @Composable () -> Unit = {
        CinemaAlertDialog(
            onDismissRequest = onDismiss,
            title = title,
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { (label, value) ->
                        if (value == saved) {
                            LaunchedEffect(Unit) {
                                withFrameNanos { }
                                savedRow.bringIntoView()
                            }
                        }
                        val row: @Composable () -> Unit = {
                            // A Look's name as a heading, where its title font shows (Cinema's serif).
                            CinemaRadioRow(
                                selected = value == checked,
                                onClick = { if (previewIn != null) marked = value else onSelect(value) },
                                label = label,
                                modifier =
                                    (if (value == saved) Modifier.bringIntoViewRequester(savedRow) else Modifier).then(
                                        if (inLook != null) {
                                            Modifier.lookOutline(value == checked).padding(horizontal = Spacing.sm)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                labelIsName = inLook != null,
                                trailing = preview?.let { { it(value) } },
                                sourceName = sourceName(value),
                                labelMaxLines = labelMaxLines,
                            )
                        }
                        inLook?.invoke(value, row) ?: row()
                    }
                    footer?.invoke(this)
                }
            },
            main =
                marked?.takeIf { previewIn != null }?.let { pick ->
                    DialogAction(stringResource(R.string.common_ok)) { onSelect(pick) }
                },
            cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
        )
    }
    val pick = marked
    if (previewIn != null && pick != null) previewIn(pick, dialog) else dialog()
}

/**
 * A Look picker row's outline, drawn by the Look the row is in: its card corners (rounded, square,
 * or pill), the accent at its selected width on the chosen row, a hairline on the others.
 */
@Composable
private fun Modifier.lookOutline(selected: Boolean): Modifier =
    padding(vertical = Spacing.xxs)
        .clip(panelShape(PanelCorner.Card))
        .panelOutline(if (selected) PanelOutline.Selected else PanelOutline.Hairline, PanelCorner.Card)
