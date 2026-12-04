package org.njarasoa.fijerena.core.player.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveStreamFormatTest {
    @Test
    fun `a live HLS address falls back to the same stream as MPEG-TS`() {
        assertEquals("http://h:80/live/u/p/12.ts", LiveStreamFormat.tsFallbackFor("http://h:80/live/u/p/12.m3u8"))
        assertEquals("http://h/live/u/p%2Fw/12.ts?token=1", LiveStreamFormat.tsFallbackFor("http://h/live/u/p%2Fw/12.M3U8?token=1"))
    }

    @Test
    fun `no fallback for other addresses`() {
        assertNull(LiveStreamFormat.tsFallbackFor("http://h/live/u/p/12.ts"))
        assertNull(LiveStreamFormat.tsFallbackFor("http://h/timeshift/u/p/60/2026-10-05:20-00/12.m3u8"))
        assertNull(LiveStreamFormat.tsFallbackFor("http://h/movie/u/p/12.mkv"))
        assertNull(LiveStreamFormat.tsFallbackFor("https://cdn.example.com/channel/index.m3u8"))
    }

    @Test
    fun `an Auto source builds MPEG-TS`() {
        val service = XtreamApiService(baseUrl = "http://h:80", username = "u", password = "p", streamOutputFormat = LiveStreamFormat.AUTO)
        assertEquals("http://h:80/live/u/p/12.ts", service.buildStreamUrl(12))
    }
}
