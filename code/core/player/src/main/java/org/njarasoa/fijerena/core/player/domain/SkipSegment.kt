package org.njarasoa.fijerena.core.player.domain

import android.os.Bundle
import kotlinx.serialization.Serializable

/** A chapter marker of a video: its name and where it starts. */
@Serializable
data class ChapterMark(
    val title: String,
    val startMs: Long,
)

/** The kinds of part that a Skip control jumps over. */
@Serializable
enum class SkipType { INTRO, OUTRO, RECAP, PREVIEW }

/** A part of an episode that the Skip control jumps over: from [startMs] up to [endMs]. */
@Serializable
data class SkipSegment(
    val type: SkipType,
    val startMs: Long,
    val endMs: Long,
)

/** The segment that [positionMs] is inside (`startMs <= position < endMs`), or null. */
fun List<SkipSegment>.at(positionMs: Long): SkipSegment? = firstOrNull { positionMs >= it.startMs && positionMs < it.endMs }

/**
 * The chapters and skip segments of the playing item, as the media metadata's extras carry them
 * from the playback service to the screens (the controller has no other channel for them).
 */
object PlaybackExtras {
    private const val CHAPTER_TITLES = "chapterTitles"
    private const val CHAPTER_STARTS_MS = "chapterStartTimesMs"
    private const val SKIP_TYPES = "skipTypes"
    private const val SKIP_STARTS_MS = "skipStartsMs"
    private const val SKIP_ENDS_MS = "skipEndsMs"

    /** The extras for [chapters] and [segments], or null when both are empty. */
    fun toBundle(
        chapters: List<ChapterMark>,
        segments: List<SkipSegment>,
    ): Bundle? {
        if (chapters.isEmpty() && segments.isEmpty()) return null
        return Bundle().apply {
            if (chapters.isNotEmpty()) {
                putStringArrayList(CHAPTER_TITLES, ArrayList(chapters.map { it.title }))
                putLongArray(CHAPTER_STARTS_MS, chapters.map { it.startMs }.toLongArray())
            }
            if (segments.isNotEmpty()) {
                putStringArrayList(SKIP_TYPES, ArrayList(segments.map { it.type.name }))
                putLongArray(SKIP_STARTS_MS, segments.map { it.startMs }.toLongArray())
                putLongArray(SKIP_ENDS_MS, segments.map { it.endMs }.toLongArray())
            }
        }
    }

    /** The chapters in [extras]; empty when there are none or the arrays do not match. */
    fun chapters(extras: Bundle?): List<ChapterMark> {
        val titles = extras?.getStringArrayList(CHAPTER_TITLES)
        val starts = extras?.getLongArray(CHAPTER_STARTS_MS)
        if (titles == null || starts == null || titles.size != starts.size) return emptyList()
        return titles.mapIndexed { i, title -> ChapterMark(title, starts[i]) }
    }

    /** The skip segments in [extras]; empty when there are none or the arrays do not match. */
    fun segments(extras: Bundle?): List<SkipSegment> {
        val types = extras?.getStringArrayList(SKIP_TYPES)
        val starts = extras?.getLongArray(SKIP_STARTS_MS)
        val ends = extras?.getLongArray(SKIP_ENDS_MS)
        if (types == null || starts == null || ends == null || types.size != starts.size || types.size != ends.size) return emptyList()
        return types.mapIndexedNotNull { i, name ->
            SkipType.entries.firstOrNull { it.name == name }?.let { SkipSegment(it, starts[i], ends[i]) }
        }
    }
}
