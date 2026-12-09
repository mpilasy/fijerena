package org.njarasoa.fijerena.core.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamMethodTextTest {
    @Test
    fun `a limit shows whole Mbps, with one decimal below 10`() {
        assertEquals("14 Mbps", limitMbps(14_000_000))
        assertEquals("140 Mbps", limitMbps(140_000_000))
        assertEquals("2.5 Mbps", limitMbps(2_500_000))
    }
}
