package org.njarasoa.fijerena.core.network.channelindex

import org.njarasoa.fijerena.core.network.sports.BroadcasterChannels
import org.njarasoa.fijerena.core.network.sports.SportsText
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer

/**
 * The kinds of key the channel index keeps for a live channel. Each is a lookup that the game
 * matcher or the guide channel matcher made in an in-memory map before (see the channel index plan).
 */
internal object ChannelKeyKind {
    /** The first broadcaster word of the name (GameChannelMatcher's `byFirstWord`). */
    const val FIRST = 1

    /** All broadcaster words of the name, joined (`byJoined`). */
    const val JOINED = 2

    /** Each word of the folded name (`byWord`). */
    const val WORD = 3

    /** The guide channel id as written (EpgChannelMatcher level 1). */
    const val EPG = 4

    /** The guide channel id in lower case (level 2). */
    const val EPG_LOWER = 5

    /** The name as written (level 3). */
    const val NAME = 6

    /** The normalized name (levels 4 and 5). */
    const val NORM = 7
}

/** One key of a channel: its [kind] and its [key] text. */
internal data class ChannelKey(
    val kind: Int,
    val key: String,
)

/**
 * The keys of one live channel, built by the same functions as the in-memory indexes they replace,
 * so a lookup by key finds exactly the channels the old index found:
 * - the guide id keys for every channel;
 * - the name keys and the sports keys only for a channel that is not a separator row ("#### SPORTS
 *   ####"), which the old indexes left out too.
 * A hidden channel gets its keys too: the hidden flags depend on the profile, so they are checked
 * when the channels are read (see DbChannelSource).
 */
internal fun channelKeys(
    name: String,
    epgChannelId: String?,
): List<ChannelKey> {
    val keys = ArrayList<ChannelKey>(8)
    if (!epgChannelId.isNullOrBlank()) {
        keys += ChannelKey(ChannelKeyKind.EPG, epgChannelId)
        keys += ChannelKey(ChannelKeyKind.EPG_LOWER, epgChannelId.lowercase())
    }
    if (name.trimStart().startsWith("#")) return keys
    keys += ChannelKey(ChannelKeyKind.NAME, name)
    ChannelNameNormalizer.normalize(name).takeIf { it.isNotEmpty() }?.let { keys += ChannelKey(ChannelKeyKind.NORM, it) }
    val parsed = BroadcasterChannels.parse(name)
    parsed.words.firstOrNull()?.let { keys += ChannelKey(ChannelKeyKind.FIRST, it) }
    keys += ChannelKey(ChannelKeyKind.JOINED, parsed.joined)
    SportsText
        .padded(name)
        .split(' ')
        .filter { it.isNotEmpty() }
        .distinct()
        .forEach { keys += ChannelKey(ChannelKeyKind.WORD, it) }
    return keys
}
