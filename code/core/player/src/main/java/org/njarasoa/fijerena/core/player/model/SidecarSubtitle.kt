package org.njarasoa.fijerena.core.player.model

import androidx.compose.runtime.Immutable
import androidx.media3.common.MimeTypes
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** External subtitle file paired with a video file (for example `.srt` or `.ass` in the same folder). */
@Immutable
@Serializable
data class SidecarSubtitle(
    val uri: String,
    val mimeType: String,
    val language: String? = null,
    val label: String? = null,
)

/** Matches and serialises sidecar subtitle files beside local or SMB video files. */
object SidecarSubtitles {
    const val PROVIDER_DATA_KEY = "sidecarSubtitles"

    private val json = Json { ignoreUnknownKeys = true }

    fun mimeTypeForFileName(fileName: String?): String? {
        val ext =
            fileName
                ?.takeIf { '.' in it }
                ?.substringAfterLast('.')
                ?.lowercase()
        return when (ext) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "vtt" -> MimeTypes.TEXT_VTT
            else -> null
        }
    }

    /**
     * Pairs [siblingFiles] (`fileName to uri`) in the same folder with [videoFileName].
     * Matches `<base>.<ext>` and `<base>.<suffix>.<ext>` (case-insensitive), with no title parsing.
     */
    fun matchForVideo(
        videoFileName: String,
        siblingFiles: List<Pair<String, String>>,
    ): List<SidecarSubtitle> {
        val baseName = videoFileName.substringBeforeLast('.')
        val matched =
            if (baseName.isEmpty()) {
                emptyList()
            } else {
                val prefix = "$baseName."
                siblingFiles
                    .mapNotNull { (siblingName, uri) ->
                        val mimeType = mimeTypeForFileName(siblingName)
                        val stem = siblingName.substringBeforeLast('.')
                        when {
                            mimeType == null -> {
                                null
                            }

                            stem.equals(baseName, ignoreCase = true) -> {
                                SidecarSubtitle(uri = uri, mimeType = mimeType, language = null, label = siblingName)
                            }

                            stem.length > prefix.length && stem.startsWith(prefix, ignoreCase = true) -> {
                                val suffix = stem.substring(prefix.length)
                                val firstToken = suffix.substringBefore('.')
                                val isLanguageCode =
                                    firstToken.length in 2..3 &&
                                        firstToken.all { ch -> ch in 'A'..'Z' || ch in 'a'..'z' }
                                val language = if (isLanguageCode) firstToken.lowercase() else null
                                SidecarSubtitle(uri = uri, mimeType = mimeType, language = language, label = suffix)
                            }

                            else -> {
                                null
                            }
                        }
                    }.sortedBy { it.label?.lowercase().orEmpty() }
            }
        return matched
    }

    fun encode(subtitles: List<SidecarSubtitle>): String = json.encodeToString(subtitles)

    fun decode(raw: String?): List<SidecarSubtitle> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            try {
                json.decodeFromString<List<SidecarSubtitle>>(raw)
            } catch (_: Exception) {
                // cancellation-ok: non-suspend JSON decode
                emptyList()
            }
        }
}
