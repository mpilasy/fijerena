package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test

class DurationStatTest {
    @Test
    fun `a film shows its length, also while it buffers`() {
        assertEquals("1:37:36", durationStat(5_856_000L, isLive = false, live = "Live", unknown = "N/A"))
    }

    @Test
    fun `a film whose length is not known yet is not called live`() {
        assertEquals("N/A", durationStat(C.TIME_UNSET, isLive = false, live = "Live", unknown = "N/A"))
    }

    @Test
    fun `a live stream with no length is live`() {
        assertEquals("Live", durationStat(C.TIME_UNSET, isLive = true, live = "Live", unknown = "N/A"))
    }
}
