package org.njarasoa.fijerena.core.network.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The `keywords` part of a details response: a film's and a show's come under different names. */
class TmdbKeywordsTest {
    private fun details(json: String) = TmdbJson.decodeFromString(TmdbRecommendation.serializer(), json)

    @Test
    fun `a film's keywords come in keywords`() {
        val film = details("""{"id":1,"keywords":{"keywords":[{"id":1,"name":"martial arts"},{"id":2,"name":"kung fu"}]}}""")
        assertEquals(listOf("martial arts", "kung fu"), film.keywords!!.names)
    }

    @Test
    fun `a show's keywords come in results`() {
        val show = details("""{"id":1,"keywords":{"results":[{"id":3,"name":"sitcom"}]}}""")
        assertEquals(listOf("sitcom"), show.keywords!!.names)
    }

    @Test
    fun `blank and repeated names are left out`() {
        val film = details("""{"id":1,"keywords":{"keywords":[{"name":" "},{"name":"panda"},{"name":"panda "},{}]}}""")
        assertEquals(listOf("panda"), film.keywords!!.names)
    }

    @Test
    fun `details without the keywords part have none`() {
        assertNull(details("""{"id":1}""").keywords)
    }
}
