package org.njarasoa.fijerena.core.player.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.njarasoa.fijerena.core.player.config.NetworkType
import org.njarasoa.fijerena.core.player.source.FilmRequest
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * For a Nerd who is an Admin (Device Info → Test internet speed): downloads the last film or episode
 * the player opened in four ways, one after the other, [MAX_MS] each, and reports each speed. A way that is
 * fast while the player is slow shows where the slowness is. The lines never hold the address or the login.
 * Only when the user starts it; the bytes are thrown away.
 */
object StreamProbe {
    const val MAX_MS = 8_000L
    const val WAYS = 4
    private const val MAX_BYTES = 25L * 1024 * 1024
    private const val PAUSE_MS = 3_000L
    private const val BUFFER = 64 * 1024
    private const val MAX_HOPS = 5

    private fun nowMs(): Long = System.nanoTime() / 1_000_000

    /** Runs the four ways; [onLine] gets each result as soon as it is known. */
    suspend fun run(
        cellular: Boolean,
        url: String,
        maxMs: Long = MAX_MS,
        pauseMs: Long = PAUSE_MS,
        onLine: (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val ways: List<Pair<String, suspend () -> String>> =
            listOf(
                "Player request (OkHttp)" to
                    { viaOkHttp(url, film = FilmRequest.appliesTo(url, cellular), cellular = cellular, maxMs = maxMs) },
                "OkHttp, plain request" to { viaOkHttp(url, film = false, cellular = cellular, maxMs = maxMs) },
                "Android HttpURLConnection" to { viaHttpUrlConnection(url, maxMs) },
                "Bare socket" to { viaSocket(url, maxMs) },
            )
        ways.forEachIndexed { i, (name, way) ->
            if (i > 0) delay(pauseMs)
            val text =
                try {
                    way()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "failed: ${e.javaClass.simpleName} ${e.message?.take(80).orEmpty()}".trim()
                }
            onLine("$name: $text")
        }
    }

    /** The active network is mobile data. */
    fun isCellular(context: Context): Boolean =
        try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        } catch (e: SecurityException) {
            false
        }

    private suspend fun viaOkHttp(
        url: String,
        film: Boolean,
        cellular: Boolean,
        maxMs: Long,
    ): String {
        val type = if (cellular) NetworkType.CELLULAR else NetworkType.WIFI
        val client: OkHttpClient = if (film) NetworkModule.filmClient else NetworkModule.streamingClientFor(type)
        val base = Request.Builder().url(url).build()
        val request = if (film) FilmRequest.of(base) else base
        val started = nowMs()
        client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful) return "HTTP ${response.code}"
            return measure(body.byteStream(), started, maxMs)
        }
    }

    private suspend fun viaHttpUrlConnection(
        url: String,
        maxMs: Long,
    ): String {
        val started = nowMs()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("User-Agent", FilmRequest.USER_AGENT)
            connection.setRequestProperty("Range", "bytes=0-")
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            val code = connection.responseCode
            if (code !in 200..299) return "HTTP $code"
            return measure(connection.inputStream, started, maxMs)
        } finally {
            connection.disconnect()
        }
    }

    /** One connection with a hand-written request, no HTTP library: [url] followed to its last address first. */
    private suspend fun viaSocket(
        url: String,
        maxMs: Long,
    ): String {
        val target = finalAddress(url)
        val started = nowMs()
        val ip = InetAddress.getAllByName(target.host).sortedBy { it is java.net.Inet4Address }.first()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, target.port), 15_000)
            socket.soTimeout = 15_000
            val hostHeader = if (target.port == 80) target.host else "${target.host}:${target.port}"
            val request =
                "GET ${target.path} HTTP/1.1\r\nUser-Agent: ${FilmRequest.USER_AGENT}\r\nAccept: */*\r\nRange: bytes=0-\r\n" +
                    "Connection: close\r\nIcy-MetaData: 1\r\nHost: $hostHeader\r\n\r\n"
            socket.getOutputStream().write(request.toByteArray())
            socket.getOutputStream().flush()
            val input = socket.getInputStream()
            val head = readHead(input)
            val status = head.lineSequence().firstOrNull().orEmpty()
            if (!status.contains(" 200") && !status.contains(" 206")) return "${status.take(40)}"
            val family = if (ip is java.net.Inet6Address) "IPv6" else "IPv4"
            return measure(input, started, maxMs) + " · $family"
        }
    }

    private class Target(
        val host: String,
        val port: Int,
        val path: String,
    )

    /** The address a plain-HTTP [url] ends at after its redirects (no body read); [MAX_HOPS] at most. */
    private fun finalAddress(url: String): Target {
        val client =
            NetworkModule.okHttpClient
                .newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        var current = url
        repeat(MAX_HOPS) {
            val request = FilmRequest.of(Request.Builder().url(current).build())
            client.newCall(request).execute().use { response ->
                val location = response.header("Location")
                if (!response.isRedirect || location == null) return target(current)
                current = response.request.url
                    .resolve(location)
                    ?.toString() ?: return target(current)
            }
        }
        return target(current)
    }

    private fun target(url: String): Target {
        val u = URL(url)
        val port = if (u.port > 0) u.port else u.defaultPort
        val path = u.file.ifEmpty { "/" }
        return Target(u.host, port, path)
    }

    private fun readHead(input: InputStream): String {
        val out = StringBuilder()
        while (!out.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) break
            out.append(b.toChar())
            if (out.length > 16 * 1024) break
        }
        return out.toString()
    }

    /** Reads [input] for at most [MAX_MS] or [MAX_BYTES]; "12.3 Mbps · 210 ms to first byte · 9 MB". */
    private suspend fun measure(
        input: InputStream,
        started: Long,
        maxMs: Long,
    ): String {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        var firstByteMs = -1L
        var t0 = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buffer)
            val now = nowMs()
            if (n > 0) {
                if (firstByteMs < 0) {
                    firstByteMs = now - started
                    t0 = now
                }
                total += n
            }
            if (n < 0 || (t0 > 0 && now - t0 >= maxMs) || total >= MAX_BYTES) break
        }
        if (firstByteMs < 0) return "no data"
        val seconds = (nowMs() - t0).coerceAtLeast(1) / 1000.0
        val mbps = total * 8 / seconds / 1_000_000
        return String.format(Locale.US, "%.1f Mbps · %d ms to first byte · %d MB", mbps, firstByteMs, total / (1024 * 1024))
    }
}
