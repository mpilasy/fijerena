package org.njarasoa.fijerena.core.player.network

import android.util.Log
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import org.njarasoa.fijerena.core.player.diagnostics.ConnectionLog
import java.io.File
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * The DNS over HTTPS services this device can use (Settings → This Device → DNS over HTTPS).
 * [key] is the stored value. A built-in service has its [url] and [bootstrap] addresses: the app
 * connects to the service at these addresses, so it does not ask the device DNS (which the
 * internet provider can read and change) where the service is. [brand] is the name to show.
 */
enum class DohService(
    val key: String,
    val brand: String?,
    val url: String?,
    val bootstrap: List<String>,
) {
    OFF("off", null, null, emptyList()),
    CLOUDFLARE(
        "cloudflare",
        "Cloudflare",
        "https://cloudflare-dns.com/dns-query",
        listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"),
    ),
    GOOGLE(
        "google",
        "Google",
        "https://dns.google/dns-query",
        listOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844"),
    ),
    QUAD9(
        "quad9",
        "Quad9",
        "https://dns.quad9.net/dns-query",
        listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9"),
    ),

    /** The https address the user typed ([SecureDns.set]). */
    CUSTOM("custom", null, null, emptyList()),
    ;

    companion object {
        /** The service stored as [key]; [OFF] for null or an unknown key. */
        fun fromKey(key: String?): DohService = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/** The DoH service in use and its address; [url] is null when DoH is off. */
data class DohChoice(
    val service: DohService,
    val url: HttpUrl?,
) {
    companion object {
        val OFF = DohChoice(DohService.OFF, null)
    }
}

/**
 * The DNS over HTTPS choice of this device, for every OkHttp call ([NetworkModule.okHttpClient]
 * and all the clients made from it). `AppSettings` sets it at start and when the setting changes;
 * the next lookup uses the new choice, so no restart is necessary. Not per profile, not synced.
 */
object SecureDns {
    /** The choice in use; [DohChoice.OFF] until [set]. */
    @Volatile
    var choice: DohChoice = DohChoice.OFF
        private set

    /** The service in use: [DohService.OFF] also when Custom has no valid address. */
    val service: DohService get() = choice.service

    /**
     * Sets the service for every lookup. Custom uses [customUrl]; Custom without a valid https
     * address ([parseCustomUrl]) is off.
     */
    fun set(
        service: DohService,
        customUrl: String?,
    ) {
        choice = choiceFor(service, customUrl)
    }

    /** The choice for [service]: its own address, [customUrl] for Custom, [DohChoice.OFF] when it has none. */
    fun choiceFor(
        service: DohService,
        customUrl: String?,
    ): DohChoice {
        val url =
            when (service) {
                DohService.OFF -> null
                DohService.CUSTOM -> customUrl?.let(::parseCustomUrl)
                else -> service.url?.toHttpUrl()
            }
        return if (url == null) DohChoice.OFF else DohChoice(service, url)
    }

    /** [text] as a DoH address: an https URL with a host name; null when it is not one. */
    fun parseCustomUrl(text: String): HttpUrl? = text.trim().toHttpUrlOrNull()?.takeIf { it.isHttps && it.host.isNotEmpty() }
}

/**
 * Resolves host names through the DoH service of [choice], else through [system]. When the DoH
 * lookup fails (no connection to the service, an HTTP error, an answer it cannot read, a Custom
 * server that the device DNS cannot find), it uses [system] for that lookup and calls
 * [onFallback]. When the service answers that the host does not exist, there is no fallback: the
 * lookup fails. A name of the home network ([isLocalName]) always goes to [system]. A new choice
 * applies at the next lookup.
 */
internal class DohResolver(
    private val system: Dns,
    private val client: () -> OkHttpClient,
    private val choice: () -> DohChoice = { SecureDns.choice },
    private val onFallback: (DohChoice, String, Exception) -> Unit = ::logFallback,
    private val build: (DohChoice, OkHttpClient, Dns) -> Dns? = { c, cl, sys -> dohBuilder(c, cl, sys)?.build() },
    private val clock: () -> Long = System::currentTimeMillis,
) : Dns {
    // While the service cannot be reached (an internet provider can block its address), every new
    // connection would wait for the DoH timeout before the fallback. After a timeout or a refused
    // connection, lookups of that choice go to the device DNS until this time; a new choice is
    // tried at once.
    @Volatile
    private var unreachable: Pair<DohChoice, Long>? = null

    // The resolver of the last choice. A new choice makes a new one; calls in progress keep theirs.
    @Volatile
    private var current: Pair<DohChoice, Dns>? = null

    override fun lookup(hostname: String): List<InetAddress> {
        val wanted = choice()
        val skip = unreachable?.let { (skipped, until) -> skipped == wanted && clock() < until } == true
        return if (wanted.url == null || isLocalName(hostname) || skip) {
            system.lookup(hostname)
        } else {
            try {
                resolverFor(wanted).lookup(hostname).sortedBy { it is Inet6Address }
            } catch (e: Exception) {
                // cancellation-ok: a blocking DNS lookup on an OkHttp thread, no coroutine
                if (isNoSuchHost(e)) throw e
                if (isUnreachable(e)) unreachable = wanted to clock() + UNREACHABLE_SKIP_MS
                onFallback(wanted, hostname, e)
                system.lookup(hostname)
            }
        }
    }

    private fun resolverFor(wanted: DohChoice): Dns {
        val known = current
        return if (known?.first == wanted) {
            known.second
        } else {
            synchronized(this) {
                val again = current
                if (again?.first == wanted) {
                    again.second
                } else {
                    // A Custom server the device DNS cannot find is a failure of DoH, not a "no
                    // such host" answer. It is not kept, so the next lookup tries again.
                    val made =
                        (
                            try {
                                build(wanted, client(), system)
                            } catch (e: UnknownHostException) {
                                throw IOException("DNS over HTTPS server not found: ${wanted.url?.host}", e)
                            }
                        ) ?: throw IOException("No DNS over HTTPS resolver for ${wanted.service.key}")
                    current = wanted to made
                    made
                }
            }
        }
    }

    companion object {
        private const val TAG = "SecureDns"
        private const val FALLBACK_LOG_INTERVAL_MS = 60_000L

        /** How long the device DNS is used alone after the DoH service could not be reached. */
        const val UNREACHABLE_SKIP_MS = 5 * 60_000L

        /** True when [e], or a cause of it, says the service could not be reached: a timeout or a refused connection. */
        fun isUnreachable(e: Throwable): Boolean =
            generateSequence(e) { it.cause }.take(5).any {
                it is java.net.SocketTimeoutException ||
                    it is java.net.ConnectException ||
                    it is java.net.NoRouteToHostException ||
                    it is java.io.InterruptedIOException
            }

        @Volatile
        private var lastFallbackLogMs = 0L

        /**
         * The endings of names that only the home network knows (the router's DNS, mDNS): a DoH
         * service answers "no such host" for them. OkHttp's own check (the public suffix list)
         * sends only names with no dot to the device DNS.
         */
        private val LOCAL_SUFFIXES =
            listOf("localhost", "local", "lan", "home", "internal", "intranet", "localdomain", "corp", "home.arpa", "fritz.box")

        /**
         * True for a name with no dot, one that ends with a home network ending ([LOCAL_SUFFIXES]),
         * or an IP address ("10.0.2.2", "192.168.68.21", "[::1]"): the device DNS reads an address
         * without a query, and a DoH service would answer "no such host" for it.
         */
        fun isLocalName(hostname: String): Boolean {
            val name = hostname.trimEnd('.').lowercase()
            val ipAddress = name.all { it.isDigit() || it == '.' } || ':' in name
            return ipAddress || '.' !in name || LOCAL_SUFFIXES.any { name == it || name.endsWith(".$it") }
        }

        /** The message of OkHttp's DnsOverHttps for a SERVFAIL answer. */
        private const val SERVFAIL_MESSAGE = "DNS server failure"

        /**
         * True when [e] says that the DoH service answered "no such host" (NXDOMAIN, or no
         * address). OkHttp 5's DnsOverHttps then throws an [UnknownHostException]; a failed
         * request to the service (no connection, an HTTP error, an answer it cannot read) throws
         * another IOException. SERVFAIL means that the service could not get an answer, so it is
         * a failure too. SecureDnsTest checks these with OkHttp's own DnsOverHttps.
         */
        fun isNoSuchHost(e: Exception): Boolean = e is UnknownHostException && e.cause == null && e.message != SERVFAIL_MESSAGE

        /**
         * The DoH resolver for [choice] (null when it is off): its queries go out through [client]
         * at the service's bootstrap addresses. A Custom server has none: [system] finds its
         * addresses once, here (it throws [UnknownHostException] when it cannot). Hosts that are
         * not public (a name with no dot) go to [system], so sources on the home network still
         * work.
         */
        fun dohBuilder(
            choice: DohChoice,
            client: OkHttpClient,
            system: Dns,
        ): DnsOverHttps.Builder? =
            choice.url?.let { url ->
                DnsOverHttps
                    .Builder()
                    .client(client)
                    .url(url)
                    .systemDns(system)
                    .bootstrapDnsHosts(
                        if (choice.service == DohService.CUSTOM) {
                            system.lookup(url.host)
                        } else {
                            choice.service.bootstrap.map(InetAddress::getByName)
                        },
                    )
            }

        /**
         * The client for DoH queries. It has its own Dispatcher: a lookup runs inside another
         * call, so queries in the same Dispatcher could wait for each other. The cache keeps the
         * answers for the time the service gives. Short timeouts: while the service cannot be
         * reached, each new connection of the app waits for one before it uses the device DNS.
         */
        fun newClient(
            system: Dns,
            cacheDir: File?,
        ): OkHttpClient =
            OkHttpClient
                .Builder()
                .dispatcher(Dispatcher())
                .dns(system)
                .connectTimeout(DOH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(DOH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(DOH_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .apply { cacheDir?.let { cache(Cache(File(it, "doh"), DOH_CACHE_BYTES)) } }
                .build()

        private const val DOH_TIMEOUT_SECONDS = 5L
        private const val DOH_CALL_TIMEOUT_SECONDS = 8L
        private const val DOH_CACHE_BYTES = 1024L * 1024L

        private fun logFallback(
            choice: DohChoice,
            hostname: String,
            e: Exception,
        ) {
            Log.w(TAG, "DNS over HTTPS (${choice.service.key}) failed for $hostname, device DNS used", e)
            // One entry a minute at most: while the service is blocked, every lookup fails.
            val now = System.currentTimeMillis()
            if (now - lastFallbackLogMs >= FALLBACK_LOG_INTERVAL_MS) {
                lastFallbackLogMs = now
                ConnectionLog.recordStream(
                    what = "DNS over HTTPS failed, device DNS used",
                    // The host only: a Custom address can carry a personal id in its path.
                    url = "https://${choice.url?.host}/",
                    detail = "Host: $hostname\n${e::class.simpleName}: ${e.message}\nCause: ${e.cause}",
                )
            }
        }
    }
}
