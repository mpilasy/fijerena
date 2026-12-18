package org.njarasoa.fijerena.core.network

import java.text.Normalizer
import java.util.Locale

data class ParsedQuery(
    val positiveWords: List<String>,
    val negativeWords: List<String>,
) {
    val isEmpty: Boolean get() = positiveWords.isEmpty() && negativeWords.isEmpty()
}

object SearchUtils {
    private val MARKS = Regex("\\p{Mn}+")

    /** [value] in lower case and without accents, so "École" and "ecole" are the same word. */
    fun fold(value: String): String {
        val lower = value.lowercase(Locale.ROOT)
        // Most names are plain ASCII: skip the Unicode work for them.
        if (lower.all { it.code < 128 }) return lower
        return MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
    }

    // Parsed once, so the hot loop does no substring or prefix work.
    fun parseQuery(query: String): ParsedQuery {
        val words = fold(query).split(" ").filter { it.isNotBlank() }
        val positive = mutableListOf<String>()
        val negative = mutableListOf<String>()
        for (word in words) {
            if (word.startsWith("-") && word.length > 1) {
                negative.add(word.substring(1))
            } else {
                positive.add(word)
            }
        }
        return ParsedQuery(positive, negative)
    }

    fun matchesQuery(
        text: String,
        query: String,
    ): Boolean {
        val parsed = parseQuery(query)
        return matchesQuery(text, parsed)
    }

    /**
     * Check if text matches all query words, ignoring case and accents.
     */
    fun matchesQuery(
        text: String,
        parsedQuery: ParsedQuery,
    ): Boolean {
        if (parsedQuery.isEmpty) return true

        return matchesQueryLower(fold(text), parsedQuery)
    }

    /** [textLower] is already [fold]ed: lower case, no accents. The query words are too. */
    fun matchesQueryLower(
        textLower: String,
        parsedQuery: ParsedQuery,
    ): Boolean {
        if (parsedQuery.isEmpty) return true

        for (word in parsedQuery.positiveWords) {
            if (!textLower.contains(word)) return false
        }

        for (word in parsedQuery.negativeWords) {
            if (textLower.contains(word)) return false
        }

        return true
    }
}
