package org.njarasoa.fijerena.core.network.smb

import androidx.media3.common.MimeTypes
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.model.SidecarSubtitle
import java.io.IOException

class SmbMediaProviderTest {
    private fun entry(
        name: String,
        isDir: Boolean = false,
    ): FileIdBothDirectoryInformation =
        mockk<FileIdBothDirectoryInformation>(relaxed = true).also {
            every { it.fileName } returns name
            every { it.fileAttributes } returns if (isDir) SmbClient.FILE_ATTRIBUTE_DIRECTORY else 0x20L
        }

    @Test
    fun `connect authenticates without scanning directories`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            coEvery { client.connect() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }

            val testDispatcher = StandardTestDispatcher(testScheduler)
            val bgScope = TestScope(testDispatcher)
            val provider = SmbMediaProvider(providerId = 4L, smbClient = client, scanScope = bgScope, ioDispatcher = testDispatcher)

            assertTrue(provider.connect().isSuccess)
            assertTrue(provider.isConnected())
            verify(exactly = 0) { client.listDirectory(any()) }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `scan skips system and hidden folders, scans categories lazily, pairs sidecars, and searches`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            coEvery { client.connect() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }
            every { client.listDirectory("") } returns
                listOf(
                    entry(".thumbnails", isDir = true),
                    entry("#recycle", isDir = true),
                    entry("@eaDir", isDir = true),
                    entry("\$RECYCLE.BIN", isDir = true),
                    entry("System Volume Information", isDir = true),
                    entry("lost+found", isDir = true),
                    entry("__MACOSX", isDir = true),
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
                    entry(".hidden.mkv"),
                    entry("Heat (1995).mkv"),
                    entry("Heat (1995).fr.ass"),
                    entry("notes.txt"),
                )
            every { client.listDirectory("Drama") } returns
                listOf(
                    entry("Arrival.mkv"),
                )

            val testDispatcher = StandardTestDispatcher(testScheduler)
            val bgScope = TestScope(testDispatcher)
            val provider = SmbMediaProvider(providerId = 9L, smbClient = client, scanScope = bgScope, ioDispatcher = testDispatcher)

            val categories = provider.getCategories(ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Root", "_Archive", "Action", "Drama"), categories.map { it.name })
            // Never makes extra per-entry isDirectory round-trips, and getCategories does not block on subfolders.
            verify(exactly = 0) { client.isDirectory(any()) }
            verify(exactly = 0) { client.listDirectory("Action") }
            verify(exactly = 0) { client.listDirectory("Drama") }

            val rootItems = provider.getItems(categories[0].id, ContentType.MOVIES).getOrThrow()
            assertEquals(1, rootItems.size)
            assertEquals("Root Clip", rootItems[0].name)

            val actionItems = provider.getItems(categories[2].id, ContentType.MOVIES).getOrThrow()
            assertEquals(1, actionItems.size)
            assertEquals("Heat (1995)", actionItems[0].name)
            verify(exactly = 1) { client.listDirectory("Action") }
            verify(exactly = 0) { client.listDirectory("Action/@eaDir") }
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

            // Background scan populates Drama without rescanning Action.
            bgScope.advanceUntilIdle()
            verify(exactly = 1) { client.listDirectory("Action") }
            verify(exactly = 1) { client.listDirectory("Drama") }

            val searchResults = provider.search("arrival", ContentType.MOVIES).getOrThrow()
            assertEquals(listOf("Arrival"), searchResults.map { it.name })
        }

    @Test
    fun `resolvePlayableStream and getMovieDetail connect automatically when disconnected`() =
        runTest {
            val client = mockk<SmbClient>(relaxed = true)
            var connected = false
            coEvery { client.connect() } answers {
                connected = true
                Result.success(Unit)
            }
            every { client.isConnected() } answers { connected }
            every { client.listDirectory("") } returns listOf(entry("Demo.mkv"))

            val testDispatcher = StandardTestDispatcher(testScheduler)
            val bgScope = TestScope(testDispatcher)
            val provider = SmbMediaProvider(providerId = 5L, smbClient = client, scanScope = bgScope, ioDispatcher = testDispatcher)
            val expectedId = "smb_file_${"Demo.mkv".hashCode()}"

            val detail = provider.getMovieDetail(expectedId).getOrThrow()
            assertEquals("Demo", detail.name)

            val stream = provider.resolvePlayableStream(expectedId, ContentType.MOVIES).getOrThrow()
            assertEquals("smb://5/Demo.mkv", stream.uri)
            assertTrue(provider.isConnected())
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
        verify(exactly = 1) { client.disconnect() }
        verify(exactly = 1) { client.connectBlocking() }

        val notFound = SMBApiException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        every { client.openRandomAccess("Movies/missing.mkv") } throws notFound
        assertThrows(SMBApiException::class.java) { provider.openRandomAccess("Movies/missing.mkv") }
        // Still only 1 disconnect/reconnect from the earlier transient failure.
        verify(exactly = 1) { client.disconnect() }
        verify(exactly = 1) { client.connectBlocking() }
    }
}
