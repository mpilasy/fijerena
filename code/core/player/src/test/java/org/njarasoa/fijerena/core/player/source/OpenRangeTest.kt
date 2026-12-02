package org.njarasoa.fijerena.core.player.source

import io.mockk.mockk
import okhttp3.Call
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenRangeTest {
    private val url = "http://panel.example/movie/u/p/1.mp4"

    @Test
    fun `a request from the start with no range asks for an open range from byte 0`() {
        val request = Request.Builder().url(url).build()

        assertEquals("bytes=0-", OpenRange.of(request).header("Range"))
    }

    @Test
    fun `a range that Media3 set stays as it is`() {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Range", "bytes=4735192-")
                .build()

        assertEquals(listOf("bytes=4735192-"), OpenRange.of(request).headers("Range"))
    }

    @Test
    fun `the call factory sends every request with a range`() {
        val sent = mutableListOf<Request>()
        val delegate =
            Call.Factory { request ->
                sent += request
                mockk(relaxed = true)
            }

        OpenRange.calls(delegate).newCall(Request.Builder().url(url).build())

        assertEquals("bytes=0-", sent.single().header("Range"))
    }
}
