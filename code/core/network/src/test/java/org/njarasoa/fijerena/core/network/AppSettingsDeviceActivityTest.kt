package org.njarasoa.fijerena.core.network

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.network.sync.SyncKind

/** Live sync device activity: one shared record per device, written by that device, never moving back (the background sync ping plan). */
class AppSettingsDeviceActivityTest {
    private val settings =
        AppSettings(
            mockk<Context> { every { getSharedPreferences("app_settings", any()) } returns FakeSharedPreferences() },
        )

    private val key = AppSettings.deviceActivitySettingKey(DEVICE)

    @Test
    fun `a use is recorded and sent, and an earlier or equal time is not`() {
        assertTrue(settings.reportDeviceActivity(DEVICE, 1_000))
        assertFalse(settings.reportDeviceActivity(DEVICE, 1_000))
        assertFalse(settings.reportDeviceActivity(DEVICE, 500))
        assertTrue(settings.reportDeviceActivity(DEVICE, 2_000))

        assertEquals(mapOf(DEVICE to DeviceActivity(2_000)), settings.deviceActivities())
        assertTrue(settings.syncedSetting(key, SyncKind.SHARED)!!.content.contains("\"lastActiveAt\":2000"))
    }

    @Test
    fun `a use received from another device is applied`() {
        settings.applyRemoteSetting(key, SyncKind.SHARED, JsonPrimitive("""{"lastActiveAt":1234}"""))

        assertEquals(DeviceActivity(1_234), settings.deviceActivities()[DEVICE])
    }

    @Test
    fun `a field from a later build is ignored, and a bad or huge value is left out`() {
        settings.applyRemoteSetting(key, SyncKind.SHARED, JsonPrimitive("""{"lastActiveAt":7,"screen":"on"}"""))
        settings.applyRemoteSetting(AppSettings.deviceActivitySettingKey("bad"), SyncKind.SHARED, JsonPrimitive("not json"))
        settings.applyRemoteSetting(AppSettings.deviceActivitySettingKey("huge"), SyncKind.SHARED, JsonPrimitive("x".repeat(500)))

        assertEquals(mapOf(DEVICE to DeviceActivity(7)), settings.deviceActivities())
    }

    @Test
    fun `a record without the field reads as never active`() {
        settings.applyRemoteSetting(key, SyncKind.SHARED, JsonPrimitive("{}"))

        assertEquals(0L, settings.deviceActivities()[DEVICE]?.lastActiveAt)
    }

    @Test
    fun `nothing is sent for a device that never reported`() {
        assertNull(settings.syncedSetting(key, SyncKind.SHARED))
    }

    private companion object {
        const val DEVICE = "0123456789abcdef0123456789abcdef"
    }
}
