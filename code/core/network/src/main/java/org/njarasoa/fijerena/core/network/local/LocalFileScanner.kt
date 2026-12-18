package org.njarasoa.fijerena.core.network.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import org.njarasoa.fijerena.core.network.IgnoredMediaEntries
import org.njarasoa.fijerena.core.network.stableMediaId
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.model.SidecarSubtitles

object LocalFileScanner {
    private const val TAG = "LocalFileScanner"

    // Folder depth limit of a scan: a loop or a very deep tree must not run for ever.
    private const val MAX_DEPTH = 16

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

    /**
     * Scans one root: a SAF tree URI from the folder picker (`content://`). Any other kind of URI
     * cannot be read as a tree. Throws [LocalSourceUnavailableException] when the root cannot be read.
     */
    fun scanDirectory(
        context: Context,
        rootUri: Uri,
    ): Pair<List<MediaCategory>, List<MediaItem>> {
        try {
            return scanContentDirectory(context, rootUri)
        } catch (e: LocalSourceUnavailableException) {
            throw e
        } catch (e: Exception) {
            // cancellation-ok: blocking I/O (non-suspend)
            Log.w(TAG, "SAF tree scan failed", e)
            throw LocalSourceUnavailableException(e.javaClass.simpleName)
        }
    }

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
        val rootCategoryId = stableMediaId("local_root", rootUri.toString())
        val rootCategoryName = localUriDisplayName(context, rootUri.toString(), isTree = true)
        var hasRootFiles = false

        // This throws IllegalArgumentException if rootUri is not a valid Tree URI
        val rootDocId = DocumentsContract.getTreeDocumentId(rootUri)
        val children = queryChildren(context, rootUri, rootDocId, throwOnError = true)
        // An empty listing is valid for an empty folder only: a deleted tree can answer the same way.
        if (children.isEmpty() && DocumentFile.fromTreeUri(context, rootUri)?.exists() != true) {
            throw LocalSourceUnavailableException("folder is gone")
        }
        val siblingSubtitles = contentSiblingSubtitles(rootUri, children)

        children.forEach { child ->
            if (child.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(child.name)) {
                // Derived from the SAF document id, not scan order, so watch state and favourites
                // stay stable when folders are added or removed.
                val catId = stableMediaId("local_dir", child.documentId)
                categories.add(MediaCategory(id = catId, name = child.name))
                scanContentSubdirectory(context, rootUri, child.documentId, catId, items, 1)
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
        depth: Int,
    ) {
        if (depth > MAX_DEPTH) return
        val children = queryChildren(context, treeUri, parentDocId, throwOnError = false)
        val siblingSubtitles = contentSiblingSubtitles(treeUri, children)
        children.forEach { child ->
            if (child.isVideo) {
                items.add(createContentMediaItem(treeUri, child, categoryId, siblingSubtitles))
            } else if (child.isDirectory && !IgnoredMediaEntries.isIgnoredFolder(child.name)) {
                scanContentSubdirectory(context, treeUri, child.documentId, categoryId, items, depth + 1)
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
            id = stableMediaId("local_saf", child.documentId),
            name = child.name.substringBeforeLast('.'),
            mediaType = MediaType.VIDEO_FILE,
            categoryId = categoryId,
            streamUri = uri.toString(),
            providerData = sidecarProviderData(child.name, siblingSubtitles),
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
