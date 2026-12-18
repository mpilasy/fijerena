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
        val config = Json.parseToJsonElement(smbSourceConfig(host = "nas\"1", share = "media\\films")).jsonObject
        assertEquals("nas\"1", config.getValue("host").jsonPrimitive.content)
        assertEquals("media\\films", config.getValue("share").jsonPrimitive.content)
    }

    @Test
    fun `plain values give the expected JSON`() {
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media"))
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media", domain = "WORKGROUP"))
        assertEquals("""{"host":"nas","share":"media"}""", smbSourceConfig(host = "nas", share = "media", domain = "  "))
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
    }
}
