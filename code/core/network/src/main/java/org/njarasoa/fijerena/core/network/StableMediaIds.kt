package org.njarasoa.fijerena.core.network

import java.security.MessageDigest

/**
 * Builds a deterministic 64-bit (16 hex char) ID from [key] using SHA-256, avoiding 32-bit
 * `String.hashCode()` collisions for SMB and Local media categories and files.
 */
fun stableMediaId(
    prefix: String,
    key: String,
): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
    val hex = CharArray(16)
    val digits = "0123456789abcdef"
    for (i in 0 until 8) {
        val b = digest[i].toInt() and 0xFF
        hex[i * 2] = digits[b ushr 4]
        hex[i * 2 + 1] = digits[b and 0x0F]
    }
    return "${prefix}_${String(hex)}"
}
