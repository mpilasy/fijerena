package org.njarasoa.fijerena.core.player.network

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress

class StreamProbeTest {
    private lateinit var server: HttpServer

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/start") { exchange ->
            exchange.responseHeaders.add("Location", "/film.mp4")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/film.mp4") { exchange ->
            val body = ByteArray(2 * 1024 * 1024)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    @Test
    fun `four ways report a speed for a stream behind a redirect`() {
        val lines = mutableListOf<String>()
        val url = "http://127.0.0.1:${server.address.port}/start"
        runBlocking { StreamProbe.run(cellular = false, url = url, maxMs = 1_000, pauseMs = 10) { lines += it } }
        assertEquals(4, lines.size)
        assertTrue(lines.toString(), lines.all { "Mbps" in it })
        assertFalse(lines.toString(), lines.any { "failed" in it })
        assertFalse("no address in a line", lines.any { "127.0.0.1" in it })
    }
}
