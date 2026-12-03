package org.njarasoa.fijerena.core.network.xtream

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamUrlMaskTest {
    @Test
    fun `hides the login in a film path`() {
        assertEquals("http://h:80/movie/•••/•••/12.mkv", StreamUrlMask.of("http://h:80/movie/bob/secret/12.mkv"))
    }

    @Test
    fun `hides the login in a live and a series path`() {
        assertEquals("http://h/live/•••/•••/5.ts", StreamUrlMask.of("http://h/live/bob/secret/5.ts"))
        assertEquals("http://h/series/•••/•••/7.mkv", StreamUrlMask.of("http://h/series/bob/secret/7.mkv"))
    }

    @Test
    fun `hides a login query value`() {
        assertEquals(
            "http://h/get.php?username=•••&password=•••&type=m3u",
            StreamUrlMask.of("http://h/get.php?username=bob&password=secret&type=m3u"),
        )
    }

    @Test
    fun `leaves an address with no login unchanged`() {
        assertEquals("http://h/stream/x.m3u8", StreamUrlMask.of("http://h/stream/x.m3u8"))
    }
}
