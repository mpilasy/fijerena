package org.njarasoa.fijerena.core.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.ui.R

/** The times of a device row: last use from its own record, last contact from the server (the background sync ping plan). */
class DeviceTimeLinesTest {
    private val active = R.string.live_sync_device_last_active
    private val seen = R.string.live_sync_device_last_seen

    @Test
    fun `a contact later than the use shows both lines, the use first`() {
        val lines = deviceTimeLines(serverLastSeen = 10_000_000, activity = DeviceActivity(1_000))

        assertEquals(listOf(DeviceTimeLine(active, 1_000), DeviceTimeLine(seen, 10_000_000)), lines)
    }

    @Test
    fun `a use that came last shows only last active`() {
        assertEquals(listOf(DeviceTimeLine(active, 9_000)), deviceTimeLines(5_000, DeviceActivity(9_000)))
        assertEquals(listOf(DeviceTimeLine(active, 5_000)), deviceTimeLines(5_000, DeviceActivity(5_000)))
    }

    @Test
    fun `a contact within the push delay after the use is the use itself`() {
        assertEquals(1, deviceTimeLines(1_000 + CONTACT_AFTER_USE_MS, DeviceActivity(1_000)).size)
        assertEquals(2, deviceTimeLines(1_001 + CONTACT_AFTER_USE_MS, DeviceActivity(1_000)).size)
    }

    @Test
    fun `no use on record shows one last seen line from the server`() {
        val expected = listOf(DeviceTimeLine(seen, 2_000))

        assertEquals(expected, deviceTimeLines(2_000, null))
        assertEquals(expected, deviceTimeLines(2_000, DeviceActivity(0)))
    }
}
