package org.njarasoa.fijerena.core.network.local

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.model.SidecarSubtitles
import java.io.IOException
import java.io.InputStream

class LocalFileScannerTest {
    @Before
    fun setup() {
        mockkStatic(android.provider.DocumentsContract::class)
        mockkStatic(androidx.documentfile.provider.DocumentFile::class)
        mockkStatic(Uri::class)
    }

    @After
    fun teardown() {
        unmockkAll()
    }

    // --- SAF tree fakes ---

    // Rows are (document id, display name, mime type or "dir"), keyed by the parent document id.
    private class Listing(
        val rows: Map<String, List<Triple<String, String, String>>>,
    )

    private fun fakeSafTree(
        context: Context,
        treeUri: Uri,
        rootDocId: String = "root",
        listing: () -> Listing,
    ) {
        val resolver = mockk<ContentResolver>()
        every { context.contentResolver } returns resolver
        val dir = android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        every { android.provider.DocumentsContract.getTreeDocumentId(treeUri) } returns rootDocId
        every { android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, any()) } answers {
            val parent = secondArg<String>()
            mockk<Uri>().also { every { it.toString() } returns "children:$parent" }
        }
        every { android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, any()) } answers {
            val id = secondArg<String>()
            mockk<Uri>().also { every { it.toString() } returns "doc:$id" }
        }
        every { resolver.query(any(), any(), null, null, null) } answers {
            val parent = firstArg<Uri>().toString().removePrefix("children:")
            val rows = listing().rows[parent].orEmpty()
            var index = -1
            mockk<Cursor>(relaxed = true).also { c ->
                every { c.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID) } returns 0
                every { c.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME) } returns 1
                every { c.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE) } returns 2
                every { c.moveToNext() } answers { ++index < rows.size }
                every { c.getString(0) } answers { rows[index].first }
                every { c.getString(1) } answers { rows[index].second }
                every { c.getString(2) } answers { rows[index].third.let { m -> if (m == "dir") dir else m } }
            }
        }
    }

    private fun safRoot(path: String = "primary%3AMovies"): Uri {
        val text = "content://com.android.externalstorage.documents/tree/$path"
        val uri = mockk<Uri>(relaxed = true)
        every { uri.scheme } returns "content"
        every { uri.toString() } returns text
        every { Uri.parse(text) } returns uri
        return uri
    }

    private fun scanTree(rows: Map<String, List<Triple<String, String, String>>>): Pair<List<MediaCategory>, List<MediaItem>> {
        val context = mockk<Context>(relaxed = true)
        val treeUri = safRoot()
        fakeSafTree(context, treeUri) { Listing(rows) }
        return LocalFileScanner.scanDirectory(context, treeUri)
    }

    // --- Scan rules ---

    @Test
    fun `scan pairs sidecar subtitles with their video and skips non-video files`() {
        val result =
            scanTree(
                mapOf(
                    "root" to listOf(Triple("m/cat2", "cat2", "dir")),
                    "m/cat2" to
                        listOf(
                            Triple("m/cat2/video4.mkv", "video4.mkv", "video/x-matroska"),
                            Triple("m/cat2/video4.en.srt", "video4.en.srt", "application/x-subrip"),
                            Triple("m/cat2/notavideo.txt", "notavideo.txt", "text/plain"),
                        ),
                ),
            )

        assertEquals(listOf("cat2"), result.first.map { it.name })
        val video = result.second.single()
        assertEquals("video4", video.name)
        val sidecars = SidecarSubtitles.decode(video.providerData[SidecarSubtitles.PROVIDER_DATA_KEY])
        assertEquals(1, sidecars.size)
        assertEquals("en", sidecars.single().language)
    }

    @Test
    fun `scan skips folders that start with a symbol other than an underscore and keeps the others`() {
        val keep = listOf("Kids", "_Staging", "4k")
        val skip = listOf(".hidden", "#recycle", "[Kids]", "!New", "#1 Hits")
        val rows = mutableMapOf<String, List<Triple<String, String, String>>>()
        rows["root"] = (keep + skip).map { Triple("m/$it", it, "dir") }
        (keep + skip).forEach { rows["m/$it"] = listOf(Triple("m/$it/clip.mp4", "clip.mp4", "video/mp4")) }

        val result = scanTree(rows)

        assertEquals(keep.toSet(), result.first.map { it.name }.toSet())
        assertEquals(keep.size, result.second.size)
    }

    @Test
    fun `scan stops at the depth limit`() {
        val rows = mutableMapOf<String, List<Triple<String, String, String>>>()
        rows["root"] = listOf(Triple("top", "top", "dir"))
        var parent = "top"
        rows[parent] = listOf(Triple("top/shallow.mp4", "shallow.mp4", "video/mp4"))
        repeat(20) {
            val child = "$parent/d$it"
            rows[parent] = rows[parent].orEmpty() + Triple(child, "d$it", "dir")
            parent = child
        }
        rows[parent] = listOf(Triple("$parent/deep.mp4", "deep.mp4", "video/mp4"))

        val result = scanTree(rows)

        assertEquals(listOf("shallow"), result.second.map { it.name })
    }

    @Test
    fun `scan throws for a URI that is not a SAF tree`() {
        val context = mockk<Context>(relaxed = true)
        val fileUri = mockk<Uri>(relaxed = true)
        every { fileUri.scheme } returns "file"
        every { fileUri.toString() } returns "file:///storage/emulated/0/Videos"
        every { android.provider.DocumentsContract.getTreeDocumentId(fileUri) } throws IllegalArgumentException("Invalid URI")

        val failure = assertThrows(LocalSourceUnavailableException::class.java) { LocalFileScanner.scanDirectory(context, fileUri) }
        assertEquals(null, failure.cause)
    }

    @Test
    fun `scanDirectory throws when SAF grant is revoked or folder is missing`() {
        val context = mockk<Context>(relaxed = true)
        val contentResolver = mockk<ContentResolver>(relaxed = true)
        val rootUri = mockk<Uri>(relaxed = true)
        every { context.contentResolver } returns contentResolver
        every { rootUri.scheme } returns "content"
        every { rootUri.toString() } returns "content://com.android.externalstorage.documents/tree/primary%3AMovies"
        every { android.provider.DocumentsContract.isDocumentUri(context, rootUri) } returns false
        every { android.provider.DocumentsContract.getTreeDocumentId(rootUri) } throws SecurityException("Permission revoked")
        every {
            androidx.documentfile.provider.DocumentFile
                .fromTreeUri(context, rootUri)
        } returns null

        assertThrows(LocalSourceUnavailableException::class.java) { LocalFileScanner.scanDirectory(context, rootUri) }
    }

    // --- LocalMediaProvider ---

    private val catRows =
        mapOf(
            "m/cat1" to
                listOf(
                    Triple("m/cat1/video1.mp4", "video1.mp4", "video/mp4"),
                    Triple("m/cat1/video2.mp4", "video2.mp4", "video/mp4"),
                    Triple("m/cat1/sub", "sub", "dir"),
                ),
            "m/cat1/sub" to listOf(Triple("m/cat1/sub/video3.mp4", "video3.mp4", "video/mp4")),
        )

    @Test
    fun `LocalMediaProvider connect fails cleanly when empty or all roots are unreadable`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val emptyProvider =
                LocalMediaProvider(
                    providerId = 1L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(),
                )
            assertTrue(emptyProvider.connect().isFailure)

            val badUri = safRoot("primary%3AGone")
            every { android.provider.DocumentsContract.getTreeDocumentId(badUri) } throws SecurityException("Permission revoked")
            val missingProvider =
                LocalMediaProvider(
                    providerId = 2L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(rootPaths = listOf(badUri.toString())),
                )
            assertTrue(missingProvider.connect().exceptionOrNull() is LocalSourceUnavailableException)
            assertEquals(0, missingProvider.unavailableCount)
        }

    @Test
    fun `LocalMediaProvider connect shows the readable roots and counts the unreadable one`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val goodUri = safRoot("primary%3AMovies")
            fakeSafTree(context, goodUri, rootDocId = "m/cat1") { Listing(catRows) }
            val badUri = safRoot("primary%3AGone")
            every { android.provider.DocumentsContract.getTreeDocumentId(badUri) } throws SecurityException("Permission revoked")

            val provider =
                LocalMediaProvider(
                    providerId = 3L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(rootPaths = listOf(goodUri.toString(), badUri.toString())),
                )

            assertTrue(provider.connect().isSuccess)
            assertTrue(provider.isConnected())
            assertEquals(1, provider.unavailableCount)
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            val items = categories.flatMap { provider.getItems(it.id, ContentType.MOVIES).getOrThrow() }
            assertEquals(3, items.size)
            // The unreadable folder's items must not count as gone while a warning is active.
            assertTrue(provider.missingItems(listOf("not-listed"), ContentType.MOVIES).isEmpty())
        }

    @Test
    fun `LocalMediaProvider connect with every root readable has no unavailable count`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val goodUri = safRoot("primary%3AMovies")
            fakeSafTree(context, goodUri, rootDocId = "m/cat1") { Listing(catRows) }
            val provider =
                LocalMediaProvider(
                    providerId = 7L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(rootPaths = listOf(goodUri.toString())),
                )

            assertTrue(provider.connect().isSuccess)
            assertEquals(0, provider.unavailableCount)
            assertEquals(setOf("not-listed"), provider.missingItems(listOf("not-listed"), ContentType.MOVIES))
        }

    @Test
    fun `LocalMediaProvider connect shows a readable root when the M3U file cannot be opened`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val goodUri = safRoot("primary%3AMovies")
            fakeSafTree(context, goodUri, rootDocId = "m/cat1") { Listing(catRows) }
            val m3uUri = mockk<Uri>(relaxed = true)
            every { Uri.parse("content://x/document/list.m3u") } returns m3uUri
            // Stub the resolver itself: a chained every { context.contentResolver... } would replace it.
            val resolver = context.contentResolver
            every { resolver.openInputStream(m3uUri) } throws SecurityException("revoked")

            val provider =
                LocalMediaProvider(
                    providerId = 8L,
                    context = context,
                    config =
                        LocalMediaProvider.LocalProviderConfig(
                            rootPaths = listOf(goodUri.toString()),
                            m3uPath = "content://x/document/list.m3u",
                        ),
                )

            provider.connect().getOrThrow()
            assertEquals(1, provider.unavailableCount)
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(3, categories.flatMap { provider.getItems(it.id, ContentType.MOVIES).getOrThrow() }.size)
        }

    @Test
    fun `LocalMediaProvider connect shows a readable root when reading the M3U stream fails`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val goodUri = safRoot("primary%3AMovies")
            fakeSafTree(context, goodUri, rootDocId = "m/cat1") { Listing(catRows) }
            val m3uUri = mockk<Uri>(relaxed = true)
            every { Uri.parse("content://x/document/broken.m3u") } returns m3uUri
            val brokenStream =
                object : InputStream() {
                    override fun read(): Int = throw IOException("I/O error while reading")
                }
            val resolver = context.contentResolver
            every { resolver.openInputStream(m3uUri) } returns brokenStream

            val provider =
                LocalMediaProvider(
                    providerId = 10L,
                    context = context,
                    config =
                        LocalMediaProvider.LocalProviderConfig(
                            rootPaths = listOf(goodUri.toString()),
                            m3uPath = "content://x/document/broken.m3u",
                        ),
                )

            provider.connect().getOrThrow()
            assertEquals(1, provider.unavailableCount)
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(3, categories.flatMap { provider.getItems(it.id, ContentType.MOVIES).getOrThrow() }.size)
        }

    @Test
    fun `LocalMediaProvider connect fails when every root and the M3U file are unreadable`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val badUri = safRoot("primary%3AGone")
            every { android.provider.DocumentsContract.getTreeDocumentId(badUri) } throws SecurityException("Permission revoked")
            val m3uUri = mockk<Uri>(relaxed = true)
            every { Uri.parse("content://x/document/list.m3u") } returns m3uUri
            // Stub the resolver itself: a chained every { context.contentResolver... } would replace it.
            val resolver = context.contentResolver
            every { resolver.openInputStream(m3uUri) } throws SecurityException("revoked")

            val provider =
                LocalMediaProvider(
                    providerId = 9L,
                    context = context,
                    config =
                        LocalMediaProvider.LocalProviderConfig(
                            rootPaths = listOf(badUri.toString()),
                            m3uPath = "content://x/document/list.m3u",
                        ),
                )

            assertTrue(provider.connect().exceptionOrNull() is LocalSourceUnavailableException)
            assertTrue(!provider.isConnected())
        }

    @Test
    fun `LocalMediaProvider connect fails when the M3U file cannot be opened`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val resolver = mockk<ContentResolver>()
            every { context.contentResolver } returns resolver
            val m3uUri = mockk<Uri>(relaxed = true)
            every { Uri.parse("content://x/document/list.m3u") } returns m3uUri
            every { resolver.openInputStream(m3uUri) } throws SecurityException("revoked")

            val provider =
                LocalMediaProvider(
                    providerId = 4L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(m3uPath = "content://x/document/list.m3u"),
                )

            assertTrue(provider.connect().exceptionOrNull() is LocalSourceUnavailableException)
        }

    @Test
    fun `LocalMediaProvider reads an M3U file`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val resolver = mockk<ContentResolver>()
            every { context.contentResolver } returns resolver
            val m3uUri = mockk<Uri>(relaxed = true)
            every { Uri.parse("content://x/document/list.m3u") } returns m3uUri
            val playlist = "#EXTM3U\n#EXTINF:-1 group-title=\"News\",One\nhttp://example.invalid/one.ts\n"
            every { resolver.openInputStream(m3uUri) } answers { playlist.byteInputStream() }

            val provider =
                LocalMediaProvider(
                    providerId = 6L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(m3uPath = "content://x/document/list.m3u"),
                )

            assertTrue(provider.connect().isSuccess)
            val categories = provider.getCategories(ContentType.LIVE_TV).getOrThrow()
            val items = categories.flatMap { provider.getItems(it.id, ContentType.LIVE_TV).getOrThrow() }
            assertEquals(listOf("One"), items.map { it.name })
        }

    @Test
    fun `LocalMediaProvider lists a file once when two roots overlap`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val outer = safRoot("primary%3AMovies")
            val inner = safRoot("primary%3AMovies%2Fcat1")
            val rows = catRows + ("root" to listOf(Triple("m/cat1", "cat1", "dir")))
            fakeSafTree(context, outer) { Listing(rows) }
            fakeSafTree(context, inner, rootDocId = "m/cat1") { Listing(rows) }
            val provider =
                LocalMediaProvider(
                    providerId = 5L,
                    context = context,
                    config = LocalMediaProvider.LocalProviderConfig(rootPaths = listOf(outer.toString(), inner.toString())),
                )

            assertTrue(provider.connect().isSuccess)

            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            val items = categories.flatMap { provider.getItems(it.id, ContentType.MOVIES).getOrThrow() }
            assertEquals(items.size, items.map { it.id }.toSet().size)
            assertEquals(categories.size, categories.map { it.id }.toSet().size)
            assertEquals(3, items.size)
        }

    // --- Id stability and empty listings ---

    @Test
    fun `SAF scan keeps the ids of old entries when the tree gains entries`() {
        val context = mockk<Context>(relaxed = true)
        val treeUri = safRoot()
        var listing =
            Listing(
                mapOf(
                    "root" to
                        listOf(
                            Triple("primary:Movies/a.mkv", "a.mkv", "video/x-matroska"),
                            Triple("primary:Movies/Kids", "Kids", "dir"),
                        ),
                    "primary:Movies/Kids" to listOf(Triple("primary:Movies/Kids/k.mp4", "k.mp4", "video/mp4")),
                ),
            )
        fakeSafTree(context, treeUri) { listing }

        val before = LocalFileScanner.scanDirectory(context, treeUri)

        listing =
            Listing(
                mapOf(
                    "root" to
                        listOf(
                            Triple("primary:Movies/new.mkv", "new.mkv", "video/x-matroska"),
                            Triple("primary:Movies/a.mkv", "a.mkv", "video/x-matroska"),
                            Triple("primary:Movies/Kids", "Kids", "dir"),
                            Triple("primary:Movies/Extra", "Extra", "dir"),
                        ),
                    "primary:Movies/Kids" to
                        listOf(
                            Triple("primary:Movies/Kids/k2.mp4", "k2.mp4", "video/mp4"),
                            Triple("primary:Movies/Kids/k.mp4", "k.mp4", "video/mp4"),
                        ),
                    "primary:Movies/Extra" to listOf(Triple("primary:Movies/Extra/e.mp4", "e.mp4", "video/mp4")),
                ),
            )
        val after = LocalFileScanner.scanDirectory(context, treeUri)

        assertEquals(2, before.second.size)
        assertEquals(5, after.second.size)
        val itemIdsAfter = after.second.associate { it.name to it.id }
        before.second.forEach { assertEquals(it.id, itemIdsAfter[it.name]) }
        val categoryIdsAfter = after.first.associate { it.name to it.id }
        before.first.forEach { assertEquals(it.id, categoryIdsAfter[it.name]) }
        assertEquals(
            after.second.size,
            after.second
                .map { it.id }
                .toSet()
                .size,
        )
    }

    @Test
    fun `SAF scan of an empty listing fails when the tree is gone and succeeds when it exists`() {
        val context = mockk<Context>(relaxed = true)
        val treeUri = safRoot()
        fakeSafTree(context, treeUri) { Listing(emptyMap()) }
        val doc = mockk<androidx.documentfile.provider.DocumentFile>()
        every {
            androidx.documentfile.provider.DocumentFile
                .fromTreeUri(context, treeUri)
        } returns doc

        every { doc.exists() } returns false
        assertThrows(LocalSourceUnavailableException::class.java) { LocalFileScanner.scanDirectory(context, treeUri) }

        every { doc.exists() } returns true
        val result = LocalFileScanner.scanDirectory(context, treeUri)
        assertTrue(result.first.isEmpty() && result.second.isEmpty())
    }
}
