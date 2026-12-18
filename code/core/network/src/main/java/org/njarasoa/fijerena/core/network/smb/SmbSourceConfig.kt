package org.njarasoa.fijerena.core.network.smb

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

const val DEFAULT_SMB_DOMAIN = "WORKGROUP"

data class SmbSourceConfig(
    val host: String = "",
    val share: String = "",
    val domain: String = DEFAULT_SMB_DOMAIN,
) {
    /** The SMB share name (first path segment) passed to tree-connect. */
    val smbShareName: String
        get() = splitSmbSharePath(share).first

    /** Optional subdirectory inside [smbShareName] (forward-slash separated, no leading/trailing slashes). */
    val smbBasePath: String
        get() = splitSmbSharePath(share).second
}

/**
 * Splits a user-entered SMB share path (such as `sarimihetsika`, `sarimihetsika/tv`, or
 * `/sarimihetsika/full-length/en/`) into `(shareName, basePath)`.
 */
fun splitSmbSharePath(rawShare: String): Pair<String, String> {
    val segments =
        rawShare
            .trim()
            .split('/', '\\')
            .filter { it.isNotEmpty() }
    val result =
        if (segments.isEmpty()) {
            "" to ""
        } else {
            segments.first() to segments.drop(1).joinToString("/")
        }
    return result
}

/** The share as stored: trimmed, no empty segments, `/` between segments. */
private fun normalizeSmbShare(share: String): String =
    splitSmbSharePath(share).let { (name, base) -> if (base.isEmpty()) name else "$name/$base" }

/** The `url` of an SMB source: `smb://host/share`, from the raw host and share the user typed. */
fun smbSourceUrl(
    host: String,
    share: String,
): String = "smb://${host.trim()}/${normalizeSmbShare(share)}"

/**
 * The `config` JSON of an SMB source, as `MediaProviderFactory.createSmb` reads it, from the raw
 * values the user typed (the host and share are trimmed, a blank domain is the default one). Built
 * rather than interpolated, so a `"` or `\` in the host, share, or domain stays valid JSON.
 */
fun smbSourceConfig(
    host: String,
    share: String,
    domain: String = DEFAULT_SMB_DOMAIN,
): String {
    val trimmedDomain = domain.trim()
    return buildJsonObject {
        put("host", host.trim())
        put("share", normalizeSmbShare(share))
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
                val obj = Json.parseToJsonElement(configStr).jsonObject
                val host = obj["host"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val share = obj["share"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val domain =
                    obj["domain"]
                        ?.jsonPrimitive
                        ?.contentOrNull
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
