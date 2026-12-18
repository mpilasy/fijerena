package org.njarasoa.fijerena.core.player.source

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class SchemeDispatchDataSourceTest {
    private class RecordingDataSource(
        private val label: String,
        private val events: MutableList<String>,
        private val payload: ByteArray = byteArrayOf(1, 2, 3),
    ) : DataSource {
        val listeners = mutableListOf<TransferListener>()
        private var pos = 0

        override fun addTransferListener(transferListener: TransferListener) {
            listeners.add(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            events += "$label:open"
            pos = 0
            return payload.size.toLong()
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            val count =
                if (pos >= payload.size) {
                    C.RESULT_END_OF_INPUT
                } else {
                    val n = minOf(length, payload.size - pos)
                    System.arraycopy(payload, pos, buffer, offset, n)
                    pos += n
                    n
                }
            return count
        }

        override fun getUri(): Uri? = null

        override fun close() {
            events += "$label:close"
        }
    }

    @Test
    fun `smb URI dispatches to custom handler and forwards transfer listeners`() {
        val events = mutableListOf<String>()
        val defaultSource = RecordingDataSource("default", events)
        val smbSource = RecordingDataSource("smb", events, byteArrayOf(9, 8))
        val initialListener = mockk<TransferListener>(relaxed = true)
        val addedListener = mockk<TransferListener>(relaxed = true)
        val registry =
            object : CustomSchemeDataSources {
                override fun createDataSource(scheme: String): DataSource? = if (scheme == "smb") smbSource else null
            }

        val dispatcher =
            SchemeDispatchDataSource(
                defaultSource = defaultSource,
                defaultTransferListener = initialListener,
                customProvider = { registry },
            )
        dispatcher.addTransferListener(addedListener)

        val uri = mockk<Uri>(relaxed = true)
        every { uri.scheme } returns "SMB"
        assertEquals(2L, dispatcher.open(DataSpec(uri)))

        val out = ByteArray(2)
        assertEquals(2, dispatcher.read(out, 0, 2))
        assertEquals(9.toByte(), out[0])
        assertEquals(8.toByte(), out[1])
        dispatcher.close()

        assertEquals(listOf("smb:open", "smb:close"), events)
        assertEquals(listOf(initialListener, addedListener), smbSource.listeners)
    }

    @Test
    fun `non-custom scheme falls back to default data source`() {
        val events = mutableListOf<String>()
        val defaultSource = RecordingDataSource("default", events)
        val registry =
            object : CustomSchemeDataSources {
                override fun createDataSource(scheme: String): DataSource? = null
            }

        val dispatcher =
            SchemeDispatchDataSource(
                defaultSource = defaultSource,
                customProvider = { registry },
            )

        val uri = mockk<Uri>(relaxed = true)
        every { uri.scheme } returns "https"
        assertEquals(3L, dispatcher.open(DataSpec(uri)))
        dispatcher.close()

        assertEquals(listOf("default:open", "default:close"), events)
    }

    @Test
    fun `file and content URIs fall through to the default data source`() {
        for (scheme in listOf("file", "content")) {
            val events = mutableListOf<String>()
            val dispatcher =
                SchemeDispatchDataSource(
                    defaultSource = RecordingDataSource("default", events),
                    customProvider = { null },
                )
            val uri = mockk<Uri>(relaxed = true)
            every { uri.scheme } returns scheme
            assertEquals(3L, dispatcher.open(DataSpec(uri)))
            dispatcher.close()

            assertEquals(listOf("default:open", "default:close"), events)
        }
    }

    @Test
    fun `smb URI without an installed handler fails with a not supported error`() {
        val events = mutableListOf<String>()
        val dispatcher =
            SchemeDispatchDataSource(
                defaultSource = RecordingDataSource("default", events),
                customProvider = { null },
            )
        val uri = mockk<Uri>(relaxed = true)
        every { uri.scheme } returns "smb"

        try {
            dispatcher.open(DataSpec(uri))
            fail("Expected an IOException")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("not supported"))
        }
        assertTrue(events.isEmpty())
    }
}
