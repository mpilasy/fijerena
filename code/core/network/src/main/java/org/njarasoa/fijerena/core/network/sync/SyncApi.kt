package org.njarasoa.fijerena.core.network.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.njarasoa.fijerena.core.player.network.NetworkModule
import java.util.concurrent.TimeUnit

private const val SOCKET_PING_SECONDS = 30L

/** Overall deadline of one HTTP call; never the socket's, which stays open for as long as the app is in use. */
private const val CALL_TIMEOUT_SECONDS = 60L

/** The sync server failed a request; [status] is the HTTP status, 0 when it was never reached. */
class SyncApiException(
    val status: Int,
    message: String,
    cause: Throwable? = null,
    /** True when the server confirmed this device was revoked, distinct from an unknown token or proxy 401. */
    val revoked: Boolean = false,
) : Exception(message, cause) {
    companion object {
        /** Not an HTTP status: the server answered, but isn't a compatible Fijerena sync server. */
        const val INCOMPATIBLE = -1
    }
}

/**
 * HTTP and WebSocket client of the sync server (protocol 1 — see `code/server/README.md`). Stateless:
 * the caller passes the server URL and device token.
 */
class SyncApi(
    private val client: OkHttpClient = NetworkModule.okHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()

    suspend fun info(serverUrl: String): SyncWire.Info = call(serverUrl, "GET", "/info")

    suspend fun createAccount(
        serverUrl: String,
        deviceName: String,
        setupSecret: String?,
    ): SyncWire.DeviceCredentials =
        call(
            serverUrl,
            "POST",
            "/accounts",
            body = """{"deviceName":${json.encodeToString(deviceName)}}""",
            headers = setupSecret?.let { mapOf("X-Setup-Secret" to it) }.orEmpty(),
        )

    suspend fun createPairing(
        serverUrl: String,
        token: String,
    ): SyncWire.Pairing = call(serverUrl, "POST", "/pairings", token = token, body = "{}")

    /**
     * Makes a move code on the new server for one device of a group that moves (the sync server
     * move plan, step 3). A move code has no time limit and works one time. [token] is a device
     * token of the new account.
     */
    suspend fun createMoveCode(
        serverUrl: String,
        token: String,
    ): SyncWire.Pairing = call(serverUrl, "POST", "/pairings", token = token, body = """{"purpose":"move"}""")

    /**
     * Deletes the whole account of [token] on [serverUrl] (Purge Old Server). The server answers
     * 409, as a [SyncApiException], while a device other than the caller is not revoked.
     */
    suspend fun deleteAccount(
        serverUrl: String,
        token: String,
    ): SyncWire.AccountDeleted = call(serverUrl, "DELETE", "/account", token = token)

    suspend fun pair(
        serverUrl: String,
        code: String,
        deviceName: String,
    ): SyncWire.DeviceCredentials =
        call(
            serverUrl,
            "POST",
            "/pair",
            body = """{"code":${json.encodeToString(code)},"deviceName":${json.encodeToString(deviceName)}}""",
        )

    suspend fun push(
        serverUrl: String,
        token: String,
        records: List<SyncWire.Record>,
    ): SyncWire.PushResponse = call(serverUrl, "POST", "/changes", token = token, body = json.encodeToString(SyncWire.PushRequest(records)))

    /** A page of records after [since]; `resync` set when [since] is too old to continue from. */
    suspend fun pull(
        serverUrl: String,
        token: String,
        since: Long,
        limit: Int = 500,
    ): SyncWire.PullResponse = call(serverUrl, "GET", "/changes?since=$since&limit=$limit", token = token, acceptGone = true)

    suspend fun devices(
        serverUrl: String,
        token: String,
    ): List<SyncWire.Device> = call<SyncWire.Devices>(serverUrl, "GET", "/devices", token = token).devices

    suspend fun revoke(
        serverUrl: String,
        token: String,
        deviceId: String,
    ): Unit = call<SyncWire.Revoked>(serverUrl, "DELETE", "/devices/$deviceId", token = token).let { }

    /** A handoff for this (unlinked) device to be given an account through — see `code/server/src/handoff.ts`. */
    suspend fun openHandoff(serverUrl: String): SyncWire.HandoffOpened = call(serverUrl, "POST", "/handoffs", body = "{}")

    suspend fun collectHandoff(
        serverUrl: String,
        handoffId: String,
    ): SyncWire.HandoffCollected = call(serverUrl, "GET", "/handoffs/$handoffId")

    suspend fun fillHandoff(
        serverUrl: String,
        token: String,
        handoffId: String,
        sealed: String,
        senderKey: String,
    ): Unit =
        call<SyncWire.HandoffFilled>(
            serverUrl,
            "POST",
            "/handoffs/$handoffId",
            token = token,
            body = json.encodeToString(SyncWire.HandoffFill(sealed, senderKey)),
        ).let { }

    fun openSocket(
        serverUrl: String,
        token: String,
        listener: WebSocketListener,
    ): WebSocket {
        val url =
            serverUrl
                .trimEnd('/')
                .toHttpUrl()
                .newBuilder()
                .addPathSegment("ws")
                .build()
        return socketClient.newWebSocket(
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build(),
            listener,
        )
    }

    /**
     * Protocol-level pings: a socket that died without a close (Wi-Fi dropped, a NAT entry expired)
     * fails at a missed pong and reconnects. Without them, live updates stopped silently until the
     * app came to the foreground. See the rock solid stability resilience plan → F-26.
     */
    // internal, not private: SyncApiSocketTest checks the ping interval it is built with.
    internal val socketClient: OkHttpClient by lazy { client.newBuilder().pingInterval(SOCKET_PING_SECONDS, TimeUnit.SECONDS).build() }

    /**
     * The HTTP calls' client: an overall deadline on top of the per-read timeouts, so a server that
     * trickles bytes fails the pass (and is retried) instead of holding it for ever. See the next
     * level rock solid resilience plan → R-14.
     */
    // internal, not private: SyncApiSocketTest checks the socket client doesn't get it.
    internal val httpClient: OkHttpClient by lazy { client.newBuilder().callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS).build() }

    private suspend inline fun <reified T> call(
        serverUrl: String,
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        acceptGone: Boolean = false,
    ): T =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(serverUrl.trimEnd('/') + path)
                    .method(method, body?.toRequestBody(jsonType))
                    .apply {
                        token?.let { header("Authorization", "Bearer $it") }
                        headers.forEach { (name, value) -> header(name, value) }
                    }.build()
            // Named in every error, so a log entry says which server it was (a device can be paired
            // with any server).
            val server = request.url.let { url -> if (url.port == HttpUrl.defaultPort(url.scheme)) url.host else "${url.host}:${url.port}" }
            val response =
                try {
                    httpClient.newCall(request).execute()
                } catch (e: java.io.IOException) {
                    throw SyncApiException(0, "Sync server $server unreachable: ${e.message}", e)
                }
            response.use {
                val text = it.body.string()
                if (!it.isSuccessful && !(acceptGone && it.code == 410)) {
                    throw SyncApiException(
                        status = it.code,
                        message = "Sync server $server answered ${it.code}: $text",
                        revoked = it.code == 401 && SyncWire.isRevokedError(text),
                    )
                }
                // A captive portal or a proxy can answer 200 with an HTML page: the server was not
                // reached, so retry, never crash the pass. See the rock solid stability resilience
                // plan → F-23.
                try {
                    json.decodeFromString<T>(text)
                } catch (e: kotlinx.serialization.SerializationException) {
                    throw SyncApiException(
                        it.code,
                        "Unexpected response from the sync server $server (HTTP ${it.code}): ${text.take(120)}",
                        e,
                    )
                } catch (e: IllegalArgumentException) {
                    throw SyncApiException(
                        it.code,
                        "Unexpected response from the sync server $server (HTTP ${it.code}): ${text.take(120)}",
                        e,
                    )
                }
            }
        }
}
