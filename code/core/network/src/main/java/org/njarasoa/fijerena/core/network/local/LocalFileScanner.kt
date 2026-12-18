package org.njarasoa.fijerena.core.network.local

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import org.njarasoa.fijerena.core.network.IgnoredMediaEntries
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.model.SidecarSubtitles
import java.io.File

object LocalFileScanner {
    private const val TAG = "LocalFileScanner"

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

    private val PROJECTION =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

    fun scanDirectory(
        context: Context,
        rootUri: Uri,
    ): Pair<List<MediaCategory>, List<MediaItem>> {
        if (ContentResolver.SCHEME_FILE == rootUri.scheme) {
            return scanFileDirectory(rootUri)
        }

        // Try optimized ContentResolver scan for Tree URIs (SAF)
        try {
            if (DocumentsContract.isDocumentUri(context, rootUri)) {
                // isDocumentUri is also true for a single document; a tree root is assumed here.
                return scanContentDirectory(context, rootUri)
            }
            // Not a document URI (some providers): still try the tree scan; any failure falls back below.
            return scanContentDirectory(context, rootUri)
        } catch (e: Exception) {
            Log.w(TAG, "SAF tree query failed for $rootUri; trying fallback", e)
            // Check if we can resolve the content URI to a direct file path
            val resolvedFile = tryResolveToFile(context, rootUri)
            if (resolvedFile != null && resolvedFile.isDirectory) {
                return scanFileDirectory(Uri.fromFile(resolvedFile))
            }

            // Fallback to DocumentFile implementation which handles various edge cases
            return scanDocumentFileDirectory(context, rootUri)
        }
    }

    private fun tryResolveToFile(
        context: Context,
        uri: Uri,
    ): File? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            return uri.path?.let { File(it) }
        }
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            try {
                // _data column is deprecated in API 29+ but still widely used to get absolute paths
                // for local media from older content providers
                context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val path = cursor.getString(0)
                        if (path != null) {
                            val file = File(path)
                            if (file.exists()) return file
                        }
                    }
                }
            } catch (e: Exception) {
                // Ignore and fall back
            }
        }
        return null
    }

    // --- File Scheme Optimization ---

    private fun scanFileDirectory(rootUri: Uri): Pair<List<MediaCategory>, List<MediaItem>> {
        val rootPath = rootUri.path ?: return Pair(emptyList(), emptyList())
        val rootFile = File(rootPath)
        if (!rootFile.exists() || !rootFile.isDirectory) return Pair(emptyList(), emptyList())

        val categories = mutableListOf<MediaCategory>()
        val items = mutableListOf<MediaItem>()
        val rootCategoryId = "local_root_${rootUri.toString().hashCode()}"
        val rootCategoryName = rootFile.name.ifBlank { "Videos" }
        var hasRootFiles = false

        val entries = rootFile.listFiles()?.toList().orEmpty()
        val siblingSubtitles =
            entries
                .filter {
                    it.isFile &&
                        !IgnoredMediaEntries.isIgnoredFile(it.name) &&
                        SidecarSubtitles.mimeTypeForFileName(it.name) != null
                }.map { it.name to Uri.fromFile(it).toString() }

        entries.forEach { file ->
            if (file.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(file.name)) {
                // Derived from the directory path, not scan order, so watch state and favorites
                // (keyed on this id) survive the tree gaining or losing folders.
                val catId = "local_dir_${file.path.hashCode()}"
                categories.add(MediaCategory(id = catId, name = file.name))
                scanFileSubdirectory(file, catId, items)
            } else if (file.isFile && !IgnoredMediaEntries.isIgnoredFile(file.name) && isVideoFile(file.name)) {
                if (!hasRootFiles) {
                    categories.add(0, MediaCategory(id = rootCategoryId, name = rootCategoryName))
                    hasRootFiles = true
                }
                items.add(createFileMediaItem(file, rootCategoryId, siblingSubtitles))
            }
        }
        return Pair(categories, items)
    }

    private fun scanFileSubdirectory(
        directory: File,
        categoryId: String,
        items: MutableList<MediaItem>,
    ) {
        val entries = directory.listFiles()?.toList().orEmpty()
        val siblingSubtitles =
            entries
                .filter {
                    it.isFile &&
                        !IgnoredMediaEntries.isIgnoredFile(it.name) &&
                        SidecarSubtitles.mimeTypeForFileName(it.name) != null
                }.map { it.name to Uri.fromFile(it).toString() }
        entries.forEach { file ->
            if (file.isFile && !IgnoredMediaEntries.isIgnoredFile(file.name) && isVideoFile(file.name)) {
                items.add(createFileMediaItem(file, categoryId, siblingSubtitles))
            } else if (file.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(file.name)) {
                scanFileSubdirectory(file, categoryId, items)
            }
        }
    }

    private fun createFileMediaItem(
        file: File,
        categoryId: String,
        siblingSubtitles: List<Pair<String, String>>,
    ): MediaItem =
        MediaItem(
            // Full path, not just the file name: this function is called for both root-level
            // and nested files, and two different subdirectories can share a file name.
            id = "local_file_${file.path.hashCode()}",
            name = file.name.substringBeforeLast('.'),
            mediaType = MediaType.VIDEO_FILE,
            categoryId = categoryId,
            streamUri = Uri.fromFile(file).toString(),
            providerData = sidecarProviderData(file.name, siblingSubtitles),
        )

    // --- Content Resolver Optimization (SAF) ---

    private data class ChildDoc(
        val documentId: String,
        val name: String,
        val isDirectory: Boolean,
        val isVideo: Boolean,
    )

    private fun scanContentDirectory(
        context: Context,
        rootUri: Uri,
    ): Pair<List<MediaCategory>, List<MediaItem>> {
        val categories = mutableListOf<MediaCategory>()
        val items = mutableListOf<MediaItem>()
        val rootCategoryId = "local_root_${rootUri.toString().hashCode()}"
        val rootCategoryName = localUriDisplayName(context, rootUri.toString(), isTree = true)
        var hasRootFiles = false

        // This throws IllegalArgumentException if rootUri is not a valid Tree URI
        val rootDocId = DocumentsContract.getTreeDocumentId(rootUri)
        val children = queryChildren(context, rootUri, rootDocId, throwOnError = true)
        val siblingSubtitles = contentSiblingSubtitles(rootUri, children)

        children.forEach { child ->
            if (child.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(child.name)) {
                // Derived from the SAF document id, not scan order, so watch state and favourites
                // stay stable when folders are added or removed.
                val catId = "local_dir_${child.documentId.hashCode()}"
                categories.add(MediaCategory(id = catId, name = child.name))
                scanContentSubdirectory(context, rootUri, child.documentId, catId, items)
            } else if (child.isVideo) {
                if (!hasRootFiles) {
                    categories.add(0, MediaCategory(id = rootCategoryId, name = rootCategoryName))
                    hasRootFiles = true
                }
                items.add(createContentMediaItem(rootUri, child, rootCategoryId, siblingSubtitles))
            }
        }
        return Pair(categories, items)
    }

    private fun scanContentSubdirectory(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        categoryId: String,
        items: MutableList<MediaItem>,
    ) {
        val children = queryChildren(context, treeUri, parentDocId, throwOnError = false)
        val siblingSubtitles = contentSiblingSubtitles(treeUri, children)
        children.forEach { child ->
            if (child.isVideo) {
                items.add(createContentMediaItem(treeUri, child, categoryId, siblingSubtitles))
            } else if (child.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(child.name)) {
                scanContentSubdirectory(context, treeUri, child.documentId, categoryId, items)
            }
        }
    }

    private fun contentSiblingSubtitles(
        treeUri: Uri,
        children: List<ChildDoc>,
    ): List<Pair<String, String>> =
        children
            .filter {
                !it.isDirectory &&
                    !IgnoredMediaEntries.isIgnoredFile(it.name) &&
                    SidecarSubtitles.mimeTypeForFileName(it.name) != null
            }.map { child -> child.name to DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId).toString() }

    private fun queryChildren(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        throwOnError: Boolean,
    ): List<ChildDoc> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val result = mutableListOf<ChildDoc>()

        try {
            val cursor =
                context.contentResolver.query(
                    childrenUri,
                    PROJECTION,
                    null,
                    null,
                    null,
                )
            if (cursor == null && throwOnError) {
                throw IllegalStateException("Null cursor for $childrenUri")
            }
            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (c.moveToNext()) {
                    val docId = c.getString(idCol)
                    val name = (if (nameCol != -1) c.getString(nameCol) else null) ?: "Unknown"
                    val mimeType = (if (mimeCol != -1) c.getString(mimeCol) else null).orEmpty()

                    val isDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
                    val isVideo =
                        !isDir &&
                            !IgnoredMediaEntries.isIgnoredFile(name) &&
                            (isVideoFile(name) || mimeType.startsWith("video/", ignoreCase = true))

                    if (docId != null) {
                        result.add(ChildDoc(docId, name, isDir, isVideo))
                    }
                }
            }
        } catch (e: Exception) {
            if (throwOnError) throw e
            Log.w(TAG, "Error querying SAF subdirectory $parentDocId", e)
        }
        return result
    }

    private fun createContentMediaItem(
        treeUri: Uri,
        child: ChildDoc,
        categoryId: String,
        siblingSubtitles: List<Pair<String, String>>,
    ): MediaItem {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId)
        return MediaItem(
            id = "local_saf_${child.documentId.hashCode()}",
            name = child.name.substringBeforeLast('.'),
            mediaType = MediaType.VIDEO_FILE,
            categoryId = categoryId,
            streamUri = uri.toString(),
            providerData = sidecarProviderData(child.name, siblingSubtitles),
        )
    }

    // --- Legacy DocumentFile Fallback ---

    private fun scanDocumentFileDirectory(
        context: Context,
        rootUri: Uri,
    ): Pair<List<MediaCategory>, List<MediaItem>> {
        val rootDoc = DocumentFile.fromTreeUri(context, rootUri) ?: return Pair(emptyList(), emptyList())
        val categories = mutableListOf<MediaCategory>()
        val items = mutableListOf<MediaItem>()

        val rootCategoryId = "local_root_${rootUri.toString().hashCode()}"
        val rootCategoryName = rootDoc.name?.takeIf { it.isNotBlank() } ?: localUriDisplayName(context, rootUri.toString(), isTree = true)
        var hasRootFiles = false

        val entries = rootDoc.listFiles().toList()
        val siblingSubtitles = documentSiblingSubtitles(entries)

        entries.forEach { file ->
            val fileName = file.name
            val isVideo =
                file.isFile &&
                    !IgnoredMediaEntries.isIgnoredFile(fileName) &&
                    (isVideoFile(fileName) || file.type?.startsWith("video/", ignoreCase = true) == true)
            if (file.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(fileName)) {
                // Derived from the SAF document URI, not scan order, so watch state and
                // favorites (keyed on this id) survive the tree gaining or losing folders.
                val catId = "local_dir_${file.uri.toString().hashCode()}"
                val dirName = fileName ?: "Unknown Folder"
                categories.add(
                    MediaCategory(
                        id = catId,
                        name = dirName,
                    ),
                )
                scanDocumentFileSubdirectory(context, file, catId, items)
            } else if (isVideo) {
                if (!hasRootFiles) {
                    categories.add(0, MediaCategory(id = rootCategoryId, name = rootCategoryName))
                    hasRootFiles = true
                }
                items.add(documentFileToMediaItem(file, rootCategoryId, siblingSubtitles))
            }
        }

        return Pair(categories, items)
    }

    private fun scanDocumentFileSubdirectory(
        context: Context,
        directory: DocumentFile,
        categoryId: String,
        items: MutableList<MediaItem>,
    ) {
        val entries = directory.listFiles().toList()
        val siblingSubtitles = documentSiblingSubtitles(entries)
        entries.forEach { file ->
            val fileName = file.name
            val isVideo =
                file.isFile &&
                    !IgnoredMediaEntries.isIgnoredFile(fileName) &&
                    (isVideoFile(fileName) || file.type?.startsWith("video/", ignoreCase = true) == true)
            if (isVideo) {
                items.add(documentFileToMediaItem(file, categoryId, siblingSubtitles))
            }
            // Flatten nested directories into the same category
            if (file.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(fileName)) {
                scanDocumentFileSubdirectory(context, file, categoryId, items)
            }
        }
    }

    private fun documentSiblingSubtitles(entries: List<DocumentFile>): List<Pair<String, String>> =
        entries
            .filter { it.isFile && !IgnoredMediaEntries.isIgnoredFile(it.name) && SidecarSubtitles.mimeTypeForFileName(it.name) != null }
            .mapNotNull { doc -> doc.name?.let { it to doc.uri.toString() } }

    private fun documentFileToMediaItem(
        file: DocumentFile,
        categoryId: String,
        siblingSubtitles: List<Pair<String, String>>,
    ): MediaItem {
        val fileName = file.name
        return MediaItem(
            // Derived from the SAF document URI, not scan order, so watch state and favorites
            // (keyed on this id) survive the folder gaining or losing files.
            id = "local_file_${file.uri.toString().hashCode()}",
            name = fileName?.substringBeforeLast('.') ?: "Unknown",
            mediaType = MediaType.VIDEO_FILE,
            categoryId = categoryId,
            streamUri = file.uri.toString(),
            providerData = if (fileName != null) sidecarProviderData(fileName, siblingSubtitles) else emptyMap(),
        )
    }

    private fun sidecarProviderData(
        videoFileName: String,
        siblingSubtitles: List<Pair<String, String>>,
    ): Map<String, String> {
        val matched = SidecarSubtitles.matchForVideo(videoFileName, siblingSubtitles)
        return if (matched.isEmpty()) {
            emptyMap()
        } else {
            mapOf(SidecarSubtitles.PROVIDER_DATA_KEY to SidecarSubtitles.encode(matched))
        }
    }

    // Extension match with no allocation (no substring, no lowercase) during the scan.
    private fun isVideoFile(name: String?): Boolean {
        if (name == null) return false
        val dotIndex = name.lastIndexOf('.')
        if (dotIndex == -1 || dotIndex == name.length - 1) return false

        val extLength = name.length - dotIndex - 1
        for (i in VIDEO_EXTENSIONS.indices) {
            val ext = VIDEO_EXTENSIONS[i]
            if (ext.length == extLength && name.regionMatches(dotIndex + 1, ext, 0, extLength, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
