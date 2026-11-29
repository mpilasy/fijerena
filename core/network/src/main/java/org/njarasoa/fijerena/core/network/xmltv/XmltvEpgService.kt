package org.njarasoa.fijerena.core.network.xmltv

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDatabase
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexState
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgSearchResultRow
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgWindowRow
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.EpgResponse
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class XmltvEpgService(
    private val context: Context,
    private val providerId: Long,
) {
    companion object {
        private const val TAG = "XmltvEpgService"
        private const val PARSED_CACHE_TTL_MS = 12L * 60 * 60 * 1000

        // Channels whose parsed listings stay in memory. The player asks for one channel at a
        // time, so this covers a long zapping session; the index answers anything older quickly.
        private const val PARSED_CACHE_MAX_CHANNELS = 32

        // Item keys whose guide channel stays in memory: a TV Guide day or two of channel lists.
        private const val MATCH_MEMO_MAX = 1_000

        // One per provider for the process, not per instance: EpgFileManager clears it after a
        // sync through an instance of its own, not the one MediaRepository holds.
        private val parsedCaches = ConcurrentHashMap<Long, LinkedHashMap<String, CachedListings>>()

        // Access-ordered, so the channel used least recently goes first.
        private fun newParsedCache() =
            object : LinkedHashMap<String, CachedListings>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedListings>?): Boolean =
                    size > PARSED_CACHE_MAX_CHANNELS
            }
    }

    // Parsed listings were once a SharedPreferences blob that grew with each channel change and
    // made the main thread wait in onPause/onStop. Memory only now; the old file is deleted once,
    // off the main thread.
    private val legacyPrefsDeleted = AtomicBoolean(false)

    private class CachedListings(
        val epg: EpgResponse,
        val indexGeneration: Long,
        val cachedAtMs: Long,
    )

    // Guarded by itself: several IO threads read and write it at once.
    private val parsedEpgCache = parsedCaches.computeIfAbsent(providerId) { newParsedCache() }

    // The guide channel of each item key (name and guide id) found for [memoScope], a miss too
    // (null): the guide grid and the channel list ask for the same channels again and again.
    // Access-ordered and bounded, so it stays small.
    private val matchMemo =
        object : LinkedHashMap<String, String?>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>?): Boolean = size > MATCH_MEMO_MAX
        }

    // The guide sources and the index build the entries of [matchMemo] belong to. Guarded by matchMemo.
    private var memoScope: Pair<List<Long>, Long>? = null

    /**
     * The enabled guide sources of this provider. Each match and programme lookup uses only these:
     * a lookup by xmltv id alone also finds another provider's guide source with the same id.
     */
    private suspend fun guideSourceIds(): List<Long> {
        // EPG is provider-scoped: without a real provider there is nothing to match against.
        if (providerId <= 0L) return emptyList()
        return SettingsDatabase
            .getInstance(context)
            .epgSourceDao()
            .getEnabledSourcesForProvider(providerId)
            .map { it.id }
    }

    private fun memoKey(item: MediaItem) = item.name + '\u0000' + item.providerData["epgChannelId"].orEmpty()

    /**
     * Item id → the guide channel (xmltv id) of each of [items] that matches one in [sourceIds]
     * ([GuideChannelLookup]: database lookups for these items only). Results are kept in
     * [matchMemo] while the index build stays the same.
     */
    private suspend fun matchItems(
        items: List<MediaItem>,
        sourceIds: List<Long>,
    ): Map<String, String> {
        val generation = (EpgIndexer.getInstance(context).state.value as? EpgIndexState.Indexed)?.indexedAtMs
        val scope = generation?.let { sourceIds to it }
        val known = HashMap<String, String?>()
        synchronized(matchMemo) {
            if (scope != memoScope) {
                matchMemo.clear()
                memoScope = scope
            }
            if (scope != null) {
                for (item in items) {
                    val key = memoKey(item)
                    if (matchMemo.containsKey(key)) known[key] = matchMemo[key]
                }
            }
        }
        val asked = items.filter { !known.containsKey(memoKey(it)) }
        val found = GuideChannelLookup.match(EpgIndexDatabase.getInstance(context).epgIndexDao(), sourceIds, asked)
        for (i in asked.indices) known[memoKey(asked[i])] = found[i]
        if (scope != null) {
            synchronized(matchMemo) {
                if (memoScope == scope) for (i in asked.indices) matchMemo[memoKey(asked[i])] = found[i]
            }
        }

        // In the order of [items]: of two items with the same id, the later match is kept.
        val matchedIds = mutableMapOf<String, String>()
        for (item in items) {
            known[memoKey(item)]?.let { matchedIds[item.id] = it }
        }
        return matchedIds
    }

    /** EPG data for channels from the SQLite index; empty when there is no index. */
    suspend fun getEpgForChannels(channels: List<MediaItem>): Map<String, EpgResponse> =
        withContext(Dispatchers.IO) {
            val indexState =
                EpgIndexer.getInstance(context).state.value as? EpgIndexState.Indexed
                    ?: return@withContext emptyMap()

            deleteLegacyPrefs()

            getCachedEpg(indexState.indexedAtMs, channels.map { it.id })?.let { return@withContext it }

            try {
                val sourceIds = guideSourceIds()
                if (sourceIds.isEmpty()) return@withContext emptyMap()
                val matchedIds = matchItems(channels, sourceIds)

                if (matchedIds.isEmpty()) {
                    return@withContext emptyMap()
                }

                val dao = EpgIndexDatabase.getInstance(context).epgIndexDao()
                val nowSeconds = System.currentTimeMillis() / 1000
                val windowStart = nowSeconds - 24 * 3600
                val windowEnd = nowSeconds + 24 * 3600

                val uniqueXmltvIds = matchedIds.values.distinct()

                // Explicit loops rather than chunked().flatMap() and .groupBy(): they avoid
                // intermediate list and Map.Entry allocations.
                // A channel id can be indexed from several EPG sources, which yields the same
                // programme once per source. Keep one row per start time: listing ids are
                // built from channel id + start epoch and must stay unique.
                val programmesByChannel = mutableMapOf<String, LinkedHashMap<Long, EpgSearchResultRow>>()
                for (chunk in uniqueXmltvIds.chunked(500)) {
                    val rows = dao.getProgrammesForChannels(chunk, sourceIds, windowStart, windowEnd)
                    for (row in rows) {
                        val byStart = programmesByChannel.getOrPut(row.channelId) { LinkedHashMap() }
                        byStart.putIfAbsent(row.startEpoch, row)
                    }
                }

                val result = mutableMapOf<String, EpgResponse>()
                for ((itemId, xmltvId) in matchedIds) {
                    val progs = programmesByChannel[xmltvId]?.values ?: continue
                    if (progs.isEmpty()) continue
                    result[itemId] =
                        EpgResponse(
                            listings =
                                progs.map { row ->
                                    EpgProgram(
                                        id = "${row.channelId}_${row.startEpoch}",
                                        epgId = row.channelId,
                                        title = row.title,
                                        start = row.startEpoch.toString(),
                                        end = row.endEpoch.toString(),
                                        description = row.description,
                                        channelId = row.channelId,
                                    )
                                },
                        )
                }

                cacheEpg(result, indexState.indexedAtMs)
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to query XMLTV EPG from index: ${e.message}", e)
                emptyMap()
            }
        }

    /**
     * The index's answer for one page of the TV Guide (GD4): [channels]' programmes overlapping
     * [windowStartSec]..[windowEndSec), keyed by item id, each list sorted by start. One query per
     * page, no parsed cache (the guide caches pages itself, per day). Null when the index cannot
     * answer for these channels — not built, nothing matched, or the matched channels have no
     * programme at all — which is what sends the guide to the source's own EPG. An answer with
     * empty [IndexWindow.epg] means the index knows these channels but has nothing in the window;
     * [IndexWindow.latestEndSec] then says where their listings stop.
     */
    suspend fun getEpgForChannelsInWindow(
        channels: List<MediaItem>,
        windowStartSec: Long,
        windowEndSec: Long,
    ): IndexWindow? =
        withContext(Dispatchers.IO) {
            if (EpgIndexer.getInstance(context).state.value !is EpgIndexState.Indexed) return@withContext null
            val sourceIds = guideSourceIds()
            if (sourceIds.isEmpty()) return@withContext null
            val matchedIds = matchItems(channels, sourceIds)
            if (matchedIds.isEmpty()) return@withContext null

            val dao = EpgIndexDatabase.getInstance(context).epgIndexDao()
            val uniqueXmltvIds = matchedIds.values.distinct()
            // One row per channel and start time: a channel indexed from several sources yields the
            // same programme once per source, and listing ids (channel + start) must stay unique.
            val byChannel = HashMap<String, LinkedHashMap<Long, EpgWindowRow>>()
            for (chunk in uniqueXmltvIds.chunked(500)) {
                for (row in dao.getProgrammesInWindow(chunk, sourceIds, windowStartSec, windowEndSec)) {
                    byChannel.getOrPut(row.channelId) { LinkedHashMap() }.putIfAbsent(row.startEpoch, row)
                }
            }

            val epg = HashMap<String, EpgResponse>()
            var latestEnd: Long? = null
            for ((itemId, xmltvId) in matchedIds) {
                val rows = byChannel[xmltvId]?.values ?: continue
                epg[itemId] =
                    EpgResponse(
                        listings =
                            rows.map { row ->
                                EpgProgram(
                                    id = "${row.channelId}_${row.startEpoch}",
                                    epgId = row.channelId,
                                    title = row.title,
                                    start = row.startEpoch.toString(),
                                    end = row.endEpoch.toString(),
                                    description = row.description,
                                    channelId = row.channelId,
                                )
                            },
                    )
                val last = rows.maxOf { it.endEpoch }
                if (latestEnd == null || last > latestEnd) latestEnd = last
            }
            if (epg.isEmpty()) {
                // Nothing in the window: does the index hold these channels at all? Only then is it
                // the guide's answer ("stops before this day"); otherwise the source's EPG is asked.
                for (chunk in uniqueXmltvIds.chunked(500)) {
                    val last = dao.getLatestEndForChannels(chunk, sourceIds) ?: continue
                    if (latestEnd == null || last > latestEnd) latestEnd = last
                }
                if (latestEnd == null) return@withContext null
            }
            IndexWindow(epg, latestEnd)
        }

    /** [getEpgForChannelsInWindow]'s answer. [latestEndSec] is the last listing end among these channels. */
    data class IndexWindow(
        val epg: Map<String, EpgResponse>,
        val latestEndSec: Long?,
    )

    /**
     * The guide channel (xmltv id) each item's listings come from, by item id — the same matching
     * the guide grid uses, so a search limited to a guide's channels finds what the grid shows.
     */
    suspend fun matchGuideChannels(items: List<MediaItem>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val sourceIds = guideSourceIds()
            if (sourceIds.isEmpty()) return@withContext emptyMap()
            matchItems(items, sourceIds)
        }

    /** Light now-playing query: only the programme on air per item, with the same 6-level channel matching. */
    suspend fun getNowPlayingForItems(items: List<MediaItem>): Map<String, EpgProgram> =
        withContext(Dispatchers.IO) {
            val indexer = EpgIndexer.getInstance(context)
            if (indexer.state.value !is EpgIndexState.Indexed) {
                return@withContext emptyMap()
            }

            try {
                val sourceIds = guideSourceIds()
                if (sourceIds.isEmpty()) return@withContext emptyMap()
                val matchedIds = matchItems(items, sourceIds)

                if (matchedIds.isEmpty()) return@withContext emptyMap()

                val dao = EpgIndexDatabase.getInstance(context).epgIndexDao()
                val nowEpoch = System.currentTimeMillis() / 1000

                val uniqueXmltvIds = matchedIds.values.distinct()

                // Explicit loops rather than chunked().flatMap() and .associateBy(): they avoid
                // intermediate list and Map.Entry allocations.
                val nowPlayingByChannel = mutableMapOf<String, EpgSearchResultRow>()
                for (chunk in uniqueXmltvIds.chunked(500)) {
                    val rows = dao.getNowPlayingForChannels(chunk, sourceIds, nowEpoch)
                    for (row in rows) {
                        nowPlayingByChannel[row.channelId] = row
                    }
                }

                val result = mutableMapOf<String, EpgProgram>()
                for ((itemId, xmltvId) in matchedIds) {
                    val row = nowPlayingByChannel[xmltvId] ?: continue
                    result[itemId] =
                        EpgProgram(
                            id = "${row.channelId}_${row.startEpoch}",
                            epgId = row.channelId,
                            title = row.title,
                            start = row.startEpoch.toString(),
                            end = row.endEpoch.toString(),
                            description = row.description,
                            channelId = row.channelId,
                        )
                }

                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to query now-playing from index: ${e.message}", e)
                emptyMap()
            }
        }

    /**
     * Drops the kept guide channel matches, and nothing else: the next lookup asks the index
     * again. Called when the app goes to the background and when a film starts.
     */
    fun dropChannelMaps() {
        synchronized(matchMemo) { matchMemo.clear() }
    }

    fun clearCache() {
        synchronized(parsedEpgCache) { parsedEpgCache.clear() }
        dropChannelMaps()
    }

    /**
     * The parsed listings of every channel in [itemIds], if each came from the index build
     * [indexGeneration] and is within the TTL; null when any one is missing or stale.
     */
    internal fun getCachedEpg(
        indexGeneration: Long,
        itemIds: Collection<String>,
    ): Map<String, EpgResponse>? {
        if (itemIds.isEmpty()) return null
        val now = System.currentTimeMillis()
        synchronized(parsedEpgCache) {
            val result = HashMap<String, EpgResponse>(itemIds.size)
            for (id in itemIds) {
                val entry = parsedEpgCache[id] ?: return null
                if (entry.indexGeneration != indexGeneration || now - entry.cachedAtMs > PARSED_CACHE_TTL_MS) {
                    parsedEpgCache.remove(id)
                    return null
                }
                result[id] = entry.epg
            }
            return result
        }
    }

    internal fun cacheEpg(
        data: Map<String, EpgResponse>,
        indexGeneration: Long,
    ) {
        val now = System.currentTimeMillis()
        synchronized(parsedEpgCache) {
            for ((id, epg) in data) parsedEpgCache[id] = CachedListings(epg, indexGeneration, now)
        }
    }

    private fun deleteLegacyPrefs() {
        if (legacyPrefsDeleted.compareAndSet(false, true)) {
            runCatching { context.deleteSharedPreferences("xmltv_cache_$providerId") }
                .onFailure { Log.w(TAG, "Couldn't delete the old XMLTV cache file", it) }
        }
    }
}
