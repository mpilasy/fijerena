package org.njarasoa.fijerena.core.network.chapters

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.njarasoa.fijerena.core.network.smb.SmbRandomAccessFile
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** [RandomAccessBytes] over an open SMB file handle. The handle's own connection is used; nothing else is opened. */
class SmbRandomAccessBytes(
    private val handle: SmbRandomAccessFile,
) : RandomAccessBytes {
    override val size: Long get() = handle.length

    override fun read(
        offset: Long,
        length: Int,
    ): ByteArray {
        val buffer = ByteArray(length)
        var filled = 0
        while (filled < length) {
            // A server can answer with less than asked, so read until full or the end of the file.
            val n = handle.read(buffer, filled, length - filled, offset + filled)
            if (n <= 0) break
            filled += n
        }
        return if (filled == length) buffer else buffer.copyOf(filled)
    }
}

/** [RandomAccessBytes] over a file descriptor, with positional reads that do not move a shared file position. */
class DescriptorRandomAccessBytes(
    private val descriptor: ParcelFileDescriptor,
) : RandomAccessBytes {
    private val channel: FileChannel = FileInputStream(descriptor.fileDescriptor).channel

    override val size: Long =
        descriptor.statSize.takeIf { it >= 0 } ?: channel.size()

    override fun read(
        offset: Long,
        length: Int,
    ): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer, offset + buffer.position())
            if (n <= 0) break
        }
        return buffer.array().copyOf(buffer.position())
    }

    fun close() {
        try {
            channel.close()
        } catch (_: Exception) {
            // cancellation-ok: blocking cleanup (non-suspend)
        }
        try {
            descriptor.close()
        } catch (_: Exception) {
            // cancellation-ok: blocking cleanup (non-suspend)
        }
    }
}

/** Opens a Local video file (a `content://` document URI) for a chapter read. */
object LocalChapterSource {
    /** Returns null when the file cannot be opened. Never throws. */
    fun open(
        context: Context,
        uri: Uri,
    ): ChapterSource? {
        var descriptor: ParcelFileDescriptor? = null
        return try {
            var name: String? = null
            var modified = 0L
            context.contentResolver
                .query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0)
                        if (!cursor.isNull(1)) modified = cursor.getLong(1)
                    }
                }
            descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            val opened = descriptor
            if (opened == null) {
                null
            } else {
                val bytes = DescriptorRandomAccessBytes(opened)
                ChapterSource(bytes, modified, name) { bytes.close() }
            }
        } catch (e: Exception) {
            // cancellation-ok: blocking I/O (non-suspend); an unreadable file means no chapters
            try {
                descriptor?.close()
            } catch (_: Exception) {
                // cancellation-ok: blocking cleanup (non-suspend)
            }
            null
        }
    }
}
