package org.njarasoa.fijerena.core.player.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterSkipMatcherTest {
    private fun ch(
        title: String,
        startSec: Long,
    ) = ChapterMark(title, startSec * 1_000L)

    private fun seg(
        type: SkipType,
        startSec: Long,
        endSec: Long,
    ) = SkipSegment(type, startSec * 1_000L, endSec * 1_000L)

    // Name matching

    @Test
    fun `each known name maps to its type`() {
        val cases =
            mapOf(
                SkipType.INTRO to
                    "intro|Introduction|OPENING|op|Theme|Title Sequence|Main Titles|Générique d'ouverture|Ouverture",
                SkipType.OUTRO to
                    "credits|End Credits|Closing Credits|ENDING|ed|Outro|Générique de fin|Générique",
                SkipType.RECAP to "Recap|Previously|Previously on|Précédemment|Résumé",
                SkipType.PREVIEW to
                    "Preview|Next Time|Next on|Coming Up|Coming Next|Prochainement|À suivre",
            )
        for ((type, titles) in cases) {
            for (title in titles.split('|')) assertEquals("title: $title", type, skipTypeForChapterTitle(title))
        }
    }

    @Test
    fun `case, accents, spaces and punctuation are tolerated`() {
        assertEquals(SkipType.OUTRO, skipTypeForChapterTitle("  end   CREDITS  "))
        assertEquals(SkipType.OUTRO, skipTypeForChapterTitle("End-Credits"))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("[Intro]"))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("Intro."))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("generique d ouverture"))
        assertEquals(SkipType.RECAP, skipTypeForChapterTitle("PRÉCÉDEMMENT"))
    }

    @Test
    fun `one trailing number and a leading the are tolerated`() {
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("Intro 1"))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("Opening 02"))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("OP1"))
        assertEquals(SkipType.OUTRO, skipTypeForChapterTitle("ED2"))
        assertEquals(SkipType.INTRO, skipTypeForChapterTitle("The Opening"))
        assertEquals(SkipType.OUTRO, skipTypeForChapterTitle("The End Credits 2"))
    }

    @Test
    fun `a name inside a longer title does not match`() {
        assertNull(skipTypeForChapterTitle("Opening Night Party"))
        assertNull(skipTypeForChapterTitle("Credits Scene Discussion"))
        assertNull(skipTypeForChapterTitle("Introducing the Cast"))
        assertNull(skipTypeForChapterTitle("Opera"))
        assertNull(skipTypeForChapterTitle("Method"))
        assertNull(skipTypeForChapterTitle("Intro to Cooking"))
        assertNull(skipTypeForChapterTitle("Previously Unseen Footage"))
        assertNull(skipTypeForChapterTitle("The Ending Explained"))
        assertNull(skipTypeForChapterTitle("Intro Part 2"))
    }

    @Test
    fun `numbers and numbered chapters never match`() {
        assertNull(skipTypeForChapterTitle("01"))
        assertNull(skipTypeForChapterTitle("6"))
        assertNull(skipTypeForChapterTitle("Chapter 01"))
        assertNull(skipTypeForChapterTitle("Chapter 1"))
        assertNull(skipTypeForChapterTitle(""))
        assertNull(skipTypeForChapterTitle("   "))
        assertNull(skipTypeForChapterTitle("The"))
    }

    // Segments and guards

    @Test
    fun `last chapter End Credits to the end of a known duration gives one OUTRO`() {
        val chapters = listOf(ch("Chapter 01", 0), ch("Chapter 02", 1_200), ch("End Credits", 3_291))
        assertEquals(listOf(seg(SkipType.OUTRO, 3_291, 3_388)), skipSegmentsFromChapters(chapters, 3_388_000L))
    }

    @Test
    fun `the same file with an unknown duration ends the OUTRO at the item end`() {
        val chapters = listOf(ch("Chapter 01", 0), ch("End Credits", 3_291))
        val result = skipSegmentsFromChapters(chapters, null)
        assertEquals(listOf(SkipSegment(SkipType.OUTRO, 3_291_000L, Long.MAX_VALUE)), result)
    }

    @Test
    fun `a file with only the chapter Credits late in the item gives one OUTRO`() {
        val chapters = listOf(ch("Credits", 4_062))
        assertEquals(listOf(seg(SkipType.OUTRO, 4_062, 4_218)), skipSegmentsFromChapters(chapters, 4_218_000L))
        assertEquals(1, skipSegmentsFromChapters(chapters, null).size)
    }

    @Test
    fun `numbered chapters give nothing`() {
        val chapters = (1..6).map { ch("%02d".format(it), (it - 1) * 600L) }
        assertTrue(skipSegmentsFromChapters(chapters, 3_600_000L).isEmpty())
        assertTrue(skipSegmentsFromChapters(chapters, null).isEmpty())
    }

    @Test
    fun `no chapters give nothing`() {
        assertTrue(skipSegmentsFromChapters(emptyList(), 100_000L).isEmpty())
    }

    @Test
    fun `chapters are sorted by start before the ends are found`() {
        val chapters = listOf(ch("Episode", 90), ch("Intro", 0), ch("Credits", 1_300))
        assertEquals(
            listOf(seg(SkipType.INTRO, 0, 90), seg(SkipType.OUTRO, 1_300, 1_400)),
            skipSegmentsFromChapters(chapters, 1_400_000L),
        )
    }

    @Test
    fun `an INTRO needs 10 seconds to 4 minutes`() {
        fun intro(lengthSec: Long) = skipSegmentsFromChapters(listOf(ch("Intro", 0), ch("Episode", lengthSec)), 3_000_000L)
        assertTrue(intro(9).isEmpty())
        assertEquals(1, intro(10).size)
        assertEquals(1, intro(240).size)
        assertTrue(intro(241).isEmpty())
    }

    @Test
    fun `an INTRO must start in the first third when the duration is known`() {
        val late = listOf(ch("Episode", 0), ch("Intro", 1_100), ch("More", 1_160))
        assertTrue(skipSegmentsFromChapters(late, 3_000_000L).isEmpty())
        // Without a duration only the length guard applies.
        assertEquals(1, skipSegmentsFromChapters(late, null).size)
        val early = listOf(ch("Episode", 0), ch("Intro", 1_000), ch("More", 1_060))
        assertEquals(1, skipSegmentsFromChapters(early, 3_000_000L).size)
    }

    @Test
    fun `an open-ended INTRO gives nothing`() {
        assertTrue(skipSegmentsFromChapters(listOf(ch("Intro", 0)), null).isEmpty())
    }

    @Test
    fun `a RECAP follows the INTRO guards`() {
        val chapters = listOf(ch("Recap", 0), ch("Episode", 45))
        assertEquals(listOf(seg(SkipType.RECAP, 0, 45)), skipSegmentsFromChapters(chapters, 1_400_000L))
        assertTrue(skipSegmentsFromChapters(listOf(ch("Recap", 0), ch("Episode", 5)), 1_400_000L).isEmpty())
    }

    @Test
    fun `an OUTRO must start in the last third when the duration is known`() {
        val chapters = listOf(ch("Episode", 0), ch("Credits", 1_800), ch("Extra", 1_900))
        assertTrue(skipSegmentsFromChapters(chapters, 3_000_000L).isEmpty())
        val late = listOf(ch("Episode", 0), ch("Credits", 2_000), ch("Extra", 2_100))
        assertEquals(1, skipSegmentsFromChapters(late, 3_000_000L).size)
    }

    @Test
    fun `an OUTRO with an unknown duration must be the last chapter`() {
        val notLast = listOf(ch("Episode", 0), ch("Credits", 2_000), ch("Extra", 2_100))
        assertTrue(skipSegmentsFromChapters(notLast, null).isEmpty())
    }

    @Test
    fun `an OUTRO is at most 12 minutes and a PREVIEW at most 4 minutes`() {
        val longOutro = listOf(ch("Episode", 0), ch("Credits", 2_000), ch("Extra", 2_721))
        assertTrue(skipSegmentsFromChapters(longOutro, 3_000_000L).isEmpty())
        val okOutro = listOf(ch("Episode", 0), ch("Credits", 2_000), ch("Extra", 2_720))
        assertEquals(1, skipSegmentsFromChapters(okOutro, 3_000_000L).size)
        val longPreview = listOf(ch("Episode", 0), ch("Next Time", 2_700), ch("Extra", 2_941))
        assertTrue(skipSegmentsFromChapters(longPreview, 3_000_000L).isEmpty())
        val okPreview = listOf(ch("Episode", 0), ch("Next Time", 2_700), ch("Extra", 2_940))
        assertEquals(listOf(seg(SkipType.PREVIEW, 2_700, 2_940)), skipSegmentsFromChapters(okPreview, 3_000_000L))
    }

    @Test
    fun `an intro and an outro in one file give two segments`() {
        val chapters = listOf(ch("Intro", 0), ch("Episode", 80), ch("Ending", 1_300), ch("Next Time", 1_390))
        assertEquals(
            listOf(
                seg(SkipType.INTRO, 0, 80),
                seg(SkipType.OUTRO, 1_300, 1_390),
                seg(SkipType.PREVIEW, 1_390, 1_440),
            ),
            skipSegmentsFromChapters(chapters, 1_440_000L),
        )
    }

    @Test
    fun `chapters with the same start give nothing for the empty one`() {
        val chapters = listOf(ch("Credits", 1_300), ch("Episode", 1_300))
        assertTrue(skipSegmentsFromChapters(chapters, 1_400_000L).isEmpty())
    }
}
