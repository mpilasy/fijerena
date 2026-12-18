package org.njarasoa.fijerena.core.player.source

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Registry for custom URI schemes (such as `smb://`) that Media3's [DefaultDataSource] does not
 * handle natively. `core:network` installs an implementation at app startup so `core:player` stays
 * independent of `core:network`.
 */
@OptIn(UnstableApi::class)
interface CustomSchemeDataSources {
    /** Returns a new [DataSource] for lowercase [scheme], or null if [scheme] is not handled. */
    fun createDataSource(scheme: String): DataSource?

    companion object {
        @Volatile
        var installed: CustomSchemeDataSources? = null
    }
}

/**
 * Dispatches each [open] call by URI scheme to [CustomSchemeDataSources.installed] first, falling
 * back to [defaultSource] for `http(s)://`, `file://`, `content://`, and other built-in schemes.
 * A scheme that nothing handles (for example `smb://` when no handler is installed) fails with an
 * [IOException] that names it, not with an HTTP error from [defaultSource].
 * Covers both main media streams and sidecar subtitle URIs loaded through the same factory.
 */
@OptIn(UnstableApi::class)
internal class SchemeDispatchDataSource(
    private val defaultSource: DataSource,
    private val defaultTransferListener: TransferListener? = null,
    private val customProvider: () -> CustomSchemeDataSources? = { CustomSchemeDataSources.installed },
) : DataSource {
    // Schemes that only a custom handler can open. Anything else goes to the default source as before.
    private val customOnlySchemes = setOf("smb")
    private val transferListeners = mutableListOf<TransferListener>()
    private var activeSource: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        defaultSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val custom = scheme?.let { customProvider()?.createDataSource(it) }
        val chosen =
            if (custom != null) {
                defaultTransferListener?.let { custom.addTransferListener(it) }
                for (listener in transferListeners) {
                    if (listener !== defaultTransferListener) {
                        custom.addTransferListener(listener)
                    }
                }
                custom
            } else {
                if (scheme != null && scheme in customOnlySchemes) {
                    throw IOException("The $scheme:// scheme is not supported")
                }
                defaultSource
            }
        activeSource = chosen
        return chosen.open(dataSpec)
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = activeSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = activeSource?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = activeSource
        activeSource = null
        source?.close()
    }
}
