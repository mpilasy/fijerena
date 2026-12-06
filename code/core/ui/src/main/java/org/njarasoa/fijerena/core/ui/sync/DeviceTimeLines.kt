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

/**
 * The times under another device's name (the background sync ping plan): "Last seen" is when a person
 * last used the app on it, from its [activity] record, and "Last synced" is the server's
 * [serverLastSeen], which a background ping moves too. A device on a build from before the record
 * reports no use: it shows one line, "Last seen", from the server, as before.
 */
fun deviceTimeLines(
    serverLastSeen: Long,
    activity: DeviceActivity?,
): List<DeviceTimeLine> {
    val activeAt =
        activity?.lastActiveAt?.takeIf { it > 0 }
            ?: return listOf(DeviceTimeLine(R.string.live_sync_device_last_seen, serverLastSeen))
    return listOf(
        DeviceTimeLine(R.string.live_sync_device_last_seen, activeAt),
        DeviceTimeLine(R.string.live_sync_status_last, serverLastSeen),
    )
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
