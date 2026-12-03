package org.njarasoa.fijerena.core.network.xtream

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamUrlMaskTest {
    @Test
    fun `hides the password in a film path`() {
        assertEquals("http://h:80/movie/bob/••••/12.mkv", StreamUrlMask.of("http://h:80/movie/bob/secret/12.mkv"))
    }

    @Test
    fun `hides the password in a live and a series path`() {
        assertEquals("http://h/live/bob/••••/5.ts", StreamUrlMask.of("http://h/live/bob/secret/5.ts"))
        assertEquals("http://h/series/bob/••••/7.mkv", StreamUrlMask.of("http://h/series/bob/secret/7.mkv"))
    }

    @Test
    fun `hides a password query value`() {
        assertEquals(
            "http://h/get.php?username=bob&password=••••&type=m3u",
            StreamUrlMask.of("http://h/get.php?username=bob&password=secret&type=m3u"),
        )
    }

    @Test
    fun `leaves an address with no login unchanged`() {
        assertEquals("http://h/stream/x.m3u8", StreamUrlMask.of("http://h/stream/x.m3u8"))
    }
}
