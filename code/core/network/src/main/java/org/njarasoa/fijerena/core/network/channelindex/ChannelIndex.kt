package org.njarasoa.fijerena.core.network.channelindex

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase

/**
 * Keeps the channel index ([ChannelIndexDatabase]) in step with the catalogue: a source's keys are
 * built again when its signature changes (the key rules, the app version, the source's last
 * catalogue sync, its live channel count). A build reads the source's channels a page at a time,
 * so it never holds every channel at once, and works out each page's keys on every core. See the
 * channel index plan.
 */
object ChannelIndex {
    private const val TAG = "ChannelIndex"
    private const val PAGE = 5_000
    private const val KEYS_CHUNK = 500

    // Raise when channelKeys changes, so the keys are built again also within one app version.
    // Keys of other rules are never used: they could find other channels.
    // 2: ChannelNameNormalizer keeps the letters and digits of every script, without accents.
    private const val KEY_RULES = 2

    @Volatile private var database: ChannelIndexDatabase? = null
    private val lock = Mutex()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The sources whose keys are being built in the background.
    private val rebuilding = HashSet<Long>()

    internal fun database(context: Context): ChannelIndexDatabase =
        database ?: synchronized(this) { database ?: ChannelIndexDatabase(context).also { database = it } }

    /**
     * The sources of [providers] whose keys can be used now. Keys only older than the catalogue (an
     * app update, a sync, channels added) are used while new ones are built in the background; a
     * source with no keys, or keys of other key rules, is built in the background and left out until
     * then (the caller matches it the old way meanwhile). A screen never waits for a build. Cheap
     * when nothing changed: one count and one read per source.
     */
    suspend fun usable(
        context: Context,
        providers: List<ProviderEntity>,
    ): Set<Long> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val index = database(app)
            val catalogue = XtreamDatabase.getInstance(app)
            val version = appVersion(app)
            providers
                .filter { provider ->
                    val signature = signature(catalogue, version, provider)
                    val built = index.signature(provider.id)
                    if (built != signature) rebuildInBackground(app, provider.id, signature)
                    built != null && built.substringBefore(':') == "$KEY_RULES"
                }.mapTo(HashSet()) { it.id }
        }

    private fun signature(
        catalogue: XtreamDatabase,
        version: Long,
        provider: ProviderEntity,
    ) = "$KEY_RULES:$version:${provider.lastSyncedAtMs}:${catalogue.streamDao().liveChannelCount(provider.id)}"

    private fun rebuildInBackground(
        context: Context,
        providerId: Long,
        signature: String,
    ) {
        synchronized(rebuilding) { if (!rebuilding.add(providerId)) return }
        background.launch {
            try {
                lock.withLock {
                    val index = database(context)
                    if (index.signature(providerId) != signature) build(index, XtreamDatabase.getInstance(context), providerId, signature)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Keys of source $providerId not rebuilt: ${e.message}")
            } finally {
                synchronized(rebuilding) { rebuilding.remove(providerId) }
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
            val app = context.applicationContext
            val provider = ProviderRepository(app).getProviderById(providerId) ?: return
            withContext(Dispatchers.IO) {
                val catalogue = XtreamDatabase.getInstance(app)
                val signature = signature(catalogue, appVersion(app), provider)
                lock.withLock {
                    val index = database(app)
                    if (index.signature(providerId) != signature) build(index, catalogue, providerId, signature)
                }
            }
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

    /**
     * Builds [providerId]'s keys from [catalogue] into [index] under [signature]; also for tests.
     * Blocks the calling thread: the keys are written in one transaction, which belongs to one
     * thread, while each page's keys are worked out on every core.
     */
    internal fun build(
        index: ChannelIndexDatabase,
        catalogue: XtreamDatabase,
        providerId: Long,
        signature: String,
    ) {
        val started = System.currentTimeMillis()
        var ord = 0
        var keysMs = 0L
        index.replace(providerId, signature) { writer ->
            while (true) {
                val page = catalogue.streamDao().getLiveChannelKeyRows(providerId, PAGE, ord)
                val first = ord
                val t0 = System.currentTimeMillis()
                val keys =
                    runBlocking {
                        page
                            .withIndex()
                            .chunked(KEYS_CHUNK)
                            .map { chunk ->
                                async(Dispatchers.Default) {
                                    chunk.flatMap { (i, row) ->
                                        channelKeys(row.name, row.epgChannelId).map { Triple(it, first + i, row.streamId) }
                                    }
                                }
                            }.awaitAll()
                            .flatten()
                            // In key order: the inserts then fill the key table's pages in order.
                            .sortedWith(compareBy({ it.first.kind }, { it.first.key }))
                    }
                keysMs += System.currentTimeMillis() - t0
                for ((key, place, streamId) in keys) writer.write(key, place, streamId)
                ord += page.size
                if (page.size < PAGE) break
            }
        }
        Log.i(
            TAG,
            "Built the keys of $ord channels of source $providerId in ${System.currentTimeMillis() - started} ms (keys $keysMs ms)",
        )
    }

    private fun appVersion(context: Context): Long =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            0L
        }
}
