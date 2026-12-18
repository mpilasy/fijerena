package org.njarasoa.fijerena.core.network.smb

import android.util.Log
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMBApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.IgnoredMediaEntries
import org.njarasoa.fijerena.core.network.SearchUtils
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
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
import java.util.concurrent.ConcurrentHashMap

class SmbMediaProvider(
    override val providerId: Long,
    private val smbClient: SmbClient,
    private val scanScope: CoroutineScope = defaultBackgroundScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MediaProvider {
    private val TAG = "SmbMediaProvider"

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

    @Volatile private var categories = emptyList<MediaCategory>()

    @Volatile private var categoryPaths = emptyMap<String, String>()

    private val itemsByCategory = ConcurrentHashMap<String, List<MediaItem>>()
    private val categoryMutexes = ConcurrentHashMap<String, Mutex>()

    // Serializes connect attempts so concurrent callers share one handshake instead of superseding
    // each other.
    private val connectMutex = Mutex()
    private val rootScanMutex = Mutex()
    private val reconnectLock = Any()

    @Volatile private var rootScanned = false

    @Volatile private var backgroundScanJob: Job? = null

    /**
     * Authenticates and opens the SMB share without walking directories, so Add/Edit Source
     * validation finishes immediately. Directory scanning runs on demand or via [startBackgroundScan].
     */
    override suspend fun connect(): Result<Unit> = connectMutex.withLock { smbClient.connect() }

    /** Connects only when not connected yet, also after a parallel connect that waited for the lock. */
    private suspend fun ensureConnected(): Result<Unit> =
        if (smbClient.isConnected()) {
            Result.success(Unit)
        } else {
            connectMutex.withLock { if (smbClient.isConnected()) Result.success(Unit) else smbClient.connect() }
        }

    /**
     * Starts a non-blocking background scan of the share's folders on [backgroundScope], skipping
     * folders already scanned on demand. Safe to call repeatedly; a running scan is reused.
     */
    fun startBackgroundScan() {
        val existing = backgroundScanJob
        if (existing == null || !existing.isActive) {
            backgroundScanJob =
                scanScope.launch {
                    try {
                        val rootResult = ensureRootScanned()
                        if (rootResult.isSuccess) {
                            for (category in categories) {
                                ensureCategoryScanned(category.id)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Background SMB scan failed for provider $providerId", e)
                    }
                }
        }
    }

    override suspend fun disconnect() =
        withContext(ioDispatcher) {
            // SmbClient.disconnect() does not wait for a slow connect()'s lock, but it still makes
            // socket-close syscalls, which suspend alone does not move off the caller's dispatcher.
            backgroundScanJob?.cancel()
            backgroundScanJob = null
            rootScanned = false
            smbClient.disconnect()
            categories = emptyList()
            categoryPaths = emptyMap()
            itemsByCategory.clear()
            categoryMutexes.clear()
        }

    override fun isConnected(): Boolean = smbClient.isConnected()

    /**
     * Opens a random-access handle for playback on a background loader thread, reconnecting once
     * if the underlying SMB session dropped due to idle timeout or a network glitch.
     */
    fun openRandomAccess(relativePath: String): SmbRandomAccessFile {
        ensureClientConnectedBlocking()
        val genBefore = smbClient.connectionGeneration()
        val handle =
            try {
                smbClient.openRandomAccess(relativePath)
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O on Media3 loader thread
                if (isTerminalFileError(e)) {
                    throw e
                }
                Log.w(TAG, "SMB open failed for $relativePath, reconnecting once", e)
                reconnectIfUnchanged(genBefore)
                smbClient.openRandomAccess(relativePath)
            }
        return handle
    }

    private fun ensureClientConnectedBlocking() {
        synchronized(reconnectLock) {
            if (!smbClient.isConnected()) {
                smbClient.connectBlocking().getOrThrow()
            }
        }
    }

    private fun reconnectIfUnchanged(expectedGeneration: Long) {
        synchronized(reconnectLock) {
            if (smbClient.connectionGeneration() == expectedGeneration) {
                smbClient.disconnect()
                smbClient.connectBlocking().getOrThrow()
            }
        }
    }

    private fun isTerminalFileError(error: Exception): Boolean {
        val status = (error as? SMBApiException)?.status
        return status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND ||
            status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND ||
            status == NtStatus.STATUS_ACCESS_DENIED ||
            status == NtStatus.STATUS_FILE_IS_A_DIRECTORY
    }

    override suspend fun getCategories(contentType: String): Result<List<MediaCategory>> {
        val rootResult = ensureRootScanned()
        val result =
            if (rootResult.isFailure) {
                Result.failure(rootResult.exceptionOrNull()!!)
            } else {
                startBackgroundScan()
                Result.success(categories)
            }
        return result
    }

    override suspend fun getItems(
        categoryId: String,
        contentType: String,
    ): Result<List<MediaItem>> {
        val rootResult = ensureRootScanned()
        val result =
            if (rootResult.isFailure) {
                Result.failure(rootResult.exceptionOrNull()!!)
            } else {
                ensureCategoryScanned(categoryId)
                Result.success(itemsByCategory[categoryId].orEmpty())
            }
        return result
    }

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
                        Result.success(
                            PlayableStream(
                                uri = SmbUri.build(providerId, smbPath),
                                isLive = false,
                                title = item.name,
                                sidecarSubtitles = SidecarSubtitles.decode(item.providerData[SidecarSubtitles.PROVIDER_DATA_KEY]),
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
    ): Result<List<MediaItem>> {
        val rootResult = ensureRootScanned()
        val result =
            if (rootResult.isFailure) {
                Result.failure(rootResult.exceptionOrNull()!!)
            } else {
                for (category in categories) {
                    ensureCategoryScanned(category.id)
                }
                val matched =
                    categories.flatMap { category ->
                        itemsByCategory[category.id].orEmpty().filter { SearchUtils.matchesQuery(it.name, query) }
                    }
                Result.success(matched)
            }
        return result
    }

    /**
     * Checks already-cached folders first, then scans any remaining folders one by one until
     * [itemId] is found (handles cold resume from Continue Watching or Favourites).
     */
    private suspend fun findItemEnsuringScanned(itemId: String): Result<MediaItem?> {
        val cached = findLoadedItem(itemId)
        val result =
            if (cached != null) {
                Result.success(cached)
            } else {
                val rootResult = ensureRootScanned()
                if (rootResult.isFailure) {
                    Result.failure(rootResult.exceptionOrNull()!!)
                } else {
                    var found = findLoadedItem(itemId)
                    val categoryList = categories
                    var idx = 0
                    while (idx < categoryList.size && found == null) {
                        val catId = categoryList[idx].id
                        if (!itemsByCategory.containsKey(catId)) {
                            ensureCategoryScanned(catId)
                            found = itemsByCategory[catId]?.find { it.id == itemId }
                        }
                        idx++
                    }
                    Result.success(found)
                }
            }
        return result
    }

    private fun findLoadedItem(itemId: String): MediaItem? {
        var found: MediaItem? = null
        val iter = itemsByCategory.values.iterator()
        while (iter.hasNext() && found == null) {
            found = iter.next().find { it.id == itemId }
        }
        return found
    }

    /** Lists only the share root (one round-trip) to discover top-level categories and root videos. */
    private suspend fun ensureRootScanned(): Result<Unit> {
        val connectResult = ensureConnected()
        val result =
            if (connectResult.isFailure) {
                connectResult
            } else if (rootScanned) {
                Result.success(Unit)
            } else {
                rootScanMutex.withLock {
                    if (!rootScanned) {
                        scanRoot()
                        rootScanned = true
                    }
                }
                Result.success(Unit)
            }
        return result
    }

    private suspend fun scanRoot() =
        withContext(ioDispatcher) {
            val dirCats = mutableListOf<MediaCategory>()
            val pathMap = mutableMapOf<String, String>()
            val rootItems = mutableListOf<MediaItem>()

            try {
                val rootEntries = smbClient.listDirectory("")
                val rootSubtitles = collectSubtitleCandidates(rootEntries, parentPath = "")
                for (entry in rootEntries) {
                    val fileName = entry.fileName
                    if (SmbClient.isDirectoryEntry(entry)) {
                        if (!IgnoredMediaEntries.isIgnoredFolder(fileName)) {
                            // Derived from the directory name, not list position, so watch state and
                            // favorites (keyed on this id) survive the share gaining or losing entries.
                            val catId = "smb_dir_${fileName.hashCode()}"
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
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O in withContext(Dispatchers.IO)
                Log.e(TAG, "Error during root share scan", e)
            }

            dirCats.sortBy { it.name.lowercase() }
            val finalCats =
                if (rootItems.isNotEmpty()) {
                    itemsByCategory[ROOT_CATEGORY_ID] = rootItems
                    listOf(MediaCategory(id = ROOT_CATEGORY_ID, name = "Root")) + dirCats
                } else {
                    dirCats
                }
            categoryPaths = pathMap
            categories = finalCats
        }

    private suspend fun ensureCategoryScanned(categoryId: String) {
        if (!itemsByCategory.containsKey(categoryId)) {
            val dirPath = categoryPaths[categoryId]
            if (dirPath != null) {
                val mutex = categoryMutexes.computeIfAbsent(categoryId) { Mutex() }
                mutex.withLock {
                    if (!itemsByCategory.containsKey(categoryId)) {
                        val scannedItems =
                            withContext(ioDispatcher) {
                                val itemList = mutableListOf<MediaItem>()
                                scanDirectory(dirPath, categoryId, itemList)
                                itemList.sortBy { it.name.lowercase() }
                                itemList.toList()
                            }
                        itemsByCategory[categoryId] = scannedItems
                    }
                }
            }
        }
    }

    private fun scanDirectory(
        path: String,
        categoryId: String,
        itemList: MutableList<MediaItem>,
    ) {
        try {
            val entries = smbClient.listDirectory(path)
            val siblingSubtitles = collectSubtitleCandidates(entries, parentPath = path)
            for (entry in entries) {
                val fileName = entry.fileName
                val fullPath = "$path/$fileName"
                if (SmbClient.isDirectoryEntry(entry)) {
                    if (!IgnoredMediaEntries.isIgnoredFolder(fileName)) {
                        scanDirectory(fullPath, categoryId, itemList)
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
        } catch (e: Exception) {
            // cancellation-ok: non-suspend directory scan
            Log.e(TAG, "Error scanning directory: $path", e)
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
            id = "smb_file_${fullPath.hashCode()}",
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
        private val defaultBackgroundScope = AppScopes.create("SmbMediaProvider.scan", Dispatchers.IO)
    }
}
