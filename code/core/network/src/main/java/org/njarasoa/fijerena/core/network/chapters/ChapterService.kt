package org.njarasoa.fijerena.core.network.chapters

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import java.io.Closeable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** One opened video file for a chapter read. Closing it releases the file handle. */
class ChapterSource(
    val bytes: RandomAccessBytes,
    /** The file's last-modified time in milliseconds, or 0 when unknown. Part of the cache key. */
    val modifiedMs: Long,
    /** The file name, when the caller did not know it before opening. Decides the reader by its extension. */
    val fileName: String? = null,
    private val onClose: () -> Unit = {},
) : Closeable {
    override fun close() = onClose()
}

/**
 * Gives the chapters of an SMB or Local video file, without ever holding back playback.
 *
 * [chaptersFor] waits at most [foregroundMs] for the read. When the read is slower, the caller gets
 * no chapters now, and the read goes on in this service's own scope (up to [backgroundMs]), so the
 * cache is filled for the next play. A file that has chapters in the cache costs one open and no read.
 */
class ChapterService(
    cacheFile: File?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val foregroundMs: Long = FOREGROUND_MS,
    private val backgroundMs: Long = BACKGROUND_MS,
) {
    private val cache = ChapterCache(cacheFile)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val inFlight = HashMap<String, Deferred<List<ChapterMark>>>()
    private val inFlightLock = Any()

    /**
     * The chapters of the file at [path] of source [sourceId]. [fileName] is the file's name when it
     * is known without opening the file; a name that is not a supported video type returns at once.
     * [open] opens the file (blocking) and returns null when it cannot be opened.
     */
    suspend fun chaptersFor(
        sourceId: Long,
        path: String,
        fileName: String?,
        open: () -> ChapterSource?,
    ): List<ChapterMark> {
        if (fileName != null && !ChapterFileReader.isSupported(fileName)) return emptyList()
        val key = "$sourceId|$path"
        val job =
            synchronized(inFlightLock) {
                inFlight.getOrPut(key) {
                    scope
                        .async(start = CoroutineStart.LAZY) { loadWithLimit(sourceId, path, fileName, open) }
                        .also { created ->
                            created.invokeOnCompletion {
                                synchronized(inFlightLock) {
                                    if (inFlight[key] === created) inFlight.remove(key)
                                }
                            }
                        }
                }
            }
        job.start()
        return withTimeoutOrNull(foregroundMs) { job.await() }.orEmpty()
    }

    /** Stops the reads that are still running, for example when the source disconnects. */
    fun cancelPending() {
        scope.coroutineContext[Job]?.children?.forEach { it.cancel() }
    }

    private suspend fun loadWithLimit(
        sourceId: Long,
        path: String,
        fileName: String?,
        open: () -> ChapterSource?,
    ): List<ChapterMark> =
        try {
            withTimeoutOrNull(backgroundMs) {
                runInterruptible(ioDispatcher) { loadBlocking(sourceId, path, fileName, open) }
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    private fun loadBlocking(
        sourceId: Long,
        path: String,
        fileName: String?,
        open: () -> ChapterSource?,
    ): List<ChapterMark> {
        var source: ChapterSource? = null
        return try {
            source = open()
            val name = fileName ?: source?.fileName
            if (source == null || name == null || !ChapterFileReader.isSupported(name)) {
                emptyList()
            } else {
                val key = ChapterCache.key(sourceId, path, source.bytes.size, source.modifiedMs)
                cache.get(key) ?: run {
                    val outcome = ChapterFileReader.read(source.bytes, name)
                    if (outcome.cacheable) cache.put(key, outcome.chapters)
                    outcome.chapters
                }
            }
        } catch (e: Exception) {
            // cancellation-ok: blocking helper (non-suspend); an interrupt from runInterruptible ends here
            emptyList()
        } finally {
            try {
                source?.close()
            } catch (e: Exception) {
                // cancellation-ok: blocking cleanup (non-suspend)
            }
        }
    }

    companion object {
        /** How long playback start waits for the chapters. */
        const val FOREGROUND_MS = 1500L

        /** How long a read may go on in the background after the caller stopped waiting. */
        const val BACKGROUND_MS = 20_000L
    }
}
