package org.njarasoa.fijerena.core.player.network

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * DNS over HTTPS: the service → address and bootstrap mapping, the Custom address check, and the
 * fallback to the device DNS when the DoH lookup fails (not when the service says "no such host").
 */
class SecureDnsTest {
    @After
    fun reset() = SecureDns.set(DohService.OFF, null)

    private val systemAddress = InetAddress.getByAddress("source.example", byteArrayOf(192.toByte(), 0, 2, 7))

    // The device DNS: counts its lookups, answers one fixed address.
    private var systemLookups = 0
    private val system =
        Dns { host ->
            systemLookups++
            listOf(InetAddress.getByAddress(host, systemAddress.address))
        }

    private val fallbacks = mutableListOf<String>()

    @Test
    fun `each built-in service has its address and bootstrap addresses, IPv4 first`() {
        val expected =
            mapOf(
                DohService.CLOUDFLARE to "https://cloudflare-dns.com/dns-query",
                DohService.GOOGLE to "https://dns.google/dns-query",
                DohService.QUAD9 to "https://dns.quad9.net/dns-query",
            )
        expected.forEach { (service, url) ->
            val choice = SecureDns.choiceFor(service, "https://ignored.example/dns-query")
            assertEquals(service, choice.service)
            assertEquals(url, choice.url.toString())
            // Literal addresses only: reading them never asks a DNS.
            val bootstrap = service.bootstrap.map(InetAddress::getByName)
            assertTrue(bootstrap.size >= 2)
            assertTrue(bootstrap.first() is Inet4Address)
        }
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), DohService.CLOUDFLARE.bootstrap.take(2))
        assertEquals(listOf("8.8.8.8", "8.8.4.4"), DohService.GOOGLE.bootstrap.take(2))
        assertEquals(listOf("9.9.9.9", "149.112.112.112"), DohService.QUAD9.bootstrap.take(2))
    }

    @Test
    fun `off, an unknown key and Custom without an address are off`() {
        assertEquals(DohChoice.OFF, SecureDns.choiceFor(DohService.OFF, "https://dns.example/dns-query"))
        assertEquals(DohService.OFF, DohService.fromKey(null))
        assertEquals(DohService.OFF, DohService.fromKey("nextdns"))
        assertEquals(DohService.QUAD9, DohService.fromKey("quad9"))
        assertEquals(DohChoice.OFF, SecureDns.choiceFor(DohService.CUSTOM, null))
        assertEquals(DohChoice.OFF, SecureDns.choiceFor(DohService.CUSTOM, "http://dns.example/dns-query"))
    }

    @Test
    fun `a Custom address must be https with a host name`() {
        assertEquals("https://dns.example/dns-query", SecureDns.parseCustomUrl(" https://dns.example/dns-query ").toString())
        assertEquals("https://dns.example:8443/q", SecureDns.parseCustomUrl("HTTPS://dns.example:8443/q").toString())
        listOf("", "dns.example", "http://dns.example/dns-query", "https://", "ftp://dns.example", "https:// /x").forEach {
            assertNull("'$it' is not a DoH address", SecureDns.parseCustomUrl(it))
        }
        SecureDns.set(DohService.CUSTOM, "https://dns.example/dns-query")
        assertEquals(DohService.CUSTOM, SecureDns.service)
        assertEquals("dns.example", SecureDns.choice.url?.host)
        SecureDns.set(DohService.CUSTOM, "not an address")
        assertEquals(DohService.OFF, SecureDns.service)
    }

    @Test
    fun `off, the device DNS answers`() {
        val resolver = resolver(choice = DohChoice.OFF) { _, _, _ -> error("no DoH resolver while off") }
        assertEquals(listOf(systemAddress.hostAddress), resolver.lookup("source.example").map { it.hostAddress })
        assertEquals(1, systemLookups)
    }

    @Test
    fun `a DoH service that cannot be reached falls back to the device DNS`() {
        val resolver = realResolver { throw IOException("connect timed out") }
        assertEquals(listOf(systemAddress.hostAddress), resolver.lookup("source.example").map { it.hostAddress })
        assertEquals(1, systemLookups)
        assertEquals(listOf("source.example"), fallbacks)
    }

    @Test
    fun `an HTTP error from the DoH service falls back to the device DNS`() {
        val resolver = realResolver { chain -> answer(chain, code = 503, body = ByteArray(0)) }
        assertEquals(listOf(systemAddress.hostAddress), resolver.lookup("source.example").map { it.hostAddress })
        assertEquals(listOf("source.example"), fallbacks)
    }

    @Test
    fun `no such host from the DoH service does not fall back`() {
        val resolver = realResolver { chain -> answer(chain, code = 200, body = dnsAnswer(RCODE_NXDOMAIN)) }
        try {
            resolver.lookup("blocked.example")
            fail("NXDOMAIN must fail the lookup")
        } catch (_: UnknownHostException) {
        }
        assertEquals(0, systemLookups)
        assertTrue(fallbacks.isEmpty())
    }

    @Test
    fun `an answer with no address does not fall back`() {
        val resolver = realResolver { chain -> answer(chain, code = 200, body = dnsAnswer(RCODE_NOERROR)) }
        try {
            resolver.lookup("blocked.example")
            fail("no address must fail the lookup")
        } catch (_: UnknownHostException) {
        }
        assertEquals(0, systemLookups)
    }

    @Test
    fun `an answer that cannot be read falls back`() {
        val resolver = realResolver { chain -> answer(chain, code = 200, body = byteArrayOf(1, 2, 3)) }
        assertEquals(listOf(systemAddress.hostAddress), resolver.lookup("source.example").map { it.hostAddress })
        assertEquals(listOf("source.example"), fallbacks)
    }

    @Test
    fun `a Custom server that the device DNS cannot find falls back, and is tried again`() {
        var serverFound = false
        val deviceDns =
            Dns { host ->
                systemLookups++
                if (host == "dns.example" && !serverFound) throw UnknownHostException(host)
                listOf(InetAddress.getByAddress(host, systemAddress.address))
            }
        val client = OkHttpClient.Builder().addInterceptor { chain -> answer(chain, 200, dnsAnswer(RCODE_NXDOMAIN)) }.build()
        val resolver =
            DohResolver(
                system = deviceDns,
                client = { client },
                choice = { SecureDns.choiceFor(DohService.CUSTOM, "https://dns.example/dns-query") },
                onFallback = { _, host, _ -> fallbacks += host },
                build = { c, cl, sys -> DohResolver.dohBuilder(c, cl, sys)?.resolvePrivateAddresses(true)?.build() },
            )
        assertEquals(1, resolver.lookup("source.example").size)
        assertEquals(listOf("source.example"), fallbacks)
        // Found now: the DoH answer counts, so "no such host" is not looked up again.
        serverFound = true
        try {
            resolver.lookup("blocked.example")
            fail("NXDOMAIN must fail the lookup")
        } catch (_: UnknownHostException) {
        }
        assertEquals(listOf("source.example"), fallbacks)
    }

    @Test
    fun `SERVFAIL from the DoH service falls back`() {
        val resolver = realResolver { chain -> answer(chain, code = 200, body = dnsAnswer(RCODE_SERVFAIL)) }
        assertEquals(listOf(systemAddress.hostAddress), resolver.lookup("source.example").map { it.hostAddress })
        assertEquals(listOf("source.example"), fallbacks)
    }

    @Test
    fun `a DoH answer is used, the device DNS not asked`() {
        val dohAddress = InetAddress.getByAddress("source.example", byteArrayOf(203.toByte(), 0, 113, 5))
        val resolver = resolver(choice = cloudflare()) { _, _, _ -> Dns { listOf(dohAddress) } }
        assertEquals(listOf(dohAddress), resolver.lookup("source.example"))
        assertEquals(0, systemLookups)
    }

    @Test
    fun `a new choice applies at the next lookup, the same choice keeps its resolver`() {
        var choice = DohChoice.OFF
        val built = mutableListOf<DohChoice>()
        val resolver =
            DohResolver(
                system = system,
                client = { OkHttpClient() },
                choice = { choice },
                onFallback = { _, host, _ -> fallbacks += host },
                build = { c, _, _ ->
                    built += c
                    Dns { throw UnknownHostException("$it: NXDOMAIN") }
                },
            )
        resolver.lookup("a.example")
        assertTrue(built.isEmpty())
        choice = cloudflare()
        repeat(2) { runCatching { resolver.lookup("a.example") } }
        assertEquals(listOf(cloudflare()), built)
        choice = SecureDns.choiceFor(DohService.GOOGLE, null)
        runCatching { resolver.lookup("a.example") }
        assertEquals(DohService.GOOGLE, built.last().service)
        choice = DohChoice.OFF
        assertEquals(1, resolver.lookup("a.example").size)
        assertEquals(2, systemLookups)
    }

    @Test
    fun `only a no-such-host answer stops the fallback`() {
        assertTrue(DohResolver.isNoSuchHost(UnknownHostException()))
        assertTrue(DohResolver.isNoSuchHost(UnknownHostException("DNS returned no addresses for x.example")))
        assertFalse(DohResolver.isNoSuchHost(UnknownHostException("DNS server failure")))
        assertFalse(DohResolver.isNoSuchHost(UnknownHostException("x.example").apply { initCause(IOException("reset")) }))
        assertFalse(DohResolver.isNoSuchHost(IOException("reset")))
        assertFalse(DohResolver.isNoSuchHost(IllegalStateException("no PSL")))
    }

    @Test
    fun `names of the home network go to the device DNS, not to the DoH service`() {
        val resolver = resolver(choice = cloudflare()) { _, _, _ -> Dns { throw UnknownHostException() } }
        listOf("nas", "nas.local", "jellyfin.lan", "box.fritz.box", "media.home.arpa", "NAS.LOCAL.").forEach {
            assertTrue(it, DohResolver.isLocalName(it))
            assertEquals(1, resolver.lookup(it).size)
        }
        assertTrue(fallbacks.isEmpty())
        listOf("panel.example.com", "cloudflare-dns.com", "my.homelab.io", "plan.org").forEach {
            assertFalse(it, DohResolver.isLocalName(it))
        }
    }

    @Test
    fun `an IP address goes to the device DNS, not to the DoH service`() {
        val resolver = resolver(choice = cloudflare()) { _, _, _ -> Dns { throw UnknownHostException() } }
        listOf("10.0.2.2", "192.168.68.21", "::1", "[2001:db8::1]").forEach {
            assertTrue(it, DohResolver.isLocalName(it))
            assertEquals(1, resolver.lookup(it).size)
        }
        assertTrue(fallbacks.isEmpty())
    }

    @Test
    fun `after a timeout the device DNS is used alone for a while, then DoH is tried again`() {
        var now = 0L
        var dohLookups = 0
        val resolver =
            DohResolver(
                system = system,
                client = { OkHttpClient() },
                choice = { cloudflare() },
                onFallback = { _, host, _ -> fallbacks += host },
                build = { _, _, _ ->
                    Dns {
                        dohLookups++
                        throw IOException("timeout", java.net.SocketTimeoutException("connect timed out"))
                    }
                },
                clock = { now },
            )
        resolver.lookup("panel.example.com")
        resolver.lookup("panel.example.com")
        now += DohResolver.UNREACHABLE_SKIP_MS - 1
        resolver.lookup("panel.example.com")
        // One DoH try, then the device DNS alone until the time is over.
        assertEquals(1, dohLookups)
        now += 1
        resolver.lookup("panel.example.com")
        assertEquals(2, dohLookups)
        assertEquals(4, systemLookups)
    }

    @Test
    fun `an HTTP error does not stop the DoH tries`() {
        assertFalse(DohResolver.isUnreachable(IOException("HTTP 503")))
        assertTrue(DohResolver.isUnreachable(java.net.ConnectException("refused")))
    }

    @Test
    fun `the DoH builder uses the service's address`() {
        val client = OkHttpClient()
        assertNull(DohResolver.dohBuilder(DohChoice.OFF, client, system))
        val doh = DohResolver.dohBuilder(cloudflare(), client, system)!!.build()
        assertEquals("https://cloudflare-dns.com/dns-query", doh.url.toString())
    }

    private fun cloudflare() = SecureDns.choiceFor(DohService.CLOUDFLARE, null)

    private fun resolver(
        choice: DohChoice,
        build: (DohChoice, OkHttpClient, Dns) -> Dns?,
    ) = DohResolver(
        system = system,
        client = { OkHttpClient() },
        choice = { choice },
        onFallback = { _, host, _ -> fallbacks += host },
        build = build,
    )

    // OkHttp's real DnsOverHttps with Cloudflare's address and bootstrap; [service] answers its
    // queries in place of the network. Private hosts are resolved by DoH too here: the public
    // suffix list it uses to find them needs Android assets.
    private fun realResolver(service: Interceptor): DohResolver {
        val client = OkHttpClient.Builder().addInterceptor(service).build()
        return DohResolver(
            system = system,
            client = { client },
            choice = { cloudflare() },
            onFallback = { _, host, _ -> fallbacks += host },
            build = { c, cl, sys -> DohResolver.dohBuilder(c, cl, sys)?.resolvePrivateAddresses(true)?.build() },
        )
    }

    private fun answer(
        chain: Interceptor.Chain,
        code: Int,
        body: ByteArray,
    ): Response =
        Response
            .Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_2)
            .code(code)
            .message("")
            .body(body.toResponseBody("application/dns-message".toMediaType()))
            .build()

    // A DNS answer with [rcode] and no records: the header and one question.
    private fun dnsAnswer(rcode: Int): ByteArray =
        Buffer()
            .writeShort(0)
            .writeShort(0x8180 or rcode)
            .writeShort(1)
            .writeShort(0)
            .writeShort(0)
            .writeShort(0)
            .apply {
                "blocked.example".split('.').forEach { label ->
                    writeByte(label.length)
                    writeUtf8(label)
                }
                writeByte(0)
            }.writeShort(1)
            .writeShort(1)
            .readByteArray()

    private companion object {
        const val RCODE_NOERROR = 0
        const val RCODE_SERVFAIL = 2
        const val RCODE_NXDOMAIN = 3
    }
}
