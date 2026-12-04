package org.njarasoa.fijerena.core.player.source

import okhttp3.Call
import okhttp3.Headers
import okhttp3.Request
import org.njarasoa.fijerena.core.player.network.CustomUserAgent
import org.njarasoa.fijerena.core.player.network.NetworkModule

/**
 * The request Product X (mpv, FFmpeg) sends for a plain-HTTP stream, header for header and in its
 * order: its User-Agent ([USER_AGENT]) unless a Nerd set one, an Accept header for any type, an open
 * byte range ("Range: bytes=0-") when it reads from the start, "Connection: close", then the other
 * headers (Icy-MetaData), and no "Accept-Encoding". [NetworkModule.filmClient] opens a new connection
 * for it and adds no User-Agent of its own. It is used on mobile data only ([appliesTo]).
 *
 * A request that has a range (a seek, a resume) keeps it. Redirects keep these headers. With a
 * Range header, OkHttp adds no "Accept-Encoding: gzip", so the bytes stay as the server sends them.
 */
internal object FilmRequest {
    private const val RANGE = "Range"
    private const val FROM_START = "bytes=0-"

    /** Product X's User-Agent, sent unless a Nerd set one of their own ([CustomUserAgent.value]). */
    const val USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"

    // Set here, in FFmpeg's order; Accept-Encoding and Host are not copied (OkHttp adds the Host).
    private val OWN = setOf("user-agent", "accept", "range", "connection", "accept-encoding", "host")

    /** The film request is for plain HTTP on mobile data; every other stream keeps the standard request. */
    fun appliesTo(
        url: String,
        cellular: Boolean,
    ): Boolean = cellular && url.startsWith("http://", ignoreCase = true)

    fun of(request: Request): Request {
        val builder =
            request
                .newBuilder()
                .headers(Headers.Builder().build())
                .header("User-Agent", CustomUserAgent.value ?: USER_AGENT)
                .header("Accept", "*/*")
                .header(RANGE, request.header(RANGE) ?: FROM_START)
                .header("Connection", "close")
        request.headers.filter { (name, _) -> name.lowercase() !in OWN }.forEach { (name, value) -> builder.addHeader(name, value) }
        return builder.build()
    }

    fun calls(delegate: Call.Factory): Call.Factory = Call.Factory { request -> delegate.newCall(of(request)) }
}
