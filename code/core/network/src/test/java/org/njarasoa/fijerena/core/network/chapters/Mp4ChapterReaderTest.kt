package org.njarasoa.fijerena.core.network.chapters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.chapters.Mp4Builder.box
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import java.util.Random

class Mp4ChapterReaderTest {
    private fun read(
        file: ByteArray,
        name: String = "a.mp4",
    ): ChapterReadOutcome = ChapterFileReader.read(MemoryBytes(file), name)

    private val chapters = listOf(0L to "Opening", 61_500L to "Middle", 3_600_000L to "End Credits")
    private val expected = chapters.map { ChapterMark(it.second, it.first) }

    @Test
    fun `chpl in a moov at the end of the file is found without reading the mdat`() {
        val file = concat(Mp4Builder.ftyp(), box("mdat", ByteArray(2_000_000)), Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, chapters)))
        val bytes = MemoryBytes(file)
        val outcome = ChapterFileReader.read(bytes, "a.mp4")
        assertEquals(expected, outcome.chapters)
        assertTrue("read ${bytes.bytesRequested} bytes", bytes.bytesRequested < 40_000)
    }

    @Test
    fun `chpl in a moov at the start of the file is found`() {
        val file = concat(Mp4Builder.ftyp(), Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, chapters)), box("mdat", ByteArray(5_000)))
        assertEquals(expected, read(file, "a.m4v").chapters)
        assertEquals(expected, read(file, "a.mov").chapters)
    }

    @Test
    fun `a 64-bit box size is followed`() {
        val file =
            concat(
                Mp4Builder.ftyp(),
                Mp4Builder.bigBox("mdat", ByteArray(3_000)),
                Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, chapters)),
            )
        assertEquals(expected, read(file).chapters)
    }

    @Test
    fun `chpl version 0 has no reserved field`() {
        val file = concat(Mp4Builder.ftyp(), Mp4Builder.moovWithChpl(Mp4Builder.chpl(0, chapters)))
        assertEquals(expected, read(file).chapters)
    }

    @Test
    fun `a first chapter that starts late is kept and no chapter is added at zero`() {
        val file = concat(Mp4Builder.ftyp(), Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, listOf(4_062_000L to "Credits"))))
        assertEquals(listOf(ChapterMark("Credits", 4_062_000)), read(file).chapters)
    }

    @Test
    fun `a QuickTime chapter track gives the titles and times`() {
        val titles = listOf("Intro", "Main part", "Credits")
        val ftyp = Mp4Builder.ftyp()
        val sampleOffset = ftyp.size + 8L
        val (moov, samples) =
            Mp4Builder.moovWithChapterTrack(
                titles,
                timescale = 1000,
                deltas = listOf(30_000, 90_500, 10_000),
                sampleOffset = sampleOffset,
            )
        val file = concat(ftyp, box("mdat", samples), moov)
        assertEquals(
            listOf(ChapterMark("Intro", 0), ChapterMark("Main part", 30_000), ChapterMark("Credits", 120_500)),
            read(file).chapters,
        )
    }

    @Test
    fun `a file with no chapters gives an empty list that can be cached`() {
        val file = concat(Mp4Builder.ftyp(), box("moov", box("mvhd", ByteArray(100)), box("udta", box("name", ByteArray(8)))))
        val outcome = read(file)
        assertTrue(outcome.chapters.isEmpty())
        assertTrue(outcome.cacheable)
        assertTrue(read(Mp4Builder.ftyp()).chapters.isEmpty())
    }

    @Test
    fun `a truncated file gives no chapters and no exception`() {
        val file = concat(Mp4Builder.ftyp(), box("mdat", ByteArray(500)), Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, chapters)))
        for (cut in listOf(0, 5, 20, file.size - 80, file.size - 3, file.size - 1)) {
            assertTrue("cut at $cut", read(file.copyOf(cut)).chapters.isEmpty())
        }
    }

    @Test
    fun `garbage bytes give no chapters and no exception`() {
        val random = Random(11)
        repeat(50) {
            val junk = ByteArray(1 + random.nextInt(5_000)).also { random.nextBytes(it) }
            assertTrue(read(junk).chapters.isEmpty())
        }
        // A plausible start followed by junk inside the moov.
        val bad = concat(Mp4Builder.ftyp(), box("moov", ByteArray(400).also { random.nextBytes(it) }))
        assertTrue(read(bad).chapters.isEmpty())
    }

    @Test
    fun `an absurd box size or chapter count gives no chapters`() {
        val hugeBox = concat(Mp4Builder.ftyp(), Mp4Builder.u32(0x7FFF_FFF0L), "moov".toByteArray(), ByteArray(100))
        assertTrue(read(hugeBox).chapters.isEmpty())
        val hugeBox64 = concat(Mp4Builder.ftyp(), Mp4Builder.u32(1), "moov".toByteArray(), Mp4Builder.u64(Long.MAX_VALUE), ByteArray(100))
        assertTrue(read(hugeBox64).chapters.isEmpty())
        val negative64 = concat(Mp4Builder.ftyp(), Mp4Builder.u32(1), "moov".toByteArray(), Mp4Builder.u64(-5L), ByteArray(100))
        assertTrue(read(negative64).chapters.isEmpty())

        // chpl says 200 chapters but holds one.
        val lying =
            box(
                "chpl",
                byteArrayOf(1, 0, 0, 0),
                Mp4Builder.u32(0),
                byteArrayOf(200.toByte()),
                Mp4Builder.u64(0),
                byteArrayOf(2),
                "Hi".toByteArray(),
            )
        val file = concat(Mp4Builder.ftyp(), Mp4Builder.moovWithChpl(lying))
        assertTrue(read(file).chapters.isEmpty())

        // A title length that runs past the box.
        val longTitle =
            box(
                "chpl",
                byteArrayOf(1, 0, 0, 0),
                Mp4Builder.u32(0),
                byteArrayOf(1),
                Mp4Builder.u64(0),
                byteArrayOf(250.toByte()),
                "Hi".toByteArray(),
            )
        assertTrue(read(concat(Mp4Builder.ftyp(), Mp4Builder.moovWithChpl(longTitle))).chapters.isEmpty())
    }

    @Test
    fun `a chapter track with an absurd sample count gives no chapters`() {
        val tkhd = { id: Long -> box("tkhd", Mp4Builder.u32(0), Mp4Builder.u32(0), Mp4Builder.u32(0), Mp4Builder.u32(id), ByteArray(60)) }
        val stbl =
            box(
                "stbl",
                box("stts", Mp4Builder.u32(0), Mp4Builder.u32(0)),
                box("stsc", Mp4Builder.u32(0), Mp4Builder.u32(0)),
                box("stsz", Mp4Builder.u32(0), Mp4Builder.u32(0), Mp4Builder.u32(0x7FFF_FFFFL)),
                box("stco", Mp4Builder.u32(0), Mp4Builder.u32(0)),
            )
        val mdhd =
            box("mdhd", Mp4Builder.u32(0), Mp4Builder.u32(0), Mp4Builder.u32(0), Mp4Builder.u32(1000), Mp4Builder.u32(0), Mp4Builder.u32(0))
        val moov =
            box(
                "moov",
                box("trak", tkhd(1), box("tref", box("chap", Mp4Builder.u32(2)))),
                box("trak", tkhd(2), box("mdia", mdhd, box("minf", stbl))),
            )
        assertTrue(read(concat(Mp4Builder.ftyp(), moov)).chapters.isEmpty())
    }

    @Test
    fun `the read budget stops a file with many boxes`() {
        val boxes = (1..400).fold(ByteArray(0)) { acc, _ -> acc + box("free", ByteArray(8)) }
        val bytes = MemoryBytes(concat(Mp4Builder.ftyp(), boxes, Mp4Builder.moovWithChpl(Mp4Builder.chpl(1, chapters))))
        val outcome = ChapterFileReader.read(bytes, "a.mp4", budget = 8_192)
        assertTrue(outcome.chapters.isEmpty())
        assertTrue(bytes.bytesRequested <= 8_192)
    }
}
