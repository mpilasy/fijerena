package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.C
import kotlinx.serialization.Serializable
import org.njarasoa.fijerena.core.player.domain.subtitleFormatName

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
 * player nor the server lists a subtitle (live TV, radio). A player track shows its format in
 * words after the label ("English · SRT", "French · PGS") when the label does not say it.
 */
fun subtitleStat(
    tracks: List<SubtitleTrackInfo>,
    serverSubtitles: List<ServerSubtitle>,
    serverChosen: Int,
    off: String,
    unknown: String,
): String =
    tracks.firstOrNull { it.isSelected }?.let(::trackWithFormat)
        ?: serverSubtitles.getOrNull(serverChosen)?.label
        ?: if (tracks.isEmpty() && serverSubtitles.isEmpty()) unknown else off

private fun trackWithFormat(track: SubtitleTrackInfo): String {
    val format = subtitleFormatName(track.mimeType)?.takeIf { !track.label.contains(it, ignoreCase = true) }
    return if (format == null) track.label else "${track.label} · $format"
}

/** What a subtitle track's flags say, for the Stats panel. */
enum class SubtitleFlag { Default, Forced, AutoSelect, Sdh, Captions, Commentary, Main, Alternate, Supplementary }

/**
 * Everything the app knows about the subtitle the Stats panel shows: [label], [language] (code),
 * [format] (the name and the MIME type or codec), and the track's [flags] (null for a server track,
 * which carries none).
 */
data class SubtitleStatInfo(
    val label: String,
    val language: String?,
    val format: String?,
    val flags: List<SubtitleFlag>?,
)

/** The details of the subtitle [subtitleStat] shows; null when it shows Off or N/A. */
fun subtitleStatInfo(
    tracks: List<SubtitleTrackInfo>,
    serverSubtitles: List<ServerSubtitle>,
    serverChosen: Int,
): SubtitleStatInfo? {
    tracks.firstOrNull { it.isSelected }?.let { track ->
        return SubtitleStatInfo(
            label = track.label,
            language = track.languageCode,
            format = formatWithType(track.mimeType),
            flags = subtitleFlags(track.selectionFlags, track.roleFlags),
        )
    }
    return serverSubtitles.getOrNull(serverChosen)?.let { server ->
        SubtitleStatInfo(label = server.label, language = server.language, format = server.codec, flags = null)
    }
}

private fun formatWithType(mimeType: String): String = subtitleFormatName(mimeType)?.let { "$it · $mimeType" } ?: mimeType

/** The flags set in Media3's selection flags and role flags (`C.SELECTION_FLAG_*`, `C.ROLE_FLAG_*`). */
internal fun subtitleFlags(
    selectionFlags: Int,
    roleFlags: Int,
): List<SubtitleFlag> =
    listOfNotNull(
        SubtitleFlag.Default.takeIf { selectionFlags and C.SELECTION_FLAG_DEFAULT != 0 },
        SubtitleFlag.Forced.takeIf { selectionFlags and C.SELECTION_FLAG_FORCED != 0 },
        SubtitleFlag.AutoSelect.takeIf { selectionFlags and C.SELECTION_FLAG_AUTOSELECT != 0 },
        SubtitleFlag.Sdh.takeIf { roleFlags and (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0 },
        SubtitleFlag.Captions.takeIf { roleFlags and C.ROLE_FLAG_CAPTION != 0 },
        SubtitleFlag.Commentary.takeIf { roleFlags and C.ROLE_FLAG_COMMENTARY != 0 },
        SubtitleFlag.Main.takeIf { roleFlags and C.ROLE_FLAG_MAIN != 0 },
        SubtitleFlag.Alternate.takeIf { roleFlags and C.ROLE_FLAG_ALTERNATE != 0 },
        SubtitleFlag.Supplementary.takeIf { roleFlags and C.ROLE_FLAG_SUPPLEMENTARY != 0 },
    )
