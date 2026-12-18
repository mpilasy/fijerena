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
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.source.CustomSchemeDataSources
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder

/** Builds and parses internal `smb://<providerId>/<encodedPath>` playback URIs. */
object SmbUri {
    const val SCHEME = "smb"
    private const val PREFIX = "$SCHEME://"
    private const val UTF_8 = "UTF-8"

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
                            try {
                                rawPath
                                    .split('/')
                                    .filter { it.isNotEmpty() }
                                    .map { decodeSegment(it) }
                            } catch (_: IllegalArgumentException) {
                                emptyList() // malformed percent escape
                            }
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

    // URLEncoder writes a space as "+" and a literal "+" as "%2B", so only the space needs a fix.
    private fun encodeSegment(segment: String): String = URLEncoder.encode(segment, UTF_8).replace("+", "%20")

    // URLDecoder turns a literal "+" into a space. Our encoder writes "%2B", so keep a bare "+" as "+".
    private fun decodeSegment(segment: String): String = URLDecoder.decode(segment.replace("+", "%2B"), UTF_8)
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
            } catch (e: SMBApiException) {
                if (e.status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND || e.status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND) {
                    throw FileNotFoundException("SMB file not found: ${target.relativePath}").apply { initCause(e) }
                }
                throw IOException("Failed to open SMB file: ${target.relativePath}", e)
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
    ): Int =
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
                if (bufferOffset >= bufferLimit) {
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
                    // The length came from the server at open(), so an empty read means the file shrank.
                    if (fetched <= 0) {
                        throw EOFException("SMB file ended at offset $nextNetworkOffset, $bytesRemaining bytes missing")
                    }
                    bufferOffset = 0
                    bufferLimit = fetched
                    nextNetworkOffset += fetched
                }
                val maxCopy = minOf(length.toLong(), (bufferLimit - bufferOffset).toLong(), bytesRemaining).toInt()
                System.arraycopy(cache, bufferOffset, buffer, offset, maxCopy)
                bufferOffset += maxCopy
                bytesRemaining -= maxCopy
                bytesTransferred(maxCopy)
                maxCopy
            }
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
        if (activeFile != null) {
            closeQuietly(activeFile)
        }
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    // A failed close must not fail the player: Media3 retries only on IOException from close.
    private fun closeQuietly(handle: SmbRandomAccessFile) {
        try {
            handle.close()
        } catch (_: Exception) {
            // cancellation-ok: non-suspend cleanup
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
