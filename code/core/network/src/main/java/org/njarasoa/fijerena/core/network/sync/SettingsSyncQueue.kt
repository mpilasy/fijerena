package org.njarasoa.fijerena.core.network.sync

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes

/**
 * Queues changes to values kept outside `providers.db` — every source's password, category
 * filters, synced settings — which no trigger can see. Not in the same transaction as the change
 * (SharedPreferences has none), so a crash in between loses the entry; the next change to the same
 * value queues it again. Fire-and-forget on its own IO scope: callers include plain property
 * setters on the main thread. See the live sync plan → Flow.
 *
 * A setting of a device-only source (`profile_source:<key>` of a Local source) is queued like any
 * other: `LocalRecords` drops it when the batch is built, so no extra provider lookup is done here.
 */
object SettingsSyncQueue {
    private val scope = AppScopes.create("SettingsSyncQueue", Dispatchers.IO)

    /** The provider record — its password lives in the encrypted prefs, not the row. */
    fun provider(
        context: Context,
        providerId: Long,
    ) = byProvider(context, SyncKind.PROVIDER, SyncKind.SHARED, providerId)

    fun categoryFilters(
        context: Context,
        providerId: Long,
        profileId: String,
    ) = byProvider(context, SyncKind.CATEGORY_FILTERS, profileId, providerId)

    fun setting(
        context: Context,
        key: String,
        profileId: String = SyncKind.SHARED,
    ) = launch(context) { dao -> dao.queue(SyncKind.SETTING, profileId, key) }

    private fun byProvider(
        context: Context,
        kind: String,
        profileId: String,
        providerId: Long,
    ) = launch(context) { dao ->
        val provider = dao.providerById(providerId)
        if (provider != null && !MediaProviderFactory.isDeviceOnly(provider.type)) {
            dao.queue(kind, profileId, provider.providerKey)
        }
    }

    private fun launch(
        context: Context,
        block: suspend (org.njarasoa.fijerena.core.network.provider.SettingsSyncDao) -> Unit,
    ) {
        scope.launch {
            try {
                block(SettingsDatabase.getInstance(context).settingsSyncDao())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SettingsSyncQueue", "Couldn't queue a change for sync", e)
            }
        }
    }
}
