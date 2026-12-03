package org.njarasoa.fijerena.core.player.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpsRedirectTest {
    @After
    fun reset() = HttpsRedirect.resetForTest()

    @Test
    fun `an HTTPS request redirected to a host on port 80 follows over HTTPS`() {
        val up =
            HttpsRedirect.upgraded(
                "https://panel.example/series/a/b/1.mkv".toHttpUrl(),
                "http://edge.example/series/a/b/1.mkv?t=1".toHttpUrl(),
            )
        assertEquals("https://edge.example/series/a/b/1.mkv?t=1", up.toString())
    }

    @Test
    fun `an HTTP request keeps its redirect`() {
        assertNull(HttpsRedirect.upgraded("http://panel.example/x".toHttpUrl(), "http://edge.example/x".toHttpUrl()))
    }

    @Test
    fun `a redirect to an IP address stays as it is`() {
        assertNull(HttpsRedirect.upgraded("https://panel.example/x".toHttpUrl(), "http://203.0.113.7/x".toHttpUrl()))
        assertNull(HttpsRedirect.upgraded("https://panel.example/x".toHttpUrl(), "http://[2001:db8::1]/x".toHttpUrl()))
    }

    @Test
    fun `a redirect to another port stays as it is`() {
        assertNull(HttpsRedirect.upgraded("https://panel.example/x".toHttpUrl(), "http://edge.example:8080/x".toHttpUrl()))
    }

    @Test
    fun `a host that failed over HTTPS stays on HTTP for a while`() {
        HttpsRedirect.markFailed("edge.example", now = 1_000L)
        val request = "https://panel.example/x".toHttpUrl()
        val location = "http://edge.example/x".toHttpUrl()
        assertNull(HttpsRedirect.upgraded(request, location, now = 2_000L))
        assertEquals("https://edge.example/x", HttpsRedirect.upgraded(request, location, now = 1_000L + 11 * 60 * 1000L).toString())
    }
}
