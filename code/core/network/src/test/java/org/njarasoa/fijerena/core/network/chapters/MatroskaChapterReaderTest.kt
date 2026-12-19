package org.njarasoa.fijerena.core.network.chapters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.chapters.EbmlBuilder.Title
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import java.util.Random

class MatroskaChapterReaderTest {
    private fun read(
        file: ByteArray,
        budget: Long = LimitedBytes.DEFAULT_BUDGET,
        name: String = "a.mkv",
    ): ChapterReadOutcome = ChapterFileReader.read(MemoryBytes(file), name, budget)

    private val twoChapters =
        EbmlBuilder.chapters(
            EbmlBuilder.edition(
                EbmlBuilder.atom(0, Title("Chapter 01")),
                EbmlBuilder.atom(3_291_000, Title("End Credits")),
            ),
        )

    private val expectedTwo = listOf(ChapterMark("Chapter 01", 0), ChapterMark("End Credits", 3_291_000))

    @Test
    fun `chapters after the clusters are found through the SeekHead without reading the clusters`() {
        val clusters = EbmlBuilder.cluster(600_000) + EbmlBuilder.cluster(600_000)
        val bytes = MemoryBytes(EbmlBuilder.file(twoChapters, before = clusters))
        val outcome = ChapterFileReader.read(bytes, "movie.mkv")
        assertEquals(expectedTwo, outcome.chapters)
        assertTrue(outcome.cacheable)
        // The SeekHead gave the position, so the 1.2 MB of clusters were not read.
        assertTrue("read ${bytes.bytesRequested} bytes", bytes.bytesRequested < 40_000)
    }

    @Test
    fun `chapters near the start are found`() {
        val after = EbmlBuilder.cluster(50_000)
        assertEquals(expectedTwo, read(EbmlBuilder.file(twoChapters, after = after)).chapters)
    }

    @Test
    fun `chapters are found by scanning when there is no SeekHead`() {
        val before = EbmlBuilder.element(EbmlBuilder.INFO, EbmlBuilder.filler(40)) + EbmlBuilder.cluster(3_000) + EbmlBuilder.cluster(3_000)
        assertEquals(expectedTwo, read(EbmlBuilder.file(twoChapters, before = before, withSeek = false)).chapters)
    }

    @Test
    fun `a SeekHead that points at another element is not trusted and the scan finds the chapters`() {
        val before = EbmlBuilder.cluster(2_000)
        val seekHead = EbmlBuilder.seekHead(EbmlBuilder.seek(EbmlBuilder.CHAPTERS, 5))
        val file = concat(EbmlBuilder.header(), EbmlBuilder.segment(concat(seekHead, before, twoChapters)))
        assertEquals(expectedTwo, read(file).chapters)
    }

    @Test
    fun `a Segment of unknown size is read`() {
        val before = EbmlBuilder.cluster(2_000)
        assertEquals(expectedTwo, read(EbmlBuilder.file(twoChapters, before = before, unknownSegment = true)).chapters)
        assertEquals(
            expectedTwo,
            read(EbmlBuilder.file(twoChapters, before = before, withSeek = false, unknownSegment = true)).chapters,
        )
    }

    @Test
    fun `a Segment size past the end of the file is read up to the end`() {
        val body = concat(EbmlBuilder.cluster(2_000), twoChapters)
        val file = concat(EbmlBuilder.header(), EbmlBuilder.lying(EbmlBuilder.SEGMENT, 9_999_999, body))
        assertEquals(expectedTwo, read(file).chapters)
    }

    @Test
    fun `a hidden or disabled atom is skipped`() {
        val chapters =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(
                    EbmlBuilder.atom(0, Title("Shown")),
                    EbmlBuilder.atom(1_000, Title("Hidden"), hidden = true),
                    EbmlBuilder.atom(2_000, Title("Off"), enabled = false),
                    EbmlBuilder.atom(3_000, Title("Also shown"), hidden = false, enabled = true),
                ),
            )
        assertEquals(listOf(ChapterMark("Shown", 0), ChapterMark("Also shown", 3_000)), read(EbmlBuilder.file(chapters)).chapters)
    }

    @Test
    fun `a hidden edition is skipped and the default edition wins`() {
        val chapters =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(EbmlBuilder.atom(0, Title("Hidden one")), hidden = true),
                EbmlBuilder.edition(EbmlBuilder.atom(0, Title("First visible"))),
                EbmlBuilder.edition(EbmlBuilder.atom(0, Title("Default one")), default = true),
            )
        assertEquals(listOf(ChapterMark("Default one", 0)), read(EbmlBuilder.file(chapters)).chapters)
        val onlyFirst =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(EbmlBuilder.atom(0, Title("Hidden one")), hidden = true),
                EbmlBuilder.edition(EbmlBuilder.atom(0, Title("First visible"))),
            )
        assertEquals(listOf(ChapterMark("First visible", 0)), read(EbmlBuilder.file(onlyFirst)).chapters)
    }

    @Test
    fun `an English or undetermined title is preferred, else the first`() {
        val chapters =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(
                    EbmlBuilder.atom(0, Title("Debut", "fre"), Title("Start", "eng"), Title("Anfang", "ger")),
                    EbmlBuilder.atom(1_000, Title("Fin", "fre"), Title("Ende", "ger")),
                    EbmlBuilder.atom(2_000, Title("Anfang zwei", "ger"), Title("Unknown language", "und")),
                    EbmlBuilder.atom(3_000, Title("No language")),
                ),
            )
        assertEquals(
            listOf(
                ChapterMark("Start", 0),
                ChapterMark("Fin", 1_000),
                ChapterMark("Unknown language", 2_000),
                ChapterMark("No language", 3_000),
            ),
            read(EbmlBuilder.file(chapters)).chapters,
        )
    }

    @Test
    fun `a first chapter that starts late is kept as it is and no chapter is added at zero`() {
        val chapters = EbmlBuilder.chapters(EbmlBuilder.edition(EbmlBuilder.atom(4_062_000, Title("Credits"))))
        assertEquals(listOf(ChapterMark("Credits", 4_062_000)), read(EbmlBuilder.file(chapters)).chapters)
    }

    @Test
    fun `numeric titles stay as they are and out of order atoms are sorted`() {
        val chapters =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(
                    EbmlBuilder.atom(600_000, Title("02")),
                    EbmlBuilder.atom(0, Title("01")),
                    EbmlBuilder.atom(1_200_000, Title("03")),
                ),
            )
        assertEquals(
            listOf(ChapterMark("01", 0), ChapterMark("02", 600_000), ChapterMark("03", 1_200_000)),
            read(EbmlBuilder.file(chapters)).chapters,
        )
    }

    @Test
    fun `nested atoms are read after their parent and a nested atom at the parent's start is dropped`() {
        val nested =
            listOf(
                EbmlBuilder.atom(0, Title("Scene 1")),
                EbmlBuilder.atom(50_000, Title("Scene 2")),
            )
        val chapters =
            EbmlBuilder.chapters(
                EbmlBuilder.edition(
                    EbmlBuilder.atom(0, Title("Part 1"), nested = nested),
                    EbmlBuilder.atom(100_000, Title("Part 2")),
                ),
            )
        assertEquals(
            listOf(ChapterMark("Part 1", 0), ChapterMark("Scene 2", 50_000), ChapterMark("Part 2", 100_000)),
            read(EbmlBuilder.file(chapters)).chapters,
        )
    }

    @Test
    fun `a nanosecond start is cut to milliseconds`() {
        val atom =
            EbmlBuilder.element(
                EbmlBuilder.ATOM,
                EbmlBuilder.uint(EbmlBuilder.TIME_START, 12_345_999_999L),
                EbmlBuilder.element(EbmlBuilder.DISPLAY, EbmlBuilder.text(EbmlBuilder.CHAP_STRING, "X")),
            )
        val chapters = EbmlBuilder.chapters(EbmlBuilder.edition(atom))
        assertEquals(listOf(ChapterMark("X", 12_345)), read(EbmlBuilder.file(chapters)).chapters)
    }

    @Test
    fun `a file with no chapters gives an empty list that can be cached`() {
        val outcome = read(EbmlBuilder.file(EbmlBuilder.cluster(10), withSeek = false))
        assertTrue(outcome.chapters.isEmpty())
        assertTrue(outcome.cacheable)
    }

    @Test
    fun `a truncated file gives no chapters and no exception`() {
        val file = EbmlBuilder.file(twoChapters, before = EbmlBuilder.cluster(2_000))
        for (cut in listOf(0, 3, 20, 60, file.size - 40, file.size - 1)) {
            val outcome = read(file.copyOf(cut))
            assertTrue("cut at $cut", outcome.chapters.isEmpty())
        }
    }

    @Test
    fun `garbage bytes give no chapters and no exception`() {
        val random = Random(7)
        repeat(50) {
            val junk = ByteArray(1 + random.nextInt(5_000)).also { random.nextBytes(it) }
            assertTrue(read(junk).chapters.isEmpty())
        }
        // A real header followed by junk.
        val withHeader = concat(EbmlBuilder.header(), ByteArray(300).also { random.nextBytes(it) })
        assertTrue(read(withHeader).chapters.isEmpty())
        assertTrue(read(ByteArray(0)).chapters.isEmpty())
    }

    @Test
    fun `an absurd element size gives no chapters`() {
        val hugeChapters = EbmlBuilder.lying(EbmlBuilder.CHAPTERS, 1L shl 50, ByteArray(100))
        assertTrue(read(concat(EbmlBuilder.header(), EbmlBuilder.segment(hugeChapters))).chapters.isEmpty())

        // A Chapters element that is bigger than the file, found through the SeekHead.
        val seekHead =
            EbmlBuilder.seekHead(
                EbmlBuilder.seek(EbmlBuilder.CHAPTERS, EbmlBuilder.seekHead(EbmlBuilder.seek(1, 0)).size.toLong()),
            )
        val file =
            concat(
                EbmlBuilder.header(),
                EbmlBuilder.segment(concat(seekHead, EbmlBuilder.lying(EbmlBuilder.CHAPTERS, 5_000_000, ByteArray(50)))),
            )
        assertTrue(read(file).chapters.isEmpty())

        // A SeekHead position far past the end of the file.
        val farSeek = EbmlBuilder.seekHead(EbmlBuilder.seek(EbmlBuilder.CHAPTERS, 0x7FFF_FFFFL))
        assertTrue(read(concat(EbmlBuilder.header(), EbmlBuilder.segment(concat(farSeek, EbmlBuilder.cluster(100))))).chapters.isEmpty())

        // An EBML header that claims a huge size.
        assertTrue(read(EbmlBuilder.lying(EbmlBuilder.EBML, 1L shl 40)).chapters.isEmpty())
    }

    @Test
    fun `an atom with a huge nested depth or element count does not fail the read`() {
        var atom = EbmlBuilder.atom(10_000, Title("Deep"))
        repeat(20) { atom = EbmlBuilder.element(EbmlBuilder.ATOM, EbmlBuilder.uint(EbmlBuilder.TIME_START, 1_000_000_000L), atom) }
        val chapters = EbmlBuilder.chapters(EbmlBuilder.edition(atom))
        val outcome = read(EbmlBuilder.file(chapters))
        assertTrue(outcome.chapters.size <= 5)
    }

    @Test
    fun `the read budget stops a scan and the reader never asks for more than the budget`() {
        // No SeekHead: 100 clusters of 1 KB, then the chapters. A 16 KB budget runs out first.
        val clusters = ByteArray(0).let { start -> (1..100).fold(start) { acc, _ -> acc + EbmlBuilder.cluster(1_000) } }
        val file = EbmlBuilder.file(twoChapters, before = clusters, withSeek = false)
        val limited = MemoryBytes(file)
        val outcome = ChapterFileReader.read(limited, "a.mkv", budget = 16_384)
        assertTrue(outcome.chapters.isEmpty())
        assertTrue(limited.bytesRequested <= 16_384)
        // With the default budget the same file gives its chapters.
        assertEquals(expectedTwo, read(file).chapters)
    }

    @Test
    fun `a scan stops at the hop limit on a file of many tiny clusters`() {
        val clusters = (1..800).fold(ByteArray(0)) { acc, _ -> acc + EbmlBuilder.cluster(4) }
        val probe = MemoryBytes(EbmlBuilder.file(twoChapters, before = clusters, withSeek = false))
        val outcome = ChapterFileReader.read(probe, "a.mkv")
        assertTrue(outcome.chapters.isEmpty())
        assertTrue(probe.bytesRequested <= LimitedBytes.DEFAULT_BUDGET)
    }

    @Test
    fun `a read error is not cacheable`() {
        val failing =
            object : RandomAccessBytes {
                override val size = 1_000L

                override fun read(
                    offset: Long,
                    length: Int,
                ): ByteArray = throw java.io.IOException("link down")
            }
        val outcome = ChapterFileReader.read(failing, "a.mkv")
        assertTrue(outcome.chapters.isEmpty())
        assertFalse(outcome.cacheable)
    }

    @Test
    fun `an unsupported extension is not read`() {
        assertFalse(ChapterFileReader.isSupported("a.avi"))
        assertFalse(ChapterFileReader.isSupported("mkv"))
        listOf("a.MKV", "a.webm", "a.mp4", "a.M4V", "a.mov").forEach { assertTrue(it, ChapterFileReader.isSupported(it)) }
        val bytes = MemoryBytes(EbmlBuilder.file(twoChapters))
        assertTrue(ChapterFileReader.read(bytes, "a.avi").chapters.isEmpty())
        assertEquals(0, bytes.readCount)
    }
}
