package org.njarasoa.fijerena.core.player.network

import okhttp3.HttpUrl
import okhttp3.Interceptor
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps a stream on HTTPS across a redirect. A panel answers an HTTPS request with a redirect to
 * the same kind of address on plain HTTP, port 80; on mobile data that cleartext stream came in at a
 * flat 1 to 1.4 Mbit/s while an HTTPS stream (Jellyfin) came in at full speed. So when a request
 * that went over HTTPS is redirected to a host name on HTTP port 80, the redirect is followed over
 * HTTPS on port 443 instead.
 *
 * Only a request that is already HTTPS changes: a source set up with "http://" stays on HTTP, and a
 * redirect to an IP address stays as it is (no certificate for it). If the HTTPS connection fails, the
 * host is left on HTTP for [RETRY_AFTER_MS], so the player's next try takes the panel's own address.
 */
internal object HttpsRedirect {
    private const val RETRY_AFTER_MS = 10 * 60 * 1000L
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val upgradedHosts = ConcurrentHashMap.newKeySet<String>()

    /** The HTTPS form of [location], or null when the redirect must stay as the panel sent it. */
    fun upgraded(
        request: HttpUrl,
        location: HttpUrl,
        now: Long = System.currentTimeMillis(),
    ): HttpUrl? {
        if (!request.isHttps || location.isHttps || location.port != 80) return null
        if (ipLiteral(location.host)) return null
        if (now - (failedAt[location.host] ?: Long.MIN_VALUE / 2) < RETRY_AFTER_MS) return null
        return location
            .newBuilder()
            .scheme("https")
            .port(443)
            .build()
    }

    internal fun ipLiteral(host: String): Boolean = host.contains(':') || host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))

    internal fun markFailed(
        host: String,
        now: Long = System.currentTimeMillis(),
    ) {
        failedAt[host] = now
    }

    internal fun resetForTest() {
        failedAt.clear()
        upgradedHosts.clear()
    }

    val interceptor =
        Interceptor { chain ->
            val request = chain.request()
            val host = request.url.host
            val response =
                try {
                    chain.proceed(request)
                } catch (e: IOException) {
                    if (request.isHttps && host in upgradedHosts) markFailed(host)
                    throw e
                }
            if (!request.isHttps || !response.isRedirect) return@Interceptor response
            val target = response.header("Location")?.let { request.url.resolve(it) } ?: return@Interceptor response
            val https = upgraded(request.url, target) ?: return@Interceptor response
            upgradedHosts.add(https.host)
            response.newBuilder().header("Location", https.toString()).build()
        }
}
