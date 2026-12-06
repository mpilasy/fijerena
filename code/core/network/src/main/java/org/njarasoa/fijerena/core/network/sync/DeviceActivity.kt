package org.njarasoa.fijerena.core.network.sync

import kotlinx.serialization.Serializable

/**
 * When a person last used a live sync device, as it tells its group (the background sync ping
 * plan): a shared setting record `device_activity:<deviceId>` whose value is this, as JSON. End-to-end
 * encrypted like every record, so the server never sees it. Every field has a default, so a field
 * added later reads as empty from an older build.
 *
 * It is not the server's `lastSeen`, which moves at every call, a background ping included: that
 * one says when the device last synced; this one says when someone last used the app on it.
 */
@Serializable
data class DeviceActivity(
    /** Wall-clock milliseconds on the reporting device; 0 when it never reported. */
    val lastActiveAt: Long = 0,
)
