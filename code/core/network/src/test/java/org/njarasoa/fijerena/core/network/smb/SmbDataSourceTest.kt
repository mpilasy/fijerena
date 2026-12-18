package org.njarasoa.fijerena.core.network.smb

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbDataSourceTest {
    private class FakeSmbFile(
        private val data: ByteArray,
    ) : SmbRandomAccessFile {
        val readOffsets = mutableListOf<Pair<Long, Int>>()
        var closed = false
            private set

        override val length: Long = data.size.toLong()

        override fun read(
            buffer: ByteArray,
            bufferOffset: Int,
            length: Int,
            fileOffset: Long,
        ): Int {
            readOffsets += fileOffset to length
            val result =
                if (fileOffset >= data.size) {
                    -1
                } else {
                    val count = minOf(length, data.size - fileOffset.toInt())
                    System.arraycopy(data, fileOffset.toInt(), buffer, bufferOffset, count)
                    count
                }
            return result
        }

        override fun close() {
            closed = true
        }
    }

    private fun mockUri(text: String): Uri {
        val uri = mockk<Uri>(relaxed = true)
        every { uri.toString() } returns text
        return uri
    }

    @Test
    fun `SmbUri round-trips spaces, special characters, and unicode paths`() {
        val original = "Movies & Shows/Amélie [1080p+HDR] #1 (100%).mkv"
        val built = SmbUri.build(providerId = 42L, relativePath = original)
        assertEquals(
            "smb://42/Movies%20%26%20Shows/Am%C3%A9lie%20%5B1080p%2BHDR%5D%20%231%20%28100%25%29.mkv",
            built,
        )
        assertEquals(SmbUri.Target(42L, original), SmbUri.parse(built))
    }

    @Test
    fun `SmbUri rejects invalid URIs`() {
        assertNull(SmbUri.parse("http://42/movie.mkv"))
        assertNull(SmbUri.parse("smb://notanumber/movie.mkv"))
        assertNull(SmbUri.parse("smb://42/"))
        assertNull(SmbUri.parse("smb://42"))
    }

    @Test
    fun `open returns exact length and read-ahead batches small reads`() {
        val payload = ByteArray(100) { it.toByte() }
        val fakeFile = FakeSmbFile(payload)
        val listener = mockk<TransferListener>(relaxed = true)
        val source =
            SmbDataSource(
                openFile = { providerId, path ->
                    assertEquals(7L, providerId)
                    assertEquals("Films/Demo Movie.mkv", path)
                    fakeFile
                },
                readAheadBytes = 32,
            )
        source.addTransferListener(listener)

        val uri = mockUri(SmbUri.build(7L, "Films/Demo Movie.mkv"))
        val spec = DataSpec.Builder().setUri(uri).build()

        assertEquals(100L, source.open(spec))
        assertEquals(0, source.read(ByteArray(10), 0, 0))

        val out = ByteArray(100)
        var offset = 0
        while (offset < out.size) {
            val n = source.read(out, offset, 10)
            assertTrue(n > 0)
            offset += n
        }
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(4), 0, 4))
        assertArrayEquals(payload, out)
        // 100 bytes with 32-byte read-ahead = 4 SMB reads (32, 32, 32, 4), not 10 reads of 10 bytes.
        assertEquals(listOf(0L to 32, 32L to 32, 64L to 32, 96L to 4), fakeFile.readOffsets)

        source.close()
        assertTrue(fakeFile.closed)
        verify(exactly = 1) { listener.onTransferInitializing(source, spec, true) }
        verify(exactly = 1) { listener.onTransferStart(source, spec, true) }
        verify(exactly = 1) { listener.onTransferEnd(source, spec, true) }
    }

    @Test
    fun `seeking to offset reads directly at requested position and honours bounded length`() {
        val payload = ByteArray(200) { (it * 3).toByte() }
        val fakeFile = FakeSmbFile(payload)
        val source = SmbDataSource(openFile = { _, _ -> fakeFile }, readAheadBytes = 64)

        val uri = mockUri(SmbUri.build(3L, "video.mp4"))
        val spec =
            DataSpec
                .Builder()
                .setUri(uri)
                .setPosition(150L)
                .setLength(25L)
                .build()

        assertEquals(25L, source.open(spec))
        val out = ByteArray(25)
        assertEquals(25, source.read(out, 0, 25))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(8), 0, 8))
        assertArrayEquals(payload.copyOfRange(150, 175), out)
        // Never reads from byte 0; clamps SMB fetch to the 25-byte requested range.
        assertEquals(listOf(150L to 25), fakeFile.readOffsets)

        source.close()
        assertTrue(fakeFile.closed)
    }

    @Test
    fun `open past end of file throws out of range and closes handle`() {
        val fakeFile = FakeSmbFile(ByteArray(16))
        val source = SmbDataSource(openFile = { _, _ -> fakeFile })

        val uri = mockUri(SmbUri.build(1L, "short.mkv"))
        val spec =
            DataSpec
                .Builder()
                .setUri(uri)
                .setPosition(32L)
                .build()

        val thrown = assertThrows(DataSourceException::class.java) { source.open(spec) }
        assertEquals(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, thrown.reason)
        assertTrue(fakeFile.closed)
    }
}
