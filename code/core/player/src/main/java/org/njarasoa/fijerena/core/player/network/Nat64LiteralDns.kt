package org.njarasoa.fijerena.core.player.network

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import okhttp3.Dns
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * For a stream's bare IPv4 address (an Xtream panel redirects a live channel, a film or an episode
 * to one, for example "185.245.1.75"): on an IPv6-only network with a NAT64 prefix (mobile data on many
 * carriers), the IPv6 address of the carrier's NAT64 first, then the IPv4 address.
 *
 * Java parses an IPv4 literal itself, so the connection went through the phone's IPv4 translation
 * (CLAT). Android's native resolver, which FFmpeg uses (mpv, Product X), gives the NAT64 IPv6 address
 * instead. On mobile data a film came in at a flat 1.1 to 1.4 Mbit/s in the app and in Product X's
 * ExoPlayer, while Product X's mpv played the same file at full speed.
 *
 * A host name (Jellyfin, a panel's name) goes to [delegate] unchanged, and so does every address
 * on a network with no NAT64 prefix (Wi-Fi, Ethernet). If the IPv6 address does not connect,
 * OkHttp tries the IPv4 address next.
 */
internal class Nat64LiteralDns(
    private val delegate: Dns,
    private val nat64Prefix: () -> Pair<ByteArray, Int>?,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val v4 = ipv4Literal(hostname) ?: return delegate.lookup(hostname)
        val (prefix, length) = nat64Prefix() ?: return listOf(v4)
        val v6 = synthesize(prefix, length, v4) ?: return listOf(v4)
        return listOf(v6, v4)
    }

    companion object {
        private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        /** [hostname] as an IPv4 address when it is a dotted IPv4 literal, else null. No lookup. */
        fun ipv4Literal(hostname: String): Inet4Address? {
            val parts =
                IPV4
                    .matchEntire(hostname)
                    ?.groupValues
                    ?.drop(1)
                    ?.map { it.toInt() } ?: return null
            if (parts.any { it > 255 }) return null
            return InetAddress.getByAddress(hostname, ByteArray(4) { parts[it].toByte() }) as Inet4Address
        }

        /**
         * The IPv6 address that embeds [v4] in a /96 NAT64 prefix (RFC 6052: the last 32 bits);
         * null for another prefix length, which carriers rarely use.
         */
        fun synthesize(
            prefix: ByteArray,
            prefixLength: Int,
            v4: Inet4Address,
        ): Inet6Address? {
            if (prefixLength != 96 || prefix.size != 16) return null
            val bytes = prefix.copyOf()
            v4.address.copyInto(bytes, destinationOffset = 12)
            return InetAddress.getByAddress(null, bytes) as Inet6Address
        }

        /** The active network's NAT64 prefix and its length (Android 11 and later); null when it has none. */
        fun activeNat64Prefix(context: Context): Pair<ByteArray, Int>? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
                val prefix = cm.getLinkProperties(cm.activeNetwork ?: return null)?.nat64Prefix ?: return null
                prefix.rawAddress to prefix.prefixLength
            } catch (e: Exception) {
                // cancellation-ok: non-suspend
                null
            }
        }
    }
}
