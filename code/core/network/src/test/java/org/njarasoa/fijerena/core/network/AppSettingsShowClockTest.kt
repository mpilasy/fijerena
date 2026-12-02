package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.pm.PackageManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences

/** The screens' clock is on by default on a TV and off on a phone; a choice made stays. */
class AppSettingsShowClockTest {
    private fun settings(isTv: Boolean): AppSettings {
        val packageManager = mockk<PackageManager>()
        every { packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) } returns isTv
        val context = mockk<Context>()
        every { context.getSharedPreferences("app_settings", any()) } returns FakeSharedPreferences()
        every { context.packageManager } returns packageManager
        return AppSettings(context)
    }

    @Test
    fun `on by default on a TV`() {
        assertTrue(settings(isTv = true).showClock)
    }

    @Test
    fun `off by default on a phone`() {
        assertFalse(settings(isTv = false).showClock)
    }

    @Test
    fun `a TV keeps the clock off once it is turned off`() {
        val settings = settings(isTv = true)
        settings.showClock = false
        assertFalse(settings.showClock)
    }
}
