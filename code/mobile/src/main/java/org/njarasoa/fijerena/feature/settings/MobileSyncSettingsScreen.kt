package org.njarasoa.fijerena.feature.settings

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.network.sync.DeviceBuild
import org.njarasoa.fijerena.core.network.sync.DeviceReport
import org.njarasoa.fijerena.core.network.sync.MoveState
import org.njarasoa.fijerena.core.network.sync.OldServerState
import org.njarasoa.fijerena.core.network.sync.SyncPayloads
import org.njarasoa.fijerena.core.network.sync.SyncWire
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaDivider
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaSwitch
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.LiveSyncMoveLines
import org.njarasoa.fijerena.core.ui.components.LiveSyncOldServerLines
import org.njarasoa.fijerena.core.ui.components.LiveSyncProgressBar
import org.njarasoa.fijerena.core.ui.components.QrCode
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.currentFirstByName
import org.njarasoa.fijerena.core.ui.components.liveSyncConnectionLine
import org.njarasoa.fijerena.core.ui.components.liveSyncRelative
import org.njarasoa.fijerena.core.ui.components.liveSyncStatusLine
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.sync.DeviceBuildLine
import org.njarasoa.fijerena.core.ui.sync.DeviceTimeLines
import org.njarasoa.fijerena.core.ui.sync.SyncManager
import org.njarasoa.fijerena.core.ui.sync.isOlderBuild
import org.njarasoa.fijerena.core.ui.sync.nowPlayingLine
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModelFactory
import org.njarasoa.fijerena.core.ui.viewmodels.SyncSettingsViewModel
import org.njarasoa.fijerena.feature.settings.components.QrScanner
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.CinemaSwitchRow
import org.njarasoa.fijerena.ui.components.MobileScreenHeader
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaButtonStack
import org.njarasoa.fijerena.ui.components.buttons.CinemaDialogActionButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaOutlinedButton
import org.njarasoa.fijerena.ui.components.buttons.IconAction
import org.njarasoa.fijerena.ui.components.buttons.StackButton
import org.njarasoa.fijerena.ui.theme.MobileDimensions

/**
 * Settings → Live sync on a phone. A phone joins by scanning an invite, adds a phone by showing
 * one, and adds a TV by scanning the handoff code the TV shows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileSyncSettingsScreen(
    onBack: () -> Unit,
    onDeviceLogs: (deviceId: String, deviceName: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: SyncSettingsViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val (status, ui) = viewModel.state.collectAsStateWithLifecycle().value
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val deviceBuilds by viewModel.deviceBuilds.collectAsStateWithLifecycle()
    val deviceActivities by viewModel.deviceActivities.collectAsStateWithLifecycle()
    val deviceReports by viewModel.deviceReports.collectAsStateWithLifecycle()
    val shareNowPlaying by viewModel.shareNowPlaying.collectAsStateWithLifecycle()
    val shareLogs by viewModel.shareLogs.collectAsStateWithLifecycle()
    val stopStates by viewModel.stopStates.collectAsStateWithLifecycle()
    var scanning by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<SyncWire.Device?>(null) }
    var confirmStop by remember { mutableStateOf<SyncWire.Device?>(null) }
    var renaming by remember { mutableStateOf<SyncWire.Device?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    val moveUi by viewModel.moveUi.collectAsStateWithLifecycle()
    var moveDialog by remember { mutableStateOf(false) }
    var confirmPurge by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var confirmCancelMove by remember { mutableStateOf(false) }

    LaunchedEffect(status.linked) { if (status.linked) viewModel.loadDevices() }
    // The move rows ask only while this screen is open: when it opens, when a move ends or is
    // cancelled, and when the old server comes or goes (the sync server move plan).
    val moveEnded = moveUi.move !is MoveState.Running
    LaunchedEffect(status.linked, moveEnded, moveUi.oldServer) { if (status.linked) viewModel.loadMove() }
    // The move wrote its move record while the Cancel Move confirmation was open: the cancel is not allowed now.
    LaunchedEffect(moveUi.canCancel) { if (!moveUi.canCancel) confirmCancelMove = false }
    LaunchedEffect(ui.scanDone) {
        val done = ui.scanDone ?: return@LaunchedEffect
        val message = if (done == SyncSettingsViewModel.ScanResult.JOINED) R.string.live_sync_joined else R.string.live_sync_handed_over
        AppNotices.show(resources.getString(message))
        viewModel.consumeScanDone()
    }

    if (scanning) {
        BackHandler { scanning = false }
        QrScanner(
            onScanned = {
                scanning = false
                viewModel.onScanned(it)
            },
            onClose = { scanning = false },
        )
        return
    }

    Scaffold(
        topBar = {
            MobileScreenHeader(title = stringResource(R.string.live_sync_title), onBack = onBack)
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = CinemaSpacing.md,
                        top = CinemaSpacing.md,
                        end = CinemaSpacing.md,
                        bottom =
                            CinemaSpacing.md + LocalDockInset.current,
                    ),
            verticalArrangement = Arrangement.spacedBy(CinemaSpacing.md),
        ) {
            CinemaText(stringResource(R.string.live_sync_desc), tone = TextTone.Secondary)

            val qr = ui.handoffQr ?: ui.inviteQr
            when {
                qr != null -> {
                    PairingPanel(
                        qr = qr,
                        instructions =
                            stringResource(
                                if (ui.handoffQr !=
                                    null
                                ) {
                                    R.string.live_sync_handoff_instructions
                                } else {
                                    R.string.live_sync_invite_instructions
                                },
                            ),
                        onClose = { if (ui.handoffQr != null) viewModel.cancelHandoff() else viewModel.hideInvite() },
                    )
                }

                status.linked -> {
                    // The group moved to a server without this device: say where, above everything else.
                    moveUi.movedAway?.let { address ->
                        GlassPanel(modifier = Modifier.fillMaxWidth()) {
                            CinemaText(
                                stringResource(R.string.live_sync_moved_away, address),
                                modifier = Modifier.padding(CinemaSpacing.md),
                                tone = TextTone.Warning,
                            )
                        }
                    }
                    LinkedPanel(
                        status = status,
                        busy = ui.busy,
                        onSyncNow = viewModel::syncNow,
                        onResyncAll = viewModel::resyncAll,
                        onReconnect = viewModel::reconnectNow,
                        onAddDevice = viewModel::showInvite,
                        onScan = { scanning = true },
                        devices = {
                            DevicesPanel(
                                devices = ui.devices,
                                nowPlaying = nowPlaying,
                                builds = deviceBuilds,
                                activities = deviceActivities,
                                reports = if (LocalNerd.current) deviceReports else null,
                                stopStates = stopStates,
                                onStop = { confirmStop = it },
                                onRename = { renaming = it },
                                onLogs = { onDeviceLogs(it.id, it.name) },
                                onRemove = { confirmRemove = it },
                            )
                        },
                    )
                    ShareNowPlayingRow(shareNowPlaying, viewModel::setShareNowPlaying)
                    CinemaSwitchRow(
                        checked = shareLogs,
                        onCheckedChange = viewModel::setShareLogs,
                        label = stringResource(R.string.live_sync_share_logs),
                        supportingText = stringResource(R.string.live_sync_share_logs_desc),
                    )
                    moveUi.oldServer?.let { address ->
                        OldServerPanel(
                            address = address,
                            moveUi = moveUi,
                            onPurge = { confirmPurge = true },
                            onForget = { confirmForget = true },
                        )
                    }
                    MovePanel(moveUi = moveUi, onMove = { moveDialog = true }, onCancel = { confirmCancelMove = true })
                    CinemaButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.Danger) {
                        CinemaText(stringResource(R.string.live_sync_leave), role = TextRole.Label, tone = TextTone.Inherit)
                    }
                }

                else -> {
                    SetupPanel(ui, viewModel, onScan = { scanning = true })
                }
            }

            ui.error?.let { CinemaText(it, tone = TextTone.Danger) }
        }
    }

    confirmRemove?.let { device ->
        ConfirmDialog(
            title = stringResource(R.string.live_sync_device_remove_title, device.name),
            message = stringResource(R.string.live_sync_device_remove_message),
            confirm = stringResource(R.string.live_sync_device_remove),
            onConfirm = {
                viewModel.revoke(device.id)
                confirmRemove = null
            },
            onDismiss = { confirmRemove = null },
        )
    }
    renaming?.let { device ->
        RenameDialog(
            device = device,
            onSave = { name ->
                viewModel.rename(device.id, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    confirmStop?.let { device ->
        ConfirmDialog(
            title = stringResource(R.string.live_sync_stop_title, device.name),
            message = stringResource(R.string.live_sync_stop_message),
            confirm = stringResource(R.string.live_sync_stop),
            onConfirm = {
                viewModel.requestStop(device.id)
                confirmStop = null
            },
            onDismiss = { confirmStop = null },
        )
    }
    if (moveDialog) {
        MoveDialog(
            moveUi = moveUi,
            onUrlChanged = viewModel::onMoveUrlChanged,
            onCheck = viewModel::checkMoveTarget,
            onMove = { secret ->
                viewModel.startMove(secret)
                moveDialog = false
            },
            onDismiss = {
                viewModel.dismissMove()
                moveDialog = false
            },
        )
    }
    if (confirmPurge) {
        moveUi.oldServer?.let { address ->
            ConfirmDialog(
                title = stringResource(R.string.live_sync_old_server_purge_title),
                message = stringResource(R.string.live_sync_old_server_purge_message, address),
                confirm = stringResource(R.string.live_sync_old_server_purge),
                onConfirm = {
                    viewModel.purgeOldServer()
                    confirmPurge = false
                },
                onDismiss = { confirmPurge = false },
            )
        }
    }
    if (confirmForget) {
        moveUi.oldServer?.let { address ->
            ConfirmDialog(
                title = stringResource(R.string.live_sync_old_server_forget_title),
                message = stringResource(R.string.live_sync_old_server_forget_message, address),
                confirm = stringResource(R.string.live_sync_old_server_forget),
                onConfirm = {
                    viewModel.forgetOldServer()
                    confirmForget = false
                },
                onDismiss = { confirmForget = false },
            )
        }
    }
    if (confirmCancelMove) {
        status.serverUrl?.let { address ->
            ConfirmDialog(
                title = stringResource(R.string.live_sync_move_cancel_title),
                message = stringResource(R.string.live_sync_move_cancel_message, address),
                confirm = stringResource(R.string.live_sync_move_cancel),
                dismiss = stringResource(R.string.common_back),
                onConfirm = {
                    viewModel.cancelMove()
                    confirmCancelMove = false
                },
                onDismiss = { confirmCancelMove = false },
            )
        }
    }
    if (confirmLeave) {
        ConfirmDialog(
            title = stringResource(R.string.live_sync_leave_title),
            message = stringResource(R.string.live_sync_leave_message),
            confirm = stringResource(R.string.live_sync_leave),
            onConfirm = {
                viewModel.leave()
                confirmLeave = false
            },
            onDismiss = { confirmLeave = false },
        )
    }
}

@Composable
private fun SetupPanel(
    ui: SyncSettingsViewModel.Ui,
    viewModel: SyncSettingsViewModel,
    onScan: () -> Unit,
) {
    var setupSecret by remember { mutableStateOf("") }
    // Joining needs no address: the invite carries it.
    CinemaButton(onClick = onScan, modifier = Modifier.fillMaxWidth(), enabled = !ui.busy) {
        CinemaText(stringResource(R.string.live_sync_join_scan), role = TextRole.Label, tone = TextTone.Inherit)
    }
    CinemaDivider()
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CinemaSpacing.md), verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm)) {
            CinemaTextField(
                value = ui.serverUrl,
                onValueChange = viewModel::onServerUrlChanged,
                label = stringResource(R.string.live_sync_server_label),
                placeholder = stringResource(R.string.live_sync_server_hint),
                singleLine = true,
                keyboardOptions = FieldKeyboards.Url,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!ui.serverChecked) {
                CinemaOutlinedButton(onClick = viewModel::checkServer, enabled = ui.serverUrl.isNotBlank() && !ui.busy) {
                    CinemaText(stringResource(R.string.live_sync_check_server), role = TextRole.Label, tone = TextTone.Inherit)
                }
            } else {
                CinemaText(stringResource(R.string.live_sync_server_found), tone = TextTone.Success)
                if (ui.setupSecretRequired) {
                    CinemaTextField(
                        value = setupSecret,
                        onValueChange = { setupSecret = it },
                        label = stringResource(R.string.live_sync_setup_secret_label),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = FieldKeyboards.Password,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CinemaButton(
                    onClick = { viewModel.createAccount(setupSecret) },
                    enabled = !ui.busy && (!ui.setupSecretRequired || setupSecret.isNotBlank()),
                ) { CinemaText(stringResource(R.string.live_sync_create), role = TextRole.Label, tone = TextTone.Inherit) }
            }
        }
    }
}

@Composable
private fun PairingPanel(
    qr: String,
    instructions: String,
    onClose: () -> Unit,
) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(CinemaSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CinemaSpacing.md),
        ) {
            QrCode(text = qr, size = MobileDimensions.qrCodeSize, contentDescription = stringResource(R.string.live_sync_qr_description))
            CinemaText(instructions)
            CinemaText(stringResource(R.string.live_sync_waiting), role = TextRole.BodySmall, tone = TextTone.Secondary)
            CinemaOutlinedButton(onClick = onClose) {
                CinemaText(stringResource(R.string.common_cancel), role = TextRole.Label, tone = TextTone.Inherit)
            }
        }
    }
}

@Composable
private fun LinkedPanel(
    status: SyncManager.Status,
    busy: Boolean,
    onSyncNow: () -> Unit,
    onResyncAll: () -> Unit,
    onReconnect: () -> Unit,
    onAddDevice: () -> Unit,
    onScan: () -> Unit,
    /** The collapsible devices list, between the status lines and the buttons. */
    devices: @Composable () -> Unit,
) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CinemaSpacing.md), verticalArrangement = Arrangement.spacedBy(CinemaSpacing.xs)) {
            CinemaText(
                liveSyncStatusLine(status),
                role = TextRole.Heading,
                tone = if (status.lastError != null && !status.syncing) TextTone.Danger else TextTone.Accent,
            )
            // A pass that runs long fills a bar under the line (the sync progress plan).
            LiveSyncProgressBar(status)
            if (LocalNerd.current && status.lastError != null) {
                CinemaText("[dev] ${status.lastError}", role = TextRole.BodySmall)
            }
            CinemaText(
                stringResource(R.string.live_sync_server_line, status.serverUrl.orEmpty()),
                role = TextRole.BodySmall,
                tone = TextTone.Secondary,
            )
            liveSyncConnectionLine(status)?.let { line ->
                CinemaText(line, role = TextRole.BodySmall, tone = if (status.connected) TextTone.Secondary else TextTone.Warning)
            }
            devices()
            // One stack of buttons of the same size; one main action (Add a device) per card (M-11).
            CinemaButtonStack(
                buttons =
                    listOf(
                        StackButton(stringResource(R.string.live_sync_add_device), ButtonKind.Main, !busy, onAddDevice),
                        StackButton(stringResource(R.string.live_sync_scan_code), enabled = !busy, onClick = onScan),
                        StackButton(stringResource(R.string.live_sync_now), enabled = !status.syncing, onClick = onSyncNow),
                        StackButton(stringResource(R.string.live_sync_full_resync), enabled = !status.syncing, onClick = onResyncAll),
                    ) +
                        listOfNotNull(
                            StackButton(stringResource(R.string.live_sync_reconnect_now), onClick = onReconnect).takeIf {
                                status.reconnectAt !=
                                    null
                            },
                        ),
                modifier = Modifier.padding(top = CinemaSpacing.xs),
            )
        }
    }
}

@Composable
private fun DevicesPanel(
    devices: List<SyncWire.Device>?,
    nowPlaying: Map<String, SyncPayloads.NowPlaying>,
    /** Each device's reported build, by device id (the device builds plan). */
    builds: Map<String, DeviceBuild>,
    /** When a person last used each device, by device id (the background sync ping plan). */
    activities: Map<String, DeviceActivity>,
    /**
     * Each device's report, by device id, for a Nerd; null for anyone else, who sees no report line
     * and no Logs action (the device diagnostics sync plan).
     */
    reports: Map<String, DeviceReport>?,
    stopStates: Map<String, SyncSettingsViewModel.StopState>,
    onStop: (SyncWire.Device) -> Unit,
    onRename: (SyncWire.Device) -> Unit,
    onLogs: (SyncWire.Device) -> Unit,
    onRemove: (SyncWire.Device) -> Unit,
) {
    devices?.filterNot { it.revoked }?.let { active ->
        DevicesList(active, nowPlaying, builds, activities, reports, stopStates, onStop, onRename, onLogs, onRemove)
    }
}

@Composable
private fun DevicesList(
    active: List<SyncWire.Device>,
    nowPlaying: Map<String, SyncPayloads.NowPlaying>,
    builds: Map<String, DeviceBuild>,
    activities: Map<String, DeviceActivity>,
    reports: Map<String, DeviceReport>?,
    stopStates: Map<String, SyncSettingsViewModel.StopState>,
    onStop: (SyncWire.Device) -> Unit,
    onRename: (SyncWire.Device) -> Unit,
    onLogs: (SyncWire.Device) -> Unit,
    onRemove: (SyncWire.Device) -> Unit,
) {
    val listedBuilds = active.mapNotNull { builds[it.id] }
    // Open at first; this device first, then by name.
    var expanded by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
            modifier =
                Modifier
                    .fillMaxWidth()
                    // look-ok: a header that opens and closes its list, not a list row
                    .clickable(
                        onClickLabel =
                            stringResource(if (expanded) R.string.live_sync_devices_hide else R.string.live_sync_devices_show),
                    ) { expanded = !expanded }
                    .padding(vertical = CinemaSpacing.xs),
        ) {
            CinemaText(
                "${stringResource(R.string.live_sync_devices_title)} (${active.size})",
                role = TextRole.Heading,
                tone = TextTone.Primary,
                modifier = Modifier.weight(1f),
            )
            // Decorative: the header's click label says what a tap does.
            CinemaIcon(
                imageVector = if (expanded) CinemaIcons.ExpandLess else CinemaIcons.ExpandMore,
                contentDescription = null,
                tone = TextTone.Secondary,
            )
        }
        if (expanded) {
            active.currentFirstByName().forEach { device ->
                // The actions go on their own line under the text, so each text line has the
                // panel's full width on a phone.
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        CinemaText(device.name, role = TextRole.Heading)
                        // A playing device's status line says it is there; last seen only when idle.
                        if (device.current) {
                            CinemaText(
                                stringResource(R.string.live_sync_device_this),
                                role = TextRole.BodySmall,
                                tone = TextTone.Secondary,
                            )
                        } else if (device.id !in nowPlaying) {
                            DeviceTimeLines(device.lastSeen, activities[device.id])
                        }
                        DeviceBuildLine(builds[device.id], isOlderBuild(builds[device.id], listedBuilds))
                        // This device's own logs are in Settings → About → Logs.
                        nowPlaying[device.id]?.let {
                            CinemaText(nowPlayingLine(it), role = TextRole.BodySmall, tone = TextTone.Accent)
                        }
                        stopStates[device.id]?.let { state ->
                            CinemaText(
                                if (state == SyncSettingsViewModel.StopState.STOPPING) {
                                    stringResource(R.string.live_sync_stopping)
                                } else {
                                    stringResource(R.string.live_sync_stop_unreachable, device.name)
                                },
                                role = TextRole.BodySmall,
                                tone =
                                    if (state ==
                                        SyncSettingsViewModel.StopState.STOPPING
                                    ) {
                                        TextTone.Secondary
                                    } else {
                                        TextTone.Danger
                                    },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Remote Stop — phone app only (never on TV): another device's current
                        // playback, once it says which session it is. Hidden while a Stop is on its way.
                        val canStop = !device.current && nowPlaying[device.id]?.sessionId != null
                        if (canStop && stopStates[device.id] != SyncSettingsViewModel.StopState.STOPPING) {
                            IconAction(
                                onClick = { onStop(device) },
                                icon = Icons.Filled.Stop,
                                label = stringResource(R.string.live_sync_stop),
                                tone = TextTone.Danger,
                            )
                        }
                        IconAction(
                            onClick = { onRename(device) },
                            icon = CinemaIcons.Edit,
                            label = stringResource(R.string.live_sync_device_rename),
                        )
                        if (reports != null && !device.current) {
                            IconAction(
                                onClick = { onLogs(device) },
                                icon = CinemaIcons.Logs,
                                label = stringResource(R.string.settings_diagnostics_title),
                            )
                        }
                        if (!device.current) {
                            IconAction(
                                onClick = { onRemove(device) },
                                icon = CinemaIcons.Delete,
                                label = stringResource(R.string.live_sync_device_remove),
                                tone = TextTone.Danger,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareNowPlayingRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    CinemaSwitchRow(
        checked = checked,
        onCheckedChange = onCheckedChange,
        label = stringResource(R.string.live_sync_share_playing),
        supportingText = stringResource(R.string.live_sync_share_playing_desc),
    )
}

/**
 * Move to another server, with Cancel move under it while a move runs or stopped, and under them how
 * far a move is or why a button is disabled (the sync server move plan).
 */
@Composable
internal fun MovePanel(
    moveUi: SyncSettingsViewModel.MoveUi,
    onMove: () -> Unit,
    onCancel: () -> Unit,
) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CinemaSpacing.md), verticalArrangement = Arrangement.spacedBy(CinemaSpacing.xs)) {
            CinemaButton(onClick = onMove, modifier = Modifier.fillMaxWidth(), enabled = moveUi.canMove, kind = ButtonKind.Other) {
                CinemaText(stringResource(R.string.live_sync_move), role = TextRole.Label, tone = TextTone.Inherit)
            }
            if (moveUi.showCancel) {
                CinemaButton(onClick = onCancel, modifier = Modifier.fillMaxWidth(), enabled = moveUi.canCancel, kind = ButtonKind.Other) {
                    CinemaText(stringResource(R.string.live_sync_move_cancel), role = TextRole.Label, tone = TextTone.Inherit)
                }
            }
            LiveSyncMoveLines(moveUi.move, moveUi.block, moveUi.blockLoaded, moveUi.blockError)
        }
    }
}

/**
 * The old server after a move: its address, what it answered, and Purge old server (disabled while
 * devices have not moved) or Forget old server (when it did not answer, or can't delete data).
 */
@Composable
internal fun OldServerPanel(
    address: String,
    moveUi: SyncSettingsViewModel.MoveUi,
    onPurge: () -> Unit,
    onForget: () -> Unit,
) {
    val state = moveUi.oldServerState
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CinemaSpacing.md), verticalArrangement = Arrangement.spacedBy(CinemaSpacing.xs)) {
            LiveSyncOldServerLines(address, state, moveUi.oldServerError)
            if (state is OldServerState.NotMoved || state == OldServerState.Ready) {
                CinemaButton(
                    onClick = onPurge,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state == OldServerState.Ready && !moveUi.oldServerBusy,
                    kind = ButtonKind.Danger,
                ) { CinemaText(stringResource(R.string.live_sync_old_server_purge), role = TextRole.Label, tone = TextTone.Inherit) }
            }
            if (state is OldServerState.Unreachable || state == OldServerState.NoPurge) {
                CinemaButton(
                    onClick = onForget,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !moveUi.oldServerBusy,
                    kind = ButtonKind.Other,
                ) { CinemaText(stringResource(R.string.live_sync_old_server_forget), role = TextRole.Label, tone = TextTone.Inherit) }
            }
        }
    }
}

/**
 * Move to Another Server: the new address, checked first; then the setup secret when that server
 * asks for one, and Move. The move then shows its progress under the button on the screen. The
 * keyboard's Go key on the address does Check server; the body scrolls when the keyboard leaves
 * little room.
 */
@Composable
private fun MoveDialog(
    moveUi: SyncSettingsViewModel.MoveUi,
    onUrlChanged: (String) -> Unit,
    onCheck: () -> Unit,
    onMove: (setupSecret: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var setupSecret by remember { mutableStateOf("") }
    val canCheck = moveUi.targetUrl.isNotBlank() && !moveUi.checking
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.live_sync_move_title),
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(CinemaSpacing.dialogBody),
            ) {
                CinemaText(stringResource(R.string.live_sync_move_desc), tone = TextTone.Secondary)
                CinemaTextField(
                    value = moveUi.targetUrl,
                    onValueChange = onUrlChanged,
                    label = stringResource(R.string.live_sync_move_server_label),
                    placeholder = stringResource(R.string.live_sync_server_hint),
                    singleLine = true,
                    keyboardOptions = FieldKeyboards.Url.copy(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (!moveUi.targetChecked && canCheck) onCheck() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (moveUi.targetChecked) {
                    CinemaText(stringResource(R.string.live_sync_server_found), tone = TextTone.Success)
                    if (moveUi.targetSecretRequired) {
                        CinemaTextField(
                            value = setupSecret,
                            onValueChange = { setupSecret = it },
                            label = stringResource(R.string.live_sync_setup_secret_label),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = FieldKeyboards.Password,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    CinemaText(stringResource(R.string.live_sync_move_confirm), tone = TextTone.Secondary)
                }
                moveUi.targetError?.let { CinemaText(it, tone = TextTone.Danger) }
            }
        },
        main =
            if (moveUi.targetChecked) {
                DialogAction(
                    stringResource(R.string.live_sync_move_start),
                    enabled = !moveUi.targetSecretRequired || setupSecret.isNotBlank(),
                ) { onMove(setupSecret) }
            } else {
                DialogAction(
                    stringResource(R.string.live_sync_check_server),
                    enabled = canCheck,
                    onClick = onCheck,
                )
            },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

/** Names a device for the whole group; empty goes back to its model's name. */
@Composable
private fun RenameDialog(
    device: SyncWire.Device,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(device.id) { mutableStateOf(device.name) }
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.live_sync_device_rename_title, device.name),
        text = {
            CinemaTextField(
                value = name,
                onValueChange = { name = it.take(AppSettings.MAX_DEVICE_NAME_LENGTH) },
                label = stringResource(R.string.live_sync_device_name_label),
                keyboardOptions = FieldKeyboards.Name,
                supportingText = stringResource(R.string.live_sync_device_name_hint),
                singleLine = true,
            )
        },
        main = DialogAction(stringResource(R.string.provider_save_button)) { onSave(name) },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = stringResource(R.string.common_cancel),
) {
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = { CinemaText(message, tone = TextTone.Secondary) },
        danger = DialogAction(confirm, onClick = onConfirm),
        cancel = DialogAction(dismiss, onClick = onDismiss),
    )
}
