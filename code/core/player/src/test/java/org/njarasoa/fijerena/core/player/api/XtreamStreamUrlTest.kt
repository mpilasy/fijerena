package org.njarasoa.fijerena.core.player.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamStreamUrlTest {
    @Test
    fun `reads the username of each stream kind`() {
        assertEquals("main", XtreamStreamUrl.username("http://h:80/live/main/pw/12.m3u8"))
        assertEquals("main", XtreamStreamUrl.username("http://h/movie/main/pw/12.mkv"))
        assertEquals("main", XtreamStreamUrl.username("http://h/series/main/pw/99.mp4"))
        assertEquals("main", XtreamStreamUrl.username("http://h/timeshift/main/pw/60/2026-10-05:20-00/12.ts"))
    }

    @Test
    fun `decodes an encoded username`() {
        assertEquals("alice+2", XtreamStreamUrl.username("http://h/movie/alice%2B2/test/12.mkv"))
    }

    @Test
    fun `swaps the login and keeps the rest`() {
        assertEquals(
            "http://h:8080/movie/two/p%26w/12.mkv?x=1",
            XtreamStreamUrl.withLogin("http://h:8080/movie/main/pw/12.mkv?x=1", "two", "p&w"),
        )
    }

    @Test
    fun `the same stream on another login is the same stream`() {
        assertTrue(XtreamStreamUrl.sameStream("http://h/movie/main/pw/12.mkv", "http://h/movie/two/x/12.mkv"))
        assertFalse(XtreamStreamUrl.sameStream("http://h/movie/main/pw/12.mkv", "http://h/movie/main/pw/13.mkv"))
        assertTrue(XtreamStreamUrl.sameStream("https://j/Videos/a", "https://j/Videos/a"))
        assertFalse(XtreamStreamUrl.sameStream("https://j/Videos/a", "https://j/Videos/b"))
    }

    @Test
    fun `a URL without a login has none to read or swap`() {
        assertNull(XtreamStreamUrl.username("https://jellyfin.test/Videos/abc/stream?static=true"))
        assertNull(XtreamStreamUrl.withLogin("https://jellyfin.test/Videos/abc/stream", "two", "pw"))
    }

    @Test
    fun `a live channel as HLS and as MPEG-TS is the same stream`() {
        assertTrue(XtreamStreamUrl.sameStream("http://h/live/u/p/12.m3u8", "http://h/live/u/p/12.ts"))
        assertTrue(XtreamStreamUrl.sameStream("http://h/live/main/pw/12.m3u8", "http://h/live/two/pw2/12.ts"))
        assertFalse(XtreamStreamUrl.sameStream("http://h/live/u/p/12.m3u8", "http://h/live/u/p/13.ts"))
    }

    @Test
    fun `a catch-up path becomes the timeshift_php query form`() {
        assertEquals(
            "http://h:8080/streaming/timeshift.php?username=u&password=p&stream=1562986&start=2026-11-30:20-00&duration=120",
            XtreamStreamUrl.timeshiftPhpFor("http://h:8080/timeshift/u/p/120/2026-11-30:20-00/1562986.m3u8"),
        )
        // A "+" or "&" in the login stays itself in the query: decoded from the path, encoded again.
        assertEquals(
            "http://h/streaming/timeshift.php?username=a%2Bb&password=x%26y&stream=7&start=2026-11-30:20-00&duration=30",
            XtreamStreamUrl.timeshiftPhpFor("http://h/timeshift/a+b/x%26y/30/2026-11-30:20-00/7.ts"),
        )
    }

    @Test
    fun `only a catch-up path has a timeshift_php form`() {
        assertNull(XtreamStreamUrl.timeshiftPhpFor("http://h/live/u/p/12.m3u8"))
        assertNull(XtreamStreamUrl.timeshiftPhpFor("http://h/streaming/timeshift.php?username=u&password=p&stream=7&start=x&duration=30"))
    }
}
