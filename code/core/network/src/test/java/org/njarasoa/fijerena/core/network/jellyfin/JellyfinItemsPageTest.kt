package org.njarasoa.fijerena.core.network.jellyfin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixture
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.time.Instant

/**
 * [JellyfinApiService.getItemsPage], the catalogue sync's call, against a local socket: the query it
 * sends (paging, fields, no user state, no collection in place of its films, changes since a date,
 * missing episodes left out) and the
 * page it reads, with the server's clock from the `Date` header. The fixture is written by hand,
 * with placeholder ids and titles.
 */
class JellyfinItemsPageTest {
    private val queries = mutableListOf<Map<String, String>>()

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                queries +=
                    exchange.requestURI.rawQuery
                        .orEmpty()
                        .split('&')
                        .filter { it.isNotEmpty() }
                        .associate { part ->
                            val (key, value) = part.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                            key to URLDecoder.decode(value, "UTF-8")
                        }
                val body = fixture("jellyfin/var-users_items-page.json").toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
                exchange.close()
            }
            start()
        }
    private val api =
        JellyfinApiService("http://127.0.0.1:${server.address.port}", "device").apply {
            restoreSession("token", "00000000000000000000000000000b01")
        }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `a content page asks for the fields and one page, never the user state`() {
        val page =
            runBlocking {
                api.getItemsPage("lib1", "Movie", 300, 300, JellyfinCatalogueSync.CONTENT_FIELDS, minDateLastSaved = "2026-11-20T09:59:00Z")
            }.getOrThrow()

        val query = queries.single()
        assertEquals("lib1", query["ParentId"])
        assertEquals("Movie", query["IncludeItemTypes"])
        assertEquals("true", query["Recursive"])
        // Each film, not its collection in place of it (Kung Fu Panda 2 was missing, 2026-12-12).
        assertEquals("false", query["CollapseBoxSetItems"])
        assertEquals("300", query["StartIndex"])
        assertEquals("300", query["Limit"])
        assertEquals("false", query["EnableUserData"])
        assertEquals("SortName", query["SortBy"])
        assertEquals(JellyfinCatalogueSync.CONTENT_FIELDS, query["Fields"])
        assertEquals("2026-11-20T09:59:00Z", query["MinDateLastSaved"])
        assertFalse("IsMissing" in query)

        assertEquals(302, page.totalRecordCount)
        assertEquals(listOf("Film 1", "Film 2"), page.items.map { it.name })
        assertEquals("2026-11-01T08:30:00.0000000Z", page.items[0].dateLastSaved)
        assertEquals("2026-10-01T08:30:00.0000000Z", page.items[0].dateCreated)
        assertEquals("2001-05-04T00:00:00.0000000Z", page.items[0].premiereDate)
        assertEquals("1001", JellyfinCatalogueSync.tmdbId(page.items[0]))
        assertEquals("1002", JellyfinCatalogueSync.tmdbId(page.items[1]))
        // The local server stamps its own Date header: the clock of this machine, to the second.
        val serverDateMs = requireNotNull(page.serverDateMs)
        assertTrue(kotlin.math.abs(System.currentTimeMillis() - serverDateMs) < 60_000L)
    }

    @Test
    fun `an id page asks for no fields and no images, and episodes leave out the missing ones`() {
        runBlocking { api.getItemsPage("lib2", "Episode", 0, 1000, fields = null) }.getOrThrow()

        val query = queries.single()
        assertEquals("false", query["EnableImages"])
        assertEquals("false", query["IsMissing"])
        assertFalse("Fields" in query)
        assertFalse("MinDateLastSaved" in query)
    }

    @Test
    fun `an HTTP date reads as epoch milliseconds`() {
        assertEquals(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli(), httpDateMs("Tue, 01 Dec 2026 10:00:00 GMT"))
        assertNull(httpDateMs("yesterday"))
        assertTrue(queries.isEmpty())
    }
}
