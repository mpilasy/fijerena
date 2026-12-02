package org.njarasoa.fijerena.core.network.jellyfin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.Collections

/**
 * A session that live sync sent goes to the server with the device id that the server gave its
 * token to, so the server sees one device. A sign-in of this device sends this device's own id.
 * Against a local socket that keeps each request's path and Authorization header.
 */
class JellyfinSharedSessionHeaderTest {
    private val requests = Collections.synchronizedList(mutableListOf<Pair<String, String>>())

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                requests += exchange.requestURI.path to exchange.requestHeaders.getFirst("Authorization").orEmpty()
                // A refusal: enough for the header, and a sign-in stops there.
                exchange.sendResponseHeaders(401, -1)
                exchange.close()
            }
            start()
        }
    private val api = JellyfinApiService("http://127.0.0.1:${server.address.port}", "this-device-id")

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun header(path: String) = requests.last { it.first == path }.second

    @Test
    fun `a synced session sends the original device id with its token`() {
        api.restoreSession("shared-token", "00000000000000000000000000000a01", sessionDeviceId = "phone-device-id")
        runBlocking { api.postCapabilities() }

        val header = header("/Sessions/Capabilities/Full")
        assertTrue(header, header.contains("DeviceId=\"phone-device-id\""))
        assertTrue(header, header.contains("Token=\"shared-token\""))
    }

    @Test
    fun `this device's own session sends its own device id`() {
        api.restoreSession("own-token", "00000000000000000000000000000a01")
        runBlocking { api.postCapabilities() }

        assertTrue(header("/Sessions/Capabilities/Full").contains("DeviceId=\"this-device-id\""))
    }

    @Test
    fun `a sign-in after a synced session sends this device's own id`() {
        api.restoreSession("shared-token", "00000000000000000000000000000a01", sessionDeviceId = "phone-device-id")
        api.disconnect()
        val result = runBlocking { api.authenticate("user", "pass") }

        assertTrue(result.exceptionOrNull() is JellyfinLoginRejectedException)
        val header = header("/Users/AuthenticateByName")
        assertTrue(header, header.contains("DeviceId=\"this-device-id\""))
        assertEquals(false, header.contains("Token="))
    }
}
