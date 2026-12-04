package org.njarasoa.fijerena.core.player.network

import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory

/**
 * FFmpeg ends a plain-HTTP request with one more CRLF after the blank line that closes the
 * headers ("...Icy-MetaData: 1\r\n\r\n\r\n"). Product X's player sends it, and on the same phone and
 * network it read a film at full speed where this app read at about 1 Mbps with the same
 * headers. A capture of both showed that, and the redirect host's ":80" in the Host header
 * (see [NetworkModule]), as the only byte differences in the request.
 *
 * This factory makes the film client send the same bytes. Only a write that is a whole plain
 * "GET" head gets the extra CRLF; TLS records never start with "GET ", so HTTPS is untouched.
 */
internal class FfmpegTailSocketFactory(
    private val delegate: SocketFactory = getDefault(),
) : SocketFactory() {
    override fun createSocket(): Socket = TailSocket()

    override fun createSocket(
        host: String,
        port: Int,
    ): Socket = delegate.createSocket(host, port)

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(host, port, localHost, localPort)

    override fun createSocket(
        host: InetAddress,
        port: Int,
    ): Socket = delegate.createSocket(host, port)

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(address, port, localAddress, localPort)
}

private class TailSocket : Socket() {
    private var tail: OutputStream? = null

    override fun getOutputStream(): OutputStream = tail ?: FfmpegTailStream(super.getOutputStream()).also { tail = it }
}

internal class FfmpegTailStream(
    private val sink: OutputStream,
) : OutputStream() {
    override fun write(b: Int) = sink.write(b)

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        sink.write(b, off, len)
        if (isWholeGetHead(b, off, len)) sink.write(CRLF)
    }

    override fun flush() = sink.flush()

    override fun close() = sink.close()

    private companion object {
        val CRLF = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())
        val GET = "GET ".toByteArray(Charsets.US_ASCII)
        val END = "\r\n\r\n".toByteArray(Charsets.US_ASCII)

        fun isWholeGetHead(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Boolean {
            if (len < GET.size + END.size) return false
            for (i in GET.indices) if (b[off + i] != GET[i]) return false
            for (i in END.indices) if (b[off + len - END.size + i] != END[i]) return false
            return true
        }
    }
}
