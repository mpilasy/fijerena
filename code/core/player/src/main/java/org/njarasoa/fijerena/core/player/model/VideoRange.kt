package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes

/** The range of the selected video track for the Stats overlay, or null when the track does not say. */
fun videoRangeLabel(format: Format): String? = videoRangeLabel(format.sampleMimeType, format.codecs, format.colorInfo?.colorTransfer)

/**
 * The range a video track decodes to: "Dolby Vision P5", "Dolby Vision P8.1", "HDR10", "HLG" or "SDR".
 * [colorTransfer] is a `C.COLOR_TRANSFER_*` value (null or [Format.NO_VALUE] when unknown). Returns null
 * when nothing is known, so the overlay shows "n/a" (live TV often says nothing).
 */
fun videoRangeLabel(
    mimeType: String?,
    codecs: String?,
    colorTransfer: Int?,
): String? {
    val transfer = colorTransfer?.takeIf { it != Format.NO_VALUE }
    val profile = dolbyVisionProfile(mimeType, codecs)
    return when {
        profile != null -> "Dolby Vision ${dolbyVisionName(profile, transfer)}".trim()
        transfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
        transfer == C.COLOR_TRANSFER_HLG -> "HLG"
        transfer != null -> "SDR"
        else -> null
    }
}

/** The Dolby Vision profile number: from a "dvhe.05.06" style codecs string, else null. */
internal fun dolbyVisionProfile(
    mimeType: String?,
    codecs: String?,
): Int? {
    val fromCodecs =
        codecs
            ?.split(',')
            ?.firstNotNullOfOrNull {
                DOLBY_VISION_CODEC
                    .matchEntire(it.trim())
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
            }
    if (fromCodecs != null) return fromCodecs
    // The MIME says Dolby Vision, but there is no profile to read.
    return if (mimeType == MimeTypes.VIDEO_DOLBY_VISION) UNKNOWN_PROFILE else null
}

private fun dolbyVisionName(
    profile: Int,
    transfer: Int?,
): String =
    when (profile) {
        UNKNOWN_PROFILE -> {
            ""
        }

        // Profile 7 has an HDR10 base layer and an enhancement layer.
        7 -> {
            "P7 (BL HDR10)"
        }

        // Profile 8 names its base layer in a second digit: 1 HDR10, 2 SDR, 4 HLG.
        8 -> {
            when (transfer) {
                C.COLOR_TRANSFER_ST2084 -> "P8.1"
                C.COLOR_TRANSFER_HLG -> "P8.4"
                null -> "P8"
                else -> "P8.2"
            }
        }

        else -> {
            "P$profile"
        }
    }.trim()

private const val UNKNOWN_PROFILE = -1
private val DOLBY_VISION_CODEC = Regex("""(?:dvhe|dvh1|dvav|dva1|dav1)\.(\d{1,2})(?:\..*)?""")

/**
 * How a Jellyfin stream reaches the player, why it is a transcode when Jellyfin says so, and the
 * bitrate limit the app sent ([limitBitsPerSecond], null when unknown).
 */
data class StreamMethod(
    val kind: Kind,
    val reasons: String? = null,
    val limitBitsPerSecond: Long? = null,
) {
    enum class Kind { DIRECT_PLAY, DIRECT_STREAM, TRANSCODE }
}

/**
 * The method of a Jellyfin stream URL, or null for any other stream. `Static=true` is the file as it is.
 * A transcoding URL carries `TranscodeReasons`: when none of them is about the video (for example only
 * the container or the audio), Jellyfin copies the video, which is a direct stream; else it is a transcode.
 * A bitrate over the limit is about the video too: Jellyfin encodes it again at a lower bitrate.
 */
fun streamMethod(url: String): StreamMethod? {
    if (!url.substringBefore('?').contains("/Videos/", ignoreCase = true)) return null
    val query =
        url
            .substringAfter('?', "")
            .split('&')
            .mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0].lowercase() to p[1] } }
            .toMap()
    val reasons = query["transcodereasons"]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    val method =
        when {
            query["static"].equals("true", ignoreCase = true) -> {
                StreamMethod(StreamMethod.Kind.DIRECT_PLAY)
            }

            reasons.isNotEmpty() && reasons.none { it.startsWith("Video") || it == "ContainerBitrateExceedsLimit" } -> {
                StreamMethod(StreamMethod.Kind.DIRECT_STREAM, reasons.joinToString(", "))
            }

            else -> {
                StreamMethod(StreamMethod.Kind.TRANSCODE, reasons.joinToString(", ").ifEmpty { null })
            }
        }
    return method.copy(limitBitsPerSecond = StreamBitrateLimits.of(url))
}
