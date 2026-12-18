package org.njarasoa.fijerena.core.player.model

import androidx.compose.runtime.Immutable
import androidx.media3.common.MimeTypes
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.MissingResourceException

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

    private val flagTags = setOf("forced", "sdh", "cc", "hi", "default")

    // ISO 639-2/B codes that differ from the 639-2/T code that Java knows.
    private val bibliographicCodes =
        mapOf(
            "alb" to "sq",
            "arm" to "hy",
            "baq" to "eu",
            "bur" to "my",
            "chi" to "zh",
            "cze" to "cs",
            "dut" to "nl",
            "fre" to "fr",
            "geo" to "ka",
            "ger" to "de",
            "gre" to "el",
            "ice" to "is",
            "mac" to "mk",
            "mao" to "mi",
            "may" to "ms",
            "per" to "fa",
            "rum" to "ro",
            "slo" to "sk",
            "tib" to "bo",
            "wel" to "cy",
        )

    // Old Java codes for Hebrew, Indonesian and Yiddish become the current ones, so one language has one code.
    private val legacyCodes = mapOf("iw" to "he", "in" to "id", "ji" to "yi")

    private val isoLanguages: Set<String> by lazy { Locale.getISOLanguages().mapTo(HashSet()) { legacyCodes[it] ?: it } }

    // ISO 639-2/T code to ISO 639-1 code, for example "fra" to "fr". A language without a 3-letter code is left out.
    private val terminologyCodes: Map<String, String> by lazy {
        buildMap {
            for (code in isoLanguages) {
                val three =
                    try {
                        Locale.forLanguageTag(code).isO3Language
                    } catch (_: MissingResourceException) {
                        // cancellation-ok: no suspension point in the try
                        ""
                    }
                if (three.isNotEmpty()) putIfAbsent(three, code)
            }
        }
    }

    private val regionPattern = Regex("[A-Za-z]{2}|[0-9]{3}")

    /** The language of a tag such as `en`, `eng`, `fre` or `pt-BR` (also `pt_BR`), or null if it is not one. */
    private fun languageOfTag(tag: String): String? {
        val parts = tag.lowercase().split('-', '_')
        val code = parts[0]
        val region = parts.getOrNull(1)
        val language =
            when {
                parts.size > 2 || (region != null && !regionPattern.matches(region)) -> null
                code in isoLanguages -> code
                else -> terminologyCodes[code] ?: bibliographicCodes[code]
            }
        return language?.let { if (region == null) it else "$it-${region.uppercase()}" }
    }

    /**
     * Pairs [siblingFiles] (`fileName to uri`) in the same folder with [videoFileName].
     * Matches `<base>.<ext>` and `<base>.<tag>[.<tag>].<ext>` (case-insensitive), where every tag
     * is a language code or one of `forced`, `sdh`, `cc`, `hi`, `default`. Other words (such as
     * `Part2`) do not match, so a subtitle of a sibling video is never attached.
     * The label is the tags joined by a dot (null for `<base>.<ext>`); the language is the first language tag.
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
                                SidecarSubtitle(uri = uri, mimeType = mimeType, language = null, label = null)
                            }

                            stem.length > prefix.length && stem.startsWith(prefix, ignoreCase = true) -> {
                                val suffix = stem.substring(prefix.length)
                                val tags = suffix.split('.')
                                val isFlag = { tag: String -> tag.lowercase() in flagTags }
                                val languages = tags.filterNot(isFlag).map { languageOfTag(it) }
                                if (languages.all { it != null }) {
                                    SidecarSubtitle(
                                        uri = uri,
                                        mimeType = mimeType,
                                        language = languages.firstOrNull(),
                                        label = suffix,
                                    )
                                } else {
                                    null
                                }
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
