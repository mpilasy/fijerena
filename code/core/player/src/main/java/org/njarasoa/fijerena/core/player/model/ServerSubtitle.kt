package org.njarasoa.fijerena.core.player.model

import kotlinx.serialization.Serializable

/**
 * One subtitle track of an item as its server lists it (Jellyfin). The picker shows these when the
 * stream the player gets holds no subtitle track, because the server burned one in or sent none.
 */
@Serializable
data class ServerSubtitle(
    val label: String,
    val language: String? = null,
    val codec: String? = null,
)

/**
 * The subtitle the Stats panel shows: the track the player shows, else the server's chosen one (a
 * Jellyfin transcode burns it in, so the player has no track), else [off]. [unknown] when neither the
 * player nor the server lists a subtitle (live TV, radio).
 */
fun subtitleStat(
    tracks: List<SubtitleTrackInfo>,
    serverSubtitles: List<ServerSubtitle>,
    serverChosen: Int,
    off: String,
    unknown: String,
): String =
    tracks.firstOrNull { it.isSelected }?.label
        ?: serverSubtitles.getOrNull(serverChosen)?.label
        ?: if (tracks.isEmpty() && serverSubtitles.isEmpty()) unknown else off
