package org.njarasoa.fijerena.core.player.network

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.config.NetworkType
import org.njarasoa.fijerena.core.player.source.FilmRequest
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class FfmpegRequestTailTest {
    @Test
    fun `a film request and its redirect end with the extra CRLF and the redirect Host has its port`() {
        val server = ServerSocket(0)
        val port = server.localPort
        val raw = mutableListOf<String>()
        val t =
            thread {
                repeat(2) { i ->
                    server.accept().use { s ->
                        val head = StringBuilder()
                        val input = s.getInputStream()
                        // Reads the head and the stray CRLF that follows it, with a short wait for it.
                        s.soTimeout = 300
                        try {
                            while (true) head.append(input.read().also { if (it < 0) throw java.io.EOFException() }.toChar())
                        } catch (_: Exception) {
                        }
                        raw += head.toString()
                        val reply =
                            if (i == 0) {
                                "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:$port/two\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            } else {
                                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
                            }
                        ByteArrayOutputStream().also { it.write(reply.toByteArray()) }.writeTo(s.getOutputStream())
                    }
                }
            }
        val client = NetworkModule.filmClientFor(NetworkType.WIFI)
        client.newCall(FilmRequest.of(Request.Builder().url("http://127.0.0.1:$port/one").build())).execute().use { r ->
            assertEquals(200, r.code)
            r.body.string()
        }
        t.join(5000)
        server.close()
        assertEquals(2, raw.size)
        raw.forEach {
            assertTrue(
                "head ends with an extra CRLF: ${it.takeLast(12).replace("\r", "\\r").replace("\n", "\\n")}",
                it.endsWith("\r\n\r\n\r\n"),
            )
        }
        assertTrue(raw[1].contains("Host: 127.0.0.1:$port\r\n\r\n"))
    }
}
