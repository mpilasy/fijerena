package org.njarasoa.fijerena.core.network.sports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndexDatabase
import org.njarasoa.fijerena.core.network.channelindex.ChannelKeyKind
import org.njarasoa.fijerena.core.network.channelindex.IndexedChannel
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity

/**
 * Where [GameChannelMatcher] finds its candidate channels. "Visible" is a channel that is not
 * hidden (an excluded channel, or one in a hidden live category) and not a separator row ("####
 * SPORTS ####"). Every list is in the profile's channel order: its sources in order, each source's
 * channels in list order. See the channel index plan.
 */
interface LiveChannelSource {
    /** The visible channels whose first broadcaster word is [first], or whose broadcaster words joined are [joined]. */
    suspend fun broadcasterCandidates(
        first: String?,
        joined: String,
    ): List<LiveChannel>

    /** The visible channels with a folded name word of [home] and one of [away]. */
    suspend fun withWordsOfBoth(
        home: Collection<String>,
        away: Collection<String>,
    ): List<LiveChannel>

    /**
     * The channel of [programme]'s guide channel on the programme's own source, as the guide search
     * matches it ([EpgChannelMatcher]: guide id, then name); null when there is none or it is hidden.
     */
    suspend fun resolve(programme: GuideProgramme): LiveChannel?
}

/**
 * A [LiveChannelSource] over a list in memory: the index built from every channel at once. What
 * is built from a list is kept while the same list object is passed again. The unit tests use it
 * to check the matching rules; the app uses [DbChannelSource].
 */
class ListChannelSource private constructor(
    private val prepared: Prepared,
) : LiveChannelSource {
    companion object {
        // The last list prepared, for the whole process.
        @Volatile private var last: Prepared? = null

        /** The source over [channels], reusing what was built for the same list object. */
        fun of(channels: List<LiveChannel>): ListChannelSource =
            ListChannelSource(
                last?.takeIf { it.channels === channels } ?: synchronized(this) {
                    last?.takeIf { it.channels === channels } ?: Prepared(channels).also { last = it }
                },
            )

        /** Drops what was built from the last list. */
        internal fun drop() {
            last = null
        }
    }

    override suspend fun broadcasterCandidates(
        first: String?,
        joined: String,
    ): List<LiveChannel> =
        listOfNotNull(prepared.byFirstWord[first], prepared.byJoined[joined])
            .flatMap { it.asIterable() }
            .distinct()
            .sorted()
            .map { prepared.visible[it] }

    override suspend fun withWordsOfBoth(
        home: Collection<String>,
        away: Collection<String>,
    ): List<LiveChannel> {
        val withAway = prepared.withAnyWord(away).toHashSet()
        return prepared.withAnyWord(home).filter { it in withAway }.map { prepared.visible[it] }
    }

    override suspend fun resolve(programme: GuideProgramme): LiveChannel? = prepared.resolver.resolve(programme)

    /**
     * What is built from one channel list: the visible channels, their names as broadcaster words
     * and as folded text, and indexes from a word to the channels that have it.
     */
    private class Prepared(
        val channels: List<LiveChannel>,
    ) {
        val visible: List<LiveChannel> = channels.filter { !it.hidden && !it.name.trimStart().startsWith("#") }
        val parsed: Array<BroadcasterChannels.ParsedChannel> = Array(visible.size) { BroadcasterChannels.parse(visible[it].name) }
        val padded: Array<String> = Array(visible.size) { SportsText.padded(visible[it].name) }

        // Broadcaster words: the first word of a channel, and all its words joined.
        val byFirstWord: Map<String, IntArray> = index { i -> listOfNotNull(parsed[i].words.firstOrNull()) }
        val byJoined: Map<String, IntArray> = index { i -> listOf(parsed[i].joined) }

        // Every word of a channel's folded name.
        val byWord: Map<String, IntArray> = index { i -> padded[i].split(' ').filter { it.isNotEmpty() }.distinct() }

        val resolver by lazy { GuideChannelResolver(channels) }

        private fun index(words: (Int) -> List<String>): Map<String, IntArray> {
            val lists = HashMap<String, IntList>()
            for (i in visible.indices) for (w in words(i)) lists.getOrPut(w) { IntList() }.add(i)
            return lists.mapValues { it.value.toArray() }
        }

        /** The channels with any of [words], in list order. */
        fun withAnyWord(words: Collection<String>): IntArray {
            val hits = words.mapNotNull { byWord[it] }
            if (hits.size == 1) return hits[0]
            return hits
                .flatMap { it.asIterable() }
                .toSortedSet()
                .toIntArray()
        }
    }

    /** A growing list of ints, for the indexes. */
    private class IntList {
        private var items = IntArray(4)
        private var size = 0

        fun add(value: Int) {
            if (size == items.size) items = items.copyOf(size * 2)
            items[size++] = value
        }

        fun toArray(): IntArray = items.copyOf(size)
    }
}

/**
 * A [LiveChannelSource] over the channel index ([ChannelIndexDatabase]): each lookup is a query
 * by key, and only the channels it finds are read from the catalogue. Nothing is built from all
 * the channels. The keys must be fresh for [providerIds] (ChannelIndex.ensureFresh).
 *
 * @param providerIds the searched sources, in the profile's order.
 * @param hidden each source's hidden live categories, as the guide search hides them.
 */
class DbChannelSource internal constructor(
    private val index: ChannelIndexDatabase,
    private val streams: XtreamStreamDao,
    private val providerIds: List<Long>,
    private val hidden: Map<Long, Set<String>>,
) : LiveChannelSource {
    private val position = providerIds.withIndex().associate { (i, id) -> id to i }

    // A guide channel is often asked for again within one screen. Games may be matched at once.
    private val resolved = java.util.Collections.synchronizedMap(HashMap<Triple<Long, String, String>, LiveChannel?>())

    override suspend fun broadcasterCandidates(
        first: String?,
        joined: String,
    ): List<LiveChannel> =
        withContext(Dispatchers.IO) {
            val found = index.withAnyKey(ChannelKeyKind.JOINED, listOf(joined), providerIds)
            val byFirst = if (first == null) emptyList() else index.withAnyKey(ChannelKeyKind.FIRST, listOf(first), providerIds)
            visibleInOrder(byFirst + found)
        }

    override suspend fun withWordsOfBoth(
        home: Collection<String>,
        away: Collection<String>,
    ): List<LiveChannel> =
        withContext(Dispatchers.IO) {
            val withAway = index.withAnyKey(ChannelKeyKind.WORD, away, providerIds).mapTo(HashSet()) { it.providerId to it.streamId }
            if (withAway.isEmpty()) {
                emptyList()
            } else {
                visibleInOrder(
                    index.withAnyKey(ChannelKeyKind.WORD, home, providerIds).filter { (it.providerId to it.streamId) in withAway },
                )
            }
        }

    override suspend fun resolve(programme: GuideProgramme): LiveChannel? {
        val providerId = programme.providerId
        if (providerId !in position) return null
        val memo = Triple(providerId, programme.channelId, programme.channelName)
        if (resolved.containsKey(memo)) return resolved[memo]
        val channel =
            withContext(Dispatchers.IO) {
                val found = guideChannel(index, providerId, programme.channelId, programme.channelName)
                found?.let { read(listOf(it)).firstOrNull() }?.takeUnless { it.hidden }
            }
        resolved[memo] = channel
        return channel
    }

    /** [found] read from the catalogue, without the hidden ones, in the profile's channel order. */
    private fun visibleInOrder(found: List<IndexedChannel>): List<LiveChannel> {
        val first = HashMap<Pair<Long, Int>, IndexedChannel>()
        for (c in found) {
            val id = c.providerId to c.streamId
            val kept = first[id]
            if (kept == null || c.ord < kept.ord) first[id] = c
        }
        val ordered = first.values.sortedWith(compareBy<IndexedChannel>({ position[it.providerId] ?: Int.MAX_VALUE }, { it.ord }))
        return read(ordered).filter { !it.hidden }
    }

    /** The channels [found], read from the catalogue, in the order given; a channel no longer there is left out. */
    private fun read(found: List<IndexedChannel>): List<LiveChannel> {
        if (found.isEmpty()) return emptyList()
        val rows = HashMap<Pair<Long, Int>, LiveChannel>()
        for ((providerId, list) in found.groupBy { it.providerId }) {
            val hiddenCategories = hidden[providerId].orEmpty()
            for (chunk in list.map { it.streamId }.chunked(900)) {
                streams.getLiveChannelRowsByIds(providerId, chunk).forEach { row ->
                    rows[row.providerId to row.streamId] = LiveChannel.of(row, hidden = row.excluded || row.categoryId in hiddenCategories)
                }
            }
        }
        return found.mapNotNull { rows[it.providerId to it.streamId] }
    }
}

/**
 * The first channel of [providerId] for a guide channel, as [EpgChannelMatcher] matches it: the
 * guide id as written, then in lower case, then the name as written, then the normalized name,
 * then a normalized name (4 letters or more) that holds the other or is held in it. Each level
 * takes the first channel in list order. Hidden channels count; the caller decides.
 */
internal fun guideChannel(
    index: ChannelIndexDatabase,
    providerId: Long,
    channelId: String,
    channelName: String,
): IndexedChannel? {
    val normalized = ChannelNameNormalizer.normalize(channelName)
    return index.first(ChannelKeyKind.EPG, channelId, providerId)
        ?: index.first(ChannelKeyKind.EPG_LOWER, channelId.lowercase(), providerId)
        ?: index.first(ChannelKeyKind.NAME, channelName, providerId)
        ?: (if (normalized.isNotEmpty()) index.first(ChannelKeyKind.NORM, normalized, providerId) else null)
        ?: (if (normalized.length >= 4) index.firstContaining(normalized, providerId) else null)
}

/**
 * Matches a guide channel to a live stream of the programme's own source as the guide search does
 * ([EpgChannelMatcher]: guide id, then name). A hidden stream matches but is not returned.
 */
internal class GuideChannelResolver(
    channels: List<LiveChannel>,
) {
    private val byKey = channels.associateBy { it.providerId to it.streamId }
    private val matchers =
        channels.groupBy { it.providerId }.mapValues { (providerId, list) ->
            EpgChannelMatcher(list.map { it.toStreamEntity() }, providerId)
        }

    fun resolve(programme: GuideProgramme): LiveChannel? {
        val matched = matchers[programme.providerId]?.match(programme.channelId, programme.channelName) ?: return null
        return byKey[matched.providerId to matched.streamId]?.takeUnless { it.hidden }
    }

    private fun LiveChannel.toStreamEntity() =
        XtreamStreamEntity(
            streamId = streamId,
            providerId = providerId,
            type = XtreamStreamEntity.TYPE_LIVE,
            num = 0,
            name = name,
            streamType = "live",
            epgChannelId = epgChannelId,
            categoryId = categoryId,
        )
}
