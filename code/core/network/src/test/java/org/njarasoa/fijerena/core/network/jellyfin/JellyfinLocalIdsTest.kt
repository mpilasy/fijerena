package org.njarasoa.fijerena.core.network.jellyfin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Freezes [JellyfinLocalIds]: watch history and favourites keep these ids from Phase 2 on, so a
 * change here would lose them. Change a value only with a migration of every stored id.
 */
class JellyfinLocalIdsTest {
    @Test
    fun `the hash is the first 8 hex digits, without the top bit`() {
        assertEquals(0x1a2b3c4d, JellyfinLocalIds.hash("1a2b3c4d000000000000000000000001"))
        assertEquals(0x21b2c3d4, JellyfinLocalIds.hash("a1b2c3d4e5f60718293a4b5c6d7e8f90"))
        assertEquals(565_363_668, JellyfinLocalIds.hash("a1b2c3d4e5f60718293a4b5c6d7e8f90"))
        assertEquals(0x7fffffff, JellyfinLocalIds.hash("ffffffffffffffffffffffffffffffff"))
    }

    @Test
    fun `dashes and upper case give the same id`() {
        assertEquals(0x21b2c3d4, JellyfinLocalIds.hash("A1B2C3D4-E5F6-0718-293A-4B5C6D7E8F90"))
        assertEquals("a1b2c3d4e5f60718293a4b5c6d7e8f90", JellyfinLocalIds.normalize("A1B2C3D4-E5F6-0718-293A-4B5C6D7E8F90"))
    }

    @Test
    fun `the hash is never 0`() {
        assertEquals(1, JellyfinLocalIds.hash("00000000000000000000000000000001"))
        assertEquals(1, JellyfinLocalIds.hash("80000000000000000000000000000001"))
    }

    @Test
    fun `an id that is not hex still gives a positive id`() {
        assertEquals("not-a-jellyfin-id".hashCode() and 0x7fffffff, JellyfinLocalIds.hash("not-a-jellyfin-id"))
        assertTrue(JellyfinLocalIds.hash("not-a-jellyfin-id") > 0)
    }

    @Test
    fun `the slots follow the hash and go back to 1 after the largest id`() {
        assertEquals((0x1a2b3c4d..0x1a2b3c54).toList(), JellyfinLocalIds.slots("1a2b3c4d000000000000000000000001").toList())
        assertEquals(listOf(0x7fffffff, 1, 2, 3, 4, 5, 6, 7), JellyfinLocalIds.slots("ffffffff000000000000000000000001").toList())
    }

    @Test
    fun `an item keeps its slot, a new one takes the first free slot`() {
        val a = "0abcdef0000000000000000000000001"
        val b = "0abcdef0000000000000000000000002"
        val c = "0abcdef0000000000000000000000003"
        val d = "0abcdef0000000000000000000000004"

        // b is in the second slot, a third item holds the first: a takes the third.
        val resolved = JellyfinLocalIds.resolve(listOf(a, b, d), mapOf(0x0abcdef0 to c, 0x0abcdef1 to b))

        assertEquals(JellyfinLocalIds.Slot(0x0abcdef2, existed = false), resolved[a])
        assertEquals(JellyfinLocalIds.Slot(0x0abcdef1, existed = true), resolved[b])
        assertEquals(JellyfinLocalIds.Slot(0x0abcdef3, existed = false), resolved[d])
    }

    @Test
    fun `an item finds its own slot even after a free one`() {
        val a = "0abcdef0000000000000000000000001"
        val resolved = JellyfinLocalIds.resolve(listOf(a), mapOf(0x0abcdef3 to a))

        assertEquals(JellyfinLocalIds.Slot(0x0abcdef3, existed = true), resolved[a])
    }

    @Test
    fun `an item with all its slots taken gets none`() {
        val taken = (0..7).associate { 0x0abcdef0 + it to "other$it" }

        assertTrue(JellyfinLocalIds.resolve(listOf("0abcdef0000000000000000000000009"), taken).isEmpty())
    }
}
