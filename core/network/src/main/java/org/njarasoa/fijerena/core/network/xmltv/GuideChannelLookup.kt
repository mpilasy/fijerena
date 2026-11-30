package org.njarasoa.fijerena.core.network.xmltv

import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDao
import org.njarasoa.fijerena.core.network.xmltv.epgindex.GuideChannelKeyRow
import org.njarasoa.fijerena.core.player.domain.MediaItem

/**
 * Finds the guide channel (xmltv id) of live channels with lookups on `epg_index.db`, for the few
 * channels asked for: no guide channel is read or normalised that cannot match. The 6 levels, in
 * this order (the first level that finds a guide channel gives the match):
 * 1. the item's guide id (`epgChannelId`), as written;
 * 2. the item's guide id in lower case, against the guide ids in lower case;
 * 3. the item's name, against the display names;
 * 4. the item's normalised name ([ChannelNameNormalizer]) against the normalised names; when the
 *    item's normalised name is empty, the match stops here, with no guide channel;
 * 5. the item's normalised guide id against the normalised names;
 * 6. a normalised name that holds the item's normalised name, or is held in it, as
 *    [ChannelNameNormalizer.holds] allows (4 characters or more, the same digits, not a short name
 *    in a long one).
 *
 * When several guide channels of [sourceIds] have the same key, the order (source id, row id)
 * decides: levels 2 to 5 take the last channel and level 6 the first, as the in-memory maps that
 * this replaces did.
 */
internal object GuideChannelLookup {
    // Below SQLite's limit of 999 arguments, with room for the source ids.
    private const val CHUNK = 400

    // Up to this number of items, level 6 is one database scan for each item; above it, one read
    // of the names of 4 characters or more serves all items.
    internal const val PER_ITEM_CONTAINS_MAX = 8

    private const val CONTAINS_MIN_LENGTH = 4

    private class Asked(
        item: MediaItem,
    ) {
        // A blank guide id is no id, so a guide channel with no id never matches by id: under ""
        // it caught every stream whose own guide id is empty (most of an Xtream panel's), before
        // their names were tried. CY: ANT1 got that empty channel's (no) programmes, not GR: ANT1's.
        val guideId = item.providerData["epgChannelId"]?.takeIf { it.isNotBlank() }
        val name = item.name
        val normalized = ChannelNameNormalizer.normalize(item.name)
        val normalizedGuideId = guideId?.let { ChannelNameNormalizer.normalize(it) }?.takeIf { it.isNotEmpty() }
        var match: String? = null
        var done = false
    }

    /** The guide channel of each of [items] (same order, null when none matches). */
    suspend fun match(
        dao: EpgIndexDao,
        sourceIds: List<Long>,
        items: List<MediaItem>,
        perItemContainsMax: Int = PER_ITEM_CONTAINS_MAX,
    ): List<String?> {
        if (items.isEmpty()) return emptyList()
        val asked = items.map { Asked(it) }
        if (sourceIds.isEmpty()) return asked.map { null }

        // 1. The guide id as written.
        val ids = asked.mapNotNull { it.guideId }.distinct()
        val foundIds = HashSet<String>()
        for (chunk in ids.chunked(CHUNK)) foundIds += dao.findGuideIds(chunk, sourceIds)
        resolve(asked) { a -> a.guideId?.takeIf { it in foundIds } }

        // 2. The guide id in lower case.
        val byIdLower = lastByKey(open(asked).mapNotNull { it.guideId?.lowercase() }) { dao.findByIdLower(it, sourceIds) }
        resolve(asked) { a -> a.guideId?.let { byIdLower[it.lowercase()] } }

        // 3. The name as written.
        val byName =
            lastByKey(open(asked).map { it.name }) { names ->
                dao.findByDisplayName(names, names.map { ChannelNameNormalizer.normalize(it) }.distinct(), sourceIds)
            }
        resolve(asked) { a -> byName[a.name] }

        // An item whose name normalises to nothing has no match at a later level.
        for (a in open(asked)) if (a.normalized.isEmpty()) a.done = true

        // 4 and 5. The normalised name, then the normalised guide id.
        val left = open(asked)
        val normalizedKeys = left.map { it.normalized } + left.mapNotNull { it.normalizedGuideId }
        val byNormalized = lastByKey(normalizedKeys) { dao.findByNormalizedName(it, sourceIds) }
        resolve(asked) { a -> byNormalized[a.normalized] ?: a.normalizedGuideId?.let { byNormalized[it] } }

        // 6. A normalised name that holds the other one.
        val containing = open(asked).filter { it.normalized.length >= CONTAINS_MIN_LENGTH }
        if (containing.size <= perItemContainsMax) {
            for (a in containing) {
                val rows = dao.findContaining(a.normalized, sourceIds)
                a.match = rows.firstOrNull { ChannelNameNormalizer.holds(a.normalized, it.matchKey) }?.xmltvId
            }
        } else {
            val candidates = dao.getContainsCandidates(sourceIds)
            for (a in containing) {
                a.match = candidates.firstOrNull { c -> ChannelNameNormalizer.holds(a.normalized, c.matchKey) }?.xmltvId
            }
        }
        return asked.map { it.match }
    }

    private fun open(asked: List<Asked>) = asked.filter { !it.done }

    /** Gives each open item the guide channel [find] returns for it, if any, and closes it. */
    private inline fun resolve(
        asked: List<Asked>,
        find: (Asked) -> String?,
    ) {
        for (a in asked) {
            if (a.done) continue
            val found = find(a) ?: continue
            a.match = found
            a.done = true
        }
    }

    /** Key → guide id of the rows [query] finds for [keys]; the last row of a key wins. */
    private inline fun lastByKey(
        keys: List<String>,
        query: (List<String>) -> List<GuideChannelKeyRow>,
    ): Map<String, String> {
        val result = HashMap<String, String>()
        // Distinct keys, so the rows of one key all come from the same query, in its order.
        for (chunk in keys.distinct().chunked(CHUNK)) {
            for (row in query(chunk)) result[row.matchKey] = row.xmltvId
        }
        return result
    }
}
