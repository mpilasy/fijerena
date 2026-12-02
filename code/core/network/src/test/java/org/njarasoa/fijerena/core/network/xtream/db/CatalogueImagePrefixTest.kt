package org.njarasoa.fijerena.core.network.xtream.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of [CatalogueImagePrefix]: the stored form and the choice of the start. */
class CatalogueImagePrefixTest {
    private val poster = "https://image.example.invalid/t/p/w600_and_h900_bestv2/"
    private val backdrop = "https://image.example.invalid/t/p/w1280/"

    @Test
    fun `an address comes back exactly from its stored form`() {
        val addresses =
            listOf(
                "${poster}abc.jpg",
                "http://other.example.invalid/logos/1.png",
                "${backdrop}a.jpg,${backdrop}b.jpg,http://other.example.invalid/c.jpg",
                "",
                poster,
                "http://proxy.example.invalid/?u=${poster}x.jpg",
            )
        for (address in addresses) {
            for (prefix in listOf(poster, backdrop, null)) {
                val stored = CatalogueImagePrefix.encode(address, prefix)
                assertEquals(address, CatalogueImagePrefix.decode(stored, prefix))
            }
        }
        assertNull(CatalogueImagePrefix.encode(null, poster))
    }

    @Test
    fun `the stored form holds a marker for each copy of the start`() {
        assertEquals("\u0001abc.jpg", CatalogueImagePrefix.encode("${poster}abc.jpg", poster))
        assertEquals("\u0001a.jpg,\u0001b.jpg", CatalogueImagePrefix.encode("${backdrop}a.jpg,${backdrop}b.jpg", backdrop))
        // An address without the start is stored whole.
        assertEquals("http://other.example.invalid/1.png", CatalogueImagePrefix.encode("http://other.example.invalid/1.png", poster))
    }

    @Test
    fun `a marker the server sent is dropped, so it cannot read as the start`() {
        assertEquals("http://a.example.invalid/x.png", CatalogueImagePrefix.encode("http://a.example.invalid/\u0001x.png", null))
        assertEquals("\u0001x.jpg", CatalogueImagePrefix.encode("$poster\u0001x.jpg", poster))
    }

    @Test
    fun `the choice is the start that saves the most bytes, ending with a slash`() {
        val values =
            (1..70).map { "${poster}file$it.jpg" } +
                (1..30).map { "http://panel.example.invalid/stalker_portal/screenshots/$it/$it.jpg" }
        assertEquals(poster, CatalogueImagePrefix.choose(values))
    }

    @Test
    fun `a long start shared by fewer addresses can win against a short one shared by all`() {
        val long = "http://panel.example.invalid/stalker_portal/misc/logos/320/"
        val values = (1..60).map { "$long$it.png" } + (1..40).map { "http://panel.example.invalid/picons/$it.png" }
        // 60 × 58 against 100 × 28 for "http://panel.example.invalid/".
        assertEquals(long, CatalogueImagePrefix.choose(values))
    }

    @Test
    fun `backdrop lists count each address`() {
        val values = (1..10).map { "${backdrop}a$it.jpg,${backdrop}b$it.jpg" }
        assertEquals(backdrop, CatalogueImagePrefix.choose(values))
        assertEquals(20L * (backdrop.length - 1), CatalogueImagePrefix.saving(values, backdrop))
    }

    @Test
    fun `no start is chosen from nothing or from starts that are too short`() {
        assertNull(CatalogueImagePrefix.choose(emptyList()))
        assertNull(CatalogueImagePrefix.choose(listOf("a/b.png", "/x.png")))
    }

    @Test
    fun `a Jellyfin source's addresses share the server's Items folder`() {
        val server = "https://jellyfin.example.invalid:8096/Items/"
        val values = (1..20).map { "$server${"%032x".format(it)}/Images/Primary?maxHeight=400&tag=t$it" }
        assertEquals(server, CatalogueImagePrefix.choose(values))
    }

    @Test
    fun `the stored start changes only when it saves less than 3 4 of the best`() {
        assertFalse(CatalogueImagePrefix.worthChanging(stored = 75, best = 100))
        assertTrue(CatalogueImagePrefix.worthChanging(stored = 74, best = 100))
    }

    @Test
    fun `a sample keeps at most its size, the same way each time`() {
        fun sample() =
            CatalogueImagePrefix.Sample().apply {
                (1..5_000).forEach { add("${poster}$it.jpg") }
                add(null)
                add("")
            }
        val a = sample()
        val b = sample()
        assertEquals(poster, a.best())
        assertEquals(a.saving(poster), b.saving(poster))
        assertEquals(CatalogueImagePrefix.SAMPLE_SIZE.toLong() * (poster.length - 1), a.saving(poster))
    }

    @Test
    fun `a first write chooses a start only from a big enough batch, and none while a change runs`() {
        val few = (1 until CatalogueImagePrefix.MIN_FIRST_BATCH).map { "${poster}$it.jpg" }
        val enough = (1..CatalogueImagePrefix.MIN_FIRST_BATCH).map { "${poster}$it.jpg" }
        val create = { prefix: String -> CatalogueImagePrefixEntity(1L, "VOD", prefix) }
        assertNull(CatalogueImagePrefix.writePrefix(null, { few }, create))
        assertEquals(poster, CatalogueImagePrefix.writePrefix(null, { enough }, create))
        val changing = CatalogueImagePrefixEntity(1L, "VOD", poster, nextPrefix = backdrop)
        assertNull(CatalogueImagePrefix.writePrefix(changing, { enough }, create))
        assertEquals(poster, CatalogueImagePrefix.writePrefix(changing.copy(nextPrefix = null), { emptyList() }, create))
    }
}
