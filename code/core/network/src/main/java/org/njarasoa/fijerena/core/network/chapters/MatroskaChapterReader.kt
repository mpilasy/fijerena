package org.njarasoa.fijerena.core.network.chapters

import org.njarasoa.fijerena.core.player.domain.ChapterMark

/** An EBML element header: its id (marker bits kept), its header length and its data size (-1 when unknown). */
internal class EbmlHeader(
    val id: Long,
    val headerLength: Int,
    val dataSize: Long,
)

/** Small helpers for the EBML format that Matroska and WebM use. */
internal object Ebml {
    /** Reads the header at [at] in [buf], or null when [buf] ends inside it or the bytes are not valid. */
    fun header(
        buf: ByteArray,
        at: Int,
    ): EbmlHeader? {
        if (at < 0 || at >= buf.size) return null
        val idFirst = buf[at].toInt() and 0xFF
        val idLength = Integer.numberOfLeadingZeros(idFirst) - 24 + 1
        if (idFirst == 0 || idLength > MAX_ID_LENGTH || at + idLength >= buf.size) return null
        var id = 0L
        for (i in 0 until idLength) id = (id shl 8) or (buf[at + i].toLong() and 0xFF)

        val sizeAt = at + idLength
        val sizeFirst = buf[sizeAt].toInt() and 0xFF
        if (sizeFirst == 0) return null
        val sizeLength = Integer.numberOfLeadingZeros(sizeFirst) - 24 + 1
        if (sizeAt + sizeLength > buf.size) return null
        var size = (sizeFirst and (0xFF shr sizeLength)).toLong()
        var allOnes = size == (0xFF shr sizeLength).toLong()
        for (i in 1 until sizeLength) {
            val b = buf[sizeAt + i].toLong() and 0xFF
            size = (size shl 8) or b
            if (b != 0xFFL) allOnes = false
        }
        return EbmlHeader(id, idLength + sizeLength, if (allOnes) UNKNOWN_SIZE else size)
    }

    /** Reads [length] bytes at [at] as a big-endian unsigned number. Throws when it does not fit a positive Long. */
    fun uint(
        buf: ByteArray,
        at: Int,
        length: Int,
    ): Long {
        if (length < 0 || length > 8 || at < 0 || at + length > buf.size) throw ChapterFormatException("bad number")
        var value = 0L
        for (i in 0 until length) value = (value shl 8) or (buf[at + i].toLong() and 0xFF)
        if (value < 0) throw ChapterFormatException("number too large")
        return value
    }

    const val UNKNOWN_SIZE = -1L
    private const val MAX_ID_LENGTH = 4
}

/**
 * Reads the chapters of a Matroska or WebM file (`.mkv`, `.webm`).
 *
 * The Chapters element can sit near the start or after the clusters. The reader finds it through the
 * SeekHead (positions are relative to the Segment data). When the SeekHead has no entry for it, the
 * reader walks the top-level elements of the Segment, within a hop limit and the read budget.
 * Ordered-chapter linking and nested editions are ignored.
 */
internal object MatroskaChapterReader {
    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_CHAPTERS = 0x1043A770L
    private const val ID_EDITION_ENTRY = 0x45B9L
    private const val ID_EDITION_HIDDEN = 0x45BDL
    private const val ID_EDITION_DEFAULT = 0x45DBL
    private const val ID_CHAPTER_ATOM = 0xB6L
    private const val ID_TIME_START = 0x91L
    private const val ID_ATOM_HIDDEN = 0x98L
    private const val ID_ATOM_ENABLED = 0x4598L
    private const val ID_DISPLAY = 0x80L
    private const val ID_CHAP_STRING = 0x85L
    private const val ID_CHAP_LANGUAGE = 0x437CL
    private const val ID_CHAP_LANGUAGE_BCP47 = 0x437DL

    private const val HEADER_PROBE = 16
    private const val EBML_HEADER_MAX = 4096L
    private const val SEEK_HEAD_MAX = 64L * 1024
    private const val CHAPTERS_MAX = 1024L * 1024
    private const val MAX_HOPS = 512
    private const val MAX_SEEK_HEADS = 4
    private const val MAX_ATOM_DEPTH = 4
    private const val MAX_CHAPTERS = 5000
    private const val NS_PER_MS = 1_000_000L

    fun read(bytes: LimitedBytes): List<ChapterMark> {
        val size = bytes.size
        val ebml = headerAt(bytes, 0L) ?: throw ChapterFormatException("no EBML header")
        if (ebml.id != ID_EBML || ebml.dataSize < 0 || ebml.dataSize > EBML_HEADER_MAX) {
            throw ChapterFormatException("not an EBML file")
        }
        val segmentPos = ebml.headerLength + ebml.dataSize
        val segment = headerAt(bytes, segmentPos) ?: throw ChapterFormatException("no segment")
        if (segment.id != ID_SEGMENT) throw ChapterFormatException("no segment")
        val dataStart = segmentPos + segment.headerLength
        // An unknown size, or a size past the end of a cut file, means "to the end of the file".
        val dataEnd = if (segment.dataSize < 0 || segment.dataSize > size - dataStart) size else dataStart + segment.dataSize

        var pos = dataStart
        var chaptersAt = -1L
        val pendingSeekHeads = ArrayDeque<Long>()
        var seekHeadsRead = 0
        var hops = 0
        var result: List<ChapterMark>? = null
        while (result == null && pos < dataEnd && hops < MAX_HOPS) {
            hops++
            val header = headerAt(bytes, pos) ?: break
            val bodyStart = pos + header.headerLength
            when (header.id) {
                ID_CHAPTERS -> {
                    result = readChapters(bytes, bodyStart, header.dataSize)
                }

                ID_SEEK_HEAD -> {
                    if (seekHeadsRead < MAX_SEEK_HEADS) {
                        seekHeadsRead++
                        val found = readSeekHead(bytes, bodyStart, header.dataSize, dataStart)
                        if (chaptersAt < 0) chaptersAt = found.chapters
                        pendingSeekHeads.addAll(found.seekHeads)
                    }
                }
            }
            if (result == null && chaptersAt < 0 && header.id == ID_SEEK_HEAD) {
                // A secondary SeekHead can list the Chapters when the first one does not.
                while (chaptersAt < 0 && pendingSeekHeads.isNotEmpty() && seekHeadsRead < MAX_SEEK_HEADS) {
                    val at = pendingSeekHeads.removeFirst()
                    val second = headerAt(bytes, at)
                    if (second != null && second.id == ID_SEEK_HEAD) {
                        seekHeadsRead++
                        val found = readSeekHead(bytes, at + second.headerLength, second.dataSize, dataStart)
                        chaptersAt = found.chapters
                        pendingSeekHeads.addAll(found.seekHeads)
                    }
                }
            }
            if (result == null && chaptersAt >= 0) {
                val target = headerAt(bytes, chaptersAt)
                if (target != null && target.id == ID_CHAPTERS) {
                    result = readChapters(bytes, chaptersAt + target.headerLength, target.dataSize)
                } else {
                    // The SeekHead points at something else: do not trust it, keep scanning.
                    chaptersAt = -1L
                }
            }
            if (result == null) {
                if (header.dataSize < 0) break
                pos = bodyStart + header.dataSize
            }
        }
        return result.orEmpty()
    }

    private fun headerAt(
        bytes: LimitedBytes,
        at: Long,
    ): EbmlHeader? {
        val probe = bytes.readUpTo(at, HEADER_PROBE)
        return Ebml.header(probe, 0)
    }

    private class SeekInfo(
        val chapters: Long,
        val seekHeads: List<Long>,
    )

    /** Reads the Seek entries; returns the absolute file position of the Chapters and of other SeekHeads. */
    private fun readSeekHead(
        bytes: LimitedBytes,
        bodyStart: Long,
        bodySize: Long,
        segmentDataStart: Long,
    ): SeekInfo {
        if (bodySize < 0 || bodySize > SEEK_HEAD_MAX) throw ChapterFormatException("bad SeekHead size")
        val body = bytes.readExact(bodyStart, bodySize.toInt())
        var chapters = -1L
        val others = ArrayList<Long>()
        forEachChild(body, 0, body.size) { header, start, end ->
            if (header.id == ID_SEEK) {
                var targetId = -1L
                var position = -1L
                forEachChild(body, start, end) { inner, innerStart, innerEnd ->
                    when (inner.id) {
                        ID_SEEK_ID -> targetId = Ebml.uint(body, innerStart, innerEnd - innerStart)
                        ID_SEEK_POSITION -> position = Ebml.uint(body, innerStart, innerEnd - innerStart)
                    }
                }
                if (position >= 0 && position <= bytes.size - segmentDataStart) {
                    val absolute = segmentDataStart + position
                    if (targetId == ID_CHAPTERS && chapters < 0) chapters = absolute
                    if (targetId == ID_SEEK_HEAD) others.add(absolute)
                }
            }
        }
        return SeekInfo(chapters, others)
    }

    private fun readChapters(
        bytes: LimitedBytes,
        bodyStart: Long,
        bodySize: Long,
    ): List<ChapterMark> {
        if (bodySize < 0 || bodySize > CHAPTERS_MAX) throw ChapterFormatException("bad Chapters size")
        val body = bytes.readExact(bodyStart, bodySize.toInt())
        val editions = ArrayList<Edition>()
        forEachChild(body, 0, body.size) { header, start, end ->
            if (header.id == ID_EDITION_ENTRY) editions.add(readEdition(body, start, end))
        }
        val visible = editions.filter { !it.hidden }
        val chosen = visible.firstOrNull { it.default } ?: visible.firstOrNull() ?: return emptyList()
        return chosen.chapters.sortedBy { it.startMs }
    }

    private class Edition(
        val hidden: Boolean,
        val default: Boolean,
        val chapters: List<ChapterMark>,
    )

    private fun readEdition(
        buf: ByteArray,
        from: Int,
        to: Int,
    ): Edition {
        var hidden = false
        var default = false
        val chapters = ArrayList<ChapterMark>()
        forEachChild(buf, from, to) { header, start, end ->
            when (header.id) {
                ID_EDITION_HIDDEN -> hidden = Ebml.uint(buf, start, end - start) == 1L
                ID_EDITION_DEFAULT -> default = Ebml.uint(buf, start, end - start) == 1L
                ID_CHAPTER_ATOM -> readAtom(buf, start, end, 1, chapters)
            }
        }
        return Edition(hidden, default, chapters)
    }

    private class Display(
        val title: String,
        val languages: List<String>,
    )

    /** Reads one ChapterAtom into [out], then its nested atoms (flattened, a nested atom at the same start is dropped). */
    private fun readAtom(
        buf: ByteArray,
        from: Int,
        to: Int,
        depth: Int,
        out: MutableList<ChapterMark>,
    ) {
        var startNs = -1L
        var hidden = false
        var enabled = true
        val displays = ArrayList<Display>()
        val nested = ArrayList<IntArray>()
        forEachChild(buf, from, to) { header, start, end ->
            when (header.id) {
                ID_TIME_START -> startNs = Ebml.uint(buf, start, end - start)
                ID_ATOM_HIDDEN -> hidden = Ebml.uint(buf, start, end - start) == 1L
                ID_ATOM_ENABLED -> enabled = Ebml.uint(buf, start, end - start) != 0L
                ID_DISPLAY -> readDisplay(buf, start, end)?.let { displays.add(it) }
                ID_CHAPTER_ATOM -> if (depth < MAX_ATOM_DEPTH) nested.add(intArrayOf(start, end))
            }
        }
        if (out.size >= MAX_CHAPTERS) throw ChapterFormatException("too many chapters")
        if (startNs >= 0 && !hidden && enabled) {
            val title = chooseTitle(displays) ?: "Chapter ${out.size + 1}"
            val startMs = startNs / NS_PER_MS
            if (out.none { it.startMs == startMs && depth > 1 }) out.add(ChapterMark(title, startMs))
        }
        for (range in nested) readAtom(buf, range[0], range[1], depth + 1, out)
    }

    private fun readDisplay(
        buf: ByteArray,
        from: Int,
        to: Int,
    ): Display? {
        var title: String? = null
        val languages = ArrayList<String>()
        forEachChild(buf, from, to) { header, start, end ->
            when (header.id) {
                ID_CHAP_STRING -> {
                    title = String(buf, start, end - start, Charsets.UTF_8).trimEnd('\u0000').trim()
                }

                ID_CHAP_LANGUAGE, ID_CHAP_LANGUAGE_BCP47 -> {
                    languages.add(String(buf, start, end - start, Charsets.UTF_8).trimEnd('\u0000').lowercase())
                }
            }
        }
        val text = title
        return if (text.isNullOrEmpty()) null else Display(text, languages)
    }

    /** Prefers a display in English or with no language; else the first one. A chapter with no title gets null. */
    private fun chooseTitle(displays: List<Display>): String? {
        val preferred =
            displays.firstOrNull { d ->
                d.languages.isEmpty() || d.languages.any { it == "eng" || it == "und" || it == "en" || it.startsWith("en-") }
            }
        return (preferred ?: displays.firstOrNull())?.title
    }

    /**
     * Calls [action] for each child element in `[from, to)` of [buf], with the child's data range.
     * A child with an unknown size, or one that reaches past [to], is a format error.
     */
    private fun forEachChild(
        buf: ByteArray,
        from: Int,
        to: Int,
        action: (EbmlHeader, Int, Int) -> Unit,
    ) {
        var pos = from
        while (pos < to) {
            val header = Ebml.header(buf, pos) ?: throw ChapterFormatException("bad element")
            val start = pos + header.headerLength
            if (header.dataSize < 0 || header.dataSize > to - start) throw ChapterFormatException("bad element size")
            val end = start + header.dataSize.toInt()
            action(header, start, end)
            pos = end
        }
    }
}
