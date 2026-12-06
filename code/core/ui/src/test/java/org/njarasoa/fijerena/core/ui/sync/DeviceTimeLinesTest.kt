package org.njarasoa.fijerena.core.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.ui.R

/** The times of a device row: last use from its own record, last sync from the server (the background sync ping plan). */
class DeviceTimeLinesTest {
    @Test
    fun `a device that reports its use shows last seen from it and last synced from the server`() {
        val lines = deviceTimeLines(serverLastSeen = 2_000, activity = DeviceActivity(1_000))

        assertEquals(
            listOf(
                DeviceTimeLine(R.string.live_sync_device_last_seen, 1_000),
                DeviceTimeLine(R.string.live_sync_status_last, 2_000),
            ),
            lines,
        )
    }

    @Test
    fun `equal times still show both lines`() {
        assertEquals(2, deviceTimeLines(5_000, DeviceActivity(5_000)).size)
    }

    @Test
    fun `an old build with no record shows one last seen line from the server`() {
        val expected = listOf(DeviceTimeLine(R.string.live_sync_device_last_seen, 2_000))

        assertEquals(expected, deviceTimeLines(2_000, null))
        assertEquals(expected, deviceTimeLines(2_000, DeviceActivity(0)))
    }
}
