package org.njarasoa.fijerena.core.player.network

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class Nat64LiteralDnsTest {
    // The well-known NAT64 prefix 64:ff9b::/96.
    private val wellKnown = InetAddress.getByName("64:ff9b::").address to 96
    private val named = InetAddress.getByName("192.0.2.10")
    private val delegate = Dns { listOf(named) }

    @Test
    fun `a bare IPv4 address goes through the NAT64 prefix first, then IPv4`() {
        val dns = Nat64LiteralDns(delegate) { wellKnown }

        val addresses = dns.lookup("185.245.1.75")

        assertEquals(listOf("64:ff9b:0:0:0:0:b9f5:14b", "185.245.1.75"), addresses.map { it.hostAddress })
    }

    @Test
    fun `a host name goes to the normal lookup unchanged`() {
        val dns = Nat64LiteralDns(delegate) { wellKnown }

        assertEquals(listOf(named), dns.lookup("jellyfin.example"))
    }

    @Test
    fun `with no NAT64 prefix a bare IPv4 address stays IPv4 only`() {
        val dns = Nat64LiteralDns(delegate) { null }

        assertEquals(listOf("185.245.1.75"), dns.lookup("185.245.1.75").map { it.hostAddress })
    }

    @Test
    fun `only a dotted IPv4 literal counts, and only a 96-bit prefix is used`() {
        assertNull(Nat64LiteralDns.ipv4Literal("bearsk.xyz"))
        assertNull(Nat64LiteralDns.ipv4Literal("300.1.1.1"))
        assertNull(Nat64LiteralDns.synthesize(wellKnown.first, 64, Nat64LiteralDns.ipv4Literal("1.2.3.4")!!))
    }
}
