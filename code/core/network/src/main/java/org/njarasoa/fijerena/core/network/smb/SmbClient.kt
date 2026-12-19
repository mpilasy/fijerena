package org.njarasoa.fijerena.core.network.smb

import android.util.Log
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.Closeable
import java.io.FileNotFoundException
import java.util.EnumSet
import com.hierynomus.smbj.share.File as SmbFile

/** Random-access read handle over an SMB file, used by Media3 for playback and seeking. */
interface SmbRandomAccessFile : Closeable {
    val length: Long

    /** The file's last-write time in milliseconds, or 0 when the server does not tell. One extra round trip, so read it only when needed. */
    val lastModifiedMs: Long get() = 0L

    /**
     * Reads up to [length] bytes from [fileOffset] into [buffer] starting at [bufferOffset].
     * Returns the number of bytes read, or `-1` at end of file.
     */
    fun read(
        buffer: ByteArray,
        bufferOffset: Int,
        length: Int,
        fileOffset: Long,
    ): Int
}

class SmbClient(
    private val host: String,
    private val shareName: String,
    private val domain: String = DEFAULT_SMB_DOMAIN,
    private val username: String? = null,
    private val password: String? = null,
    basePath: String = "",
) {
    private val TAG = "SmbClient"
    private val normalizedBasePath =
        basePath
            .trim()
            .split('/', '\\')
            .filter { it.isNotEmpty() }
            .joinToString("\\")

    // A monitor apart from `this`, held only for short field reads, writes and swaps, never across
    // blocking socket I/O: a disconnect() on Main (leaving the SMB screen while it connects) would
    // else wait out the 30-60 s handshake, an ANR.
    private val lock = Any()

    @Volatile private var generation = 0L

    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null

    /** Blocking SMB2/3 handshake; call it from a background I/O thread. Closes the previous connection on success. */
    fun connectBlocking(): Result<Unit> {
        val myGeneration = synchronized(lock) { ++generation }
        var newClient: SMBClient? = null
        var newConnection: Connection? = null
        var newSession: Session? = null
        var newShare: DiskShare? = null
        val result =
            try {
                // The slow handshake runs outside the lock, on local objects only, so nothing here
                // can block a concurrent disconnect().
                newClient = SMBClient()
                newConnection = newClient.connect(host)
                val authContext =
                    if (!username.isNullOrEmpty()) {
                        AuthenticationContext(username, (password ?: "").toCharArray(), domain)
                    } else {
                        AuthenticationContext.anonymous()
                    }
                newSession = newConnection.authenticate(authContext)
                newShare = newSession.connectShare(shareName) as DiskShare
                if (normalizedBasePath.isNotEmpty() && !newShare.folderExists(normalizedBasePath)) {
                    throw FileNotFoundException("Folder not found in share $shareName: ${normalizedBasePath.replace('\\', '/')}")
                }

                // Only the publish is under the lock: a field swap, no I/O. If disconnect() (or a
                // newer connect()) ran during the handshake, this generation is stale: discard what
                // was built, not bring back a connection the caller already closed.
                var prevShare: DiskShare? = null
                var prevSession: Session? = null
                var prevConnection: Connection? = null
                var prevClient: SMBClient? = null
                val superseded =
                    synchronized(lock) {
                        if (generation != myGeneration) {
                            true
                        } else {
                            prevShare = share
                            prevSession = session
                            prevConnection = connection
                            prevClient = client
                            client = newClient
                            connection = newConnection
                            session = newSession
                            share = newShare
                            false
                        }
                    }
                if (superseded) {
                    closeQuietly(newShare, newSession, newConnection, newClient)
                    Result.failure(IllegalStateException("Connection superseded by a concurrent disconnect()"))
                } else {
                    closeQuietly(prevShare, prevSession, prevConnection, prevClient)
                    Result.success(Unit)
                }
            } catch (e: Exception) {
                // cancellation-ok: blocking I/O helper (non-suspend)
                closeQuietly(newShare, newSession, newConnection, newClient)
                Result.failure(e)
            }
        return result
    }

    /**
     * Closes the connection. With [onlyIfGeneration], it does nothing when the connection was
     * replaced since that generation, so a late caller cannot close a newer, healthy connection.
     */
    fun disconnect(onlyIfGeneration: Long? = null) {
        var oldShare: DiskShare? = null
        var oldSession: Session? = null
        var oldConnection: Connection? = null
        var oldClient: SMBClient? = null
        synchronized(lock) {
            if (onlyIfGeneration == null || generation == onlyIfGeneration) {
                generation++
                oldShare = share
                oldSession = session
                oldConnection = connection
                oldClient = client
                share = null
                session = null
                connection = null
                client = null
            }
        }
        // Nothing was taken when the generation did not match: the four are null and this does nothing.
        closeQuietly(oldShare, oldSession, oldConnection, oldClient)
    }

    private fun closeQuietly(
        share: DiskShare?,
        session: Session?,
        connection: Connection?,
        client: SMBClient?,
    ) {
        try {
            share?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close share", e)
        }
        try {
            session?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close session", e)
        }
        try {
            connection?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close connection", e)
        }
        try {
            client?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close client", e)
        }
    }

    // A dead transport counts as not connected, so the next ensure call reconnects.
    fun isConnected(): Boolean = synchronized(lock) { share != null && connection?.isConnected == true }

    fun connectionGeneration(): Long = generation

    fun listDirectory(path: String): List<FileIdBothDirectoryInformation> {
        // Copy the reference out from under the lock, as connect()/disconnect() do: a slow host
        // would else block a concurrent disconnect() on this lock.
        val diskShare = synchronized(lock) { share } ?: throw IllegalStateException("Not connected")
        return diskShare.list(resolveSharePath(path)).filter {
            it.fileName != "." && it.fileName != ".."
        }
    }

    /** Opens a random-access read handle over [path] and queries its exact byte length. */
    fun openRandomAccess(path: String): SmbRandomAccessFile {
        val file = openReadOnlyFile(path)
        val fileLength =
            try {
                file.length
            } catch (e: Exception) {
                // cancellation-ok: non-suspend blocking I/O
                try {
                    file.close()
                } catch (_: Exception) {
                    // cancellation-ok: non-suspend cleanup
                }
                throw e
            }
        return SmbjRandomAccessFile(file, fileLength)
    }

    internal fun resolveSharePath(relativePath: String): String {
        val rel =
            relativePath
                .split('/', '\\')
                .filter { it.isNotEmpty() }
                .joinToString("\\")
        return when {
            normalizedBasePath.isEmpty() -> rel
            rel.isEmpty() -> normalizedBasePath
            else -> "$normalizedBasePath\\$rel"
        }
    }

    private fun openReadOnlyFile(path: String): SmbFile {
        val diskShare = synchronized(lock) { share } ?: throw IllegalStateException("Not connected")
        return diskShare.openFile(
            resolveSharePath(path),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
    }

    companion object {
        const val FILE_ATTRIBUTE_DIRECTORY = 0x10L
        const val FILE_ATTRIBUTE_REPARSE_POINT = 0x400L

        /** Checks directory status directly from the listing attributes without another network call. */
        fun isDirectoryEntry(entry: FileIdBothDirectoryInformation): Boolean = entry.fileAttributes and FILE_ATTRIBUTE_DIRECTORY != 0L

        /** Checks whether an entry is a symlink or junction so recursive scans do not loop. */
        fun isReparsePoint(entry: FileIdBothDirectoryInformation): Boolean = entry.fileAttributes and FILE_ATTRIBUTE_REPARSE_POINT != 0L
    }
}

private class SmbjRandomAccessFile(
    private val file: SmbFile,
    override val length: Long,
) : SmbRandomAccessFile {
    override val lastModifiedMs: Long by lazy {
        try {
            file.fileInformation.basicInformation.lastWriteTime
                .toEpochMillis()
        } catch (e: Exception) {
            // cancellation-ok: blocking I/O (non-suspend); an unknown time only weakens the cache key
            0L
        }
    }

    override fun read(
        buffer: ByteArray,
        bufferOffset: Int,
        length: Int,
        fileOffset: Long,
    ): Int = file.read(buffer, fileOffset, bufferOffset, length)

    // Never throws: smbj raises a runtime exception when the share or transport is dead, and Media3
    // retries only on IOException from close.
    override fun close() {
        try {
            file.close()
        } catch (e: Exception) {
            // cancellation-ok: non-suspend cleanup
            Log.w("SmbClient", "Failed to close SMB file handle", e)
        }
    }
}
