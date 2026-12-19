package org.njarasoa.fijerena.core.network.chapters

/** Read-only random access to the bytes of one file. The chapter readers use only this. */
interface RandomAccessBytes {
    /** The exact length of the file in bytes. */
    val size: Long

    /**
     * Reads up to [length] bytes from [offset]. Returns fewer bytes only at the end of the file, and
     * an empty array at or after it. Blocks, so call it off the main thread.
     */
    fun read(
        offset: Long,
        length: Int,
    ): ByteArray
}

/** The file has a shape that the reader does not handle (bad, cut or too large). The result is "no chapters". */
internal class ChapterFormatException(
    message: String,
) : Exception(message)

/** The bytes could not be read now (network or I/O error, or an interrupt). Not cached, so a later play tries again. */
internal class ChapterReadFailure(
    cause: Throwable,
) : Exception(cause)

/**
 * Wraps [inner] with a read budget and a small read-ahead window.
 *
 * - At most [budget] bytes are fetched from [inner] in total. A read past that throws
 *   [ChapterFormatException].
 * - Short reads are served from a window of [WINDOW] bytes, so a run of small header reads costs
 *   one call to [inner].
 * - A failure of [inner] becomes [ChapterReadFailure].
 */
internal class LimitedBytes(
    private val inner: RandomAccessBytes,
    private val budget: Long = DEFAULT_BUDGET,
) {
    val size: Long = inner.size

    /** Bytes fetched from [inner] so far. */
    var used: Long = 0L
        private set

    private var windowStart = 0L
    private var window = ByteArray(0)

    /** Reads exactly [length] bytes at [offset], or throws [ChapterFormatException] if the file is too short. */
    fun readExact(
        offset: Long,
        length: Int,
    ): ByteArray {
        if (offset < 0 || length < 0 || offset > size || length > size - offset) {
            throw ChapterFormatException("range outside the file")
        }
        if (length == 0) return ByteArray(0)
        val result: ByteArray
        if (length <= WINDOW / 2) {
            ensureWindow(offset, length)
            val from = (offset - windowStart).toInt()
            result = window.copyOfRange(from, from + length)
        } else {
            result = fetch(offset, length)
        }
        if (result.size != length) throw ChapterFormatException("file ended early")
        return result
    }

    /** Reads up to [length] bytes at [offset], fewer at the end of the file. Never throws for a short file. */
    fun readUpTo(
        offset: Long,
        length: Int,
    ): ByteArray {
        if (offset < 0 || offset >= size || length <= 0) return ByteArray(0)
        return readExact(offset, minOf(length.toLong(), size - offset).toInt())
    }

    private fun ensureWindow(
        offset: Long,
        length: Int,
    ) {
        val end = offset + length
        if (offset >= windowStart && end <= windowStart + window.size) return
        val fetchLength = minOf(WINDOW.toLong(), size - offset).toInt()
        window = fetch(offset, fetchLength)
        windowStart = offset
        if (window.size < length) throw ChapterFormatException("file ended early")
    }

    private fun fetch(
        offset: Long,
        length: Int,
    ): ByteArray {
        if (used + length > budget) throw ChapterFormatException("read budget used up")
        if (Thread.currentThread().isInterrupted) throw ChapterReadFailure(InterruptedException())
        val data =
            try {
                inner.read(offset, length)
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O helper (non-suspend); the caller runs it interruptibly
                throw ChapterReadFailure(e)
            }
        used += length
        return data
    }

    companion object {
        /** The most bytes one file may cost to read for its chapters. */
        const val DEFAULT_BUDGET = 4L * 1024 * 1024

        private const val WINDOW = 4096
    }
}
