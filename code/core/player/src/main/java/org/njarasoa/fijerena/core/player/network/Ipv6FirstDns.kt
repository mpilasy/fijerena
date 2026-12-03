package org.njarasoa.fijerena.core.player.network

import okhttp3.Dns
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Puts a host's IPv6 addresses before its IPv4 addresses, in the order [delegate] gave them.
 *
 * On an IPv6-only mobile network, an IPv4 socket goes through the phone's CLAT and the carrier's
 * NAT64, and a panel behind Cloudflare answers it with a redirect to a bare IPv4 server, which
 * reads at about 1 Mbps. An IPv6 socket reaches the host natively and stays on it. Product X
 * connects this way. OkHttp falls back to the next address if IPv6 does not connect.
 */
class Ipv6FirstDns(
    private val delegate: Dns,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> = delegate.lookup(hostname).sortedBy { it !is Inet6Address }
}
