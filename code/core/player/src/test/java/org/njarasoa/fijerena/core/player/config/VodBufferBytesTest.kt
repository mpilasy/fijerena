package org.njarasoa.fijerena.core.player.config

import org.junit.Assert.assertEquals
import org.junit.Test

/** The VOD byte cap scales with the device's heap, within a floor and a ceiling. */
class VodBufferBytesTest {
    private val mb = 1024 * 1024

    @Test
    fun `a 512 MB large heap gets a 128 MB cap`() {
        assertEquals(128 * mb, NetworkBufferProfile.vodTargetBufferBytes(512))
    }

    @Test
    fun `a small heap keeps the 64 MB floor`() {
        assertEquals(NetworkBufferProfile.VOD_TARGET_BUFFER_BYTES, NetworkBufferProfile.vodTargetBufferBytes(192))
    }

    @Test
    fun `a huge heap stops at the ceiling`() {
        assertEquals(NetworkBufferProfile.VOD_TARGET_BUFFER_BYTES_MAX, NetworkBufferProfile.vodTargetBufferBytes(4096))
    }

    @Test
    fun `VOD keeps no back buffer, which would eat the byte cap`() {
        assertEquals(0, NetworkBufferProfile.WIFI_VOD_BACK_BUFFER_MS)
        assertEquals(0, NetworkBufferProfile.CELLULAR_VOD_BACK_BUFFER_MS)
    }

    @Test
    fun `2 GB TV box stays on tighter VOD and live buffer caps even with 512 MB largeHeap`() {
        val twoGb = 2L * 1024 * 1024 * 1024
        val fourGb = 4L * 1024 * 1024 * 1024

        assertEquals(NetworkBufferProfile.VOD_TARGET_BUFFER_BYTES, NetworkBufferProfile.vodTargetBufferBytes(512, twoGb))
        assertEquals(128 * mb, NetworkBufferProfile.vodTargetBufferBytes(512, fourGb))

        assertEquals(NetworkBufferProfile.LIVE_TARGET_BUFFER_BYTES_LOW_RAM, NetworkBufferProfile.liveTargetBufferBytes(twoGb))
        assertEquals(NetworkBufferProfile.LIVE_TARGET_BUFFER_BYTES, NetworkBufferProfile.liveTargetBufferBytes(fourGb))
        assertEquals(NetworkBufferProfile.LIVE_TARGET_BUFFER_BYTES, NetworkBufferProfile.liveTargetBufferBytes(0L))
    }
}
