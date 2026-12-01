package org.njarasoa.fijerena.core.network.xtream.manager

import java.io.Closeable
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * A local Xtream panel for unit tests: a socket server that gives each request the [Answer] of
 * [answer]. It can cut a list off after some items, as a server or a proxy that drops the
 * connection does. Each answer closes its connection.
 */
class FakeXtreamPanel(
    private val answer: (params: Map<String, String>) -> Answer,
) : Closeable {
    sealed interface Answer {
        /** A complete JSON array of [items]. */
        data class Items(
            val items: List<String>,
        ) : Answer

        /**
         * A JSON array of [items] that stops after [keep] of them. With [lengthKnown], the
         * Content-Length is that of the full array (the client sees an unexpected end of stream);
         * else there is no Content-Length and the body just stops (the client sees a JSON error).
         */
        data class CutOff(
            val items: List<String>,
            val keep: Int,
            val lengthKnown: Boolean = true,
        ) : Answer

        /** An HTTP error with no list. */
        data class Status(
            val code: Int,
            val reason: String,
        ) : Answer
    }

    private val server = ServerSocket(0)

    /** The query parameters of each request, in order. */
    val requests: MutableList<Map<String, String>> = CopyOnWriteArrayList()

    val baseUrl: String get() = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val client =
                    try {
                        server.accept()
                    } catch (_: IOException) {
                        null
                    }
                client?.let { thread(isDaemon = true) { serve(it) } }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use {
            try {
                val input = it.getInputStream().bufferedReader()
                val target = input.readLine()?.split(' ')?.getOrNull(1) ?: return
                while (!input.readLine().isNullOrEmpty()) Unit
                val params = queryOf(target)
                requests += params
                val out = it.getOutputStream()
                when (val reply = answer(params)) {
                    is Answer.Items -> {
                        val body = reply.items.joinToString(",", "[", "]").toByteArray()
                        out.write(head(200, "OK", body.size))
                        out.write(body)
                    }

                    is Answer.CutOff -> {
                        val body = reply.items.joinToString(",", "[", "]").toByteArray()
                        val sent =
                            reply.items
                                .take(reply.keep)
                                .joinToString(",", "[", ",")
                                .toByteArray()
                        out.write(head(200, "OK", body.size.takeIf { reply.lengthKnown }))
                        out.write(sent)
                        // The client reads the items sent before the connection drops: a drop
                        // throws away what the client has received but not yet read.
                        out.flush()
                        Thread.sleep(CUT_PAUSE_MS)
                    }

                    is Answer.Status -> {
                        val body = "{}".toByteArray()
                        out.write(head(reply.code, reply.reason, body.size))
                        out.write(body)
                    }
                }
                out.flush()
            } catch (_: IOException) {
                // The client gave up.
            }
        }
    }

    private fun head(
        code: Int,
        reason: String,
        length: Int?,
    ): ByteArray {
        val lengthLine = length?.let { "Content-Length: $it\r\n" }.orEmpty()
        return "HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\n${lengthLine}Connection: close\r\n\r\n".toByteArray()
    }

    private fun queryOf(target: String): Map<String, String> =
        target
            .substringAfter('?', "")
            .split('&')
            .filter { it.isNotEmpty() }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }

    override fun close() {
        server.close()
    }

    companion object {
        private const val CUT_PAUSE_MS = 300L

        // Long enough that the items sent before a cut fill the client's read buffer: the client
        // reads them before the cut, as it does the start of a long list.
        private val PLOT = "x".repeat(20_000)

        fun category(id: String): String = """{"category_id":"$id","category_name":"Category $id","parent_id":0}"""

        fun stream(
            id: Int,
            categoryId: String,
        ): String = """{"num":$id,"name":"Item $id","stream_id":$id,"category_id":"$categoryId","description":"$PLOT"}"""

        fun series(
            id: Int,
            categoryId: String,
        ): String = """{"num":$id,"name":"Show $id","series_id":$id,"category_id":"$categoryId","plot":"$PLOT"}"""
    }
}
