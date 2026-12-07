package org.njarasoa.fijerena.core.network

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences

/**
 * Reset Settings (Admin → This Device → Danger Zone): it removes this device's own settings only.
 * The list is spelled out here, so a change to it is a decision, not an accident.
 */
class AppSettingsResetTest {
    private val prefs = FakeSharedPreferences()
    private lateinit var settings: AppSettings

    @Before
    fun setup() {
        val context = mockk<Context>()
        every { context.getSharedPreferences("app_settings", any()) } returns prefs
        settings = AppSettings(context)
    }

    @Test
    fun `the keys it resets`() {
        assertEquals(
            listOf(
                "app_language",
                "ui_scale",
                "recent_row_size",
                "watch_delay_seconds",
                "reminder_lead_minutes",
                "show_clock",
                "clock_background",
                "night_audio",
                "match_frame_rate",
                "key_input_until",
                "doh_service",
                "doh_custom_url",
                "use_default_user_agent",
                "custom_user_agent",
                "show_tmdb_charts",
                "show_sports",
                "content_auto_refresh",
                "content_refresh_time",
                "epg_timezone_offset",
            ),
            AppSettings.DEVICE_SETTING_KEYS,
        )
    }

    @Test
    fun `no synced setting is reset, so the defaults never reach the sync group`() {
        val synced = AppSettings.SYNCED_SETTING_KEYS.toSet() + AppSettings.PER_PROFILE_SETTING_KEYS
        assertTrue(AppSettings.DEVICE_SETTING_KEYS.none { it in synced })
    }

    @Test
    fun `it removes the device settings and keeps everything else`() {
        val kept =
            mapOf(
                "active_profile_id" to "kid",
                "admin_kid" to true,
                "pin_hash_kid" to "hash",
                "theme_id_kid" to "forest",
                "profile_sources_kid" to "[\"a\"]",
                "share_now_playing" to true,
                "share_logs_with_group" to false,
                "search_history" to "[\"news\"]",
                "per_source_playback_moved_v1" to true,
            )
        prefs
            .edit()
            .apply {
                AppSettings.DEVICE_SETTING_KEYS.forEach { putString(it, "changed") }
                kept.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        else -> putString(key, value.toString())
                    }
                }
            }.commit()

        settings.resetDeviceSettings()

        AppSettings.DEVICE_SETTING_KEYS.forEach { assertFalse("$it is still set", prefs.contains(it)) }
        assertEquals(kept, prefs.all)
        assertEquals("en", settings.language)
        assertEquals(AppSettings.DEFAULT_WATCH_HISTORY_SIZE, settings.recentRowSize)
        assertEquals(AppSettings.DEFAULT_WATCH_DELAY_SECONDS, settings.watchDelaySeconds)
        assertEquals(ClockBackground.DEFAULT, settings.clockBackground)
        assertFalse(settings.nightAudio)
    }
}
