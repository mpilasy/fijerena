package org.njarasoa.fijerena.core.player.network

import android.content.Context
import android.net.ConnectivityManager
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.njarasoa.fijerena.core.player.config.NetworkBufferProfile
import org.njarasoa.fijerena.core.player.config.NetworkType
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * One shared OkHttpClient, against memory leaks and thread exhaustion. All HTTP clients (Ktor,
 * OkHttp) reuse this engine or make shallow copies with [OkHttpClient.newBuilder].
 */
object NetworkModule {
    private var applicationContext: Context? = null

    /**
     * Gives the module the application context, so the DNS resolver can use Android network APIs.
     */
    fun init(context: Context) {
        this.applicationContext = context.applicationContext
        CustomUserAgent.init(context)
    }

    /**
     * The global OkHttpClient. One connection pool and one thread pool (Dispatcher) for the app,
     * which avoids OutOfMemoryErrors on low-memory devices.
     */
    val okHttpClient: OkHttpClient by lazy {
        // Limited concurrency against OOM, but enough for parallel tasks.
        val dispatcher =
            Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 4
            }

        OkHttpClient
            .Builder()
            .dispatcher(dispatcher)
            .dns(AndroidAwareDns)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(5, 5, TimeUnit.MINUTES))
            // Every call's User-Agent (CustomUserAgent): the app's or a Nerd's own. Every client is
            // built from this one, so streams, the Ktor clients, images, guides, sync and sports
            // all get it.
            .addInterceptor { chain ->
                chain.proceed(
                    chain
                        .request()
                        .newBuilder()
                        .header(CustomUserAgent.HEADER, CustomUserAgent.current)
                        .build(),
                )
            }.build()
    }

    /**
     * Clears all connections in the pool. The stream health system uses it to bypass ISP/CDN
     * shaping with fresh sockets.
     */
    fun evictConnectionPool() {
        okHttpClient.connectionPool.evictAll()
    }

    /**
     * Per-network-type OkHttp clients for streaming, derived from [okHttpClient] via
     * [OkHttpClient.newBuilder] (shared pool, dispatcher, DNS and redirects). OkHttpDataSource has
     * no per-call timeout setters, so timeouts are set per client: one client per network type.
     *
     * retryOnConnectionFailure stays on (OkHttp's default): a pooled socket that the carrier or the
     * panel closed while idle otherwise fails the next request at once, which on mobile data can
     * stop a channel from starting. OkHttp retries only a request it can safely send again, on a
     * fresh connection or the next address; Media3's error policy still owns every other retry.
     * See the mobile data playback plan → Phase 3.
     */
    private val wifiStreamingClient: OkHttpClient by lazy {
        okHttpClient
            .newBuilder()
            .retryOnConnectionFailure(true)
            .connectTimeout(NetworkBufferProfile.WIFI_CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(NetworkBufferProfile.WIFI_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .dns(AndroidAwareDns)
            .addNetworkInterceptor(StreamConnection.recorder)
            .addNetworkInterceptor(userAgentBeforeEncoding)
            .build()
    }

    private val cellularStreamingClient: OkHttpClient by lazy {
        okHttpClient
            .newBuilder()
            .retryOnConnectionFailure(true)
            .connectTimeout(NetworkBufferProfile.CELLULAR_CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(NetworkBufferProfile.CELLULAR_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .dns(Ipv6FirstDns(AndroidAwareDns))
            .addNetworkInterceptor(StreamConnection.recorder)
            .addNetworkInterceptor(userAgentBeforeEncoding)
            .build()
    }

    // Films and episodes: no idle connection is kept, so each film request opens a new
    // connection, as FFmpeg does, and the shared User-Agent interceptor is left out: the film
    // request sets its own (FilmRequest).
    private val wifiFilmClient: OkHttpClient by lazy { filmClient(wifiStreamingClient) }

    private val cellularFilmClient: OkHttpClient by lazy { filmClient(cellularStreamingClient) }

    private fun filmClient(streaming: OkHttpClient): OkHttpClient =
        streaming
            .newBuilder()
            .apply { interceptors().clear() }
            .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
            // FFmpeg's bytes, for the plain-HTTP head: an extra CRLF after the blank line.
            .socketFactory(FfmpegTailSocketFactory())
            // FFmpeg's order ends "Host, Icy-MetaData"; OkHttp adds the Host last, here per hop.
            // A redirect hop carries the host's port in Host ("name:80"), as FFmpeg writes it from
            // the Location; OkHttp drops a default port.
            .addNetworkInterceptor { chain ->
                val first = chain.call().request().url
                val request = chain.request()
                val builder = request.newBuilder()
                if (request.url.host != first.host || request.url.port != first.port) {
                    builder.header("Host", "${request.url.host}:${request.url.port}")
                }
                val icy = request.header(ICY_METADATA)
                if (icy != null) builder.removeHeader(ICY_METADATA).addHeader(ICY_METADATA, icy)
                chain.proceed(builder.build())
            }.build()

    private const val ICY_METADATA = "Icy-MetaData"

    // A live stream's request in the order ExoPlayer's other users send it: "User-Agent" right before
    // "Accept-Encoding" (our User-Agent is added later, so it came after). Checked on 2026-12-04
    // against Product X's live request on the phone emulator.
    private val userAgentBeforeEncoding =
        okhttp3.Interceptor { chain ->
            val request = chain.request()
            val encoding = request.header("Accept-Encoding")
            val agent = request.header("User-Agent")
            if (encoding == null || agent == null) return@Interceptor chain.proceed(request)
            val headers = okhttp3.Headers.Builder()
            val rest = request.headers.filter { (name, _) -> name.lowercase() !in AFTER_AGENT }
            val tail = request.headers.filter { (name, _) -> name.lowercase() in TAIL }
            rest.forEach { (name, value) -> headers.add(name, value) }
            headers.add("User-Agent", agent).add("Accept-Encoding", encoding)
            tail.forEach { (name, value) -> headers.add(name, value) }
            chain.proceed(request.newBuilder().headers(headers.build()).build())
        }
    private val TAIL = setOf("host", "connection")
    private val AFTER_AGENT = setOf("user-agent", "accept-encoding") + TAIL

    /** As [streamingClientFor], for a film or an episode: a new connection for each request. */
    fun filmClientFor(networkType: NetworkType): OkHttpClient =
        if (networkType == NetworkType.CELLULAR) cellularFilmClient else wifiFilmClient

    /** The player's calls, cancelled when it stops (see [StreamCallTracker]). */
    val streamCalls = StreamCallTracker()

    /** Returns the pre-built streaming client whose timeouts match [networkType]. */
    fun streamingClientFor(networkType: NetworkType): OkHttpClient =
        if (networkType == NetworkType.CELLULAR) cellularStreamingClient else wifiStreamingClient

    private object AndroidAwareDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (isIpAddress(hostname)) {
                try {
                    return listOf(InetAddress.getByName(hostname))
                } catch (_: Exception) {
                }
            }

            // DNS over HTTPS when the device has it on (SecureDns), else the device DNS.
            return secureResolver.lookup(hostname)
        }

        // One attempt only: this runs on the thread of the OkHttpClient's first use (can be the
        // main thread), so retry sleeps risk an ANR. AdaptiveLoadErrorPolicy already retries
        // the whole request with backoff.
        private val systemDns = Dns { resolveOnce(it) }

        private val secureResolver =
            DohResolver(
                system = systemDns,
                client = { dohClient },
            )

        // Made at the first DoH lookup, not at start: building a client takes time.
        private val dohClient: OkHttpClient by lazy {
            DohResolver.newClient(systemDns, applicationContext?.cacheDir)
        }

        private fun resolveOnce(hostname: String): List<InetAddress> {
            val context = applicationContext
            if (context != null) {
                try {
                    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    val activeNetwork = cm?.activeNetwork
                    if (activeNetwork != null) {
                        val addresses = activeNetwork.getAllByName(hostname).toList()
                        if (addresses.isNotEmpty()) {
                            return addresses.sortedBy { it is java.net.Inet6Address }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "DNS via ActiveNetwork failed for $hostname, trying system resolver", e)
                }
            }
            return Dns.SYSTEM.lookup(hostname).sortedBy { it is java.net.Inet6Address }
        }

        private fun isIpAddress(hostname: String): Boolean = hostname.matches(IPV4_REGEX) || hostname.contains(":")

        private const val TAG = "NetworkModule"
        private val IPV4_REGEX = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")
    }
}
