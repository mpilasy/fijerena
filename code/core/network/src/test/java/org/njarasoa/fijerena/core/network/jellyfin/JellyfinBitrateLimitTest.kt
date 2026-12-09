package org.njarasoa.fijerena.core.network.jellyfin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.config.NetworkType
import java.net.InetSocketAddress
import java.util.Collections

/** The bitrate limit sent to Jellyfin fits the measured line, so a slow line gets a transcode. */
class JellyfinBitrateLimitTest {
    private val mbps = 1_000_000L

    @Test
    fun `the limit is 70 percent of the line, between 1_5 and 140 Mbps`() {
        assertEquals(14 * mbps, jellyfinBitrateLimit(20 * mbps))
        assertEquals(JELLYFIN_MIN_BITRATE, jellyfinBitrateLimit(1 * mbps))
        assertEquals(JELLYFIN_MAX_BITRATE, jellyfinBitrateLimit(500 * mbps))
        assertEquals(JELLYFIN_MAX_BITRATE, jellyfinBitrateLimit(null))
    }

    @Test
    fun `a sample's speed is its bits over its time`() {
        assertEquals(20 * mbps, BitrateSample(bytes = 2_500_000, elapsedMs = 1_000).bitsPerSecond)
    }

    private class FakeLine {
        val reads = mutableListOf<Int>()
        var answer: (Int) -> BitrateSample? = { size -> BitrateSample(size.toLong(), size / 2_500L) } // 20 Mbps
        var type = NetworkType.WIFI
        var now = 0L

        fun estimator() = JellyfinBitrateEstimator({ size, _ -> answer(size).also { reads += size } }, { type }, { now })
    }

    @Test
    fun `a fast first read is followed by a larger read that sets the limit`() {
        val line = FakeLine()
        line.answer =
            { size -> if (size == JellyfinBitrateEstimator.FIRST_BYTES) BitrateSample(500_000, 400) else BitrateSample(2_500_000, 1_000) }
        assertEquals(14 * mbps, runBlocking { line.estimator().limit() })
        assertEquals(listOf(JellyfinBitrateEstimator.FIRST_BYTES, JellyfinBitrateEstimator.SECOND_BYTES), line.reads)
    }

    @Test
    fun `a fast line gets a third read, as a short read is slower than the line`() {
        val line = FakeLine()
        line.answer = { size ->
            when (size) {
                JellyfinBitrateEstimator.THIRD_BYTES -> BitrateSample(25_000_000, 1_000)

                // 200 Mbps
                else -> BitrateSample(size.toLong(), size / 12_500L) // 100 Mbps
            }
        }
        assertEquals(JELLYFIN_MAX_BITRATE, runBlocking { line.estimator().limit() })
        assertEquals(3, line.reads.size)
    }

    @Test
    fun `mobile data gets no third read`() {
        val line = FakeLine()
        line.type = NetworkType.CELLULAR
        assertEquals(14 * mbps, runBlocking { line.estimator().limit() })
        assertEquals(2, line.reads.size)
    }

    @Test
    fun `a slow first read sets the limit alone`() {
        val line = FakeLine()
        line.answer = { BitrateSample(250_000, 2_000) } // 1 Mbps, cut at the deadline
        assertEquals(JELLYFIN_MIN_BITRATE, runBlocking { line.estimator().limit() })
        assertEquals(listOf(JellyfinBitrateEstimator.FIRST_BYTES), line.reads)
    }

    @Test
    fun `the limit is kept for 10 minutes on the same network`() {
        val line = FakeLine()
        val estimator = line.estimator()
        runBlocking { estimator.limit() }
        line.now = JellyfinBitrateEstimator.CACHE_MS - 1
        runBlocking { estimator.limit() }
        assertEquals(2, line.reads.size)

        line.now = JellyfinBitrateEstimator.CACHE_MS
        runBlocking { estimator.limit() }
        assertEquals(4, line.reads.size)
    }

    @Test
    fun `another network type tests again`() {
        val line = FakeLine()
        val estimator = line.estimator()
        runBlocking { estimator.limit() }
        line.type = NetworkType.CELLULAR
        line.answer = { BitrateSample(500_000, 2_000) } // 2 Mbps
        assertEquals(JELLYFIN_MIN_BITRATE, runBlocking { estimator.limit() })
        assertEquals(3, line.reads.size)
    }

    @Test
    fun `a failed test sends 140 Mbps and is not kept`() {
        val line = FakeLine()
        line.answer = { null }
        val estimator = line.estimator()
        assertEquals(JELLYFIN_MAX_BITRATE, runBlocking { estimator.limit() })
        runBlocking { estimator.limit() }
        assertEquals(2, line.reads.size)
    }
}

/** The speed test and PlaybackInfo calls, against a local socket. */
class JellyfinBitrateCallsTest {
    private val requests = Collections.synchronizedList(mutableListOf<Pair<String, String>>())

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/Playback/BitrateTest") { exchange ->
                requests += exchange.requestURI.toString() to ""
                val size =
                    exchange.requestURI.query
                        .substringAfter("Size=")
                        .toInt()
                exchange.sendResponseHeaders(200, size.toLong())
                exchange.responseBody.use { it.write(ByteArray(size)) }
            }
            createContext("/Items") { exchange ->
                requests += exchange.requestURI.path to exchange.requestBody.readBytes().decodeToString()
                val body = """{"MediaSources":[],"PlaySessionId":"p"}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }
    private val api = JellyfinApiService("http://127.0.0.1:${server.address.port}", "device").apply { restoreSession("token", "user") }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `the speed test reads the asked size`() {
        val sample = runBlocking { api.bitrateTest(100_000, 5_000) }
        assertEquals(100_000L, sample?.bytes)
        assertTrue(requests.single().first.endsWith("/Playback/BitrateTest?Size=100000"))
    }

    @Test
    fun `a failed speed test gives no sample`() {
        server.removeContext("/Playback/BitrateTest")
        assertNull(runBlocking { api.bitrateTest(100_000, 5_000) })
    }

    @Test
    fun `PlaybackInfo sends the limit in the request and the device profile`() {
        runBlocking { api.getPlaybackInfo("item", "user", maxBitrate = 14_000_000) }
        val body = requests.single { it.first == "/Items/item/PlaybackInfo" }.second
        assertTrue(body, body.contains("\"MaxStreamingBitrate\":14000000"))
        assertTrue(body, body.contains("\"MaxStaticBitrate\":14000000"))
        assertEquals(2, Regex("\"MaxStreamingBitrate\":14000000").findAll(body).count())
    }
}
