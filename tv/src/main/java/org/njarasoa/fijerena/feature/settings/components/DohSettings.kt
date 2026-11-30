package org.njarasoa.fijerena.feature.settings.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.network.DohService
import org.njarasoa.fijerena.core.player.network.SecureDns
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.claimFirstField
import org.njarasoa.fijerena.core.ui.components.dohServiceText
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.components.modifiers.tvDpadEscape

/**
 * Settings → Admin → This Device → DNS over HTTPS on TV: the service in use as the row's value;
 * OK opens its picker ([DohPickerPane]). While [editingCustom] is true, the dialog to type the
 * Custom address is open (Custom picked in the picker); it closes with [onCloseCustom], and focus
 * comes back to this row.
 */
@Composable
fun DohSettingsRow(
    service: DohService,
    customUrl: String,
    onOpenPicker: () -> Unit,
    editingCustom: Boolean,
    onSaveCustom: (String) -> Unit,
    onCloseCustom: () -> Unit,
    rowFocusRequester: FocusRequester? = null,
) {
    val rowFocus = remember { FocusRequester() }
    var closed by remember { mutableStateOf(false) }
    LaunchedEffect(closed) {
        if (closed) rowFocus.requestFocusWithRetry()
        closed = false
    }
    SettingsRow(
        title = stringResource(R.string.settings_doh_title),
        description = stringResource(R.string.settings_doh_desc),
        value = dohServiceText(service).asString(),
        onClick = onOpenPicker,
        modifier = Modifier.focusRequester(rowFocus),
        focusRequester = rowFocusRequester,
    )
    if (editingCustom) {
        DohCustomDialog(
            initial = customUrl,
            onSave = {
                onSaveCustom(it)
                onCloseCustom()
                closed = true
            },
            onDismiss = {
                onCloseCustom()
                closed = true
            },
        )
    }
}

/** The DNS over HTTPS choices: Off, the built-in services, Custom. OK on Custom opens its dialog. */
@Composable
fun DohPickerPane(
    service: DohService,
    onPick: (DohService) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPickerPane(
        title = stringResource(R.string.settings_doh_title),
        options = DohService.entries.map { PickerOption(dohServiceText(it).asString(), it) },
        selectedValue = service,
        onPick = onPick,
        onBack = onBack,
    )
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
            // The dialog opens on the field, not on Save (DialogFirstField, CONTRIBUTING focus rules).
            val firstField = claimFirstField()
            // The one text field look (CinemaTextField), as every other TV field while it is edited.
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
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (firstField != null) Modifier.focusRequester(firstField) else Modifier)
                        .tvDpadEscape(),
            )
        },
        main =
            DialogAction(stringResource(R.string.provider_save_button)) {
                if (SecureDns.parseCustomUrl(text) != null) onSave(text.trim()) else invalid = true
            },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}
