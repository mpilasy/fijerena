package org.njarasoa.fijerena.core.ui.viewmodels

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.AppDataReset
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.profile.ProfilePins
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.sync.SyncAccountStore
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.image.ImageCache
import org.njarasoa.fijerena.core.ui.sync.SyncManager
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.utils.launchGuarded
import org.njarasoa.fijerena.core.ui.sync.leaveSyncGroup as leaveGroup

/**
 * The rows of the Danger Zone (Admin → This Device, both apps), in their order: the actions that
 * change the whole device. Each row asks first. A new row is a new entry here, its dialog in
 * [DangerDialog] and [dangerDialogText], and its step in [DangerZoneViewModel.confirm].
 */
enum class DangerAction(
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
) {
    RESTART_APP(R.string.settings_restart_app_title, R.string.settings_restart_app_desc),
    CLEAR_IMAGE_CACHE(R.string.settings_clear_image_cache_title, R.string.settings_clear_image_cache_desc),
    CLEAR_GUIDE(R.string.settings_clear_guide_title, R.string.settings_clear_guide_desc),
    CLEAR_CATALOGUE(R.string.settings_clear_catalogue_title, R.string.settings_clear_catalogue_desc),

    /** Shown only while the device is in a live sync group. */
    LEAVE_SYNC_GROUP(R.string.settings_leave_sync_group_title, R.string.settings_leave_sync_group_desc),
    RESET_SETTINGS(R.string.settings_reset_settings_title, R.string.settings_reset_settings_desc),
    RESET_APP(R.string.settings_reset_app_title, R.string.settings_reset_app_desc),
    ;

    companion object {
        /** The rows to show: Leave Sync Group only while [inSyncGroup]. */
        fun visible(inSyncGroup: Boolean): List<DangerAction> = entries.filter { it != LEAVE_SYNC_GROUP || inSyncGroup }
    }
}

/** The dialog open on the Danger Zone; null when none is. */
sealed interface DangerDialog {
    /** Restart App's question; [playing]: something plays, and the text says that it stops. */
    data class RestartApp(
        val playing: Boolean,
    ) : DangerDialog

    data object ClearImageCache : DangerDialog

    data object ClearGuide : DangerDialog

    data object ClearCatalogue : DangerDialog

    data object LeaveSyncGroup : DangerDialog

    data object ResetSettings : DangerDialog

    /** Reset App's first question, with Back Up First; [backedUp]: a backup was saved from it. */
    data class ResetApp(
        val backedUp: Boolean = false,
    ) : DangerDialog

    /** The PIN of the profile in use, when it has one: the screen shows its PIN pad. */
    data object ResetAppPin : DangerDialog

    /** No PIN to ask: Reset App asks a second time instead. */
    data object ResetAppConfirm : DangerDialog

    /** Reset App leaves the sync group first; no action until it is done. */
    data object ResetAppLeaving : DangerDialog

    /** The sync server could not be reached: reset anyway? The device is still in the group. */
    data object ResetAppLeaveFailed : DangerDialog
}

/**
 * A Danger Zone dialog's text: [titleRes], [messageRes] and the confirm action [confirmRes]
 * (null: no action, Reset App is busy), as a danger action unless [main]. [backUp]: the dialog
 * also has Back Up First; [backedUpRes] is the line under the message once a backup is saved.
 */
data class DangerDialogText(
    @StringRes val titleRes: Int,
    @StringRes val messageRes: Int,
    @StringRes val confirmRes: Int?,
    val main: Boolean = false,
    val backUp: Boolean = false,
    @StringRes val backedUpRes: Int? = null,
)

/** The text of [dialog]; null for the PIN pad, which has its own. */
fun dangerDialogText(dialog: DangerDialog): DangerDialogText? =
    when (dialog) {
        is DangerDialog.RestartApp -> {
            DangerDialogText(
                R.string.settings_restart_app_confirm_title,
                if (dialog.playing) {
                    R.string.settings_restart_app_confirm_message_playing
                } else {
                    R.string.settings_restart_app_confirm_message
                },
                R.string.settings_restart_app_confirm,
                main = true,
            )
        }

        DangerDialog.ClearImageCache -> {
            DangerDialogText(
                R.string.device_info_clear_image_cache_title,
                R.string.device_info_clear_image_cache_message,
                R.string.provider_clear_button,
            )
        }

        DangerDialog.ClearGuide -> {
            DangerDialogText(R.string.epg_clear_db_confirm_title, R.string.epg_clear_db_confirm_message, R.string.epg_clear_everything_btn)
        }

        DangerDialog.ClearCatalogue -> {
            DangerDialogText(
                R.string.settings_clear_catalogue_confirm_title,
                R.string.settings_clear_catalogue_confirm_message,
                R.string.provider_clear_button,
            )
        }

        DangerDialog.LeaveSyncGroup -> {
            DangerDialogText(R.string.live_sync_leave_title, R.string.live_sync_leave_message, R.string.live_sync_leave)
        }

        DangerDialog.ResetSettings -> {
            DangerDialogText(
                R.string.settings_reset_settings_confirm_title,
                R.string.settings_reset_settings_confirm_message,
                R.string.settings_reset_settings_confirm,
            )
        }

        is DangerDialog.ResetApp -> {
            DangerDialogText(
                R.string.settings_reset_app_confirm_title,
                R.string.settings_reset_app_confirm_message,
                R.string.settings_reset_app_confirm,
                backUp = true,
                backedUpRes = R.string.settings_reset_app_backed_up.takeIf { dialog.backedUp },
            )
        }

        DangerDialog.ResetAppPin -> {
            null
        }

        DangerDialog.ResetAppConfirm -> {
            DangerDialogText(
                R.string.settings_reset_app_again_title,
                R.string.settings_reset_app_again_message,
                R.string.settings_reset_app_confirm,
            )
        }

        DangerDialog.ResetAppLeaving -> {
            DangerDialogText(R.string.settings_reset_app_confirm_title, R.string.settings_reset_app_leaving, confirmRes = null)
        }

        DangerDialog.ResetAppLeaveFailed -> {
            DangerDialogText(
                R.string.settings_reset_app_leave_failed_title,
                R.string.settings_reset_app_leave_failed_message,
                R.string.settings_reset_app_anyway,
            )
        }
    }

/** What the Danger Zone needs from the app. A test gives a fake, so its process lives on. */
interface DangerZoneGateway {
    /** The device is in a live sync group, as it changes. */
    val inSyncGroup: Flow<Boolean>

    /** The device is in a live sync group now, read where it is kept. */
    suspend fun isInSyncGroup(): Boolean

    /** Something plays on this device. */
    fun isPlaying(): Boolean

    /** The profile in use has a PIN: Reset App asks it. */
    fun hasPin(): Boolean

    /** Waits for the writes still in a queue (watch progress, favourites, settings). */
    suspend fun flushPendingWrites()

    suspend fun clearImageCache()

    /** Every source's catalogue; favourites and watch history stay. */
    suspend fun clearCatalogue()

    /** True when the sync server took this device off the group's list. */
    suspend fun leaveSyncGroup(keepLinkOnFailure: Boolean): Boolean

    /** Puts this device's settings back to their defaults ([AppSettings.DEVICE_SETTING_KEYS]). */
    suspend fun resetSettings()

    /** Stops playback and deletes everything the app keeps on this device ([AppDataReset]). */
    suspend fun wipeAppData()

    /** A short message ([AppNotices]). */
    fun notify(
        @StringRes text: Int,
    )
}

/**
 * The Danger Zone's dialogs and steps. A confirm that ends with a restart gets [restart] from the
 * screen (it needs the activity): Restart App, Reset Settings and Reset App call it after their
 * writes are saved. While a step runs, a second confirm does nothing.
 */
class DangerZoneViewModel(
    private val gateway: DangerZoneGateway,
) : ViewModel() {
    private val _dialog = MutableStateFlow<DangerDialog?>(null)
    val dialog: StateFlow<DangerDialog?> = _dialog.asStateFlow()

    val inSyncGroup: StateFlow<Boolean> = gateway.inSyncGroup.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var running = false

    fun open(action: DangerAction) {
        if (!running) {
            _dialog.value =
                when (action) {
                    DangerAction.RESTART_APP -> DangerDialog.RestartApp(playing = gateway.isPlaying())
                    DangerAction.CLEAR_IMAGE_CACHE -> DangerDialog.ClearImageCache
                    DangerAction.CLEAR_GUIDE -> DangerDialog.ClearGuide
                    DangerAction.CLEAR_CATALOGUE -> DangerDialog.ClearCatalogue
                    DangerAction.LEAVE_SYNC_GROUP -> DangerDialog.LeaveSyncGroup
                    DangerAction.RESET_SETTINGS -> DangerDialog.ResetSettings
                    DangerAction.RESET_APP -> DangerDialog.ResetApp()
                }
        }
    }

    /** Cancel, Back or the PIN pad closed: nothing happens. Not while Reset App leaves the group. */
    fun dismiss() {
        if (_dialog.value != DangerDialog.ResetAppLeaving) _dialog.value = null
    }

    /** Back Up First saved a backup: Reset App's dialog says so. */
    fun backedUp() {
        (_dialog.value as? DangerDialog.ResetApp)?.let { _dialog.value = it.copy(backedUp = true) }
    }

    /**
     * The confirm action of the open dialog. Clear Guide Data only closes it: the screen runs the
     * guide's own Clear Everything, which also updates the guide's rows.
     */
    fun confirm(restart: () -> Unit) {
        val dialog = _dialog.value
        if (!running && dialog != null) {
            when (dialog) {
                is DangerDialog.RestartApp -> {
                    step("restartApp", restart) { gateway.flushPendingWrites() }
                }

                DangerDialog.ClearImageCache -> {
                    step("clearImageCache", failed = R.string.device_info_image_cache_clear_failed) {
                        gateway.clearImageCache()
                        gateway.notify(R.string.device_info_image_cache_cleared)
                    }
                }

                DangerDialog.ClearGuide -> {
                    _dialog.value = null
                }

                DangerDialog.ClearCatalogue -> {
                    step("clearCatalogue", failed = R.string.settings_clear_catalogue_failed) {
                        gateway.clearCatalogue()
                        gateway.notify(R.string.settings_clear_catalogue_done)
                    }
                }

                DangerDialog.LeaveSyncGroup -> {
                    step("leaveSyncGroup", failed = R.string.settings_leave_sync_group_failed) {
                        val removed = gateway.leaveSyncGroup(keepLinkOnFailure = false)
                        gateway.notify(
                            if (removed) R.string.settings_leave_sync_group_done else R.string.settings_leave_sync_group_unlisted,
                        )
                    }
                }

                DangerDialog.ResetSettings -> {
                    step("resetSettings", restart) {
                        gateway.resetSettings()
                        gateway.flushPendingWrites()
                    }
                }

                is DangerDialog.ResetApp -> {
                    _dialog.value = if (gateway.hasPin()) DangerDialog.ResetAppPin else DangerDialog.ResetAppConfirm
                }

                DangerDialog.ResetAppConfirm -> {
                    resetApp(restart)
                }

                DangerDialog.ResetAppLeaveFailed -> {
                    running = true
                    _dialog.value = null
                    viewModelScope.launchGuarded("DangerZoneViewModel.resetAnyway") { wipeAndRestart(restart) }
                }

                DangerDialog.ResetAppPin, DangerDialog.ResetAppLeaving -> {}
            }
        }
    }

    /** The PIN pad took the right PIN: Reset App goes on. */
    fun pinAccepted(restart: () -> Unit) {
        if (!running && _dialog.value == DangerDialog.ResetAppPin) resetApp(restart)
    }

    /**
     * Leaves the sync group first, when in one, so the group's other devices drop this one; when
     * the server can't be reached, asks whether to reset anyway. Then deletes everything and
     * restarts.
     */
    private fun resetApp(restart: () -> Unit) {
        running = true
        _dialog.value = null
        viewModelScope.launchGuarded("DangerZoneViewModel.resetApp", onError = { leaveFailed() }) {
            var left = true
            if (gateway.isInSyncGroup()) {
                _dialog.value = DangerDialog.ResetAppLeaving
                left = gateway.leaveSyncGroup(keepLinkOnFailure = true)
            }
            if (left) wipeAndRestart(restart) else leaveFailed()
        }
    }

    private fun leaveFailed() {
        running = false
        _dialog.value = DangerDialog.ResetAppLeaveFailed
    }

    /** Restarts even when a part of the wipe failed: the running app must not go on with half its data. */
    private suspend fun wipeAndRestart(restart: () -> Unit) {
        try {
            gateway.wipeAppData()
        } finally {
            restart()
        }
    }

    /**
     * Closes the dialog and runs [block]; then [restart] when given, also after a failure (a lost
     * write is less bad than a restart that never comes). Else a failure shows [failed].
     */
    private fun step(
        name: String,
        restart: (() -> Unit)? = null,
        @StringRes failed: Int? = null,
        block: suspend () -> Unit,
    ) {
        running = true
        _dialog.value = null
        viewModelScope.launchGuarded("DangerZoneViewModel.$name", onError = { failed?.let(gateway::notify) }) {
            try {
                block()
            } finally {
                running = false
                restart?.invoke()
            }
        }
    }
}

/** [DangerZoneGateway] on the app's own stores. */
@androidx.annotation.OptIn(UnstableApi::class)
class AppDangerZoneGateway(
    private val app: Application,
) : DangerZoneGateway {
    private val settings = AppSettings(app)

    override val inSyncGroup: Flow<Boolean> = SyncManager.getInstance(app).status.map { it.linked }

    override suspend fun isInSyncGroup(): Boolean = withContext(Dispatchers.IO) { SyncAccountStore(app).link != null }

    override fun isPlaying(): Boolean = StreamingPlaybackService.nowPlaying.value != null

    override fun hasPin(): Boolean = ProfilePins(settings).hasPin(settings.activeProfileId)

    override suspend fun flushPendingWrites() {
        withContext(Dispatchers.IO) {
            try {
                AppContainer.getInstance(app).awaitPendingWrites()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed queue must not keep the settings below from being written.
                Log.w(TAG, "Pending writes failed", e)
            }
            settings.flush()
        }
    }

    override suspend fun clearImageCache() {
        withContext(Dispatchers.IO) { ImageCache.clear(app) }
    }

    override suspend fun clearCatalogue() {
        withContext(Dispatchers.IO) {
            val providers = ProviderRepository(app)
            providers.getAllProvidersList().forEach { providers.clearAllCacheForProvider(it.id) }
        }
    }

    override suspend fun leaveSyncGroup(keepLinkOnFailure: Boolean): Boolean =
        withContext(Dispatchers.IO) { leaveGroup(app, keepLinkOnFailure) }

    override suspend fun resetSettings() {
        withContext(Dispatchers.IO) { settings.resetDeviceSettings() }
    }

    override suspend fun wipeAppData() {
        withContext(Dispatchers.Main) { StreamingPlaybackService.getInstance()?.stopAndRelease() }
        withContext(Dispatchers.IO) { AppDataReset.wipe(app) }
    }

    override fun notify(text: Int) {
        AppNotices.show(app.getString(text))
    }

    private companion object {
        const val TAG = "DangerZone"
    }
}
