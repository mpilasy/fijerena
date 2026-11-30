package org.njarasoa.fijerena.core.network.xmltv

import java.text.Normalizer

/**
 * Channel name normalisation: strips language prefixes, quality suffixes, country codes, Unicode
 * superscripts and accents, and keeps the letters and digits of every script, in lower case, for a
 * comparable key ("ΣΚΑΪ HD" → "σκαι", "Télé Malagasy" → "telemalagasy").
 *
 * `epg_index.db` stores this key for each guide channel (`epg_channel.name_normalized`), and the
 * channel index stores it for each live channel (`ChannelKeyKind.NORM`). A change to the rules here
 * needs a migration of `epg_index.db` that writes the key again, and a new `ChannelIndex.KEY_RULES`.
 */
object ChannelNameNormalizer {
    private val LANGUAGE_PREFIX_REGEX = Regex("^[A-Za-z]{2,3}:\\s*")
    private val QUALITY_SUFFIX_REGEX =
        Regex("\\b(fhd|uhd|hd|sd|4k|720p|1080p|1080i|hevc|h\\.?265|h\\.?264|avc|vp9|av1|mpeg[24]|hdr10?)\\b", RegexOption.IGNORE_CASE)
    private val COUNTRY_CODE_REGEX = Regex("\\s*[\\[(][A-Za-z]{2,3}[])]")

    // Superscripts and modifier letters ("ᴴᴰ", "³⁸⁴⁰ᴾ", "ʰᵉᵛᶜ", "ⱽᴵᴾ"): without this, the
    // compatibility normalisation below turns them into letters and digits of the key.
    private val UNICODE_SUPERSCRIPT_REGEX =
        Regex("[\u00B2\u00B3\u00B9\u02B0-\u02FF\u1D00-\u1DBF\u2070-\u209F\u2460-\u24FF\u2C7C\u2C7D]+")
    private val MARK_REGEX = Regex("\\p{M}+")
    private val NOT_LETTER_OR_DIGIT_REGEX = Regex("[^\\p{L}\\p{N}]")
    private val DIGIT_RUN_REGEX = Regex("\\p{Nd}+")

    /** The shortest key that the "contains" step of the matching ([holds]) compares. */
    const val CONTAINS_MIN_LENGTH = 4

    fun normalize(name: String): String {
        val stripped =
            name
                .replace(LANGUAGE_PREFIX_REGEX, "")
                .replace(QUALITY_SUFFIX_REGEX, "")
                .replace(COUNTRY_CODE_REGEX, "")
                .replace(UNICODE_SUPERSCRIPT_REGEX, "")
        // Compatibility forms first (full-width letters, ligatures), then the accents come off: a
        // guide that writes "TEVA" and a source that writes "TÉVA" give the same key.
        val lower = Normalizer.normalize(stripped, Normalizer.Form.NFKC).lowercase()
        return Normalizer
            .normalize(lower, Normalizer.Form.NFD)
            .replace(MARK_REGEX, "")
            .replace(NOT_LETTER_OR_DIGIT_REGEX, "")
    }

    /**
     * True when one key ([normalize]) holds the other, for the "contains" step of the guide
     * matching (the last level, after the equal keys). The shorter key has [CONTAINS_MIN_LENGTH]
     * characters or more and is in the longer key, and:
     * - when both keys have digits, they have the same digit runs: "skysports1" is not in
     *   "skysports10", and "arenasport1" is not "arenasport2";
     * - the shorter key is 40 % of the longer key or more, or it starts the longer key and has a
     *   digit ("deskysport3" starts "deskysport3nurwahrendderlivespiele"). A short key in a long
     *   name is refused: "espn" in an event name, "prime" in "primeabcbaltimorenews".
     *
     * The rules were measured on device data (guide data plan, Phase 3): they remove most wrong
     * matches and keep the correct ones.
     */
    fun holds(
        a: String,
        b: String,
    ): Boolean {
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        if (shorter.length < CONTAINS_MIN_LENGTH || !longer.contains(shorter)) return false
        // The longer key holds the shorter key: when the shorter key has digits, so does the longer.
        val shorterDigits = digitRuns(shorter)
        if (shorterDigits.isNotEmpty() && shorterDigits != digitRuns(longer)) return false
        return shorter.length * 10 >= longer.length * 4 || (shorterDigits.isNotEmpty() && longer.startsWith(shorter))
    }

    private fun digitRuns(key: String): List<String> = DIGIT_RUN_REGEX.findAll(key).map { it.value }.toList()
}
