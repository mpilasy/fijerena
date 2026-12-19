package org.njarasoa.fijerena.core.player.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkipSegmentTest {
    private val segments =
        listOf(
            SkipSegment(SkipType.INTRO, 0L, 70_000L),
            SkipSegment(SkipType.OUTRO, 2_800_000L, 2_900_000L),
        )

    @Test
    fun `a position inside a segment finds it, the end is outside`() {
        assertEquals(SkipType.INTRO, segments.at(0L)?.type)
        assertEquals(SkipType.INTRO, segments.at(69_999L)?.type)
        assertNull(segments.at(70_000L))
        assertEquals(SkipType.OUTRO, segments.at(2_850_000L)?.type)
    }

    @Test
    fun `a position between segments finds none`() {
        assertNull(segments.at(1_000_000L))
        assertNull(emptyList<SkipSegment>().at(5L))
    }
}
