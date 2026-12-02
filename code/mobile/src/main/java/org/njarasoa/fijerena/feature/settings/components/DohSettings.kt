package org.njarasoa.fijerena.feature.settings.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.network.DohService
import org.njarasoa.fijerena.core.player.network.SecureDns
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.dohServiceText
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog

/**
 * Settings → Admin → This Device → DNS over HTTPS on the phone: the service in use as the row's
 * summary; a tap opens the choices (Off, the built-in services, Custom). Custom opens a dialog to
 * type its https address; [onChange] gets the service, and for Custom the address.
 */
@Composable
fun DohSettingsRow(
    service: DohService,
    customUrl: String,
    onChange: (DohService, String?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    var editingCustom by remember { mutableStateOf(false) }
    SettingsListRow(
        title = stringResource(R.string.settings_doh_title),
        summary = dohServiceText(service).asString(),
        onClick = { picking = true },
    )
    if (picking) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_doh_title),
            options = DohService.entries.map { dohServiceText(it).asString() to it },
            selected = service,
            onSelect = { picked ->
                picking = false
                if (picked == DohService.CUSTOM) editingCustom = true else onChange(picked, null)
            },
            onDismiss = { picking = false },
            footer = {
                CinemaText(
                    stringResource(R.string.settings_doh_desc),
                    modifier = Modifier.padding(top = CinemaSpacing.dialogBody),
                    role = TextRole.Caption,
                    tone = TextTone.Secondary,
                )
            },
        )
    }
    if (editingCustom) {
        DohCustomDialog(
            initial = customUrl,
            onSave = {
                onChange(DohService.CUSTOM, it)
                editingCustom = false
            },
            onDismiss = { editingCustom = false },
        )
    }
}

/** The Custom address: Save keeps it only when it is an https address with a host name. */
@Composable
private fun DohCustomDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var invalid by remember { mutableStateOf(false) }
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.settings_doh_custom_title),
        text = {
            CinemaTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                label = stringResource(R.string.settings_doh_custom_label),
                keyboardOptions = FieldKeyboards.Url,
                supportingText =
                    stringResource(if (invalid) R.string.settings_doh_custom_error else R.string.settings_doh_custom_hint),
                isError = invalid,
                singleLine = true,
            )
        },
        main =
            DialogAction(stringResource(R.string.provider_save_button)) {
                if (SecureDns.parseCustomUrl(text) != null) onSave(text.trim()) else invalid = true
            },
        cancel = DialogAction(stringResource(R.string.common_cancel)) { onDismiss() },
    )
}
