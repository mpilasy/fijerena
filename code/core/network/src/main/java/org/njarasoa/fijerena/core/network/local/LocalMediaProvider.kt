package org.njarasoa.fijerena.core.network.local

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.BaseM3uMediaProvider
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import java.io.IOException

class LocalMediaProvider(
    override val providerId: Long,
    private val context: Context,
    private val config: LocalProviderConfig,
) : BaseM3uMediaProvider() {
    data class LocalProviderConfig(
        val rootPaths: List<String> = emptyList(),
        val m3uPath: String? = null,
    )

    override val capabilities =
        ProviderCapabilities(
            supportedContentTypes =
                buildSet {
                    add(ContentType.MOVIES)
                    if (config.m3uPath != null) add(ContentType.LIVE_TV)
                },
            supportsEpg = false,
            supportsSearch = true,
            supportsAuthentication = false,
            supportsProgressSync = false,
        )

    /**
     * How many configured folders or M3U files could not be read at the last [connect]. Above 0
     * while the source shows only the rest: the screen warns the user. Never a URI.
     */
    @Volatile
    var unavailableCount: Int = 0
        private set

    // Callers (CategoryViewModel.init through viewModelScope.launch) can be on Main, where the
    // ContentResolver reads and LocalFileScanner's directory walk would otherwise run.
    // Fails (LocalSourceUnavailableException) only when nothing can be read. When some folders or
    // the M3U file can be read, the source shows them and [unavailableCount] counts the others.
    override suspend fun connect(): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (config.rootPaths.isEmpty() && config.m3uPath == null) {
                return@withContext Result.failure(IllegalStateException("No local folders or M3U file configured"))
            }
            try {
                val cats = mutableListOf<MediaCategory>()
                val its = mutableListOf<MediaItem>()
                var failure: LocalSourceUnavailableException? = null
                var failed = 0
                var read = 0
                config.m3uPath?.let { path ->
                    try {
                        val (m3uCategories, m3uItems) = readM3u(path)
                        cats.addAll(m3uCategories)
                        its.addAll(m3uItems)
                        read++
                    } catch (e: LocalSourceUnavailableException) {
                        // cancellation-ok: blocking I/O (non-suspend)
                        failure = failure ?: e
                        failed++
                    }
                }
                for (rootPath in config.rootPaths) {
                    try {
                        val (dirCategories, dirItems) = LocalFileScanner.scanDirectory(context, rootPath.toUri())
                        cats.addAll(dirCategories)
                        its.addAll(dirItems)
                        read++
                    } catch (e: LocalSourceUnavailableException) {
                        // cancellation-ok: blocking I/O (non-suspend)
                        failure = failure ?: e
                        failed++
                    }
                }
                unavailableCount = if (read > 0) failed else 0
                if (read == 0) throw failure ?: LocalSourceUnavailableException("nothing to read")
                if (failed > 0) Log.w("LocalMediaProvider", "$failed of ${read + failed} local folders or files not readable")
                // Overlapping folders list the same file twice: one id must appear once.
                publish(cats.distinctBy { it.id }, its.distinctBy { it.id })
                Result.success(Unit)
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O (non-suspend)
                Log.w("LocalMediaProvider", "Failed to read a local source", e)
                Result.failure(e)
            }
        }

    // The snapshot lacks the unreadable folders: their items must not count as gone (a favourite or
    // a Recent card of a folder the phone cannot read now).
    override suspend fun missingItems(
        itemIds: Collection<String>,
        contentType: String,
    ): Set<String> = if (unavailableCount > 0) emptySet() else super.missingItems(itemIds, contentType)

    private fun readM3u(path: String): Pair<List<MediaCategory>, List<MediaItem>> {
        val stream =
            try {
                context.contentResolver.openInputStream(path.toUri())
            } catch (e: IOException) {
                // cancellation-ok: blocking I/O (non-suspend)
                throw LocalSourceUnavailableException("M3U file: ${e.javaClass.simpleName}")
            } catch (e: SecurityException) {
                // cancellation-ok: blocking I/O (non-suspend)
                throw LocalSourceUnavailableException("M3U file: ${e.javaClass.simpleName}")
            } ?: throw LocalSourceUnavailableException("M3U file: no stream")
        return stream.bufferedReader().use { M3uParser.processEntries(it) }
    }
}
