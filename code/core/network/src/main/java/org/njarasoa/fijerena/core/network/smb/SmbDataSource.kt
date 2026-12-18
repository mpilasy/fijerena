package org.njarasoa.fijerena.core.network.smb

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.source.CustomSchemeDataSources
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Builds and parses internal `smb://<providerId>/<encodedPath>` playback URIs. */
object SmbUri {
    const val SCHEME = "smb"
    private const val PREFIX = "$SCHEME://"
    private const val HEX_DIGITS = "0123456789ABCDEF"

    data class Target(
        val providerId: Long,
        val relativePath: String,
    )

    fun build(
        providerId: Long,
        relativePath: String,
    ): String {
        val segments =
            relativePath
                .trimStart('/', '\\')
                .split('/', '\\')
                .filter { it.isNotEmpty() }
        val encodedPath = segments.joinToString("/") { encodeSegment(it) }
        return "$PREFIX$providerId/$encodedPath"
    }

    fun parse(uriString: String): Target? {
        val parsed =
            if (!uriString.startsWith(PREFIX, ignoreCase = true)) {
                null
            } else {
                val remainder = uriString.substring(PREFIX.length).substringBefore('?').substringBefore('#')
                val slashIdx = remainder.indexOf('/')
                if (slashIdx <= 0 || slashIdx == remainder.lastIndex) {
                    null
                } else {
                    val providerId = remainder.substring(0, slashIdx).toLongOrNull()
                    val rawPath = remainder.substring(slashIdx + 1)
                    if (providerId == null || rawPath.isEmpty()) {
                        null
                    } else {
                        val decodedSegments =
                            rawPath
                                .split('/')
                                .filter { it.isNotEmpty() }
                                .map { decodeSegment(it) }
                        if (decodedSegments.isEmpty()) {
                            null
                        } else {
                            Target(providerId = providerId, relativePath = decodedSegments.joinToString("/"))
                        }
                    }
                }
            }
        return parsed
    }

    private fun encodeSegment(segment: String): String {
        val bytes = segment.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (rawByte in bytes) {
            val code = rawByte.toInt() and 0xFF
            val isUnreserved =
                code in 'A'.code..'Z'.code ||
                    code in 'a'.code..'z'.code ||
                    code in '0'.code..'9'.code ||
                    code == '-'.code ||
                    code == '.'.code ||
                    code == '_'.code ||
                    code == '~'.code
            if (isUnreserved) {
                out.append(code.toChar())
            } else {
                out.append('%')
                out.append(HEX_DIGITS[code ushr 4])
                out.append(HEX_DIGITS[code and 0x0F])
            }
        }
        return out.toString()
    }

    private fun decodeSegment(segment: String): String {
        val out = ByteArrayOutputStream(segment.length)
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch == '%' && i + 2 < segment.length) {
                val hi = Character.digit(segment[i + 1], 16)
                val lo = Character.digit(segment[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                } else {
                    out.write(ch.code)
                    i++
                }
            } else {
                out.write(ch.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

/**
 * Media3 [DataSource] reading `smb://<providerId>/<encodedPath>` streams with exact file length,
 * random-access offset seeking, and read-ahead buffering for smooth high-bitrate LAN playback.
 */
@OptIn(UnstableApi::class)
class SmbDataSource(
    private val openFile: (providerId: Long, relativePath: String) -> SmbRandomAccessFile,
    private val readAheadBytes: Int = DEFAULT_READ_AHEAD_BYTES,
) : BaseDataSource(true) {
    private var openedUri: Uri? = null
    private var file: SmbRandomAccessFile? = null
    private var bytesRemaining: Long = 0L
    private var nextNetworkOffset: Long = 0L
    private var readBuffer: ByteArray? = null
    private var bufferOffset: Int = 0
    private var bufferLimit: Int = 0
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val target =
            SmbUri.parse(uri.toString())
                ?: throw DataSourceException(
                    IOException("Invalid SMB URI: $uri"),
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                )
        openedUri = uri
        transferInitializing(dataSpec)

        val handle =
            try {
                openFile(target.providerId, target.relativePath)
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                // cancellation-ok: blocking Media3 DataSource.open on loader thread
                throw IOException("Failed to open SMB file: ${target.relativePath}", e)
            }

        val fileLength = handle.length
        if (dataSpec.position > fileLength) {
            closeQuietly(handle)
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        val available = fileLength - dataSpec.position
        val remaining =
            if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                minOf(dataSpec.length, available)
            } else {
                available
            }

        file = handle
        bytesRemaining = remaining
        nextNetworkOffset = dataSpec.position
        bufferOffset = 0
        bufferLimit = 0
        val bufferSize = minOf(readAheadBytes.toLong(), remaining).toInt()
        readBuffer = if (bufferSize > 0) ByteArray(bufferSize) else null
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val bytesRead =
            when {
                length == 0 -> {
                    0
                }

                bytesRemaining == 0L -> {
                    C.RESULT_END_OF_INPUT
                }

                else -> {
                    val activeFile = file ?: throw IOException("SMB file is not open")
                    val cache = readBuffer ?: throw IOException("SMB read buffer unavailable")
                    val hasData =
                        if (bufferOffset < bufferLimit) {
                            true
                        } else {
                            val toFetch = minOf(cache.size.toLong(), bytesRemaining).toInt()
                            val fetched =
                                try {
                                    activeFile.read(cache, 0, toFetch, nextNetworkOffset)
                                } catch (e: IOException) {
                                    throw e
                                } catch (e: Exception) {
                                    // cancellation-ok: blocking Media3 DataSource.read on loader thread
                                    throw IOException("Failed to read SMB file at offset $nextNetworkOffset", e)
                                }
                            if (fetched <= 0) {
                                false
                            } else {
                                bufferOffset = 0
                                bufferLimit = fetched
                                nextNetworkOffset += fetched
                                true
                            }
                        }
                    if (!hasData) {
                        C.RESULT_END_OF_INPUT
                    } else {
                        val bufferedAvailable = bufferLimit - bufferOffset
                        val maxCopy = minOf(length.toLong(), bufferedAvailable.toLong(), bytesRemaining).toInt()
                        System.arraycopy(cache, bufferOffset, buffer, offset, maxCopy)
                        bufferOffset += maxCopy
                        bytesRemaining -= maxCopy
                        bytesTransferred(maxCopy)
                        maxCopy
                    }
                }
            }
        return bytesRead
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        openedUri = null
        readBuffer = null
        bufferOffset = 0
        bufferLimit = 0
        bytesRemaining = 0L
        val activeFile = file
        file = null
        try {
            activeFile?.close()
        } finally {
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun closeQuietly(handle: SmbRandomAccessFile) {
        try {
            handle.close()
        } catch (_: Exception) {
            // cancellation-ok: cleanup on open error
        }
    }

    companion object {
        const val DEFAULT_READ_AHEAD_BYTES = 512 * 1024
    }
}

/** Installs `smb://` support into [CustomSchemeDataSources] at application startup. */
@OptIn(UnstableApi::class)
object SmbDataSourceFactory : CustomSchemeDataSources {
    @Volatile
    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        CustomSchemeDataSources.installed = this
    }

    override fun createDataSource(scheme: String): DataSource? =
        if (scheme == SmbUri.SCHEME) {
            SmbDataSource(openFile = ::openRandomAccess)
        } else {
            null
        }

    private fun openRandomAccess(
        providerId: Long,
        relativePath: String,
    ): SmbRandomAccessFile {
        val provider =
            resolveSmbProvider(providerId)
                ?: throw IOException("SMB provider $providerId not found")
        return provider.openRandomAccess(relativePath)
    }

    private fun resolveSmbProvider(providerId: Long): SmbMediaProvider? {
        val cached = MediaProviderFactory.getCached(providerId) as? SmbMediaProvider
        val resolved =
            if (cached != null) {
                cached
            } else {
                val context = appContext
                if (context == null) {
                    null
                } else {
                    val repo = ProviderRepository(context)
                    val entity = runBlocking(Dispatchers.IO) { repo.getProviderById(providerId) }
                    if (entity == null || entity.type != "SMB") {
                        null
                    } else {
                        val password = repo.getPassword(providerId).orEmpty()
                        MediaProviderFactory.create(entity, context, password) as? SmbMediaProvider
                    }
                }
            }
        return resolved
    }
}
