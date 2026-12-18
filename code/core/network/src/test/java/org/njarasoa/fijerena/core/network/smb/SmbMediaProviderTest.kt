package org.njarasoa.fijerena.core.network.smb

import androidx.media3.common.MimeTypes
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.common.SMBRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.model.SidecarSubtitle
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SmbMediaProviderTest {
    private fun entry(
        name: String,
        isDir: Boolean = false,
        isReparsePoint: Boolean = false,
        fileId: Long = 0L,
    ): FileIdBothDirectoryInformation =
        mockk<FileIdBothDirectoryInformation>(relaxed = true).also {
            every { it.fileName } returns name
            val baseAttrs = if (isDir) SmbClient.FILE_ATTRIBUTE_DIRECTORY else 0x20L
            val attrs = if (isReparsePoint) baseAttrs or SmbClient.FILE_ATTRIBUTE_REPARSE_POINT else baseAttrs
            every { it.fileAttributes } returns attrs
            every { it.fileId } returns fileId
        }

    @Test
    fun `connect authenticates without scanning directories`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            every { client.connectBlocking() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }

            val provider = SmbMediaProvider(providerId = 4L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.connect().isSuccess)
            assertTrue(provider.isConnected())
            verify(exactly = 0) { client.listDirectory(any()) }
        }

    @Test
    fun `scan skips system, hidden, and reparse folders, scans categories lazily, pairs sidecars, and searches`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            every { client.connectBlocking() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }
            every { client.connectionGeneration() } returns 1L
            every { client.listDirectory("") } returns
                listOf(
                    entry(".thumbnails", isDir = true),
                    entry("#recycle", isDir = true),
                    entry("@eaDir", isDir = true),
                    entry("\$RECYCLE.BIN", isDir = true),
                    entry("System Volume Information", isDir = true),
                    entry("lost+found", isDir = true),
                    entry("__MACOSX", isDir = true),
                    entry("JunctionLoop", isDir = true, isReparsePoint = true),
                    entry("_Archive", isDir = true),
                    entry("Drama", isDir = true),
                    entry("Action", isDir = true),
                    entry("Root Clip.mp4"),
                    entry("Root Clip.en.srt"),
                )
            every { client.listDirectory("_Archive") } returns emptyList()
            every { client.listDirectory("Action") } returns
                listOf(
                    entry("@eaDir", isDir = true),
                    entry("LoopLink", isDir = true, isReparsePoint = true),
                    entry(".hidden.mkv"),
                    entry("Heat (1995).mkv"),
                    entry("Heat (1995).fr.ass"),
                    entry("notes.txt"),
                )
            every { client.listDirectory("Drama") } returns listOf(entry("Arrival.mkv"))

            val provider = SmbMediaProvider(providerId = 9L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Root", "_Archive", "Action", "Drama"), categories.map { it.name })
            verify(exactly = 0) { client.listDirectory("Action") }
            verify(exactly = 0) { client.listDirectory("Drama") }
            verify(exactly = 0) { client.listDirectory("JunctionLoop") }

            val rootItems = provider.getItems(categories[0].id, ContentType.MOVIES).getOrThrow()
            assertEquals(1, rootItems.size)
            assertEquals("Root Clip", rootItems[0].name)

            val actionItems = provider.getItems(categories[2].id, ContentType.MOVIES).getOrThrow()
            assertEquals(1, actionItems.size)
            assertEquals("Heat (1995)", actionItems[0].name)
            verify(exactly = 1) { client.listDirectory("Action") }
            verify(exactly = 0) { client.listDirectory("Action/@eaDir") }
            verify(exactly = 0) { client.listDirectory("Action/LoopLink") }
            verify(exactly = 0) { client.listDirectory("Drama") }

            val rootStream = provider.resolvePlayableStream(rootItems[0].id, ContentType.MOVIES).getOrThrow()
            assertEquals("smb://9/Root%20Clip.mp4", rootStream.uri)
            assertEquals(
                listOf(
                    SidecarSubtitle(
                        uri = "smb://9/Root%20Clip.en.srt",
                        mimeType = MimeTypes.APPLICATION_SUBRIP,
                        language = "en",
                        label = "en",
                    ),
                ),
                rootStream.sidecarSubtitles,
            )

            val actionStream = provider.resolvePlayableStream(actionItems[0].id, ContentType.MOVIES).getOrThrow()
            assertEquals("smb://9/Action/Heat%20%281995%29.mkv", actionStream.uri)
            assertEquals(
                listOf(
                    SidecarSubtitle(
                        uri = "smb://9/Action/Heat%20%281995%29.fr.ass",
                        mimeType = MimeTypes.TEXT_SSA,
                        language = "fr",
                        label = "fr",
                    ),
                ),
                actionStream.sidecarSubtitles,
            )

            val searchResults = provider.search("arrival", ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Arrival"), searchResults.map { it.name })
            verify(exactly = 1) { client.listDirectory("Action") }
            verify(exactly = 1) { client.listDirectory("Drama") }
        }

    @Test
    fun `scan failure returns error and is not cached as an empty share`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.connectionGeneration() } returns 1L
            every { client.listDirectory("") } throws IOException("NAS asleep") andThen listOf(entry("Films", isDir = true))
            every { client.listDirectory("Films") } throws IOException("Timeout") andThen listOf(entry("Dune.mkv"))

            val provider = SmbMediaProvider(providerId = 6L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.getCategories(ContentType.MOVIES).isFailure)
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Films"), categories.map { it.name })

            assertTrue(provider.getItems(categories[0].id, ContentType.MOVIES).isFailure)
            val items = provider.getItems(categories[0].id, ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Dune"), items.map { it.name })
        }

    @Test
    fun `scan on a dead transport fails uncached and the next call reconnects`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = true
            every { client.isConnected() } answers { connected }
            every { client.connectBlocking() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.listDirectory("") } answers {
                connected = false
                throw IllegalStateException("Not connected")
            } andThen listOf(entry("Fresh", isDir = true))

            val provider = SmbMediaProvider(providerId = 8L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.getCategories(ContentType.MOVIES).isFailure)
            verify(exactly = 0) { client.connectBlocking() }
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Fresh"), categories.map { it.name })
            verify(exactly = 1) { client.connectBlocking() }
        }

    @Test
    fun `disconnect during a scan fails it, caches nothing, and a later call reconnects`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            val connected = AtomicBoolean(false)
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            val listCalls = AtomicInteger(0)
            every { client.connectBlocking() } answers {
                connected.set(true)
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected.get() }
            every { client.disconnect() } answers { connected.set(false) }
            every { client.listDirectory("") } answers {
                if (listCalls.incrementAndGet() == 1) {
                    entered.countDown()
                    check(release.await(10, TimeUnit.SECONDS)) { "scan was never released" }
                    listOf(entry("Stale", isDir = true))
                } else {
                    listOf(entry("Fresh", isDir = true))
                }
            }

            val provider = SmbMediaProvider(providerId = 7L, smbClient = client, ioDispatcher = Dispatchers.IO)

            val scan = async { provider.getCategories(ContentType.MOVIES) }
            assertTrue(withContext(Dispatchers.IO) { entered.await(10, TimeUnit.SECONDS) })
            provider.disconnect()
            release.countDown()

            val failed = scan.await()
            assertTrue(failed.isFailure)
            assertTrue(failed.exceptionOrNull() is IllegalStateException)
            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Fresh"), categories.map { it.name })
            verify(exactly = 2) { client.connectBlocking() }
        }

    @Test
    fun `dead SMB session on a live transport fails once and the next call reconnects`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            val connected = AtomicBoolean(false)
            every { client.connectBlocking() } answers {
                connected.set(true)
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected.get() }
            every { client.disconnect(any()) } answers { connected.set(false) }
            every { client.listDirectory("") } throws
                SMBApiException(NtStatus.STATUS_USER_SESSION_DELETED.value, SMB2MessageCommandCode.SMB2_QUERY_DIRECTORY, null) andThen
                listOf(entry("Fresh", isDir = true))

            val provider = SmbMediaProvider(providerId = 8L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.getCategories(ContentType.MOVIES).isFailure)
            // It drops only the connection the scan ran on.
            verify(exactly = 1) { client.disconnect(onlyIfGeneration = 0L) }
            assertEquals(listOf("Fresh"), provider.getCategories(ContentType.MOVIES).getOrThrow().map { it.name })
            verify(exactly = 2) { client.connectBlocking() }
        }

    @Test
    fun `unreadable subfolder is skipped and its siblings are still listed`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.listDirectory("") } returns listOf(entry("Films", isDir = true))
            every { client.listDirectory("Films") } returns
                listOf(
                    entry("Locked", isDir = true, fileId = 10L),
                    entry("Open", isDir = true, fileId = 11L),
                    entry("a.mkv"),
                )
            every { client.listDirectory("Films/Locked") } throws
                SMBApiException(NtStatus.STATUS_ACCESS_DENIED.value, SMB2MessageCommandCode.SMB2_QUERY_DIRECTORY, null)
            every { client.listDirectory("Films/Open") } returns listOf(entry("b.mkv"))

            val provider = SmbMediaProvider(providerId = 6L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))
            val catId =
                provider
                    .getCategories(ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id

            assertEquals(listOf("a", "b"), provider.getItems(catId, ContentType.MOVIES).getOrThrow().map { it.name })
            assertEquals(listOf("b"), provider.search("b", ContentType.MOVIES).getOrThrow().map { it.name })
        }

    @Test
    fun `dead session in a subfolder fails the category and caches nothing`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.listDirectory("") } returns listOf(entry("Films", isDir = true))
            every { client.listDirectory("Films") } returns listOf(entry("Sub", isDir = true, fileId = 10L), entry("a.mkv"))
            every { client.listDirectory("Films/Sub") } throws
                SMBApiException(NtStatus.STATUS_USER_SESSION_DELETED.value, SMB2MessageCommandCode.SMB2_QUERY_DIRECTORY, null) andThen
                listOf(entry("b.mkv"))

            val provider = SmbMediaProvider(providerId = 6L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))
            val catId =
                provider
                    .getCategories(ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id

            assertTrue(provider.getItems(catId, ContentType.MOVIES).isFailure)
            assertEquals(listOf("a", "b"), provider.getItems(catId, ContentType.MOVIES).getOrThrow().map { it.name })
        }

    @Test
    fun `search keeps matches from readable folders when another folder fails`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.listDirectory("") } returns listOf(entry("Bad", isDir = true), entry("Good", isDir = true))
            every { client.listDirectory("Bad") } throws IOException("Timeout")
            every { client.listDirectory("Good") } returns listOf(entry("Dune.mkv"))

            val provider = SmbMediaProvider(providerId = 6L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertEquals(listOf("Dune"), provider.search("dune", ContentType.MOVIES).getOrThrow().map { it.name })
            assertTrue(provider.search("nothing", ContentType.MOVIES).isFailure)
        }

    @Test
    fun `scan skips a folder whose file id was already visited`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.listDirectory("") } returns listOf(entry("Films", isDir = true))
            every { client.listDirectory("Films") } returns listOf(entry("A", isDir = true, fileId = 10L))
            every { client.listDirectory("Films/A") } returns listOf(entry("B", isDir = true, fileId = 11L))
            every { client.listDirectory("Films/A/B") } returns listOf(entry("Again", isDir = true, fileId = 10L), entry("clip.mkv"))

            val provider = SmbMediaProvider(providerId = 3L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))
            val catId =
                provider
                    .getCategories(ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id

            assertEquals(listOf("clip"), provider.getItems(catId, ContentType.MOVIES).getOrThrow().map { it.name })
            verify(exactly = 0) { client.listDirectory("Films/A/B/Again") }
        }

    @Test
    fun `item id depends on the path, not on the list order`() =
        runTest {
            suspend fun idsOf(vararg names: String): Map<String, String> {
                val client = mockk<SmbClient>(relaxed = true)
                every { client.isConnected() } returns true
                every { client.listDirectory("") } returns names.map { entry(it) }
                val provider = SmbMediaProvider(providerId = 1L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))
                val root = provider.getCategories(ContentType.MOVIES).getOrThrow().single()
                return provider.getItems(root.id, ContentType.MOVIES).getOrThrow().associate { it.name to it.id }
            }

            val forward = idsOf("One.mkv", "Two.mkv")
            val reversed = idsOf("Two.mkv", "One.mkv", "Three.mkv")

            assertEquals(forward["One"], reversed["One"])
            assertEquals(forward["Two"], reversed["Two"])
            assertEquals(3, reversed.values.toSet().size)
        }

    @Test
    fun `directory recursion stops at MAX_SCAN_DEPTH`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.connectionGeneration() } returns 1L
            every { client.listDirectory("") } returns listOf(entry("Deep", isDir = true))
            var maxDepthSeen = 0
            every { client.listDirectory(match { it.startsWith("Deep") }) } answers {
                val path = firstArg<String>()
                val depth = path.count { it == '/' }
                if (depth > maxDepthSeen) maxDepthSeen = depth
                listOf(entry("sub", isDir = true), entry("clip$depth.mkv"))
            }

            val provider = SmbMediaProvider(providerId = 3L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))
            val catId =
                provider
                    .getCategories(ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id
            val items = provider.getItems(catId, ContentType.MOVIES).getOrThrow()

            assertEquals(SmbMediaProvider.MAX_SCAN_DEPTH, maxDepthSeen)
            assertEquals(SmbMediaProvider.MAX_SCAN_DEPTH + 1, items.size)
        }

    @Test
    fun `resolvePlayableStream and getMovieDetail connect automatically when disconnected`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            every { client.connectBlocking() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }
            every { client.connectionGeneration() } returns 1L
            every { client.listDirectory("") } returns listOf(entry("Demo.mkv"))

            val provider = SmbMediaProvider(providerId = 5L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            val rootId =
                provider
                    .getCategories(ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id
            val itemId =
                provider
                    .getItems(rootId, ContentType.MOVIES)
                    .getOrThrow()
                    .single()
                    .id
            assertTrue(provider.isConnected())

            val detail = provider.getMovieDetail(itemId).getOrThrow()
            assertEquals("Demo", detail.name)

            val stream = provider.resolvePlayableStream(itemId, ContentType.MOVIES).getOrThrow()
            assertEquals("smb://5/Demo.mkv", stream.uri)
        }

    @Test
    fun `openRandomAccess reconnects once on dropped session and fails immediately on missing file`() {
        val client = mockk<SmbClient>(relaxed = true)
        val handle = mockk<SmbRandomAccessFile>(relaxed = true)
        var gen = 1L
        every { client.isConnected() } returns true
        every { client.connectionGeneration() } answers { gen }
        every { client.connectBlocking() } answers {
            gen++
            Result.success(Unit)
        }
        every { client.openRandomAccess("Movies/film.mkv") } throws IOException("Connection reset") andThen handle

        val provider = SmbMediaProvider(providerId = 2L, smbClient = client)
        assertEquals(handle, provider.openRandomAccess("Movies/film.mkv"))
        verify(exactly = 1) { client.connectBlocking() }

        val notFound = SMBApiException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        every { client.openRandomAccess("Movies/missing.mkv") } throws notFound
        assertThrows(SMBApiException::class.java) { provider.openRandomAccess("Movies/missing.mkv") }
        verify(exactly = 1) { client.connectBlocking() }
    }

    @Test
    fun `openRandomAccess reconnects on an expired session but not on access denied`() {
        val client = mockk<SmbClient>(relaxed = true)
        val handle = mockk<SmbRandomAccessFile>(relaxed = true)
        every { client.isConnected() } returns true
        every { client.connectionGeneration() } returns 1L
        every { client.connectBlocking() } returns Result.success(Unit)
        val expired = SMBApiException(NtStatus.STATUS_NETWORK_SESSION_EXPIRED.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        val denied = SMBApiException(NtStatus.STATUS_ACCESS_DENIED.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        every { client.openRandomAccess("a.mkv") } throws expired andThen handle
        every { client.openRandomAccess("b.mkv") } throws denied

        val provider = SmbMediaProvider(providerId = 2L, smbClient = client)
        assertEquals(handle, provider.openRandomAccess("a.mkv"))
        verify(exactly = 1) { client.connectBlocking() }

        assertThrows(SMBApiException::class.java) { provider.openRandomAccess("b.mkv") }
        verify(exactly = 1) { client.connectBlocking() }
    }

    @Test
    fun `non-transport scan error does not drop the active SMB connection`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.connectionGeneration() } returns 3L
            every { client.listDirectory("") } throws IllegalArgumentException("Bad path")

            val provider = SmbMediaProvider(providerId = 9L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.getCategories(ContentType.MOVIES).isFailure)
            verify(exactly = 0) { client.disconnect(any()) }
        }

    @Test
    fun `a closed share drops the connection the scan ran on, once`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            every { client.isConnected() } returns true
            every { client.connectionGeneration() } returns 3L
            // smbj reports a share that is already closed as a bare SMBRuntimeException.
            every { client.listDirectory("") } throws SMBRuntimeException("DiskShare has already been closed")

            val provider = SmbMediaProvider(providerId = 10L, smbClient = client, ioDispatcher = StandardTestDispatcher(testScheduler))

            assertTrue(provider.getCategories(ContentType.MOVIES).isFailure)
            verify(exactly = 1) { client.disconnect(onlyIfGeneration = 3L) }
        }

    @Test
    fun `openRandomAccess does not reconnect when the loader thread was interrupted`() {
        val client = mockk<SmbClient>(relaxed = true)
        every { client.isConnected() } returns true
        every { client.connectionGeneration() } returns 1L
        every { client.openRandomAccess("Movies/film.mkv") } throws IOException("Interrupted")

        val provider = SmbMediaProvider(providerId = 11L, smbClient = client)
        Thread.currentThread().interrupt()
        try {
            assertThrows(IOException::class.java) { provider.openRandomAccess("Movies/film.mkv") }
        } finally {
            // Clear the flag so it does not leak into the next test.
            Thread.interrupted()
        }
        verify(exactly = 0) { client.connectBlocking() }
    }
}
