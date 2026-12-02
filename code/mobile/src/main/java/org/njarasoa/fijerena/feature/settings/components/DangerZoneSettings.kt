package org.njarasoa.fijerena.feature.settings.components

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.njarasoa.fijerena.core.network.profile.ProfilePins
import org.njarasoa.fijerena.core.player.diagnostics.restartProcess
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.SettingsRowKind
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.rememberPinPromptState
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.viewmodels.DangerAction
import org.njarasoa.fijerena.core.ui.viewmodels.DangerDialog
import org.njarasoa.fijerena.core.ui.viewmodels.DangerZoneViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.dangerDialogText
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.PinDialog

/**
 * The Danger Zone, the end of Admin → This Device, as on TV: the actions that change the whole
 * device ([DangerAction]), under a heading in the danger colour, each one asking first.
 * [onClearGuide] runs the guide's own Clear Everything; [onBackUp] the Back Up to a File flow,
 * which calls [DangerZoneViewModel.backedUp] after a save. Reset App asks the PIN of the profile
 * in use ([profileId], [profileName]) when it has one.
 */
@Composable
fun DangerZoneRows(
    viewModel: DangerZoneViewModel,
    pins: ProfilePins,
    profileId: String?,
    profileName: String,
    onClearGuide: () -> Unit,
    onBackUp: () -> Unit,
) {
    val activity = LocalActivity.current
    val restart = { activity?.let(::restartProcess) ?: Unit }
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    val inSyncGroup by viewModel.inSyncGroup.collectAsStateWithLifecycle()

    SettingsGroupHeader(stringResource(R.string.provider_section_danger_zone), titleTone = TextTone.Danger)
    DangerAction.visible(inSyncGroup).forEach { action ->
        SettingsListRow(
            title = stringResource(action.titleRes),
            summary = stringResource(action.descriptionRes),
            onClick = { viewModel.open(action) },
            kind = SettingsRowKind.Action,
        )
    }

    dialog?.let { open ->
        if (open == DangerDialog.ResetAppPin) {
            profileId?.let { id ->
                PinDialog(
                    state =
                        rememberPinPromptState(pins, PinRequest.Check(id, stringResource(R.string.pin_enter_for, profileName))) {
                            viewModel.pinAccepted(restart)
                        },
                    onCancel = viewModel::dismiss,
                )
            }
        } else {
            DangerZoneDialog(open, viewModel, restart, onClearGuide, onBackUp)
        }
    }
}

@Composable
private fun DangerZoneDialog(
    dialog: DangerDialog,
    viewModel: DangerZoneViewModel,
    restart: () -> Unit,
    onClearGuide: () -> Unit,
    onBackUp: () -> Unit,
) {
    dangerDialogText(dialog)?.let { text ->
        val confirm =
            text.confirmRes?.let { label ->
                DialogAction(stringResource(label)) {
                    if (dialog == DangerDialog.ClearGuide) onClearGuide()
                    viewModel.confirm(restart)
                }
            }
        CinemaAlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = stringResource(text.titleRes),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(CinemaSpacing.dialogBody)) {
                    CinemaText(stringResource(text.messageRes), tone = TextTone.Secondary)
                    text.backedUpRes?.let { CinemaText(stringResource(it), tone = TextTone.Success) }
                }
            },
            main = confirm.takeIf { text.main },
            danger = confirm.takeIf { !text.main },
            others =
                if (text.backUp) {
                    listOf(
                        DialogAction(stringResource(R.string.settings_reset_app_backup), onClick = onBackUp),
                    )
                } else {
                    emptyList()
                },
            cancel = confirm?.let { DialogAction(stringResource(R.string.common_cancel), onClick = viewModel::dismiss) },
        )
    }
}
