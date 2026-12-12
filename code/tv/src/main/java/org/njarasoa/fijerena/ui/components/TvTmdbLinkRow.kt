package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.utils.TmdbPageLink
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.components.modifiers.pickerFocus

/**
 * The Details tab's TMDB row, for every profile: the title's TMDB page address, one focus stop;
 * OK opens its QR code ([TvQrLinkDialog]), as a TV has no browser, and closing it returns focus
 * here. Without a [link] (no TMDB id) only a Nerd sees the row, with "None".
 */
@Composable
fun TvTmdbLinkRow(
    link: TmdbPageLink?,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.details_label_tmdb)
    if (link == null) {
        if (LocalNerd.current) TvDetailRow(label = label, value = stringResource(R.string.details_tmdb_none))
        return
    }
    var open by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val description = stringResource(R.string.details_tmdb_open)
    TvDetailRow(label = label) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                modifier
                    .pickerFocus(focused)
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = description }
                    // look-ok: a focusable value that opens its QR code, as the copy picker opens its list
                    .clickable { open = true },
        ) {
            CinemaText(text = link.shownUrl, modifier = Modifier.weight(1f, fill = false))
            // The "opens something" mark of every row (Settings' ›).
            TvIcon(imageVector = CinemaIcons.KeyboardArrowRight, contentDescription = null, tone = TextTone.Primary)
        }
    }
    if (open) {
        TvQrLinkDialog(
            title = stringResource(R.string.details_tmdb_page_title),
            url = link.url,
            shownUrl = link.shownUrl,
            onDismiss = {
                open = false
                refocus = true
            },
        )
    }
    LaunchedEffect(refocus) {
        if (refocus) {
            focusRequester.requestFocusWithRetry()
            refocus = false
        }
    }
}
