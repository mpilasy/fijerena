package org.njarasoa.fijerena.core.network.jellyfin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SkipType
import java.net.InetSocketAddress

/**
 * The chapters and media segments that Jellyfin gives: the ticks to milliseconds, the type mapping and
 * the filtering, and the two server calls against a local socket. The JSON is written by hand, with
 * made-up ids and names.
 */
class JellyfinSkipDataTest {
    private val json = Json { ignoreUnknownKeys = true }

    private var status = 200
    private var body = "{}"
    private val queries = mutableMapOf<String, String>()

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                queries[exchange.requestURI.path] = exchange.requestURI.rawQuery.orEmpty()
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
                exchange.close()
            }
            start()
        }
    private val api =
        JellyfinApiService("http://127.0.0.1:${server.address.port}", "device").apply {
            restoreSession("token", "user1")
        }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun segments(text: String) = json.decodeFromString<JellyfinMediaSegmentsResponse>(text).items.toSkipSegments()

    @Test
    fun `ticks become milliseconds and the types map`() {
        val result =
            segments(
                """{"Items":[
                  {"Id":"s1","ItemId":"i1","Type":"Intro","StartTicks":0,"EndTicks":210000000},
                  {"Id":"s2","ItemId":"i1","Type":"Outro","StartTicks":30000000000,"EndTicks":32500000000},
                  {"Id":"s3","ItemId":"i1","Type":"Recap","StartTicks":1000000,"EndTicks":50000000},
                  {"Id":"s4","ItemId":"i1","Type":"Preview","StartTicks":20000000000,"EndTicks":20500000000}
                ],"TotalRecordCount":4,"StartIndex":0}""",
            )

        assertEquals(
            listOf(
                SkipSegment(SkipType.INTRO, 0, 21_000),
                SkipSegment(SkipType.RECAP, 100, 5_000),
                SkipSegment(SkipType.PREVIEW, 2_000_000, 2_050_000),
                SkipSegment(SkipType.OUTRO, 3_000_000, 3_250_000),
            ).sortedBy { it.startMs },
            result,
        )
    }

    @Test
    fun `commercial, unknown, new and missing types are left out`() {
        val result =
            segments(
                """{"Items":[
                  {"Type":"Commercial","StartTicks":0,"EndTicks":100000000},
                  {"Type":"Unknown","StartTicks":0,"EndTicks":100000000},
                  {"Type":"Intermission","StartTicks":0,"EndTicks":100000000},
                  {"StartTicks":0,"EndTicks":100000000},
                  {"Type":"intro","StartTicks":0,"EndTicks":100000000},
                  {"Type":"Intro","StartTicks":0,"EndTicks":100000000}
                ]}""",
            )

        assertEquals(listOf(SkipSegment(SkipType.INTRO, 0, 10_000)), result)
    }

    @Test
    fun `a segment that does not end after it starts is dropped`() {
        val result =
            segments(
                """{"Items":[
                  {"Type":"Intro","StartTicks":50000000,"EndTicks":50000000},
                  {"Type":"Outro","StartTicks":90000000,"EndTicks":10000000},
                  {"Type":"Recap","StartTicks":0,"EndTicks":0},
                  {"Type":"Preview","StartTicks":5000,"EndTicks":9000}
                ]}""",
            )

        // The last one is under a millisecond long once the ticks become milliseconds (0 ms to 0 ms).
        assertTrue(result.isEmpty())
    }

    @Test
    fun `segments come back sorted by start`() {
        val result =
            segments(
                """{"Items":[
                  {"Type":"Outro","StartTicks":30000000000,"EndTicks":31000000000},
                  {"Type":"Intro","StartTicks":10000000,"EndTicks":200000000}
                ]}""",
            )

        assertEquals(listOf(SkipType.INTRO, SkipType.OUTRO), result.map { it.type })
    }

    @Test
    fun `an empty answer gives no segments`() {
        assertTrue(segments("""{"Items":[],"TotalRecordCount":0}""").isEmpty())
        assertTrue(segments("{}").isEmpty())
    }

    @Test
    fun `chapters map ticks to milliseconds and a missing name to an empty title`() {
        val item =
            json.decodeFromString<JellyfinItem>(
                """{"Id":"i1","Name":"Harbour Lights","Type":"Movie","Chapters":[
                  {"Name":"Docks","StartPositionTicks":0},
                  {"StartPositionTicks":6000000000},
                  {"Name":"Storm"}
                ]}""",
            )

        assertEquals(
            listOf(ChapterMark("Docks", 0), ChapterMark("Storm", 0), ChapterMark("", 600_000)),
            item.chapters.toChapterMarks(),
        )
    }

    @Test
    fun `an item with no chapters key has an empty list`() {
        val item = json.decodeFromString<JellyfinItem>("""{"Id":"i1","Name":"Night Desk","Type":"Episode"}""")

        assertTrue(item.chapters.toChapterMarks().isEmpty())
    }

    @Test
    fun `the segments call reads the answer from the segments path`() {
        body = """{"Items":[{"Type":"Intro","StartTicks":0,"EndTicks":210000000}],"TotalRecordCount":1}"""

        val result = runBlocking { api.getMediaSegments("item1") }.getOrThrow().toSkipSegments()

        assertEquals(listOf(SkipSegment(SkipType.INTRO, 0, 21_000)), result)
        assertTrue("/MediaSegments/item1" in queries)
    }

    @Test
    fun `the segments call fails on an old server's 404`() {
        status = 404
        body = "Not Found"

        assertTrue(runBlocking { api.getMediaSegments("item1") }.isFailure)
    }

    @Test
    fun `the segments call fails on a malformed answer`() {
        body = """{"Items":[{"Type":"Intro","StartTicks":"soon"}"""

        assertTrue(runBlocking { api.getMediaSegments("item1") }.isFailure)
    }

    @Test
    fun `the item call asks for chapters only when told to`() {
        body = """{"Id":"i1","Name":"Harbour Lights","Type":"Movie","Chapters":[{"Name":"Docks","StartPositionTicks":0}]}"""

        val plain = runBlocking { api.getItemById("i1") }.getOrThrow()
        val fieldsPlain = queries.getValue("/Users/user1/Items/i1")
        val withChapters = runBlocking { api.getItemById("i1", withChapters = true) }.getOrThrow()
        val fieldsWithChapters = queries.getValue("/Users/user1/Items/i1")

        assertTrue("Chapters" !in fieldsPlain)
        assertTrue("Chapters" in fieldsWithChapters)
        assertEquals(1, withChapters.chapters.size)
        assertEquals(1, plain.chapters.size)
    }
}
