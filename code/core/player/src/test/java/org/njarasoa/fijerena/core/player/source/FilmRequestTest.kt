package org.njarasoa.fijerena.core.player.source

import io.mockk.mockk
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class FilmRequestTest {
    private val url = "http://panel.example/movie/u/p/1.mp4"

    @Test
    fun `a request from the start with no range asks for an open range from byte 0`() {
        val request = Request.Builder().url(url).build()

        assertEquals("bytes=0-", FilmRequest.of(request).header("Range"))
    }

    @Test
    fun `a range that Media3 set stays as it is`() {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Range", "bytes=4735192-")
                .build()

        assertEquals(listOf("bytes=4735192-"), FilmRequest.of(request).headers("Range"))
    }

    @Test
    fun `the call factory sends every request with a range`() {
        val sent = mutableListOf<Request>()
        val delegate =
            Call.Factory { request ->
                sent += request
                mockk(relaxed = true)
            }

        FilmRequest.calls(delegate).newCall(Request.Builder().url(url).build())

        assertEquals("bytes=0-", sent.single().header("Range"))
    }

    @Test
    fun `the film request is for plain HTTP on mobile data only`() {
        assertEquals(true, FilmRequest.appliesTo("http://panel.example/movie/u/p/1.mkv", cellular = true))
        assertEquals(false, FilmRequest.appliesTo("http://panel.example/movie/u/p/1.mkv", cellular = false))
        assertEquals(false, FilmRequest.appliesTo("https://panel.example/Videos/1/stream.mkv", cellular = true))
    }

    @Test
    fun `a film asks as FFmpeg does`() {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept-Encoding", "identity")
                .header("Connection", "Keep-Alive")
                .build()

        val sent = FilmRequest.of(request)

        assertEquals("*/*", sent.header("Accept"))
        assertEquals(listOf("close"), sent.headers("Connection"))
        assertEquals(null, sent.header("Accept-Encoding"))
    }

    @Test
    fun `OkHttp sends the FFmpeg headers on the wire and adds no gzip`() {
        ServerSocket(0).use { server ->
            var head = ""
            val serving =
                thread {
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        head = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.joinToString("\n")
                        socket.getOutputStream().write(
                            "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes 0-0/1\r\nContent-Length: 1\r\n\r\nx".toByteArray(),
                        )
                    }
                }
            // As Media3's OkHttpDataSource builds it from byte 0.
            val request =
                Request
                    .Builder()
                    .url("http://127.0.0.1:${server.localPort}/movie/u/p/1.mp4")
                    .header("User-Agent", "Fijerena/1 (Android)")
                    .header("Icy-MetaData", "1")
                    .header("Accept-Encoding", "identity")
                    .build()

            FilmRequest
                .calls(OkHttpClient())
                .newCall(request)
                .execute()
                .use { assertEquals(206, it.code) }
            serving.join()

            // Product X's request, as captured from the real app on 2026-12-02 (Host is OkHttp's, last).
            assertEquals(
                listOf(
                    "User-Agent: VLC/3.0.20 LibVLC/3.0.20",
                    "Accept: */*",
                    "Range: bytes=0-",
                    "Connection: close",
                    "Icy-MetaData: 1",
                    "Host: 127.0.0.1:${server.localPort}",
                ),
                head.lines().drop(1),
            )
        }
    }
}
