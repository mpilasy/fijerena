package org.njarasoa.fijerena.core.network.chapters

import android.util.Log
import org.njarasoa.fijerena.core.player.domain.ChapterMark

/** What a read of one file gave. [cacheable] is false when the bytes could not be read now (try again later). */
class ChapterReadOutcome(
    val chapters: List<ChapterMark>,
    val cacheable: Boolean,
)

/** Picks the reader for a video file by its extension and runs it under the byte budget. */
object ChapterFileReader {
    private const val TAG = "ChapterFileReader"
    private val MATROSKA = setOf("mkv", "webm")
    private val MP4 = setOf("mp4", "m4v", "mov")

    /** Whether [fileName] has an extension whose chapters can be read: mkv, webm, mp4, m4v or mov. */
    fun isSupported(fileName: String): Boolean = extensionOf(fileName) in MATROSKA || extensionOf(fileName) in MP4

    /**
     * Reads the chapters of [bytes]. Never throws. A file with a bad or unknown structure, or one
     * that needs more than the read budget, gives no chapters and counts as cacheable. A read error
     * gives no chapters and is not cacheable.
     */
    fun read(
        bytes: RandomAccessBytes,
        fileName: String,
        budget: Long = LimitedBytes.DEFAULT_BUDGET,
    ): ChapterReadOutcome {
        val extension = extensionOf(fileName)
        return try {
            val limited = LimitedBytes(bytes, budget)
            val marks =
                when (extension) {
                    in MATROSKA -> MatroskaChapterReader.read(limited)
                    in MP4 -> Mp4ChapterReader.read(limited)
                    else -> emptyList()
                }
            ChapterReadOutcome(marks.filter { it.startMs >= 0 }.sortedBy { it.startMs }, cacheable = true)
        } catch (e: ChapterReadFailure) {
            // cancellation-ok: blocking parser (non-suspend); an interrupt arrives as ChapterReadFailure
            Log.d(TAG, "Chapter read failed: ${e.cause?.javaClass?.simpleName}")
            ChapterReadOutcome(emptyList(), cacheable = false)
        } catch (e: Exception) {
            // cancellation-ok: blocking parser (non-suspend); any bad structure means no chapters
            Log.d(TAG, "No chapters: ${e.javaClass.simpleName}")
            ChapterReadOutcome(emptyList(), cacheable = true)
        }
    }

    private fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()
}
