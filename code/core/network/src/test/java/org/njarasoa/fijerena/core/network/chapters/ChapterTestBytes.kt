package org.njarasoa.fijerena.core.network.chapters

import java.io.ByteArrayOutputStream

/** A file held in memory. [readCount] and [bytesRequested] show what a reader cost. */
class MemoryBytes(
    private val data: ByteArray,
) : RandomAccessBytes {
    var readCount = 0
    var bytesRequested = 0L
    override val size: Long get() = data.size.toLong()

    override fun read(
        offset: Long,
        length: Int,
    ): ByteArray {
        readCount++
        bytesRequested += length
        if (offset >= data.size) return ByteArray(0)
        val end = minOf(data.size.toLong(), offset + length).toInt()
        return data.copyOfRange(offset.toInt(), end)
    }
}

fun concat(vararg parts: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    parts.forEach { out.write(it) }
    return out.toByteArray()
}

/** Builds EBML (Matroska) bytes for the tests. */
object EbmlBuilder {
    const val EBML = 0x1A45DFA3L
    const val SEGMENT = 0x18538067L
    const val SEEK_HEAD = 0x114D9B74L
    const val SEEK = 0x4DBBL
    const val SEEK_ID = 0x53ABL
    const val SEEK_POSITION = 0x53ACL
    const val INFO = 0x1549A966L
    const val CLUSTER = 0x1F43B675L
    const val CHAPTERS = 0x1043A770L
    const val EDITION = 0x45B9L
    const val EDITION_HIDDEN = 0x45BDL
    const val EDITION_DEFAULT = 0x45DBL
    const val ATOM = 0xB6L
    const val TIME_START = 0x91L
    const val ATOM_HIDDEN = 0x98L
    const val ATOM_ENABLED = 0x4598L
    const val DISPLAY = 0x80L
    const val CHAP_STRING = 0x85L
    const val CHAP_LANGUAGE = 0x437CL

    fun idBytes(id: Long): ByteArray {
        var n = 1
        while (n < 8 && (id shr (8 * n)) != 0L) n++
        return ByteArray(n) { i -> (id shr (8 * (n - 1 - i))).toByte() }
    }

    /** The smallest size field for [size]. */
    fun sizeBytes(size: Long): ByteArray {
        var n = 1
        while (n < 8 && size >= (1L shl (7 * n)) - 1) n++
        val marked = size or (1L shl (7 * n))
        return ByteArray(n) { i -> (marked shr (8 * (n - 1 - i))).toByte() }
    }

    val unknownSize = byteArrayOf(0x01, -1, -1, -1, -1, -1, -1, -1)

    fun element(
        id: Long,
        payload: ByteArray,
    ): ByteArray = concat(idBytes(id), sizeBytes(payload.size.toLong()), payload)

    fun element(
        id: Long,
        vararg parts: ByteArray,
    ): ByteArray = element(id, concat(*parts))

    /** An element with a size field of [declaredSize], whatever the payload holds. */
    fun lying(
        id: Long,
        declaredSize: Long,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        val size = ByteArray(8) { i -> ((declaredSize or (1L shl 56)) shr (8 * (7 - i))).toByte() }
        size[0] = 0x01
        return concat(idBytes(id), size, payload)
    }

    fun uint(
        id: Long,
        value: Long,
    ): ByteArray = element(id, ByteArray(8) { i -> (value shr (8 * (7 - i))).toByte() })

    fun text(
        id: Long,
        value: String,
    ): ByteArray = element(id, value.toByteArray(Charsets.UTF_8))

    fun header(): ByteArray = element(EBML, text(0x4282, "matroska"))

    fun filler(size: Int): ByteArray = ByteArray(size) { 0x55 }

    fun cluster(size: Int): ByteArray = element(CLUSTER, filler(size))

    /** A display: its title and its languages (none means no language element). */
    class Title(
        val text: String,
        val language: String? = null,
    )

    fun atom(
        startMs: Long,
        vararg titles: Title,
        hidden: Boolean? = null,
        enabled: Boolean? = null,
        nested: List<ByteArray> = emptyList(),
    ): ByteArray {
        val parts = ArrayList<ByteArray>()
        parts.add(uint(0x73C4, startMs + 1))
        parts.add(uint(TIME_START, startMs * 1_000_000L))
        if (hidden != null) parts.add(uint(ATOM_HIDDEN, if (hidden) 1 else 0))
        if (enabled != null) parts.add(uint(ATOM_ENABLED, if (enabled) 1 else 0))
        for (t in titles) {
            val display = ArrayList<ByteArray>()
            display.add(text(CHAP_STRING, t.text))
            if (t.language != null) display.add(text(CHAP_LANGUAGE, t.language))
            parts.add(element(DISPLAY, *display.toTypedArray()))
        }
        parts.addAll(nested)
        return element(ATOM, *parts.toTypedArray())
    }

    fun edition(
        vararg atoms: ByteArray,
        hidden: Boolean? = null,
        default: Boolean? = null,
    ): ByteArray {
        val parts = ArrayList<ByteArray>()
        if (hidden != null) parts.add(uint(EDITION_HIDDEN, if (hidden) 1 else 0))
        if (default != null) parts.add(uint(EDITION_DEFAULT, if (default) 1 else 0))
        parts.addAll(atoms)
        return element(EDITION, *parts.toTypedArray())
    }

    fun chapters(vararg editions: ByteArray): ByteArray = element(CHAPTERS, *editions)

    /** One Seek entry with a fixed-width position, so the SeekHead has the same size whatever the position is. */
    fun seek(
        targetId: Long,
        position: Long,
    ): ByteArray =
        element(
            SEEK,
            element(SEEK_ID, idBytes(targetId)),
            element(SEEK_POSITION, ByteArray(4) { i -> (position shr (8 * (3 - i))).toByte() }),
        )

    fun seekHead(vararg entries: ByteArray): ByteArray = element(SEEK_HEAD, *entries)

    /** A Segment whose size field is exact, or unknown. */
    fun segment(
        body: ByteArray,
        unknown: Boolean = false,
    ): ByteArray =
        if (unknown) {
            concat(idBytes(SEGMENT), unknownSize, body)
        } else {
            element(SEGMENT, body)
        }

    /**
     * A complete file: EBML header, then a Segment of [before], the Chapters ([chapters]) at a place
     * that a SeekHead lists (unless [withSeek] is false), and [after].
     * The SeekHead comes first, then [before], then the Chapters, then [after].
     */
    fun file(
        chapters: ByteArray,
        before: ByteArray = ByteArray(0),
        after: ByteArray = ByteArray(0),
        withSeek: Boolean = true,
        unknownSegment: Boolean = false,
    ): ByteArray {
        val seekHeadSize = seekHead(seek(CHAPTERS, 0)).size
        val position = (if (withSeek) seekHeadSize else 0) + before.size
        val head = if (withSeek) seekHead(seek(CHAPTERS, position.toLong())) else ByteArray(0)
        return concat(header(), segment(concat(head, before, chapters, after), unknownSegment))
    }
}

/** Builds MP4 boxes for the tests. */
object Mp4Builder {
    fun u32(v: Long): ByteArray = ByteArray(4) { i -> (v shr (8 * (3 - i))).toByte() }

    fun u64(v: Long): ByteArray = ByteArray(8) { i -> (v shr (8 * (7 - i))).toByte() }

    fun box(
        type: String,
        vararg parts: ByteArray,
    ): ByteArray {
        val payload = concat(*parts)
        return concat(u32(payload.size + 8L), type.toByteArray(Charsets.ISO_8859_1), payload)
    }

    /** A box with a 64-bit size field. */
    fun bigBox(
        type: String,
        payload: ByteArray,
    ): ByteArray = concat(u32(1), type.toByteArray(Charsets.ISO_8859_1), u64(payload.size + 16L), payload)

    fun ftyp(): ByteArray = box("ftyp", "isom".toByteArray(), u32(0), "isom".toByteArray())

    /** A Nero chapter box. [version] 1 has 4 reserved bytes before the count. */
    fun chpl(
        version: Int,
        chapters: List<Pair<Long, String>>,
    ): ByteArray {
        val body = ArrayList<ByteArray>()
        body.add(byteArrayOf(version.toByte(), 0, 0, 0))
        if (version != 0) body.add(u32(0))
        body.add(byteArrayOf(chapters.size.toByte()))
        for ((startMs, title) in chapters) {
            val bytes = title.toByteArray(Charsets.UTF_8)
            body.add(u64(startMs * 10_000L))
            body.add(byteArrayOf(bytes.size.toByte()))
            body.add(bytes)
        }
        return box("chpl", *body.toTypedArray())
    }

    fun moovWithChpl(chapters: ByteArray): ByteArray = box("moov", box("mvhd", ByteArray(100)), box("udta", chapters))

    /**
     * A moov with a video track (id 1) that refers to a text track (id 2) as its chapter track. The
     * text samples sit at [sampleOffset] in the file, in one chunk. Returns the moov and the sample bytes.
     */
    fun moovWithChapterTrack(
        titles: List<String>,
        timescale: Long,
        deltas: List<Long>,
        sampleOffset: Long,
    ): Pair<ByteArray, ByteArray> {
        val samples =
            titles.map { t ->
                t.toByteArray(Charsets.UTF_8).let { concat(byteArrayOf((it.size shr 8).toByte(), it.size.toByte()), it) }
            }
        val tkhd = { id: Long -> box("tkhd", u32(0), u32(0), u32(0), u32(id), ByteArray(60)) }
        val video = box("trak", tkhd(1), box("tref", box("chap", u32(2))))
        val stbl =
            box(
                "stbl",
                box("stts", u32(0), u32(deltas.size.toLong()), *deltas.flatMap { listOf(u32(1), u32(it)) }.toTypedArray()),
                box("stsc", u32(0), u32(1), u32(1), u32(titles.size.toLong()), u32(1)),
                box("stsz", u32(0), u32(0), u32(titles.size.toLong()), *samples.map { u32(it.size.toLong()) }.toTypedArray()),
                box("stco", u32(0), u32(1), u32(sampleOffset)),
            )
        val mdhd = box("mdhd", u32(0), u32(0), u32(0), u32(timescale), u32(0), u32(0))
        val text = box("trak", tkhd(2), box("mdia", mdhd, box("minf", stbl)))
        return box("moov", box("mvhd", ByteArray(100)), video, text) to concat(*samples.toTypedArray())
    }
}
