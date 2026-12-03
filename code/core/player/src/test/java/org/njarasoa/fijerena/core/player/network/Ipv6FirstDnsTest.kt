package org.njarasoa.fijerena.core.player.network

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

class Ipv6FirstDnsTest {
    private val v4 = InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 7))
    private val v4b = InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 8))
    private val v6 = InetAddress.getByAddress(ByteArray(16).also { it[15] = 1 })
    private val v6b = InetAddress.getByAddress(ByteArray(16).also { it[15] = 2 })

    @Test
    fun `IPv6 addresses come first and each family keeps its order`() {
        val dns = Ipv6FirstDns(Dns { listOf(v4, v4b, v6, v6b) })
        assertEquals(listOf(v6, v6b, v4, v4b), dns.lookup("host.example"))
    }

    @Test
    fun `a host with IPv4 only is unchanged`() {
        val dns = Ipv6FirstDns(Dns { listOf(v4, v4b) })
        assertEquals(listOf(v4, v4b), dns.lookup("host.example"))
    }
}
