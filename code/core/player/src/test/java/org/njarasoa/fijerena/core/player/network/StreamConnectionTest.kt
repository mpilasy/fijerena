package org.njarasoa.fijerena.core.player.network

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress

class StreamConnectionTest {
    @Test
    fun `an IPv4 address shows with its port`() {
        val address = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 7)), 80)
        assertEquals("203.0.113.7:80 · IPv4", StreamConnection.describe(address))
    }

    @Test
    fun `an IPv6 address shows in brackets`() {
        val bytes =
            ByteArray(16).also {
                it[0] = 0x00
                it[1] = 0x64
                it[2] = 0xff.toByte()
                it[3] = 0x9b.toByte()
                it[12] = 203.toByte()
                it[13] = 0
                it[14] = 113
                it[15] = 7
            }
        assertEquals(
            "[64:ff9b:0:0:0:0:cb00:7107]:80 · IPv6",
            StreamConnection.describe(InetSocketAddress(InetAddress.getByAddress(bytes), 80)),
        )
    }
}
