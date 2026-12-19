package org.njarasoa.fijerena.core.ui.components

import androidx.annotation.StringRes
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SkipType
import org.njarasoa.fijerena.core.player.domain.at
import org.njarasoa.fijerena.core.player.model.ChapterInfo
import org.njarasoa.fijerena.core.ui.R

// The player's Skip chip: a text button that shows only while the position is inside a skip
// segment (an intro, a recap, credits or a preview). It never skips on its own. In the credits it
// becomes "Next Episode" when a next episode can play, and does what the OSD's Next button does.
// The logic is here, as pure functions, so that both players and the tests share it.

/** What the chip says and does. */
enum class SkipChipKind(
    @StringRes val labelRes: Int,
) {
    INTRO(R.string.player_skip_intro),
    RECAP(R.string.player_skip_recap),
    PREVIEW(R.string.player_skip_preview),

    /** The credits (or a preview at the end), with no next episode to go to: seeks to the segment's end. */
    CREDITS(R.string.player_skip_credits),

    /** The credits (or a preview at the end), with a next episode: plays it, as the OSD's Next button does. */
    NEXT_EPISODE(R.string.player_skip_next_episode),
}

/**
 * The chip to show: its [kind], and for a skip, [targetMs], the position to seek to (the segment's
 * end, at most the duration). [targetMs] is not used for [SkipChipKind.NEXT_EPISODE].
 */
data class SkipChip(
    val kind: SkipChipKind,
    val targetMs: Long,
)

/**
 * Whether this segment is the end of the item: credits ([SkipType.OUTRO]), or a preview that starts
 * in the last third. Only these start the "Up next" card early and offer the next episode.
 */
fun SkipSegment.isEnding(durationMs: Long): Boolean =
    type == SkipType.OUTRO || (type == SkipType.PREVIEW && durationMs > 0L && startMs * 3 >= durationMs * 2)

/** Where the first ending segment starts ([isEnding]), or null when the item has none. Feeds `showUpNext`. */
fun creditsStartMs(
    segments: List<SkipSegment>,
    durationMs: Long,
): Long? = segments.filter { it.isEnding(durationMs) }.minOfOrNull { it.startMs }

/**
 * Where a seek over [segment] goes: its end, at most [durationMs]. A segment that ends at
 * `Long.MAX_VALUE` runs to the end of the item, so it needs a known duration: null without one.
 */
fun skipTargetMs(
    segment: SkipSegment,
    durationMs: Long,
): Long? =
    when {
        durationMs > 0L -> minOf(segment.endMs, durationMs)
        segment.endMs == Long.MAX_VALUE -> null
        else -> segment.endMs
    }

/**
 * The chip for [positionMs], or null for none. None while the "Up next" card shows
 * ([upNextVisible]: it has Play now), outside every segment, or when a skip would not move the
 * position forward. In an ending segment with a next episode ([nextEpisodeAvailable]: the player
 * has one and a way to play it) the chip is [SkipChipKind.NEXT_EPISODE]; with none it is
 * [SkipChipKind.CREDITS]. A preview that is not at the end stays "Skip Preview".
 */
fun skipChipFor(
    segments: List<SkipSegment>,
    positionMs: Long,
    durationMs: Long,
    nextEpisodeAvailable: Boolean,
    upNextVisible: Boolean,
): SkipChip? {
    if (upNextVisible) return null
    val segment = segments.at(positionMs) ?: return null
    val target = skipTargetMs(segment, durationMs)?.takeIf { it > positionMs } ?: return null
    val kind =
        when {
            segment.isEnding(durationMs) && nextEpisodeAvailable -> SkipChipKind.NEXT_EPISODE
            segment.isEnding(durationMs) -> SkipChipKind.CREDITS
            segment.type == SkipType.INTRO -> SkipChipKind.INTRO
            segment.type == SkipType.RECAP -> SkipChipKind.RECAP
            else -> SkipChipKind.PREVIEW
        }
    return SkipChip(kind, target)
}

/** The index of the chapter that plays at [positionMs] (the last one that has started), 0 before the first. */
fun currentChapterIndex(
    chapters: List<ChapterInfo>,
    positionMs: Long,
): Int = chapters.indexOfLast { it.startTimeMs <= positionMs }.coerceAtLeast(0)
