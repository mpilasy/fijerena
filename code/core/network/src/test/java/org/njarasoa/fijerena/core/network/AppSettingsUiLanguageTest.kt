package org.njarasoa.fijerena.core.network

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.sync.SettingsSyncQueue
import org.njarasoa.fijerena.core.network.sync.SyncKind

/**
 * A profile's own app language is per profile and synced; the device's own choice (`app_language`)
 * is not. The language in use is the active profile's, else the device's.
 */
class AppSettingsUiLanguageTest {
    private lateinit var context: Context
    private lateinit var settings: AppSettings

    @Before
    fun setup() {
        context = mockk()
        every { context.getSharedPreferences("app_settings", any()) } returns FakeSharedPreferences()
        settings = AppSettings(context)
        mockkObject(SettingsSyncQueue)
        every { SettingsSyncQueue.setting(any(), any(), any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkObject(SettingsSyncQueue)
    }

    @Test
    fun `the profile language syncs per profile and the device language does not`() {
        assertTrue(KEY in AppSettings.SYNCED_SETTING_KEYS)
        assertTrue(KEY in AppSettings.PER_PROFILE_SETTING_KEYS)
        assertFalse("app_language" in AppSettings.SYNCED_SETTING_KEYS)
        assertFalse("app_language" in AppSettings.PER_PROFILE_SETTING_KEYS)
        assertTrue("app_language" in AppSettings.DEVICE_SETTING_KEYS)
    }

    @Test
    fun `a profile follows the device until it chooses`() {
        settings.language = "fr"
        assertEquals("", settings.uiLanguage(OTHER))
        settings.activeProfileId = OTHER
        assertEquals("fr", settings.effectiveLanguage)
        assertNull(settings.syncedSetting(KEY, OTHER))
    }

    @Test
    fun `the active profile's own language wins, another profile's does not`() {
        settings.language = "fr"
        settings.setUiLanguage(OTHER, "mg")
        settings.activeProfileId = ProfileEntity.DEFAULT_ID
        assertEquals("fr", settings.effectiveLanguage)
        settings.activeProfileId = OTHER
        assertEquals("mg", settings.effectiveLanguage)
        // Same as This Device again.
        settings.setUiLanguage(OTHER, "")
        assertEquals("fr", settings.effectiveLanguage)
    }

    @Test
    fun `choosing queues the record, and a language this version lacks is not kept`() {
        settings.setUiLanguage(OTHER, "fr")
        verify { SettingsSyncQueue.setting(context, KEY, OTHER) }
        assertEquals(JsonPrimitive("fr"), settings.syncedSetting(KEY, OTHER))
        settings.setUiLanguage(OTHER, "de")
        assertEquals("", settings.uiLanguage(OTHER))
    }

    @Test
    fun `a received language lands on its profile, blank clears it, others are dropped`() {
        settings.applyRemoteSetting(KEY, OTHER, JsonPrimitive("mg"))
        assertEquals("mg", settings.uiLanguage(OTHER))
        assertEquals("", settings.uiLanguage(ProfileEntity.DEFAULT_ID))

        settings.applyRemoteSetting(KEY, OTHER, JsonPrimitive("de"))
        settings.applyRemoteSetting(KEY, OTHER, JsonPrimitive(7))
        settings.applyRemoteSetting(KEY, SyncKind.SHARED, JsonPrimitive("fr"))
        assertEquals("mg", settings.uiLanguage(OTHER))

        settings.applyRemoteSetting(KEY, OTHER, JsonPrimitive(""))
        assertEquals("", settings.uiLanguage(OTHER))
    }

    @Test
    fun `a received language never changes the device language`() {
        settings.language = "en"
        settings.applyRemoteSetting(KEY, ProfileEntity.DEFAULT_ID, JsonPrimitive("fr"))
        assertEquals("en", settings.language)
    }

    @Test
    fun `removing a profile drops its language`() {
        settings.setUiLanguage(OTHER, "fr")
        settings.removeUiLanguage(OTHER)
        assertEquals("", settings.uiLanguage(OTHER))
    }

    private companion object {
        const val KEY = "ui_language"
        const val OTHER = "kid"
    }
}
