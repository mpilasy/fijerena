package org.njarasoa.fijerena.core.network.xtream.manager

import org.junit.Assert.assertEquals
import org.junit.Test

/** The wait before the next restore of a source that failed in a row grows, then stops growing. */
class RestoreRetryAfterTest {
    @Test
    fun `the wait doubles with each failure in a row`() {
        assertEquals(15_000L, restoreRetryAfterMs(1))
        assertEquals(30_000L, restoreRetryAfterMs(2))
        assertEquals(60_000L, restoreRetryAfterMs(3))
        assertEquals(120_000L, restoreRetryAfterMs(4))
        assertEquals(240_000L, restoreRetryAfterMs(5))
    }

    @Test
    fun `the wait stops at five minutes`() {
        assertEquals(300_000L, restoreRetryAfterMs(6))
        assertEquals(300_000L, restoreRetryAfterMs(50))
    }

    @Test
    fun `no failure yet waits the first step`() {
        assertEquals(15_000L, restoreRetryAfterMs(0))
    }
}
