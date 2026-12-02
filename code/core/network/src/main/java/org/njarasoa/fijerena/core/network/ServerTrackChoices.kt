package org.njarasoa.fijerena.core.network

import org.njarasoa.fijerena.core.network.jellyfin.JellyfinItemIds
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.player.domain.ContentType

/**
 * A server-backed source's (Jellyfin) audio and subtitle choice, as this device keeps it in the
 * profile's `media_cache` preferences ([MediaRepository.savePlaybackPosition]) and as live sync
 * sends it ([org.njarasoa.fijerena.core.network.sync.SyncKind.TRACK_CHOICE]).
 *
 * The values are the player's track indexes, as in the other sources' watch rows: the place of
 * the track in Media3's list of the stream's audio (or text) tracks, -1 for subtitles off. Every
 * device asks the server with the same device profile, so it gets the same stream of an item, and
 * Media3 lists all of its tracks, in the file's order: the index names the same track on each
 * device.
 *
 * Keys: `server_tracks_item_<contentType>_<localId>` for a film or an episode,
 * `server_tracks_series_<contentType>_<localId>` for a show (the fallback of its episodes). Value:
 * `<audio>|<subtitle>|<updatedAt>`, an empty index for no choice; a value from the first build has
 * no `updatedAt`.
 *
 * A sync version of a choice ([org.njarasoa.fijerena.core.network.xtream.db.SyncVersionEntity])
 * has the item's local id and a slot: the content type for an item, [seriesSlot] for a show.
 */
internal object ServerTrackChoices {
    private const val ITEM_PREFIX = "server_tracks_item_"
    private const val SERIES_PREFIX = "server_tracks_series_"
    private const val SERIES_SLOT_SUFFIX = ":series"
    private val CONTENT_TYPES = listOf(ContentType.MOVIES, ContentType.TV_SHOWS)

    data class Choice(
        val audio: Int?,
        val subtitle: Int?,
        val updatedAt: Long = 0,
    ) {
        /** The same tracks as [other], whenever each was chosen. */
        fun sameTracks(other: Choice?): Boolean = other != null && audio == other.audio && subtitle == other.subtitle
    }

    /** True for a key of this object: deleting the Default profile removes them with its other keys. */
    fun isKey(key: String): Boolean = key.startsWith(ITEM_PREFIX) || key.startsWith(SERIES_PREFIX)

    fun itemKey(
        contentType: String,
        itemId: String,
    ) = "$ITEM_PREFIX${contentType}_$itemId"

    fun seriesKey(
        contentType: String,
        seriesId: String,
    ) = "$SERIES_PREFIX${contentType}_$seriesId"

    /** The slot of a show's choice in its sync version and record key. */
    fun seriesSlot(contentType: String) = contentType + SERIES_SLOT_SUFFIX

    fun encode(choice: Choice) = "${choice.audio ?: ""}|${choice.subtitle ?: ""}|${choice.updatedAt}"

    fun decode(value: String?): Choice? =
        value?.split('|')?.let { parts ->
            Choice(parts.getOrNull(0)?.toIntOrNull(), parts.getOrNull(1)?.toIntOrNull(), parts.getOrNull(2)?.toLongOrNull() ?: 0)
        }

    /** The preferences file of [profileId]'s choices on [providerId]: see [MediaRepository.profileCacheName]. */
    fun prefsName(
        providerId: Long,
        profileId: String,
    ) = if (profileId == ProfileEntity.DEFAULT_ID) "media_cache_$providerId" else MediaRepository.profileCacheName(providerId, profileId)

    /** The preference key of a sync version's item; null for a slot of no known form. */
    fun prefsKey(
        localId: String,
        slot: String,
    ): String? =
        when {
            slot in CONTENT_TYPES -> {
                itemKey(slot, localId)
            }

            slot.endsWith(SERIES_SLOT_SUFFIX) && slot.removeSuffix(SERIES_SLOT_SUFFIX) in CONTENT_TYPES -> {
                seriesKey(slot.removeSuffix(SERIES_SLOT_SUFFIX), localId)
            }

            else -> {
                null
            }
        }

    /** The (local id, slot) of a preference [key]; null for any other key. */
    fun versionOf(key: String): Pair<String, String>? {
        val (rest, series) =
            when {
                key.startsWith(ITEM_PREFIX) -> key.removePrefix(ITEM_PREFIX) to false
                key.startsWith(SERIES_PREFIX) -> key.removePrefix(SERIES_PREFIX) to true
                else -> return null
            }
        val contentType = CONTENT_TYPES.firstOrNull { rest.startsWith("${it}_") } ?: return null
        val localId = rest.removePrefix("${contentType}_").takeIf { it.isNotEmpty() } ?: return null
        return localId to if (series) seriesSlot(contentType) else contentType
    }

    /** The catalogue table of a slot's item: a film, an episode, or a show; null for a slot of no known form. */
    fun itemKind(slot: String): JellyfinItemIds.Kind? =
        when (slot) {
            ContentType.MOVIES -> JellyfinItemIds.Kind.FILM
            ContentType.TV_SHOWS -> JellyfinItemIds.Kind.EPISODE
            seriesSlot(ContentType.TV_SHOWS) -> JellyfinItemIds.Kind.SHOW
            else -> null
        }
}
