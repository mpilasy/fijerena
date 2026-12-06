package org.njarasoa.fijerena.core.ui.sync

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.liveSyncRelative

/** One line of [deviceTimeLines]: the string and the time it shows. */
data class DeviceTimeLine(
    @StringRes val label: Int,
    val time: Long,
)

/** How much later than a person's use the server's contact may be and still count as the same moment (push delay). */
const val CONTACT_AFTER_USE_MS = 60_000L

/**
 * The times under another device's name (the background sync ping plan): "Last active" is when a
 * person last used the app on it, from its [activity] record, and "Last seen" is the server's
 * [serverLastSeen], any contact at all, a background ping included. A use that came last is the only
 * line: the contact after it is the use itself reaching the server. A contact later than the use
 * shows as a second line. A device with no use on record (an old build, or nobody opened it yet)
 * shows "Last seen" alone.
 */
fun deviceTimeLines(
    serverLastSeen: Long,
    activity: DeviceActivity?,
): List<DeviceTimeLine> {
    val activeAt =
        activity?.lastActiveAt?.takeIf { it > 0 }
            ?: return listOf(DeviceTimeLine(R.string.live_sync_device_last_seen, serverLastSeen))
    val active = DeviceTimeLine(R.string.live_sync_device_last_active, activeAt)
    if (serverLastSeen - activeAt <= CONTACT_AFTER_USE_MS) return listOf(active)
    return listOf(active, DeviceTimeLine(R.string.live_sync_device_last_seen, serverLastSeen))
}

/** [deviceTimeLines] as text lines, the same on TV and phone. */
@Composable
fun DeviceTimeLines(
    serverLastSeen: Long,
    activity: DeviceActivity?,
) {
    deviceTimeLines(serverLastSeen, activity).forEach { line ->
        CinemaText(
            stringResource(line.label, liveSyncRelative(line.time)),
            role = TextRole.BodySmall,
            tone = TextTone.Secondary,
        )
    }
}
