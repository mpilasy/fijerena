package org.njarasoa.fijerena.core.network.channelindex

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase

/**
 * Keeps the channel index ([ChannelIndexDatabase]) in step with the catalogue: a source's keys are
 * built again when its signature changes (the app version, so new key rules apply after an update;
 * the source's last catalogue sync; its live channel count). A build reads the source's channels a
 * page at a time, so it never holds every channel at once. See the channel index plan.
 */
object ChannelIndex {
    private const val TAG = "ChannelIndex"
    private const val PAGE = 5_000

    // Raise when channelKeys changes, so the keys are built again also within one app version.
    private const val KEY_RULES = 1

    @Volatile private var database: ChannelIndexDatabase? = null
    private val lock = Mutex()

    internal fun database(context: Context): ChannelIndexDatabase =
        database ?: synchronized(this) { database ?: ChannelIndexDatabase(context).also { database = it } }

    /**
     * Builds the keys of each of [providers] whose signature changed. Cheap when nothing changed:
     * one count and one read per source.
     */
    suspend fun ensureFresh(
        context: Context,
        providers: List<ProviderEntity>,
    ) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val index = database(app)
        val catalogue = XtreamDatabase.getInstance(app)
        val version = appVersion(app)
        lock.withLock {
            for (provider in providers) {
                val signature = "$KEY_RULES:$version:${provider.lastSyncedAtMs}:${catalogue.streamDao().liveChannelCount(provider.id)}"
                if (index.signature(provider.id) == signature) continue
                build(index, catalogue, provider.id, signature)
            }
        }
    }

    /**
     * Builds [providerId]'s keys after its catalogue sync was recorded, so the next Home does not
     * wait for them. It reads a page of channels at a time, so it adds little memory to the sync. A
     * failure here never fails the sync: the next match builds the keys.
     */
    suspend fun refreshAfterSync(
        context: Context,
        providerId: Long,
    ) {
        try {
            val provider = ProviderRepository(context.applicationContext).getProviderById(providerId) ?: return
            ensureFresh(context, listOf(provider))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Keys of source $providerId not built after its sync: ${e.message}")
        }
    }

    /** Drops the keys of every source not in [providerIds] (a deleted source). */
    suspend fun prune(
        context: Context,
        providerIds: Collection<Long>,
    ) = withContext(Dispatchers.IO) {
        lock.withLock { database(context.applicationContext).keepOnly(providerIds) }
    }

    /** Builds [providerId]'s keys from [catalogue] into [index] under [signature]; also for tests. */
    internal fun build(
        index: ChannelIndexDatabase,
        catalogue: XtreamDatabase,
        providerId: Long,
        signature: String,
    ) {
        val started = System.currentTimeMillis()
        var ord = 0
        index.replace(providerId, signature) { writer ->
            while (true) {
                val page = catalogue.streamDao().getLiveChannelKeyRows(providerId, PAGE, ord)
                for (row in page) {
                    for (key in channelKeys(row.name, row.epgChannelId)) writer.write(key, ord, row.streamId)
                    ord++
                }
                if (page.size < PAGE) break
            }
        }
        Log.i(TAG, "Built the keys of $ord channels of source $providerId in ${System.currentTimeMillis() - started} ms")
    }

    private fun appVersion(context: Context): Long =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            0L
        }
}
