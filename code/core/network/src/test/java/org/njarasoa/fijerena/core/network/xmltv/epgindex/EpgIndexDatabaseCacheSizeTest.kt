package org.njarasoa.fijerena.core.network.xmltv.epgindex

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.network.BundledSqlite

class EpgIndexDatabaseCacheSizeTest {
    @Test
    fun `low-RAM devices get tighter SQLite cache limits than 3 GB+ devices`() {
        val twoGb = 2L * 1024 * 1024 * 1024
        val threeGb = 3L * 1024 * 1024 * 1024

        assertEquals(-4_000, EpgIndexDatabase.steadyCacheSizeKb(twoGb))
        assertEquals(-12_000, EpgIndexDatabase.bulkCacheSizeKb(twoGb))

        assertEquals(-4_000, EpgIndexDatabase.steadyCacheSizeKb(EpgIndexDatabase.LOW_RAM_THRESHOLD_BYTES))
        assertEquals(-12_000, EpgIndexDatabase.bulkCacheSizeKb(EpgIndexDatabase.LOW_RAM_THRESHOLD_BYTES))

        assertEquals(-8_000, EpgIndexDatabase.steadyCacheSizeKb(threeGb))
        assertEquals(-32_000, EpgIndexDatabase.bulkCacheSizeKb(threeGb))

        // Unknown RAM falls back safely to the standard limits.
        assertEquals(-8_000, EpgIndexDatabase.steadyCacheSizeKb(0L))
        assertEquals(-32_000, EpgIndexDatabase.bulkCacheSizeKb(0L))
    }

    @Test
    fun `releaseMemory is a safe no-op on the JVM`() {
        assertEquals(0, BundledSqlite.releaseMemory())
    }
}
