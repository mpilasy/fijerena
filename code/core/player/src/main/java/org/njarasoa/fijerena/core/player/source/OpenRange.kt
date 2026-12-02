package org.njarasoa.fijerena.core.player.source

import okhttp3.Call
import okhttp3.Request

/**
 * A film's first request asks for the file as an open byte range ("Range: bytes=0-"), as mpv, VLC
 * and FFmpeg do. Media3 sends no Range header when it reads from byte 0, so the server answers
 * "200 OK" with the whole file; with the header it answers "206 Partial Content", as for every
 * seek. On mobile data a film from an Xtream source arrived at a flat 1.4 Mbit/s in the app, under
 * its 2 Mbit/s, while Product X (mpv) played the same film on the same phone and network. A request
 * that has a range (a seek, a resume) stays as it is. Redirects keep the header.
 */
internal object OpenRange {
    private const val HEADER = "Range"
    private const val FROM_START = "bytes=0-"

    fun of(request: Request): Request {
        if (request.header(HEADER) != null) return request
        return request
            .newBuilder()
            .header(HEADER, FROM_START)
            .build()
    }

    fun calls(delegate: Call.Factory): Call.Factory = Call.Factory { request -> delegate.newCall(of(request)) }
}
