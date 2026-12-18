package org.njarasoa.fijerena.core.network.smb

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException

class SmbDataSourceTest {
    private class FakeSmbFile(
        private val data: ByteArray,
    ) : SmbRandomAccessFile {
        val readOffsets = mutableListOf<Pair<Long, Int>>()
        var closed = false
            private set

        // Most bytes one read returns; smaller than the request gives a short read.
        var maxPerRead = Int.MAX_VALUE
        var readFailure: Exception? = null
        var closeFailure: Exception? = null

        override val length: Long = data.size.toLong()

        override fun read(
            buffer: ByteArray,
            bufferOffset: Int,
            length: Int,
            fileOffset: Long,
        ): Int {
            readOffsets += fileOffset to length
            readFailure?.let { throw it }
            val result =
                if (fileOffset >= data.size) {
                    -1
                } else {
                    val count = minOf(length, data.size - fileOffset.toInt(), maxPerRead)
                    System.arraycopy(data, fileOffset.toInt(), buffer, bufferOffset, count)
                    count
                }
            return result
        }

        override fun close() {
            closed = true
            closeFailure?.let { throw it }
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

    @Test
    fun `SmbUri round-trips names with plus, hash, percent, question mark, space and unicode per segment`() {
        for (name in listOf("a+b.mkv", "100% #1 ?.mkv", "  spaced  name .mkv", "日本語 +é.mkv", "%2B literal.mkv", "a%zz.mkv")) {
            val original = "Dir +1/$name"
            val built = SmbUri.build(providerId = 5L, relativePath = original)
            assertEquals(original, SmbUri.parse(built)?.relativePath)
            assertTrue(built, !built.removePrefix("smb://").any { it == '+' || it == ' ' || it == '#' || it == '?' })
        }
        assertEquals("smb://5/a%2Bb%20c.mkv", SmbUri.build(5L, "a+b c.mkv"))
    }

    @Test
    fun `SmbUri keeps a bare plus and decodes percent escapes`() {
        assertEquals("a+b", SmbUri.parse("smb://5/a+b")?.relativePath)
        assertEquals("a b/c+d", SmbUri.parse("smb://5/a%20b/c%2Bd")?.relativePath)
    }

    @Test
    fun `SmbUri rejects a malformed percent escape`() {
        assertNull(SmbUri.parse("smb://5/bad%zzname.mkv"))
    }

    @Test
    fun `second open on the same instance drops the old read-ahead buffer`() {
        val payload = ByteArray(100) { it.toByte() }
        val fakeFile = FakeSmbFile(payload)
        val source = SmbDataSource(openFile = { _, _ -> fakeFile }, readAheadBytes = 64)
        val uri = mockUri(SmbUri.build(1L, "v.mkv"))

        source.open(DataSpec.Builder().setUri(uri).build())
        assertEquals(1, source.read(ByteArray(1), 0, 1)) // leaves buffered bytes 1..63

        source.open(
            DataSpec
                .Builder()
                .setUri(uri)
                .setPosition(80L)
                .build(),
        )
        val out = ByteArray(4)
        assertEquals(4, source.read(out, 0, 4))
        assertArrayEquals(payload.copyOfRange(80, 84), out)
    }

    @Test
    fun `short reads from the file are handled`() {
        val payload = ByteArray(100) { it.toByte() }
        val fakeFile = FakeSmbFile(payload).also { it.maxPerRead = 7 }
        val source = SmbDataSource(openFile = { _, _ -> fakeFile }, readAheadBytes = 32)
        source.open(DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "v.mkv"))).build())

        val out = ByteArray(100)
        var offset = 0
        while (offset < out.size) {
            val n = source.read(out, offset, out.size - offset)
            assertTrue(n > 0)
            offset += n
        }
        assertArrayEquals(payload, out)
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
    }

    @Test
    fun `close does not throw when the handle fails to close`() {
        val fakeFile = FakeSmbFile(ByteArray(8)).also { it.closeFailure = IllegalStateException("share closed") }
        val listener = mockk<TransferListener>(relaxed = true)
        val source = SmbDataSource(openFile = { _, _ -> fakeFile })
        source.addTransferListener(listener)
        val spec = DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "v.mkv"))).build()
        source.open(spec)

        source.close()

        assertTrue(fakeFile.closed)
        verify(exactly = 1) { listener.onTransferEnd(source, spec, true) }
    }

    @Test
    fun `read failing with a runtime exception is wrapped as IOException`() {
        val cause = IllegalStateException("transport dead")
        val fakeFile = FakeSmbFile(ByteArray(8)).also { it.readFailure = cause }
        val source = SmbDataSource(openFile = { _, _ -> fakeFile })
        source.open(DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "v.mkv"))).build())

        val thrown = assertThrows(IOException::class.java) { source.read(ByteArray(4), 0, 4) }
        assertSame(cause, thrown.cause)
    }

    @Test
    fun `file ending before the announced length throws EOFException`() {
        // The handle announces 50 bytes, then returns -1 at offset 20.
        val fakeFile =
            object : SmbRandomAccessFile {
                override val length = 50L

                override fun read(
                    buffer: ByteArray,
                    bufferOffset: Int,
                    length: Int,
                    fileOffset: Long,
                ): Int = if (fileOffset >= 20L) -1 else minOf(length, 20 - fileOffset.toInt())

                override fun close() = Unit
            }
        val source = SmbDataSource(openFile = { _, _ -> fakeFile }, readAheadBytes = 16)
        source.open(DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "v.mkv"))).build())

        val out = ByteArray(50)
        var offset = 0
        assertThrows(EOFException::class.java) {
            while (offset < out.size) {
                offset += source.read(out, offset, out.size - offset)
            }
        }
        assertEquals(20, offset)
    }

    @Test
    fun `open maps a not-found status to FileNotFoundException`() {
        val notFound = SMBApiException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        val source = SmbDataSource(openFile = { _, _ -> throw notFound })

        assertThrows(FileNotFoundException::class.java) {
            source.open(DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "gone.mkv"))).build())
        }
    }

    @Test
    fun `open keeps other server statuses as plain IOException`() {
        val denied = SMBApiException(NtStatus.STATUS_ACCESS_DENIED.value, SMB2MessageCommandCode.SMB2_CREATE, null)
        val source = SmbDataSource(openFile = { _, _ -> throw denied })

        val thrown =
            assertThrows(IOException::class.java) {
                source.open(DataSpec.Builder().setUri(mockUri(SmbUri.build(1L, "locked.mkv"))).build())
            }
        assertTrue(thrown !is FileNotFoundException)
    }
}
