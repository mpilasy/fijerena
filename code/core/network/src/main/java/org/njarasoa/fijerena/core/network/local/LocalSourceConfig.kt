package org.njarasoa.fijerena.core.network.local

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Serialises a Local source's folder URIs and optional M3U URI into `ProviderEntity.config`.
 * Uses a JSON array for `rootPaths` so URIs or paths containing commas round-trip intact.
 */
fun localSourceConfig(
    rootPaths: List<String>,
    m3uPath: String? = null,
): String =
    buildJsonObject {
        putJsonArray("rootPaths") {
            rootPaths.filter { it.isNotBlank() }.forEach { add(JsonPrimitive(it)) }
        }
        m3uPath?.takeIf { it.isNotBlank() }?.let { put("m3uPath", it) }
    }.toString()

/**
 * Parses `ProviderEntity.config` for a Local source. Accepts both the current JSON-array
 * `rootPaths` format and the legacy comma-separated string format.
 */
fun parseLocalSourceConfig(configStr: String): LocalMediaProvider.LocalProviderConfig =
    if (configStr.isBlank()) {
        LocalMediaProvider.LocalProviderConfig()
    } else {
        try {
            val obj = Json.parseToJsonElement(configStr).jsonObject
            val rootPaths =
                when (val rawPaths = obj["rootPaths"]) {
                    is JsonArray -> {
                        rawPaths.mapNotNull { elem -> (elem as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
                    }

                    is JsonPrimitive -> {
                        // A JSON null has no content: it gives no paths, not the text "null".
                        rawPaths.contentOrNull
                            ?.split(",")
                            ?.map { it.trim() }
                            ?.filter { it.isNotBlank() }
                            .orEmpty()
                    }

                    else -> {
                        emptyList()
                    }
                }
            val m3uPath = (obj["m3uPath"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            LocalMediaProvider.LocalProviderConfig(rootPaths = rootPaths, m3uPath = m3uPath)
        } catch (_: Exception) {
            // cancellation-ok: non-suspend JSON parse
            LocalMediaProvider.LocalProviderConfig()
        }
    }

/** Human-readable folder or file name for a stored SAF tree, document, or file URI. */
fun localUriDisplayName(
    context: Context,
    uriString: String,
    isTree: Boolean,
): String {
    val resolved =
        try {
            val uri = uriString.toUri()
            val docName =
                if (isTree) {
                    DocumentFile.fromTreeUri(context, uri)?.name
                } else {
                    DocumentFile.fromSingleUri(context, uri)?.name
                }
            docName?.takeIf { it.isNotBlank() }
                ?: Uri
                    .decode(uri.lastPathSegment ?: uriString)
                    .substringAfterLast(':')
                    .substringAfterLast('/')
                    .takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            // cancellation-ok: non-suspend URI label formatting
            null
        }
    return resolved ?: uriString
}
