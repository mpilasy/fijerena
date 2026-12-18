package org.njarasoa.fijerena.core.network.smb

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

const val DEFAULT_SMB_DOMAIN = "WORKGROUP"

data class SmbSourceConfig(
    val host: String = "",
    val share: String = "",
    val domain: String = DEFAULT_SMB_DOMAIN,
)

private val smbConfigJson = Json { ignoreUnknownKeys = true }

/**
 * The `config` JSON of an SMB source, as `MediaProviderFactory.createSmb` reads it. Built rather
 * than interpolated, so a `"` or `\` in the host, share, or domain stays valid JSON.
 */
fun smbSourceConfig(
    host: String,
    share: String,
    domain: String = DEFAULT_SMB_DOMAIN,
): String {
    val trimmedDomain = domain.trim()
    return buildJsonObject {
        put("host", host)
        put("share", share)
        if (trimmedDomain.isNotEmpty() && !trimmedDomain.equals(DEFAULT_SMB_DOMAIN, ignoreCase = true)) {
            put("domain", trimmedDomain)
        }
    }.toString()
}

/** Parses an SMB `ProviderEntity.config` JSON string, defaulting missing/blank domain to [DEFAULT_SMB_DOMAIN]. */
fun parseSmbSourceConfig(configStr: String): SmbSourceConfig {
    val parsed =
        if (configStr.isBlank()) {
            SmbSourceConfig()
        } else {
            try {
                val obj = smbConfigJson.parseToJsonElement(configStr).jsonObject
                val host = obj["host"]?.jsonPrimitive?.content.orEmpty()
                val share = obj["share"]?.jsonPrimitive?.content.orEmpty()
                val domain =
                    obj["domain"]
                        ?.jsonPrimitive
                        ?.content
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: DEFAULT_SMB_DOMAIN
                SmbSourceConfig(host = host, share = share, domain = domain)
            } catch (_: Exception) {
                // cancellation-ok: non-suspend JSON parsing
                SmbSourceConfig()
            }
        }
    return parsed
}
