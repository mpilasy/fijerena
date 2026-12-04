package org.njarasoa.fijerena.core.player.source

import okhttp3.Call
import okhttp3.Headers
import okhttp3.Request
import org.njarasoa.fijerena.core.player.network.CustomUserAgent

/**
 * A film's or an episode's request is the request Product X (mpv, FFmpeg) sends, header for header and
 * in its order: Product X's User-Agent ([USER_AGENT]) unless a Nerd set one, an Accept header for any
 * type, an open byte range ("Range: bytes=0-") when it reads from the start, "Connection: close",
 * then the other headers (Icy-MetaData), and no "Accept-Encoding". The client opens a new
 * connection for it and adds no User-Agent of its own (NetworkModule.filmClientFor). Checked on
 * 2026-12-02 against Product X's real request on the phone emulator.
 *
 * On mobile data a film or an episode from an Xtream source arrived at a flat 1.1 to 1.4 Mbit/s in
 * the app, under its bitrate, while Product X played the same plain-HTTP address on the same phone and
 * network at full speed. Wi-Fi and Ethernet were not slow. Media3 sends no Range header from byte
 * 0, "Accept-Encoding: identity" and OkHttp's "Connection: Keep-Alive" on a pooled connection.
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

    /**
     * [close] adds "Connection: close". It stays on for mobile data, where the film request was
     * matched to Product X's. It is left out on Wi-Fi and Ethernet: with it, a panel reset a large
     * Matroska film a second after its first byte. Without it the same film plays.
     */
    fun of(
        request: Request,
        close: Boolean = true,
    ): Request {
        val builder =
            request
                .newBuilder()
                .headers(Headers.Builder().build())
                .header("User-Agent", CustomUserAgent.value ?: USER_AGENT)
                .header("Accept", "*/*")
                .header(RANGE, request.header(RANGE) ?: FROM_START)
                .apply { if (close) header("Connection", "close") }
        request.headers.filter { (name, _) -> name.lowercase() !in OWN }.forEach { (name, value) -> builder.addHeader(name, value) }
        return builder.build()
    }

    fun calls(
        delegate: Call.Factory,
        close: Boolean = true,
    ): Call.Factory = Call.Factory { request -> delegate.newCall(of(request, close)) }
}
