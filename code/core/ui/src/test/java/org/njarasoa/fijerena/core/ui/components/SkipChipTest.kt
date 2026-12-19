package org.njarasoa.fijerena.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SkipType
import org.njarasoa.fijerena.core.player.model.ChapterInfo

/** The Skip chip: which label and action a position gets, and where the credits start. */
class SkipChipTest {
    private val duration = 3_000_000L // 50 min
    private val intro = SkipSegment(SkipType.INTRO, 10_000L, 70_000L)
    private val recap = SkipSegment(SkipType.RECAP, 0L, 5_000L)
    private val outro = SkipSegment(SkipType.OUTRO, 2_800_000L, 3_000_000L)

    private fun chip(
        segments: List<SkipSegment>,
        positionMs: Long,
        durationMs: Long = duration,
        next: Boolean = false,
        card: Boolean = false,
    ) = skipChipFor(segments, positionMs, durationMs, next, card)

    @Test
    fun `no segments - no chip`() {
        assertNull(chip(emptyList(), 0L))
        assertNull(chip(emptyList(), 2_900_000L, next = true))
    }

    @Test
    fun `the chip shows inside a segment only, start included, end excluded`() {
        assertNull(chip(listOf(intro), 9_999L))
        assertEquals(SkipChip(SkipChipKind.INTRO, 70_000L), chip(listOf(intro), 10_000L))
        assertEquals(SkipChip(SkipChipKind.INTRO, 70_000L), chip(listOf(intro), 69_999L))
        assertNull(chip(listOf(intro), 70_000L))
    }

    @Test
    fun `intro, recap and a preview that is not at the end - Skip with their own label`() {
        assertEquals(SkipChipKind.RECAP, chip(listOf(recap), 1_000L)?.kind)
        assertEquals(SkipChipKind.INTRO, chip(listOf(intro), 20_000L, next = true)?.kind)
        val early = SkipSegment(SkipType.PREVIEW, 100_000L, 130_000L)
        assertEquals(SkipChipKind.PREVIEW, chip(listOf(early), 110_000L, next = true)?.kind)
    }

    @Test
    fun `credits with no next episode - Skip Credits to the end of the segment`() {
        val shortOutro = outro.copy(endMs = 2_950_000L)
        assertEquals(SkipChip(SkipChipKind.CREDITS, 2_950_000L), chip(listOf(shortOutro), 2_850_000L))
    }

    @Test
    fun `credits with a next episode - the chip is Next Episode`() {
        assertEquals(SkipChipKind.NEXT_EPISODE, chip(listOf(outro), 2_850_000L, next = true)?.kind)
    }

    @Test
    fun `a preview in the last third is the end, a preview before it is not`() {
        val late = SkipSegment(SkipType.PREVIEW, 2_000_000L, 2_100_000L)
        assertEquals(SkipChipKind.NEXT_EPISODE, chip(listOf(late), 2_050_000L, next = true)?.kind)
        assertEquals(SkipChipKind.CREDITS, chip(listOf(late), 2_050_000L)?.kind)
        val justBefore = SkipSegment(SkipType.PREVIEW, 1_999_999L, 2_100_000L)
        assertEquals(SkipChipKind.PREVIEW, chip(listOf(justBefore), 2_050_000L, next = true)?.kind)
        // With no duration there is no last third.
        assertEquals(SkipChipKind.PREVIEW, chip(listOf(late), 2_050_000L, durationMs = 0L, next = true)?.kind)
    }

    @Test
    fun `the Up Next card hides the chip`() {
        assertNull(chip(listOf(outro), 2_850_000L, next = true, card = true))
        assertNull(chip(listOf(intro), 20_000L, card = true))
    }

    @Test
    fun `a segment to the end of the item seeks to the duration`() {
        val open = SkipSegment(SkipType.OUTRO, 2_900_000L, Long.MAX_VALUE)
        assertEquals(SkipChip(SkipChipKind.CREDITS, duration), chip(listOf(open), 2_950_000L))
        // An unknown duration gives no target, so no chip.
        assertNull(chip(listOf(open), 2_950_000L, durationMs = 0L))
        assertEquals(duration, skipTargetMs(open, duration))
        assertNull(skipTargetMs(open, 0L))
    }

    @Test
    fun `a segment that ends past the duration is clamped, and one that gives no forward move has no chip`() {
        val past = SkipSegment(SkipType.OUTRO, 2_900_000L, 9_000_000L)
        assertEquals(duration, chip(listOf(past), 2_950_000L)?.targetMs)
        assertNull(chip(listOf(past), duration, durationMs = duration))
    }

    @Test
    fun `an unknown duration still skips a segment with a real end`() {
        assertEquals(SkipChip(SkipChipKind.INTRO, 70_000L), chip(listOf(intro), 20_000L, durationMs = 0L))
    }

    @Test
    fun `credits start - the first ending segment, or null`() {
        assertNull(creditsStartMs(emptyList(), duration))
        assertNull(creditsStartMs(listOf(intro, recap), duration))
        assertEquals(2_800_000L, creditsStartMs(listOf(intro, outro), duration))
        val latePreview = SkipSegment(SkipType.PREVIEW, 2_900_000L, 3_000_000L)
        assertEquals(2_800_000L, creditsStartMs(listOf(intro, outro, latePreview), duration))
        assertEquals(2_900_000L, creditsStartMs(listOf(intro, latePreview), duration))
        val earlyPreview = SkipSegment(SkipType.PREVIEW, 100_000L, 130_000L)
        assertNull(creditsStartMs(listOf(earlyPreview), duration))
    }

    @Test
    fun `current chapter - the last one that has started, the first before any`() {
        val chapters =
            listOf(
                ChapterInfo("01", 5_000L, 100_000L),
                ChapterInfo("02", 100_000L, 200_000L),
                ChapterInfo("03", 200_000L, 300_000L),
            )
        assertEquals(0, currentChapterIndex(chapters, 0L))
        assertEquals(0, currentChapterIndex(chapters, 99_999L))
        assertEquals(1, currentChapterIndex(chapters, 100_000L))
        assertEquals(2, currentChapterIndex(chapters, 999_999L))
        assertEquals(0, currentChapterIndex(emptyList(), 10L))
    }

    @Test
    fun `every kind has its own label`() {
        val labels = SkipChipKind.entries.map { it.labelRes }
        assertEquals(labels.size, labels.toSet().size)
        assertTrue(SkipChipKind.entries.all { it.labelRes != 0 })
    }
}
