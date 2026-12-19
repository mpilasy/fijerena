package org.njarasoa.fijerena.core.player.domain

import java.text.Normalizer

private const val SECOND_MS = 1_000L
private const val MINUTE_MS = 60 * SECOND_MS

private val INTRO_NAMES =
    setOf(
        "intro",
        "introduction",
        "opening",
        "op",
        "theme",
        "title sequence",
        "main titles",
        "generique d ouverture",
        "ouverture",
    )
private val OUTRO_NAMES =
    setOf(
        "credits",
        "end credits",
        "closing credits",
        "ending",
        "ed",
        "outro",
        "generique de fin",
        "generique",
    )
private val RECAP_NAMES = setOf("recap", "previously", "previously on", "precedemment", "resume")
private val PREVIEW_NAMES =
    setOf("preview", "next time", "next on", "coming up", "coming next", "prochainement", "a suivre")

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{Nd}]+")
private val LETTER_THEN_DIGIT = Regex("(?<=\\p{L})(?=\\p{Nd})")
private val DIGITS_ONLY = Regex("\\p{Nd}+")

/**
 * The name of a chapter as the matcher compares it: lower case, accents removed, every run of
 * punctuation turned into one space, and a space put between letters and digits ("OP1" gives
 * "op 1"). Then one leading "the" and one trailing number are dropped ("The Opening 2" gives
 * "opening"). A title with nothing left (only digits, or "the") gives an empty string.
 */
internal fun normalizeChapterTitle(title: String): String {
    val plain =
        Normalizer
            .normalize(title.lowercase(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .replace(NOT_LETTER_OR_DIGIT, " ")
            .replace(LETTER_THEN_DIGIT, " ")
    val words =
        plain
            .split(' ')
            .filter { it.isNotEmpty() }
            .toMutableList()
    if (words.size > 1 && words.first() == "the") words.removeAt(0)
    if (words.size > 1 && DIGITS_ONLY.matches(words.last())) words.removeAt(words.lastIndex)
    // A title that is only digits has no name in it. ("chapter 01" is left as "chapter": no match.)
    if (words.all { DIGITS_ONLY.matches(it) }) return ""
    return words.joinToString(" ")
}

/**
 * The kind of part that a chapter [title] names, or null.
 *
 * The matching is strict: a wrong skip loses content, so a doubtful chapter gives no Skip control. The whole normalised
 * title (see [normalizeChapterTitle]) must equal one of the known names, word for word. The only
 * extra words allowed are a leading "the" and one trailing number, so "Intro 2" and "The Opening"
 * match, but "Opening Night Party", "Credits Scene Discussion" and "Introducing the Cast" do not.
 */
internal fun skipTypeForChapterTitle(title: String): SkipType? {
    val name = normalizeChapterTitle(title)
    return when (name) {
        "" -> null
        in INTRO_NAMES -> SkipType.INTRO
        in OUTRO_NAMES -> SkipType.OUTRO
        in RECAP_NAMES -> SkipType.RECAP
        in PREVIEW_NAMES -> SkipType.PREVIEW
        else -> null
    }
}

/**
 * The skip segments that the chapter names of an item give.
 *
 * A chapter ends where the next one starts. The last chapter ends at [durationMs] when it is
 * known, otherwise at [Long.MAX_VALUE], which means "until the end of the item" (the screens
 * clamp the seek). The chapters are sorted by start first. A chapter whose name does not match
 * (see [skipTypeForChapterTitle]), or that fails its guard, gives nothing:
 *  - INTRO and RECAP: 10 seconds to 4 minutes long, and starting in the first third of the item.
 *    With an unknown duration only the length guard applies. An open-ended chapter never passes.
 *  - OUTRO and PREVIEW: starting in the last third of the item, at most 12 minutes (OUTRO) or
 *    4 minutes (PREVIEW) long. An open-ended chapter passes the length guard. With an unknown
 *    duration the chapter must be the last one.
 */
fun skipSegmentsFromChapters(
    chapters: List<ChapterMark>,
    durationMs: Long?,
): List<SkipSegment> {
    val sorted = chapters.sortedBy { it.startMs }
    val knownDuration = durationMs?.takeIf { it > 0 }
    return sorted.mapIndexedNotNull { index, chapter ->
        val type = skipTypeForChapterTitle(chapter.title) ?: return@mapIndexedNotNull null
        val start = chapter.startMs
        val isLast = index == sorted.lastIndex
        val end =
            when {
                !isLast -> sorted[index + 1].startMs
                knownDuration != null -> knownDuration
                else -> Long.MAX_VALUE
            }
        if (start < 0 || end <= start) return@mapIndexedNotNull null
        val openEnded = end == Long.MAX_VALUE
        val length = end - start
        val passes =
            if (type == SkipType.INTRO || type == SkipType.RECAP) {
                !openEnded &&
                    length in 10 * SECOND_MS..4 * MINUTE_MS &&
                    (knownDuration == null || start * 3 <= knownDuration)
            } else {
                val maxLength = if (type == SkipType.OUTRO) 12 * MINUTE_MS else 4 * MINUTE_MS
                val inLastThird = if (knownDuration == null) isLast else start * 3 >= knownDuration * 2
                inLastThird && (openEnded || length <= maxLength)
            }
        if (passes) SkipSegment(type, start, end) else null
    }
}
