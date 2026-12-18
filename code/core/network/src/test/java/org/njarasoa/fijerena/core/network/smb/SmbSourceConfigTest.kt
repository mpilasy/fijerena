package org.njarasoa.fijerena.core.network.smb

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** See the next level rock solid resilience plan → R-22. */
class SmbSourceConfigTest {
    @Test
    fun `quotes and backslashes round-trip`() {
        val config = Json.parseToJsonElement(smbSourceConfig(host = "nas\"1", share = "media\"x", domain = "HOME\\LAN")).jsonObject
        assertEquals("nas\"1", config.getValue("host").jsonPrimitive.content)
        assertEquals("media\"x", config.getValue("share").jsonPrimitive.content)
        assertEquals("HOME\\LAN", config.getValue("domain").jsonPrimitive.content)
    }

    @Test
    fun `host and share are trimmed and the share is normalised`() {
        assertEquals(
            """{"host":"nas","share":"media/films"}""",
            smbSourceConfig(host = " nas ", share = " \\media\\films\\ "),
        )
        assertEquals("smb://nas/media/films", smbSourceUrl(host = " nas ", share = "/media\\films/"))
        assertEquals("smb://nas/media", smbSourceUrl(host = "nas", share = "media"))
    }

    @Test
    fun `share normalisation drops empty segments`() {
        assertEquals("smb://nas/sarimihetsika/tv", smbSourceUrl(host = "nas", share = "sarimihetsika//tv"))
        assertEquals(
            """{"host":"nas","share":"media/films/en"}""",
            smbSourceConfig(host = "nas", share = "//media\\\\films//en//"),
        )
    }

    @Test
    fun `plain values give the expected JSON`() {
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media"))
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media", domain = "WORKGROUP"))
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media", domain = "  "))
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media", domain = "workgroup"))
    }

    @Test
    fun `custom domain round-trips through parseSmbSourceConfig`() {
        val raw = smbSourceConfig(host = "nas", share = "media", domain = "HOMELAN")
        assertEquals("""{"host":"nas","share":"media","domain":"HOMELAN"}""", raw)
        assertEquals(SmbSourceConfig(host = "nas", share = "media", domain = "HOMELAN"), parseSmbSourceConfig(raw))
    }

    @Test
    fun `parseSmbSourceConfig defaults missing domain and malformed input`() {
        assertEquals(
            SmbSourceConfig(host = "nas", share = "media", domain = DEFAULT_SMB_DOMAIN),
            parseSmbSourceConfig("""{"host":"nas","share":"media"}"""),
        )
        assertEquals(SmbSourceConfig(), parseSmbSourceConfig("not-json"))
        assertEquals(SmbSourceConfig(), parseSmbSourceConfig(""))
        assertEquals(SmbSourceConfig(), parseSmbSourceConfig("   "))
    }

    @Test
    fun `parseSmbSourceConfig reads a JSON null as missing, not as the text null`() {
        assertEquals(
            SmbSourceConfig(host = "", share = "media", domain = DEFAULT_SMB_DOMAIN),
            parseSmbSourceConfig("""{"host":null,"share":"media","domain":null}"""),
        )
    }

    @Test
    fun `splitSmbSharePath extracts share name and optional subdirectory path`() {
        assertEquals("sarimihetsika" to "", splitSmbSharePath("sarimihetsika"))
        assertEquals("sarimihetsika" to "tv", splitSmbSharePath("sarimihetsika/tv"))
        assertEquals("sarimihetsika" to "full-length/en", splitSmbSharePath("/sarimihetsika/full-length/en/"))
        assertEquals("media" to "films/4k", splitSmbSharePath("\\media\\films\\4k\\"))
        assertEquals("" to "", splitSmbSharePath("///"))

        val parsed = parseSmbSourceConfig(smbSourceConfig(host = "nas", share = "sarimihetsika/tv"))
        assertEquals("sarimihetsika", parsed.smbShareName)
        assertEquals("tv", parsed.smbBasePath)
    }

    @Test
    fun `SmbClient resolveSharePath prepends normalized basePath`() {
        val rootClient = SmbClient(host = "nas", shareName = "sarimihetsika")
        assertEquals("", rootClient.resolveSharePath(""))
        assertEquals("4k\\Demo.mkv", rootClient.resolveSharePath("4k/Demo.mkv"))

        val subClient = SmbClient(host = "nas", shareName = "sarimihetsika", basePath = "/full-length/en/")
        assertEquals("full-length\\en", subClient.resolveSharePath(""))
        assertEquals("full-length\\en\\Drama\\Heat.mkv", subClient.resolveSharePath("Drama/Heat.mkv"))
    }
}
