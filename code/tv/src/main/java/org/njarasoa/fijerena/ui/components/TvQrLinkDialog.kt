package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.QrCode
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.ui.theme.LocalUiScale
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.scaled

/**
 * A link's QR code beside its address ([shownUrl], without "https://"): a phone camera opens the
 * page [url] the TV can't. Settings → About's links and a title's TMDB row open it.
 */
@Composable
fun TvQrLinkDialog(
    title: String,
    url: String,
    shownUrl: String,
    onDismiss: () -> Unit,
) {
    val scale = LocalUiScale.current
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        wide = true,
        text = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg.scaled(scale)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // look-ok: the QR code's size is what a phone camera needs to scan it from the sofa, not a look
                QrCode(text = url, size = 220.dp, contentDescription = stringResource(R.string.about_qr_description, shownUrl))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm.scaled(scale))) {
                    CinemaText(shownUrl, role = TextRole.Body, tone = TextTone.Primary)
                    CinemaText(stringResource(R.string.about_qr_hint), role = TextRole.Body, tone = TextTone.Secondary)
                }
            }
        },
        cancel = DialogAction(stringResource(R.string.common_close), onClick = onDismiss),
    )
}
