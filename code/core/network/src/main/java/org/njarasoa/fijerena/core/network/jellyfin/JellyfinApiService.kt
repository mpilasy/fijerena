package org.njarasoa.fijerena.core.network.jellyfin

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.timeout
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.njarasoa.fijerena.core.player.device.DeviceCapabilities
import org.njarasoa.fijerena.core.player.device.DeviceDetector
import org.njarasoa.fijerena.core.player.diagnostics.recordFailedCalls

class JellyfinApiService(
    private val serverUrl: String,
    private val deviceId: String,
) {
    private var accessToken: String? = null
    private var userId: String? = null
    private var serverId: String? = null

    // The device id that the server gave [accessToken] to, when that is another device: a Quick
    // Connect session that live sync sent. Jellyfin keeps a session on the device id of its sign-in,
    // so this device sends that id with the shared token. Null: this device's own [deviceId].
    private var sessionDeviceId: String? = null

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private val authHeader: String
        get() =
            buildString {
                append("MediaBrowser ")
                append("Client=\"Fijerena\", ")
                append("Device=\"Android\", ")
                append("DeviceId=\"${sessionDeviceId ?: deviceId}\", ")
                append("Version=\"${org.njarasoa.fijerena.core.player.network.CustomUserAgent.appVersion}\"")
                accessToken?.let { append(", Token=\"$it\"") }
            }

    private val client =
        HttpClient(OkHttp) {
            expectSuccess = true
            engine {
                preconfigured = org.njarasoa.fijerena.core.player.network.NetworkModule.okHttpClient
                config {
                    // Own Dispatcher and ConnectionPool, not the shared ones: ktor-client-okhttp
                    // 3.5.2 builds a fresh Dispatcher only when `preconfigured == null`, else the
                    // client shares NetworkModule.okHttpClient's, and a future close() would shut
                    // down the app-wide executor. See code/core/player/api/XtreamApiService.kt's engine
                    // block for the incident this caused there.
                    dispatcher(okhttp3.Dispatcher())
                    connectionPool(okhttp3.ConnectionPool(5, 5, java.util.concurrent.TimeUnit.MINUTES))
                }
            }
            install(ContentNegotiation) {
                json(json)
            }
            // An overall deadline per call: a server that trickles bytes never trips the per-read
            // timeout. The library listings opt out: a big recursive library takes long. See the
            // next level rock solid resilience plan → R-14.
            install(HttpTimeout) {
                requestTimeoutMillis = REQUEST_TIMEOUT_MS
            }
            recordFailedCalls()
        }.also { httpClient ->
            // Inject Authorization and X-Emby-Token on every request.
            httpClient.plugin(HttpSend).intercept { request ->
                val h = authHeader
                request.headers["Authorization"] = h
                accessToken?.let { request.headers["X-Emby-Token"] = it }
                execute(request)
            }
        }

    // DeviceProfile describing ExoPlayer + Jellyfin FFmpeg extension capabilities.
    // Jellyfin uses this to decide: direct play, direct stream, or transcode.
    // Built for each request: the decoders are read in the background at start, so a profile built
    // before that finished would stay without them.
    private fun deviceProfile(maxBitrate: Long): JsonObject = buildDeviceProfile(DeviceDetector.cached(), maxBitrate)

    fun getAccessToken(): String? = accessToken

    fun getUserId(): String? = userId

    /**
     * Restore a previously persisted session without re-authenticating. [sessionDeviceId]: the
     * device id of the device that signed in, for a session that live sync sent; null for this
     * device's own session.
     */
    fun restoreSession(
        token: String,
        userId: String,
        sessionDeviceId: String? = null,
    ) {
        accessToken = token
        this.userId = userId
        this.sessionDeviceId = sessionDeviceId
    }

    suspend fun authenticate(
        username: String,
        password: String,
    ): Result<JellyfinAuthResponse> {
        // A sign-in of this device always sends its own device id.
        sessionDeviceId = null
        return try {
            val response =
                client
                    .post("$serverUrl/Users/AuthenticateByName") {
                        contentType(ContentType.Application.Json)
                        setBody(
                            buildJsonObject {
                                put("Username", username)
                                put("Password", password)
                                put("Pw", password)
                            },
                        )
                    }.body<JellyfinAuthResponse>()
            accessToken = response.accessToken
            userId = response.user.id
            serverId = response.serverId
            postCapabilities()
            Result.success(response)
        } catch (e: io.ktor.client.plugins.ClientRequestException) {
            Log.e(TAG, "Auth client error: ${e.response.status}", e)
            when (e.response.status.value) {
                401 -> Result.failure(JellyfinLoginRejectedException("Invalid username or password", e))
                403 -> Result.failure(JellyfinLoginRejectedException("Access denied. Account may be disabled.", e))
                else -> Result.failure(Exception("Authentication failed (${e.response.status})", e))
            }
        } catch (e: io.ktor.client.plugins.ServerResponseException) {
            Log.e(TAG, "Auth server error: ${e.response.status}", e)
            if (e.response.status.value == 500 && password.isNotBlank()) {
                // AuthenticateByName endpoint is broken on this server — try the password
                // as a direct API key (user can generate one from Jellyfin Dashboard → API Keys)
                return authenticateWithApiKey(password)
            }
            val message =
                if (password.isBlank()) {
                    "Authentication failed: no password configured. Edit the provider to enter your password."
                } else {
                    "Server error (${e.response.status.value}). Check that the server URL is correct."
                }
            Result.failure(Exception(message, e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Auth failed", e)
            Result.failure(e)
        }
    }

    private suspend fun authenticateWithApiKey(apiKey: String): Result<JellyfinAuthResponse> =
        try {
            // Temporarily set the API key as the token so the interceptor includes it
            accessToken = apiKey
            val user = client.get("$serverUrl/Users/Me").body<JellyfinUser>()
            userId = user.id
            postCapabilities()
            // A synthetic auth response, so callers stay the same.
            Result.success(JellyfinAuthResponse(user = user, accessToken = apiKey))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            accessToken = null
            userId = null
            Log.e(TAG, "API key auth failed")
            Result.failure(Exception("Authentication failed. Check credentials or provide a Dashboard API key as the password.", e))
        }

    fun isAuthenticated(): Boolean = accessToken != null && userId != null

    /**
     * POST /Sessions/Capabilities/Full — tells Jellyfin this session is a capable
     * playback client. Called automatically after successful authentication.
     */
    suspend fun postCapabilities() {
        try {
            client.post("$serverUrl/Sessions/Capabilities/Full") {
                contentType(ContentType.Application.Json)
                setBody(JellyfinClientCapabilities())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post capabilities (non-fatal)", e)
        }
    }

    /**
     * POST /Items/{itemId}/PlaybackInfo with a DeviceProfile.
     *
     * Jellyfin responds with:
     * - [JellyfinPlaybackMediaSource.supportsDirectPlay] = true → stream file as-is
     * - [JellyfinPlaybackMediaSource.transcodingUrl] set → server will transcode to HLS
     * - [JellyfinPlaybackInfoResponse.playSessionId] → include in progress reports
     *
     * [maxBitrate]: what the line carries (see [JellyfinBitrateEstimator]); Jellyfin transcodes a file
     * above it.
     */
    suspend fun getPlaybackInfo(
        itemId: String,
        userId: String,
        startTimeTicks: Long = 0,
        subtitleStreamIndex: Int? = null,
        mediaSourceId: String? = null,
        maxBitrate: Long = JELLYFIN_MAX_BITRATE,
    ): Result<JellyfinPlaybackInfoResponse> =
        try {
            val request =
                JellyfinPlaybackInfoRequest(
                    userId = userId,
                    maxStreamingBitrate = maxBitrate,
                    startTimeTicks = startTimeTicks,
                    subtitleStreamIndex = subtitleStreamIndex,
                    mediaSourceId = mediaSourceId,
                    deviceProfile = deviceProfile(maxBitrate),
                )
            val response =
                client
                    .post("$serverUrl/Items/$itemId/PlaybackInfo") {
                        contentType(ContentType.Application.Json)
                        parameter("UserId", userId)
                        setBody(request)
                    }.body<JellyfinPlaybackInfoResponse>()
            Result.success(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PlaybackInfo request failed for $itemId", e)
            Result.failure(e)
        }

    /**
     * Reads [sizeBytes] of Jellyfin's speed test (`GET /Playback/BitrateTest`) for at most [deadlineMs].
     * At the deadline the bytes read until then are the sample. Null when the call failed or read nothing.
     */
    suspend fun bitrateTest(
        sizeBytes: Int,
        deadlineMs: Long,
    ): BitrateSample? {
        val startMs = System.nanoTime() / NANOS_PER_MS
        var read = 0L
        try {
            withTimeoutOrNull(deadlineMs) {
                client
                    .prepareGet("$serverUrl/Playback/BitrateTest") {
                        parameter("Size", sizeBytes)
                    }.execute { response ->
                        val channel = response.bodyAsChannel()
                        val buffer = ByteArray(TEST_BUFFER_BYTES)
                        while (true) {
                            val n = channel.readAvailable(buffer, 0, buffer.size)
                            if (n < 0) break
                            read += n
                        }
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Bitrate test failed: ${e.javaClass.simpleName}")
            return null
        }
        if (read == 0L) return null
        return BitrateSample(read, System.nanoTime() / NANOS_PER_MS - startMs)
    }

    suspend fun getLibraries(): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Users/$userId/Views")
                    .body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    suspend fun getItems(
        parentId: String? = null,
        includeItemTypes: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        ids: String? = null,
    ): Result<List<JellyfinItem>> =
        try {
            client
                .prepareGet("$serverUrl/Users/$userId/Items") {
                    parentId?.let { parameter("ParentId", it) }
                    includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                    ids?.let { parameter("Ids", it) }
                    parameter("SortBy", sortBy)
                    parameter("SortOrder", sortOrder)
                    parameter("Fields", "Overview,People,Genres,Studios,MediaSources,UserData,ParentId")
                    parameter("Recursive", true)
                    parameter("CollapseBoxSetItems", false)
                    timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
                }.execute { response ->
                    response.bodyAsChannel().toInputStream().use { stream ->
                        val result = json.decodeFromStream<JellyfinItemsResponse>(stream)
                        Result.success(result.items)
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * Streaming version of getItems. Individual [JellyfinItem] objects are passed to [onItem].
     * Jellyfin wraps items in an object {"Items": [...], "TotalRecordCount": X}.
     */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    suspend fun getItemsStreaming(
        parentId: String? = null,
        includeItemTypes: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        onItem: (JellyfinItem) -> Unit,
    ) {
        client
            .prepareGet("$serverUrl/Users/$userId/Items") {
                parentId?.let { parameter("ParentId", it) }
                includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                parameter("SortBy", sortBy)
                parameter("SortOrder", sortOrder)
                parameter("Fields", "Overview,People,Genres,Studios,MediaSources,UserData,ParentId")
                parameter("Recursive", true)
                parameter("CollapseBoxSetItems", false)
                timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
            }.execute { response ->
                response.bodyAsChannel().toInputStream().use { stream ->
                    // Decodes the whole object, then passes the items one by one, as the other
                    // sources do.
                    val result = json.decodeFromStream<JellyfinItemsResponse>(stream)
                    result.items.forEach { onItem(it) }
                }
            }
    }

    /**
     * One page of the items of [includeItemTypes] under [parentId] (all levels down), for the
     * catalogue sync. With [fields] null, only the ids come (no images, no extra fields): the pass
     * that finds removals. [minDateLastSaved] (ISO 8601) gives only the items changed since then;
     * [ids] (comma-separated) gives those items only. Never the user's state (`EnableUserData=false`,
     * the Jellyfin merge plan, JM-D8). Sorted by name, so the pages follow one order. Each film comes
     * on its own, never folded into its collection (`CollapseBoxSetItems=false`).
     */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    suspend fun getItemsPage(
        parentId: String?,
        includeItemTypes: String,
        startIndex: Int,
        limit: Int,
        fields: String?,
        minDateLastSaved: String? = null,
        ids: String? = null,
    ): Result<JellyfinItemsPage> =
        try {
            client
                .prepareGet("$serverUrl/Users/$userId/Items") {
                    parentId?.let { parameter("ParentId", it) }
                    parameter("IncludeItemTypes", includeItemTypes)
                    parameter("Recursive", true)
                    // Each film, not its collection: by default the server lists a collection (BoxSet) in
                    // place of the films in it.
                    parameter("CollapseBoxSetItems", false)
                    parameter("SortBy", "SortName")
                    parameter("SortOrder", "Ascending")
                    parameter("StartIndex", startIndex)
                    parameter("Limit", limit)
                    parameter("EnableUserData", false)
                    // A missing episode (one the server only knows of) has no file to play.
                    if (includeItemTypes == "Episode") parameter("IsMissing", false)
                    if (fields == null) {
                        parameter("EnableImages", false)
                    } else {
                        parameter("Fields", fields)
                        parameter("ImageTypeLimit", 1)
                    }
                    minDateLastSaved?.let { parameter("MinDateLastSaved", it) }
                    ids?.let { parameter("Ids", it) }
                }.execute { response ->
                    val serverDateMs = response.headers[HttpHeaders.Date]?.let(::httpDateMs)
                    response.bodyAsChannel().toInputStream().use { stream ->
                        val result = json.decodeFromStream<JellyfinItemsResponse>(stream)
                        Result.success(JellyfinItemsPage(result.items, result.totalRecordCount, serverDateMs))
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getSeasons(seriesId: String): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Shows/$seriesId/Seasons") {
                        parameter("UserId", userId)
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getEpisodes(
        seriesId: String,
        seasonId: String,
    ): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Shows/$seriesId/Episodes") {
                        parameter("SeasonId", seasonId)
                        parameter("UserId", userId)
                        parameter("Fields", "Overview,MediaSources,UserData")
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /** [withChapters]: also asks for the item's `Chapters` (the stream resolution does; the details pages do not). */
    suspend fun getItemById(
        itemId: String,
        withChapters: Boolean = false,
    ): Result<JellyfinItem> =
        try {
            val baseFields =
                "Overview,People,Genres,Studios,MediaSources,UserData,RemoteTrailers,ProviderIds," +
                    "OriginalTitle,ProductionLocations,Taglines"
            val fields = if (withChapters) "$baseFields,Chapters" else baseFields
            val response =
                client
                    .get("$serverUrl/Users/$userId/Items/$itemId") {
                        parameter("Fields", fields)
                    }.body<JellyfinItem>()
            Result.success(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * GET /MediaSegments/{itemId} (Jellyfin 10.10 and later): the intro, outro, recap and preview parts
     * of an item, as the server and its plugins found them. An older server answers 404, which is a
     * failure here; the caller treats any failure as "no segments".
     */
    suspend fun getMediaSegments(itemId: String): Result<List<JellyfinMediaSegment>> =
        try {
            val response =
                client
                    .get("$serverUrl/MediaSegments/$itemId")
                    .body<JellyfinMediaSegmentsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    suspend fun searchItems(
        query: String,
        includeItemTypes: String? = null,
        limit: Int = 50,
    ): Result<List<JellyfinItem>> =
        try {
            client
                .prepareGet("$serverUrl/Users/$userId/Items") {
                    parameter("SearchTerm", query)
                    includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                    parameter("Limit", limit)
                    parameter("Fields", "Overview,People,Genres,Studios,MediaSources,UserData")
                    parameter("Recursive", true)
                }.execute { response ->
                    response.bodyAsChannel().toInputStream().use { stream ->
                        val result = json.decodeFromStream<JellyfinItemsResponse>(stream)
                        Result.success(result.items)
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * Build a direct-play stream URL. Appends MediaSourceId when known.
     */
    fun buildStreamUrl(
        itemId: String,
        container: String? = null,
        mediaSourceId: String? = null,
    ): String {
        val ext = container?.let { ".$it" } ?: ""
        val sourceParam = mediaSourceId?.let { "&MediaSourceId=$it" } ?: ""
        return "$serverUrl/Videos/$itemId/stream$ext?Static=true&api_key=$accessToken$sourceParam"
    }

    fun buildImageUrl(
        itemId: String,
        imageType: String = "Primary",
        maxHeight: Int = 400,
    ): String = "$serverUrl/Items/$itemId/Images/$imageType?maxHeight=$maxHeight&api_key=$accessToken"

    suspend fun reportPlaybackProgress(
        itemId: String,
        positionTicks: Long,
        isPaused: Boolean,
        playSessionId: String? = null,
        mediaSourceId: String? = null,
        playMethod: String? = null,
    ) {
        try {
            client.post("$serverUrl/Sessions/Playing/Progress") {
                contentType(ContentType.Application.Json)
                setBody(
                    JellyfinPlaybackProgress(
                        itemId = itemId,
                        positionTicks = positionTicks,
                        isPaused = isPaused,
                        playSessionId = playSessionId,
                        mediaSourceId = mediaSourceId,
                        playMethod = playMethod,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("JellyfinApiService", "Failed to report playback progress", e)
        }
    }

    suspend fun reportPlaybackStart(
        itemId: String,
        playSessionId: String? = null,
        mediaSourceId: String? = null,
        playMethod: String? = null,
    ) {
        try {
            client.post("$serverUrl/Sessions/Playing") {
                contentType(ContentType.Application.Json)
                setBody(
                    JellyfinPlaybackStart(
                        itemId = itemId,
                        playSessionId = playSessionId,
                        mediaSourceId = mediaSourceId,
                        playMethod = playMethod,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("JellyfinApiService", "Failed to report playback start", e)
        }
    }

    suspend fun reportPlaybackStopped(
        itemId: String,
        positionTicks: Long,
        playSessionId: String? = null,
        mediaSourceId: String? = null,
        playMethod: String? = null,
    ) {
        try {
            client.post("$serverUrl/Sessions/Playing/Stopped") {
                contentType(ContentType.Application.Json)
                setBody(
                    JellyfinPlaybackStopped(
                        itemId = itemId,
                        positionTicks = positionTicks,
                        playSessionId = playSessionId,
                        mediaSourceId = mediaSourceId,
                        playMethod = playMethod,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("JellyfinApiService", "Failed to report playback stopped", e)
        }
    }

    suspend fun addFavorite(itemId: String): Result<Unit> =
        try {
            client.post("$serverUrl/Users/$userId/FavoriteItems/$itemId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun removeFavorite(itemId: String): Result<Unit> =
        try {
            client.delete("$serverUrl/Users/$userId/FavoriteItems/$itemId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /** Marks the item [itemId] (a server id) played for the user. */
    suspend fun markPlayed(itemId: String): Result<Unit> =
        try {
            client.post("$serverUrl/Users/$userId/PlayedItems/$itemId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /** Marks the item [itemId] (a server id) not played for the user. */
    suspend fun markUnplayed(itemId: String): Result<Unit> =
        try {
            client.delete("$serverUrl/Users/$userId/PlayedItems/$itemId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getResumableItems(
        includeItemTypes: String? = null,
        limit: Int = 50,
    ): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Users/$userId/Items") {
                        parameter("Filters", "IsResumable")
                        parameter("SortBy", "DatePlayed")
                        parameter("SortOrder", "Descending")
                        includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                        parameter("Limit", limit)
                        parameter("Fields", "Overview,MediaSources,UserData")
                        parameter("Recursive", true)
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * The user's state of the items [ids] (comma-separated server ids) for the list marks: name,
     * run time, library and UserData, no images and no other fields. A show's UserData has its
     * watched share (`PlayedPercentage`); older servers send it only when `RecursiveItemCount` is
     * asked for. Keep [ids] to about 100, so the address stays short.
     */
    suspend fun getUserDataItems(ids: String): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Users/$userId/Items") {
                        parameter("Ids", ids)
                        parameter("Recursive", true)
                        parameter("Fields", "ParentId,RecursiveItemCount")
                        parameter("EnableImages", false)
                        parameter("EnableUserData", true)
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getFavoriteItems(
        includeItemTypes: String? = null,
        limit: Int = 50,
    ): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Users/$userId/Items") {
                        parameter("Filters", "IsFavorite")
                        parameter("SortBy", "SortName")
                        parameter("SortOrder", "Ascending")
                        includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                        parameter("Limit", limit)
                        parameter("Fields", "Overview,MediaSources,UserData")
                        parameter("Recursive", true)
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getRecentlyPlayed(
        includeItemTypes: String? = null,
        limit: Int = 50,
    ): Result<List<JellyfinItem>> =
        try {
            val response =
                client
                    .get("$serverUrl/Users/$userId/Items") {
                        parameter("IsPlayed", true)
                        parameter("SortBy", "DatePlayed")
                        parameter("SortOrder", "Descending")
                        includeItemTypes?.let { parameter("IncludeItemTypes", it) }
                        parameter("Limit", limit)
                        parameter("Fields", "Overview,MediaSources,UserData")
                        parameter("Recursive", true)
                    }.body<JellyfinItemsResponse>()
            Result.success(response.items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /**
     * Initiate a Quick Connect session.
     * The returned [JellyfinQuickConnectResult] contains a 6-digit [JellyfinQuickConnectResult.code]
     * to show the user and a [JellyfinQuickConnectResult.secret] to poll with.
     */
    suspend fun initiateQuickConnect(): Result<JellyfinQuickConnectResult> =
        try {
            val result =
                client
                    .post("$serverUrl/QuickConnect/Initiate") {
                        contentType(ContentType.Application.Json)
                    }.body<JellyfinQuickConnectResult>()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Quick Connect initiate failed")
            Result.failure(e)
        }

    /**
     * Poll Quick Connect status. Returns [JellyfinQuickConnectResult.authenticated] = true
     * once the user approves the code in their Jellyfin web UI.
     */
    suspend fun pollQuickConnect(secret: String): Result<JellyfinQuickConnectResult> =
        try {
            val result =
                client
                    .get("$serverUrl/QuickConnect/Connect") {
                        parameter("secret", secret)
                    }.body<JellyfinQuickConnectResult>()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Quick Connect poll failed")
            Result.failure(e)
        }

    /**
     * Exchange an approved Quick Connect secret for a full session token.
     * Call this after [pollQuickConnect] returns [JellyfinQuickConnectResult.authenticated] = true.
     */
    suspend fun authenticateWithQuickConnect(secret: String): Result<JellyfinAuthResponse> =
        try {
            sessionDeviceId = null
            val response =
                client
                    .post("$serverUrl/Users/AuthenticateWithQuickConnect") {
                        contentType(ContentType.Application.Json)
                        setBody(JellyfinQuickConnectAuthBody(secret = secret))
                    }.body<JellyfinAuthResponse>()
            accessToken = response.accessToken
            userId = response.user.id
            serverId = response.serverId
            postCapabilities()
            Result.success(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Quick Connect auth failed")
            Result.failure(e)
        }

    fun disconnect() {
        accessToken = null
        userId = null
        serverId = null
        sessionDeviceId = null
    }

    /**
     * Build a Jellyfin DeviceProfile for ExoPlayer on Android with the Jellyfin FFmpeg
     * extension (adds AC3, EAC3, DTS, TrueHD, MLP software decoding).
     *
     * Priority:
     *   1. Direct play  — server streams the original file, client decodes it
     *   2. Transcoding  — server encodes to HLS/H.264+AAC, client plays HLS
     *
     * [maxBitrate]: the limit for this line (at most 140 Mbps, enough for 4K HDR). Jellyfin transcodes a
     * file above it.
     */
    internal fun buildDeviceProfile(
        capabilities: DeviceCapabilities?,
        maxBitrate: Long = JELLYFIN_MAX_BITRATE,
    ): JsonObject =
        buildJsonObject {
            // Codecs the device has no hardware decoder for are not offered as direct play, so the server
            // transcodes them. Without capabilities (not read yet) every codec is offered.
            fun codecs(list: String): String =
                list
                    .split(',')
                    .filter { codec ->
                        capabilities == null ||
                            when (codec) {
                                "av1" -> capabilities.supportsAv1
                                "hevc" -> capabilities.supportsHevc
                                else -> true
                            }
                    }.joinToString(",")

            put("MaxStreamingBitrate", maxBitrate)
            put("MaxStaticBitrate", maxBitrate)
            put("MusicStreamingTranscodingBitrate", 384_000)

            putJsonArray("DirectPlayProfiles") {
                // MP4 / M4V — most common VOD format
                addJsonObject {
                    put("Container", "mp4,m4v")
                    put("Type", "Video")
                    put("VideoCodec", codecs("h264,hevc,vp9,av1,mpeg4"))
                    put("AudioCodec", "aac,mp3,ac3,eac3,dts,truehd,mlp,flac,opus,vorbis,pcm")
                }
                // MKV — common for high-quality rips
                addJsonObject {
                    put("Container", "mkv")
                    put("Type", "Video")
                    put("VideoCodec", codecs("h264,hevc,vp9,av1,mpeg4"))
                    put("AudioCodec", "aac,mp3,ac3,eac3,dts,truehd,mlp,flac,opus,vorbis,pcm")
                }
                addJsonObject {
                    put("Container", "webm")
                    put("Type", "Video")
                    put("VideoCodec", codecs("vp8,vp9,av1"))
                    put("AudioCodec", "opus,vorbis")
                }
                // MPEG-TS (broadcast/recording)
                addJsonObject {
                    put("Container", "ts,mpegts,m2ts")
                    put("Type", "Video")
                    put("VideoCodec", codecs("h264,hevc,mpeg2video"))
                    put("AudioCodec", "aac,mp3,ac3,eac3")
                }
                // Audio-only
                addJsonObject {
                    put("Container", "mp3,flac,ogg,opus,wav,aac,m4a,wma")
                    put("Type", "Audio")
                }
            }

            putJsonArray("TranscodingProfiles") {
                // HLS/H.264+AAC — universally supported by ExoPlayer
                addJsonObject {
                    put("Container", "ts")
                    put("Type", "Video")
                    put("VideoCodec", "h264")
                    put("AudioCodec", "aac,mp3")
                    put("Protocol", "hls")
                    put("Context", "Streaming")
                    put("BreakOnNonKeyFrames", true)
                    put("MinSegments", 1)
                    put("SegmentLength", 0)
                    put("EstimateContentLength", false)
                }
                // Audio transcoding fallback
                addJsonObject {
                    put("Container", "mp3")
                    put("Type", "Audio")
                    put("AudioCodec", "mp3")
                    put("Protocol", "http")
                    put("Context", "Streaming")
                }
            }

            putJsonArray("ContainerProfiles") { }

            putJsonArray("CodecProfiles") {
                // Dolby Vision the device cannot decode: profile 5 and 7 have no usable base layer for a
                // plain HEVC decoder. Not required, so a server that sends no range type is not blocked.
                if (capabilities != null) {
                    val unsupported =
                        buildList {
                            add("DOVIInvalid")
                            if (5 !in capabilities.dolbyVisionProfiles) add("DOVI")
                            if (7 !in capabilities.dolbyVisionProfiles) addAll(listOf("DOVIWithEL", "DOVIWithELHDR10Plus"))
                        }
                    addJsonObject {
                        put("Type", "Video")
                        put("Codec", "hevc")
                        putJsonArray("Conditions") {
                            unsupported.forEach { type ->
                                addJsonObject {
                                    put("Condition", "NotEquals")
                                    put("Property", "VideoRangeType")
                                    put("Value", type)
                                    put("IsRequired", false)
                                }
                            }
                        }
                    }
                }
                // H.264: up to High@L5.2
                addJsonObject {
                    put("Type", "Video")
                    put("Codec", "h264")
                    putJsonArray("Conditions") {
                        addJsonObject {
                            put("Condition", "EqualsAny")
                            put("Property", "VideoProfile")
                            put("Value", "high|main|baseline|constrained baseline|high 10|constrained high")
                            put("IsRequired", false)
                        }
                        addJsonObject {
                            put("Condition", "LessThanEqual")
                            put("Property", "VideoLevel")
                            put("Value", "52")
                            put("IsRequired", false)
                        }
                    }
                }
                // HEVC/H.265: main/main10 up to L6 (4K HDR)
                addJsonObject {
                    put("Type", "Video")
                    put("Codec", "hevc")
                    putJsonArray("Conditions") {
                        addJsonObject {
                            put("Condition", "EqualsAny")
                            put("Property", "VideoProfile")
                            put("Value", "main|main 10|main still picture")
                            put("IsRequired", false)
                        }
                        addJsonObject {
                            put("Condition", "LessThanEqual")
                            put("Property", "VideoLevel")
                            put("Value", "183")
                            put("IsRequired", false)
                        }
                    }
                }
            }

            putJsonArray("SubtitleProfiles") {
                addJsonObject {
                    put("Format", "srt")
                    put("Method", "External")
                }
                addJsonObject {
                    put("Format", "vtt")
                    put("Method", "External")
                }
                addJsonObject {
                    put("Format", "ass")
                    put("Method", "External")
                }
                addJsonObject {
                    put("Format", "ssa")
                    put("Method", "External")
                }
                addJsonObject {
                    put("Format", "sub")
                    put("Method", "External")
                }
                addJsonObject {
                    put("Format", "smi")
                    put("Method", "External")
                }
                // Image subtitles inside the file (Blu-ray PGS, DVD VobSub, DVB): Media3 reads them from
                // the container and draws them. Not listed, Jellyfin burns them into a transcoded video.
                // An external .idx/.sub file is not covered: the app does not load external subtitle files.
                IMAGE_SUBTITLE_FORMATS.forEach { format ->
                    addJsonObject {
                        put("Format", format)
                        put("Method", "Embed")
                    }
                }
            }

            putJsonArray("ResponseProfiles") {
                addJsonObject {
                    put("Type", "Video")
                    put("Container", "m4v")
                    put("MimeType", "video/mp4")
                }
            }
        }

    companion object {
        private const val TAG = "JellyfinApi"

        /** Overall deadline of every call but the library listings. */
        private const val REQUEST_TIMEOUT_MS = 60_000L

        private const val TEST_BUFFER_BYTES = 64 * 1024
        private const val NANOS_PER_MS = 1_000_000L
    }
}

/** An HTTP date ("Tue, 01 Dec 2026 10:00:00 GMT") as epoch ms; null when it does not read. */
internal fun httpDateMs(value: String): Long? =
    try {
        java.time.ZonedDateTime
            .parse(value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
    } catch (_: java.time.format.DateTimeParseException) {
        null
    }

/** The server refused the username and password (401 / 403): trying them again won't help. */
class JellyfinLoginRejectedException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

private val IMAGE_SUBTITLE_FORMATS = listOf("pgssub", "dvdsub", "dvbsub")
