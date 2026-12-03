package org.njarasoa.fijerena.core.player.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import java.net.Inet6Address
import java.net.InetSocketAddress

/**
 * The address the last stream request connected to, after every redirect ("185.245.1.75:80 · IPv4"),
 * for Stats for Nerds. A panel redirects a film to another address; the stream URL does not show it.
 * In memory only.
 */
object StreamConnection {
    private val state = MutableStateFlow<String?>(null)
    val last: StateFlow<String?> = state

    private val filmUrl = MutableStateFlow<String?>(null)

    /** The address of the last film or episode the player asked for, before any redirect. In memory only; it holds the login. */
    val lastFilmUrl: String? get() = filmUrl.value

    /** Notes the address of each film or episode request, for the stream test (StreamProbe). */
    internal val filmRecorder =
        Interceptor { chain ->
            filmUrl.value =
                chain
                    .call()
                    .request()
                    .url
                    .toString()
            chain.proceed(chain.request())
        }

    /** Records each hop's connection; the last one is the address the stream plays from. */
    internal val recorder =
        Interceptor { chain ->
            chain
                .connection()
                ?.route()
                ?.socketAddress
                ?.let { state.value = describe(it) }
            chain.proceed(chain.request())
        }

    fun describe(address: InetSocketAddress): String {
        val ip = address.address ?: return address.hostString
        val host = ip.hostAddress?.substringBefore('%') ?: address.hostString
        return if (ip is Inet6Address) "[$host]:${address.port} · IPv6" else "$host:${address.port} · IPv4"
    }
}
