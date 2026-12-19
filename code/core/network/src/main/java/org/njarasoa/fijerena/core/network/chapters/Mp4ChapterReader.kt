package org.njarasoa.fijerena.core.network.chapters

import org.njarasoa.fijerena.core.player.domain.ChapterMark

/**
 * Reads the chapters of an MP4 or QuickTime file (`.mp4`, `.m4v`, `.mov`).
 *
 * Two kinds are supported. The Nero `chpl` box (in `moov/udta`) is tried first. When it is missing
 * or empty, the QuickTime chapter track is used: a `tref/chap` reference from a track to a text
 * track whose samples are the titles. The `moov` box can sit at the start or at the end of the file;
 * the reader walks the top-level boxes by their sizes (64-bit sizes included) and never reads the
 * sample tables of the media tracks.
 */
internal object Mp4ChapterReader {
    private class Box(
        val type: String,
        val bodyStart: Long,
        val end: Long,
    ) {
        val bodySize: Long get() = end - bodyStart
    }

    private const val PROBE = 16
    private const val MAX_TOP_LEVEL = 256
    private const val MAX_CHILDREN = 256
    private const val CHPL_MAX = 256L * 1024
    private const val TABLE_MAX = 256L * 1024
    private const val MAX_SAMPLES = 1000
    private const val MAX_TITLE_SAMPLE = 4096
    private const val CHPL_UNITS_PER_MS = 10_000L

    fun read(bytes: LimitedBytes): List<ChapterMark> {
        val moov = findMoov(bytes) ?: return emptyList()
        val children = children(bytes, moov.bodyStart, moov.end)
        val fromChpl = children.firstOrNull { it.type == "udta" }?.let { readChpl(bytes, it) }.orEmpty()
        val marks = fromChpl.ifEmpty { readChapterTrack(bytes, children.filter { it.type == "trak" }) }
        return marks.sortedBy { it.startMs }
    }

    private fun boxAt(
        bytes: LimitedBytes,
        at: Long,
        limit: Long,
    ): Box? {
        if (at < 0 || at + 8 > limit) return null
        val probe = bytes.readUpTo(at, PROBE)
        if (probe.size < 8) return null
        val size32 = u32(probe, 0)
        val type = String(probe, 4, 4, Charsets.ISO_8859_1)
        val headerLength: Int
        val size: Long
        when (size32) {
            0L -> {
                headerLength = 8
                size = limit - at
            }

            1L -> {
                if (probe.size < 16) return null
                headerLength = 16
                size = u64(probe, 8)
            }

            else -> {
                headerLength = 8
                size = size32
            }
        }
        if (size < headerLength || size > limit - at) return null
        return Box(type, at + headerLength, at + size)
    }

    private fun findMoov(bytes: LimitedBytes): Box? {
        var pos = 0L
        var hops = 0
        var found: Box? = null
        while (found == null && pos < bytes.size && hops < MAX_TOP_LEVEL) {
            hops++
            val box = boxAt(bytes, pos, bytes.size) ?: break
            if (box.type == "moov") found = box else pos = box.end
        }
        return found
    }

    private fun children(
        bytes: LimitedBytes,
        from: Long,
        to: Long,
    ): List<Box> {
        val out = ArrayList<Box>()
        var pos = from
        while (pos < to && out.size < MAX_CHILDREN) {
            val box = boxAt(bytes, pos, to) ?: break
            out.add(box)
            pos = box.end
        }
        return out
    }

    private fun child(
        bytes: LimitedBytes,
        parent: Box,
        type: String,
    ): Box? = children(bytes, parent.bodyStart, parent.end).firstOrNull { it.type == type }

    private fun body(
        bytes: LimitedBytes,
        box: Box,
        max: Long,
    ): ByteArray {
        if (box.bodySize > max) throw ChapterFormatException("box too large")
        return bytes.readExact(box.bodyStart, box.bodySize.toInt())
    }

    // The Nero chapter box: version and flags, 4 reserved bytes when the version is not 0, a count
    // byte, then for each chapter a start in 100 ns units (8 bytes), a title length byte and the title.
    private fun readChpl(
        bytes: LimitedBytes,
        udta: Box,
    ): List<ChapterMark> {
        val chpl = child(bytes, udta, "chpl") ?: return emptyList()
        val buf = body(bytes, chpl, CHPL_MAX)
        var pos = 0
        val version = buf.getOrNull(0)?.toInt() ?: throw ChapterFormatException("empty chpl")
        pos += 4
        if (version != 0) pos += 4
        if (pos >= buf.size) throw ChapterFormatException("short chpl")
        val count = buf[pos++].toInt() and 0xFF
        val out = ArrayList<ChapterMark>()
        repeat(count) {
            if (pos + 9 > buf.size) throw ChapterFormatException("short chpl")
            val start = u64(buf, pos)
            val titleLength = buf[pos + 8].toInt() and 0xFF
            pos += 9
            if (pos + titleLength > buf.size) throw ChapterFormatException("short chpl")
            val title = String(buf, pos, titleLength, Charsets.UTF_8).trimEnd('\u0000')
            pos += titleLength
            if (start >= 0) out.add(ChapterMark(title, start / CHPL_UNITS_PER_MS))
        }
        return out
    }

    private class TrackInfo(
        val box: Box,
        val id: Long,
        val chapterTrackId: Long,
    )

    private fun readChapterTrack(
        bytes: LimitedBytes,
        traks: List<Box>,
    ): List<ChapterMark> {
        val infos =
            traks.map { trak ->
                val kids = children(bytes, trak.bodyStart, trak.end)
                val tkhd = kids.firstOrNull { it.type == "tkhd" }
                val id = if (tkhd == null) -1L else trackId(bytes, tkhd)
                val tref = kids.firstOrNull { it.type == "tref" }
                val chap = tref?.let { child(bytes, it, "chap") }
                val chapId = if (chap != null && chap.bodySize >= 4) u32(bytes.readExact(chap.bodyStart, 4), 0) else -1L
                TrackInfo(trak, id, chapId)
            }
        val wanted = infos.firstOrNull { it.chapterTrackId > 0 }?.chapterTrackId ?: return emptyList()
        val textTrack = infos.firstOrNull { it.id == wanted } ?: return emptyList()
        return readTextSamples(bytes, textTrack.box)
    }

    private fun trackId(
        bytes: LimitedBytes,
        tkhd: Box,
    ): Long {
        val head = bytes.readUpTo(tkhd.bodyStart, 24)
        val version = head.getOrNull(0)?.toInt() ?: return -1L
        val at = if (version == 1) 20 else 12
        return if (head.size >= at + 4) u32(head, at) else -1L
    }

    private fun readTextSamples(
        bytes: LimitedBytes,
        trak: Box,
    ): List<ChapterMark> {
        val mdia = child(bytes, trak, "mdia") ?: return emptyList()
        val mdhd = child(bytes, mdia, "mdhd") ?: return emptyList()
        val mdhdBody = body(bytes, mdhd, 64)
        val timescale = if ((mdhdBody.getOrNull(0)?.toInt() ?: 0) == 1) u32(mdhdBody, 20) else u32(mdhdBody, 12)
        if (timescale <= 0) throw ChapterFormatException("bad timescale")
        val minf = child(bytes, mdia, "minf") ?: return emptyList()
        val stbl = child(bytes, minf, "stbl") ?: return emptyList()
        val tables = children(bytes, stbl.bodyStart, stbl.end).associateBy { it.type }

        val sizes = readSizes(body(bytes, tables["stsz"] ?: return emptyList(), TABLE_MAX))
        val offsets = chunkOffsets(bytes, tables)
        val stsc = readStsc(body(bytes, tables["stsc"] ?: return emptyList(), TABLE_MAX))
        val deltas = readStts(body(bytes, tables["stts"] ?: return emptyList(), TABLE_MAX), sizes.size)

        val out = ArrayList<ChapterMark>()
        var sample = 0
        var time = 0L
        var chunk = 0
        while (sample < sizes.size && chunk < offsets.size) {
            val perChunk = samplesInChunk(stsc, chunk + 1)
            var offset = offsets[chunk]
            var inChunk = 0
            while (inChunk < perChunk && sample < sizes.size) {
                val size = sizes[sample]
                if (size in 2..MAX_TITLE_SAMPLE) {
                    val title = decodeTitle(bytes.readExact(offset, size))
                    if (title != null) out.add(ChapterMark(title, time * 1000L / timescale))
                }
                offset += size
                time += deltas[sample]
                sample++
                inChunk++
            }
            chunk++
        }
        return out
    }

    private fun chunkOffsets(
        bytes: LimitedBytes,
        tables: Map<String, Box>,
    ): LongArray {
        val stco = tables["stco"]
        val co64 = tables["co64"]
        val box = stco ?: co64 ?: throw ChapterFormatException("no chunk offsets")
        val buf = body(bytes, box, TABLE_MAX)
        val count = u32(buf, 4)
        val width = if (stco != null) 4 else 8
        if (count < 0 || count > MAX_SAMPLES || 8 + count * width > buf.size) throw ChapterFormatException("bad chunk table")
        return LongArray(count.toInt()) { i -> if (width == 4) u32(buf, 8 + i * 4) else u64(buf, 8 + i * 8) }
    }

    private fun readSizes(buf: ByteArray): IntArray {
        val fixed = u32(buf, 4)
        val count = u32(buf, 8)
        if (count < 0 || count > MAX_SAMPLES) throw ChapterFormatException("too many samples")
        if (fixed == 0L && 12 + count * 4 > buf.size) throw ChapterFormatException("bad sample size table")
        return IntArray(count.toInt()) { i ->
            val size = if (fixed != 0L) fixed else u32(buf, 12 + i * 4)
            if (size > Int.MAX_VALUE) throw ChapterFormatException("bad sample size")
            size.toInt()
        }
    }

    /** The stsc entries as (first chunk, samples per chunk) pairs. */
    private fun readStsc(buf: ByteArray): List<LongArray> {
        val count = u32(buf, 4)
        if (count < 0 || count > MAX_SAMPLES || 8 + count * 12 > buf.size) throw ChapterFormatException("bad stsc")
        return List(count.toInt()) { i -> longArrayOf(u32(buf, 8 + i * 12), u32(buf, 12 + i * 12)) }
    }

    private fun samplesInChunk(
        stsc: List<LongArray>,
        chunkNumber: Int,
    ): Long = stsc.lastOrNull { it[0] <= chunkNumber }?.get(1) ?: 0L

    /** The duration of each sample, expanded from the (count, delta) runs of the stts box. */
    private fun readStts(
        buf: ByteArray,
        samples: Int,
    ): LongArray {
        val runs = u32(buf, 4)
        if (runs < 0 || runs > MAX_SAMPLES || 8 + runs * 8 > buf.size) throw ChapterFormatException("bad stts")
        val out = LongArray(samples)
        var index = 0
        for (r in 0 until runs.toInt()) {
            val count = u32(buf, 8 + r * 8)
            val delta = u32(buf, 12 + r * 8)
            var n = 0L
            while (n < count && index < samples) {
                out[index++] = delta
                n++
            }
        }
        return out
    }

    // A text sample is a 16-bit length and the text. The text is UTF-8, or UTF-16 with a byte order mark.
    private fun decodeTitle(sample: ByteArray): String? {
        val length = ((sample[0].toInt() and 0xFF) shl 8) or (sample[1].toInt() and 0xFF)
        val available = minOf(length, sample.size - 2)
        if (available <= 0) return null
        val isUtf16 = available >= 2 && sample[2] == 0xFE.toByte() && sample[3] == 0xFF.toByte()
        val text =
            if (isUtf16) {
                String(sample, 4, available - 2, Charsets.UTF_16BE)
            } else {
                String(sample, 2, available, Charsets.UTF_8)
            }
        return text.trimEnd('\u0000').ifEmpty { null }
    }

    private fun u32(
        buf: ByteArray,
        at: Int,
    ): Long {
        if (at < 0 || at + 4 > buf.size) throw ChapterFormatException("short data")
        var v = 0L
        for (i in 0 until 4) v = (v shl 8) or (buf[at + i].toLong() and 0xFF)
        return v
    }

    private fun u64(
        buf: ByteArray,
        at: Int,
    ): Long {
        if (at < 0 || at + 8 > buf.size) throw ChapterFormatException("short data")
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (buf[at + i].toLong() and 0xFF)
        return v
    }
}
