package org.njarasoa.fijerena.core.network.local

/**
 * A folder or M3U file of a Local source cannot be read now: the access grant was revoked, or the
 * folder or file was moved or deleted. It is not an `IOException` and has no cause on purpose: the
 * friendly error mapper must show "choose it again", not a network message. The reason is in
 * [message] and holds no URI.
 */
class LocalSourceUnavailableException(
    reason: String,
) : Exception("Local source not readable: $reason")
