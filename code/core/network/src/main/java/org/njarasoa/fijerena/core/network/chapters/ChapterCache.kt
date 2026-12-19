package org.njarasoa.fijerena.core.network.chapters

import android.util.Log
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import java.io.File
import java.security.MessageDigest

/**
 * The chapters read from files, in memory and in one small file in the app cache directory.
 *
 * An entry is keyed by a hash of the source id, the path, the file size and its modified time, so a
 * changed file is read again. The file holds only hashes, no paths. An empty list is an entry too: a
 * file without chapters is not read again. The oldest entries go first past [maxEntries].
 */
class ChapterCache(
    private val file: File?,
    private val maxEntries: Int = 500,
) {
    private val lock = Any()
    private var entries: LinkedHashMap<String, List<ChapterMark>>? = null
    private val serializer = MapSerializer(String.serializer(), ListSerializer(ChapterMark.serializer()))

    fun get(key: String): List<ChapterMark>? =
        synchronized(lock) {
            val map = loaded()
            // Re-insert, so the entry counts as the newest.
            map.remove(key)?.also { map[key] = it }
        }

    fun put(
        key: String,
        chapters: List<ChapterMark>,
    ) {
        synchronized(lock) {
            val map = loaded()
            map.remove(key)
            map[key] = chapters
            while (map.size > maxEntries) map.remove(map.keys.first())
            save(map)
        }
    }

    private fun loaded(): LinkedHashMap<String, List<ChapterMark>> {
        entries?.let { return it }
        val map = LinkedHashMap<String, List<ChapterMark>>()
        try {
            if (file != null && file.isFile && file.length() <= MAX_FILE_BYTES) {
                map.putAll(Json.decodeFromString(serializer, file.readText()))
            }
        } catch (e: Exception) {
            // cancellation-ok: blocking file read (non-suspend); a broken cache file is the same as none
            Log.d(TAG, "Chapter cache not read: ${e.javaClass.simpleName}")
            map.clear()
        }
        entries = map
        return map
    }

    private fun save(map: Map<String, List<ChapterMark>>) {
        if (file == null) return
        try {
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(Json.encodeToString(serializer, map))
            if (!temp.renameTo(file)) {
                temp.delete()
            }
        } catch (e: Exception) {
            // cancellation-ok: blocking file write (non-suspend); the memory copy still works
            Log.d(TAG, "Chapter cache not saved: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "ChapterCache"
        private const val MAX_FILE_BYTES = 4L * 1024 * 1024

        /** The cache key: a SHA-256 hash of the source id, path, size and modified time. */
        fun key(
            sourceId: Long,
            path: String,
            size: Long,
            modifiedMs: Long,
        ): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest("$sourceId\u0000$path\u0000$size\u0000$modifiedMs".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
