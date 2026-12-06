package org.njarasoa.fijerena.feature.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.SettingsRowKind
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.colorOf
import org.njarasoa.fijerena.core.ui.settings.settingsRowTarget
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.ui.components.CinemaRow
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * Section header of the grouped settings list (one per shared IA group). [description] says once
 * for the whole section where its settings live (e.g. "Applies to this device only"), as on TV.
 * [titleTone]: [TextTone.Danger] for the Danger Zone.
 */
@Composable
fun SettingsGroupHeader(
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    titleTone: TextTone = TextTone.Primary,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = Spacing.md, end = Spacing.md, top = Spacing.lg, bottom = Spacing.xs),
    ) {
        CinemaText(title, role = TextRole.Label, tone = titleTone)
        if (description != null) {
            CinemaText(description, role = TextRole.BodySmall, tone = TextTone.Secondary)
        }
    }
}

/**
 * A [SettingsGroupHeader] that is a tappable row: it ends with a chevron, and a tap on it calls
 * [onToggle] to show or hide the rows of its section. The caller keeps [expanded] (saved, so a
 * recreate and a return from a page keep it) and draws the rows only when it is true.
 */
@Composable
fun SettingsCollapsibleHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    titleTone: TextTone = TextTone.Primary,
) {
    CinemaRow(
        onClick = onToggle,
        modifier = modifier.padding(top = Spacing.md),
        onClickLabel = stringResource(if (expanded) R.string.settings_section_hide else R.string.settings_section_show),
        horizontalArrangement = Arrangement.Start,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CinemaText(title, role = TextRole.Label, tone = titleTone)
        }
        CinemaIcon(
            if (expanded) CinemaIcons.ExpandLess else CinemaIcons.ExpandMore,
            contentDescription = null,
            tone = TextTone.Secondary,
        )
    }
}

/**
 * One preference row: title, current value as [summary] (a String or an [AnnotatedString]),
 * optional [leading] content, and [trailing] content. [kind] says what a tap does: a
 * [SettingsRowKind.Navigation] row (a page, a picker) ends with a chevron when nothing explicit
 * is given; a [SettingsRowKind.Action] row (it runs at once, or after a confirm) has none, as on
 * TV. [titleRole]: [TextRole.Heading] when the title is a name (a profile).
 */
@Composable
fun SettingsListRow(
    title: String,
    summary: CharSequence? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    titleRole: TextRole = TextRole.Body,
    kind: SettingsRowKind = SettingsRowKind.Navigation,
) {
    val titleTone = if (enabled) TextTone.Primary else TextTone.Disabled
    val summaryTone = if (enabled) TextTone.Secondary else TextTone.Disabled
    CinemaRow(
        onClick = onClick,
        // A search result for this row scrolls here, and opens its dialog through onClick.
        modifier = Modifier.settingsRowTarget(title, onClick),
        enabled = enabled,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.width(Spacing.sm))
        }
        Column(modifier = Modifier.weight(1f)) {
            CinemaText(title, role = titleRole, tone = titleTone)
            if (summary != null) {
                if (summary is AnnotatedString) {
                    CinemaText(summary, tone = summaryTone)
                } else {
                    CinemaText(summary.toString(), tone = summaryTone)
                }
            }
        }
        when {
            trailing != null -> {
                Spacer(modifier = Modifier.width(Spacing.sm))
                trailing()
            }

            onClick != null && kind == SettingsRowKind.Navigation -> {
                CinemaIcon(
                    CinemaIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tone = summaryTone,
                )
            }
        }
    }
}
