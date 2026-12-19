package org.njarasoa.fijerena.core.network.smb

import android.util.Log
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.common.SMBRuntimeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.IgnoredMediaEntries
import org.njarasoa.fijerena.core.network.SearchUtils
import org.njarasoa.fijerena.core.network.chapters.ChapterService
import org.njarasoa.fijerena.core.network.chapters.ChapterSource
import org.njarasoa.fijerena.core.network.chapters.SmbRandomAccessBytes
import org.njarasoa.fijerena.core.network.stableMediaId
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.MovieDetail
import org.njarasoa.fijerena.core.player.domain.PlayableStream
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.njarasoa.fijerena.core.player.model.SidecarSubtitles
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class SmbMediaProvider(
    override val providerId: Long,
    private val smbClient: SmbClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    chapterService: ChapterService? = null,
) : MediaProvider {
    private val TAG = "SmbMediaProvider"

    // Reads chapters off the playback path (see ChapterService); an in-memory cache when none is given.
    private val chapters = chapterService ?: ChapterService(cacheFile = null, ioDispatcher = ioDispatcher)

    override val capabilities =
        ProviderCapabilities(
            supportedContentTypes = setOf(ContentType.MOVIES),
            supportsEpg = false,
            supportsSearch = true,
            supportsAuthentication = true,
            supportsProgressSync = false,
        )

    private val VIDEO_EXTENSIONS =
        arrayOf(
            "mp4",
            "mkv",
            "avi",
            "mov",
            "wmv",
            "flv",
            "m4v",
            "ts",
            "mpg",
            "mpeg",
            "webm",
            "3gp",
            "ogv",
        )

    /** Result of the share-root listing: top-level categories and their folder paths. */
    private class RootScan(
        val categories: List<MediaCategory>,
        val paths: Map<String, String>,
        val rootItems: List<MediaItem>,
    )

    // Thrown when disconnect() ran during a scan, so the scan result is stale and is not cached.
    private class ScanSupersededException : IllegalStateException("SMB connection closed during the scan")

    // Null until a root scan succeeds. One write publishes both fields, so a reader never sees a
    // half-built state. A failed or cancelled scan leaves it null and is never cached as empty.
    @Volatile private var rootScan: RootScan? = null

    private val itemsByCategory = ConcurrentHashMap<String, List<MediaItem>>()

    // Serialises the folder scans.
    private val scanMutex = Mutex()

    // Bumped by disconnect(). A scan that started under an older value is stale and caches nothing.
    // Written and checked under [stateLock] together with the cache writes.
    @Volatile private var epoch = 0
    private val stateLock = Any()

    // Serialises connect attempts from the coroutine path and the blocking Media3 loader threads,
    // so two callers share one handshake and do not supersede each other.
    private val connectLock = Any()

    /**
     * Authenticates and opens the SMB share without walking directories, so Add/Edit Source
     * validation finishes immediately. Folders scan lazily on demand. Does nothing when already
     * connected; validation uses a fresh instance, so it still connects.
     */
    override suspend fun connect(): Result<Unit> = withContext(ioDispatcher) { connectSerialised() }

    private fun connectSerialised(): Result<Unit> =
        synchronized(connectLock) {
            if (smbClient.isConnected()) Result.success(Unit) else smbClient.connectBlocking()
        }

    override suspend fun disconnect() =
        withContext(ioDispatcher) {
            // SmbClient.disconnect() does not wait for a slow connect()'s lock, but it still makes
            // socket-close syscalls, which suspend alone does not move off the caller's dispatcher.
            synchronized(stateLock) {
                epoch++
                rootScan = null
                itemsByCategory.clear()
            }
            chapters.cancelPending()
            smbClient.disconnect()
        }

    override fun isConnected(): Boolean = smbClient.isConnected()

    /**
     * Opens a random-access handle for playback on a background loader thread, reconnecting once
     * if the underlying SMB session dropped due to idle timeout or a network glitch.
     */
    fun openRandomAccess(relativePath: String): SmbRandomAccessFile {
        connectSerialised().getOrThrow()
        val genBefore = smbClient.connectionGeneration()
        val handle =
            try {
                smbClient.openRandomAccess(relativePath)
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O on Media3 loader thread
                // Media3 interrupts the loader when a seek cancels it; smbj then reports a transport
                // error, but the link is fine, so do not reconnect.
                if (Thread.currentThread().isInterrupted || !needsReconnect(e)) {
                    throw e
                }
                Log.w(TAG, "SMB open failed for $relativePath, reconnecting once", e)
                reconnectIfUnchanged(genBefore)
                smbClient.openRandomAccess(relativePath)
            }
        return handle
    }

    // Opens the file again for a chapter read. It is a second handle on the connection that playback
    // uses, so no new session is made. Returns null when the file cannot be opened.
    private fun openChapterSource(smbPath: String): ChapterSource? =
        try {
            val handle = openRandomAccess(smbPath)
            ChapterSource(SmbRandomAccessBytes(handle), handle.lastModifiedMs) { handle.close() }
        } catch (e: Exception) {
            // cancellation-ok: blocking I/O on the chapter reader thread (non-suspend)
            Log.d(TAG, "Chapter source not opened: ${e.javaClass.simpleName}")
            null
        }

    // connectBlocking() closes the previous connection when it publishes the new one.
    private fun reconnectIfUnchanged(expectedGeneration: Long) {
        synchronized(connectLock) {
            if (smbClient.connectionGeneration() == expectedGeneration) {
                smbClient.connectBlocking().getOrThrow()
            }
        }
    }

    // Reconnect only on dead SMB sessions or real transport/connection errors, never on file-level
    // server errors (not found, access denied) or unrelated runtime failures.
    private fun needsReconnect(error: Throwable): Boolean =
        when (error) {
            is SMBApiException -> {
                error.status == NtStatus.STATUS_NETWORK_SESSION_EXPIRED ||
                    error.status == NtStatus.STATUS_USER_SESSION_DELETED ||
                    error.status == NtStatus.STATUS_NETWORK_NAME_DELETED ||
                    error.status == NtStatus.STATUS_CONNECTION_DISCONNECTED
            }

            // smbj reports a closed share, a dead link and a timeout as SMBRuntimeException or IOException.
            is SMBRuntimeException,
            is IOException,
            -> {
                true
            }

            else -> {
                false
            }
        }

    override suspend fun getCategories(contentType: String): Result<List<MediaCategory>> = withRoot { Result.success(it.categories) }

    override suspend fun getItems(
        categoryId: String,
        contentType: String,
    ): Result<List<MediaItem>> = withRoot { root -> ensureCategoryScanned(root, categoryId).map { itemsByCategory[categoryId].orEmpty() } }

    override suspend fun getSeriesDetail(seriesId: SeriesId): Result<SeriesDetail> =
        Result.failure(UnsupportedOperationException("SMB does not support series"))

    override suspend fun getMovieDetail(movieId: String): Result<MovieDetail> {
        val itemResult = findItemEnsuringScanned(movieId)
        val result =
            if (itemResult.isFailure) {
                Result.failure(itemResult.exceptionOrNull()!!)
            } else {
                val item = itemResult.getOrNull()
                if (item == null) {
                    Result.failure(NoSuchElementException("Item not found: $movieId"))
                } else {
                    Result.success(
                        MovieDetail(id = item.id, name = item.name, coverUrl = item.thumbnailUrl),
                    )
                }
            }
        return result
    }

    override suspend fun resolvePlayableStream(
        itemId: String,
        contentType: String,
        episodeId: String?,
        extension: String?,
    ): Result<PlayableStream> {
        val itemResult = findItemEnsuringScanned(itemId)
        val result =
            if (itemResult.isFailure) {
                Result.failure(itemResult.exceptionOrNull()!!)
            } else {
                val item = itemResult.getOrNull()
                val smbPath = item?.providerData?.get("smbPath")
                when {
                    item == null -> {
                        Result.failure(NoSuchElementException("Item not found: $itemId"))
                    }

                    smbPath == null -> {
                        Result.failure(IllegalStateException("No SMB path for item: $itemId"))
                    }

                    else -> {
                        // Waits at most the chapter budget; a slow read finishes in the background for the next play.
                        val marks =
                            chapters.chaptersFor(providerId, smbPath, smbPath.substringAfterLast('/')) { openChapterSource(smbPath) }
                        Result.success(
                            PlayableStream(
                                uri = SmbUri.build(providerId, smbPath),
                                isLive = false,
                                title = item.name,
                                sidecarSubtitles = SidecarSubtitles.decode(item.providerData[SidecarSubtitles.PROVIDER_DATA_KEY]),
                                chapters = marks,
                            ),
                        )
                    }
                }
            }
        return result
    }

    override suspend fun search(
        query: String,
        contentType: String,
        includeExcluded: Boolean,
    ): Result<List<MediaItem>> =
        withRoot { root ->
            var failure: Throwable? = null
            val matched = mutableListOf<MediaItem>()
            for (category in root.categories) {
                ensureCategoryScanned(root, category.id).onFailure { failure = failure ?: it }
                matched += itemsByCategory[category.id].orEmpty().filter { SearchUtils.matchesQuery(it.name, query) }
            }
            // One unreadable folder must not hide the matches from the others.
            val error = failure
            if (error != null && matched.isEmpty()) Result.failure(error) else Result.success(matched)
        }

    /**
     * Checks already-cached folders first, then scans any remaining folders one by one until
     * [itemId] is found (handles cold resume from Continue Watching or Favourites).
     */
    private suspend fun findItemEnsuringScanned(itemId: String): Result<MediaItem?> {
        val cached = findLoadedItem(itemId)
        return if (cached != null) Result.success(cached) else findItemInFolders(itemId)
    }

    private suspend fun findItemInFolders(itemId: String): Result<MediaItem?> =
        withRoot { root ->
            var found = findLoadedItem(itemId)
            var failure: Throwable? = null
            val pending = root.categories.iterator()
            while (found == null && pending.hasNext()) {
                val catId = pending.next().id
                if (!itemsByCategory.containsKey(catId)) {
                    ensureCategoryScanned(root, catId)
                        .onSuccess { found = itemsByCategory[catId]?.find { it.id == itemId } }
                        .onFailure { failure = failure ?: it }
                }
            }
            val error = failure
            if (found == null && error != null) Result.failure(error) else Result.success(found)
        }

    private fun findLoadedItem(itemId: String): MediaItem? {
        var found: MediaItem? = null
        val iter = itemsByCategory.values.iterator()
        while (iter.hasNext() && found == null) {
            found = iter.next().find { it.id == itemId }
        }
        return found
    }

    private suspend fun <T> withRoot(block: suspend (RootScan) -> Result<T>): Result<T> =
        ensureRootScanned().fold(onSuccess = { block(it) }, onFailure = { Result.failure(it) })

    /** Lists only the share root (one round-trip) to discover top-level categories and root videos. */
    private suspend fun ensureRootScanned(): Result<RootScan> =
        rootScan?.let { Result.success(it) }
            ?: scanGuarded(
                what = "share root",
                cached = { rootScan },
                block = { scanRoot() },
                commit = { scan ->
                    // Items first: a reader that sees the root scan finds its items.
                    if (scan.rootItems.isNotEmpty()) itemsByCategory[ROOT_CATEGORY_ID] = scan.rootItems
                    rootScan = scan
                },
            )

    /**
     * Runs one scan on the I/O dispatcher under [scanMutex] and caches its result through [commit].
     * [cached] is checked again under the lock, so queued callers share one scan. The scan connects
     * first when needed. A failure comes back as a result and caches nothing; the result of a scan
     * that [disconnect] overtook is dropped. After a failure that means a dead transport or session,
     * the client is disconnected, so the next call connects again instead of reusing the dead share.
     */
    private suspend fun <T : Any> scanGuarded(
        what: String,
        cached: () -> T?,
        block: suspend () -> T,
        commit: (T) -> Unit,
    ): Result<T> {
        // The connection this scan ran on. A failure drops only that one, never a newer connection.
        var scanGeneration = -1L
        return try {
            scanMutex.withLock {
                val hit = cached()
                if (hit != null) {
                    Result.success(hit)
                } else {
                    withContext(ioDispatcher) {
                        val startEpoch = epoch
                        connectSerialised().getOrThrow()
                        scanGeneration = smbClient.connectionGeneration()
                        val result = block()
                        synchronized(stateLock) {
                            if (epoch != startEpoch) throw ScanSupersededException()
                            commit(result)
                        }
                        Result.success(result)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error scanning $what", e)
            if (e !is ScanSupersededException && scanGeneration >= 0 && needsReconnect(e)) {
                // The TCP link can stay up after the server ended the SMB session; drop the share
                // so connectSerialised() does not trust it on the next call.
                withContext(NonCancellable + ioDispatcher) { smbClient.disconnect(onlyIfGeneration = scanGeneration) }
            }
            Result.failure(e)
        }
    }

    private suspend fun scanRoot(): RootScan {
        val dirCats = mutableListOf<MediaCategory>()
        val pathMap = mutableMapOf<String, String>()
        val rootItems = mutableListOf<MediaItem>()

        val rootEntries = smbClient.listDirectory("")
        val rootSubtitles = collectSubtitleCandidates(rootEntries, parentPath = "")
        for (entry in rootEntries) {
            currentCoroutineContext().ensureActive()
            val fileName = entry.fileName
            if (SmbClient.isDirectoryEntry(entry)) {
                if (!IgnoredMediaEntries.isIgnoredFolder(fileName) && !SmbClient.isReparsePoint(entry)) {
                    // Derived from the directory name, not list position, so watch state and
                    // favorites (keyed on this id) survive the share gaining or losing entries.
                    val catId = stableMediaId("smb_dir", fileName)
                    dirCats.add(MediaCategory(id = catId, name = fileName))
                    pathMap[catId] = fileName
                }
            } else if (!IgnoredMediaEntries.isIgnoredFile(fileName) && isVideoFile(fileName)) {
                rootItems.add(
                    buildVideoItem(
                        fileName = fileName,
                        fullPath = fileName,
                        categoryId = ROOT_CATEGORY_ID,
                        siblingSubtitles = rootSubtitles,
                    ),
                )
            }
        }

        dirCats.sortBy { it.name.lowercase() }
        val finalCats =
            if (rootItems.isNotEmpty()) {
                listOf(MediaCategory(id = ROOT_CATEGORY_ID, name = "Root")) + dirCats
            } else {
                dirCats
            }
        return RootScan(categories = finalCats, paths = pathMap, rootItems = rootItems.toList())
    }

    private suspend fun ensureCategoryScanned(
        root: RootScan,
        categoryId: String,
    ): Result<Unit> {
        val dirPath = root.paths[categoryId]
        return if (itemsByCategory.containsKey(categoryId) || dirPath == null) {
            Result.success(Unit)
        } else {
            scanGuarded(
                what = "folder $dirPath",
                cached = { itemsByCategory[categoryId] },
                block = {
                    val itemList = mutableListOf<MediaItem>()
                    scanDirectory(dirPath, categoryId, itemList, depth = 0, seenFolders = HashSet())
                    itemList.sortBy { it.name.lowercase() }
                    itemList.toList()
                },
                commit = { itemsByCategory[categoryId] = it },
            ).map { }
        }
    }

    private suspend fun scanDirectory(
        path: String,
        categoryId: String,
        itemList: MutableList<MediaItem>,
        depth: Int,
        seenFolders: MutableSet<Long>,
    ) {
        currentCoroutineContext().ensureActive()
        val entries =
            try {
                smbClient.listDirectory(path)
            } catch (e: SMBApiException) {
                // A dead session still fails the scan. A server status on one subfolder (access
                // denied, ...) skips only that subfolder; the category keeps its other items.
                if (depth == 0 || needsReconnect(e)) {
                    throw e
                }
                Log.w(TAG, "Skipping unreadable folder $path (${e.status})")
                null
            }
        if (entries != null) {
            val siblingSubtitles = collectSubtitleCandidates(entries, parentPath = path)
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                val fileName = entry.fileName
                val fullPath = "$path/$fileName"
                if (SmbClient.isDirectoryEntry(entry)) {
                    // File id 0 means the server gives no ids; then only the depth cap guards loops.
                    val isNewFolder = entry.fileId == 0L || seenFolders.add(entry.fileId)
                    if (
                        depth < MAX_SCAN_DEPTH &&
                        !IgnoredMediaEntries.isIgnoredFolder(fileName) &&
                        !SmbClient.isReparsePoint(entry) &&
                        isNewFolder
                    ) {
                        scanDirectory(fullPath, categoryId, itemList, depth + 1, seenFolders)
                    }
                } else if (!IgnoredMediaEntries.isIgnoredFile(fileName) && isVideoFile(fileName)) {
                    itemList.add(
                        buildVideoItem(
                            fileName = fileName,
                            fullPath = fullPath,
                            categoryId = categoryId,
                            siblingSubtitles = siblingSubtitles,
                        ),
                    )
                }
            }
        }
    }

    private fun collectSubtitleCandidates(
        entries: List<FileIdBothDirectoryInformation>,
        parentPath: String,
    ): List<Pair<String, String>> =
        entries.mapNotNull { entry ->
            val fileName = entry.fileName
            if (
                !SmbClient.isDirectoryEntry(entry) &&
                !IgnoredMediaEntries.isIgnoredFile(fileName) &&
                SidecarSubtitles.mimeTypeForFileName(fileName) != null
            ) {
                val fullPath = if (parentPath.isEmpty()) fileName else "$parentPath/$fileName"
                fileName to SmbUri.build(providerId, fullPath)
            } else {
                null
            }
        }

    private fun buildVideoItem(
        fileName: String,
        fullPath: String,
        categoryId: String,
        siblingSubtitles: List<Pair<String, String>>,
    ): MediaItem {
        val sidecars = SidecarSubtitles.matchForVideo(fileName, siblingSubtitles)
        val providerData =
            buildMap {
                put("smbPath", fullPath)
                if (sidecars.isNotEmpty()) {
                    put(SidecarSubtitles.PROVIDER_DATA_KEY, SidecarSubtitles.encode(sidecars))
                }
            }
        return MediaItem(
            id = stableMediaId("smb_file", fullPath),
            name = fileName.substringBeforeLast('.'),
            mediaType = MediaType.VIDEO_FILE,
            categoryId = categoryId,
            providerData = providerData,
        )
    }

    // Extension match with no allocation (no substring, no lowercase).
    private fun isVideoFile(name: String): Boolean {
        val dotIndex = name.lastIndexOf('.')
        var matched = false
        if (dotIndex != -1 && dotIndex != name.length - 1) {
            val extLength = name.length - dotIndex - 1
            var i = 0
            while (i < VIDEO_EXTENSIONS.size && !matched) {
                val ext = VIDEO_EXTENSIONS[i]
                if (ext.length == extLength && name.regionMatches(dotIndex + 1, ext, 0, extLength, ignoreCase = true)) {
                    matched = true
                }
                i++
            }
        }
        return matched
    }

    companion object {
        private const val ROOT_CATEGORY_ID = "smb_root"
        const val MAX_SCAN_DEPTH = 16
    }
}
