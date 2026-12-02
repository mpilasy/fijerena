package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.SettingsExportManager.ExportedSettings
import org.njarasoa.fijerena.core.network.SettingsExportManager.GlobalSettings
import org.njarasoa.fijerena.core.network.SettingsExportManager.ImportOptions
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.profile.ProfileDao
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase

/** The active profile's accent colour goes in the file; a file from before it leaves the profile's own. */
class SettingsExportAccentTest {
    private val prefsFiles = mutableMapOf<String, SharedPreferences>()
    private val context = mockk<Context>(relaxed = true)
    private val profileDao = mockk<ProfileDao>(relaxed = true)
    private val settingsDb = mockk<SettingsDatabase>(relaxed = true)
    private val options = ImportOptions(importProviders = false, importEpgSources = false, importFavorites = false)

    @Before
    fun setup() {
        every { context.getSharedPreferences(any(), any()) } answers { prefsFiles.getOrPut(firstArg()) { FakeSharedPreferences() } }
        every { settingsDb.profileDao() } returns profileDao
        mockkObject(SettingsDatabase.Companion, XtreamDatabase.Companion)
        every { SettingsDatabase.getInstance(any()) } returns settingsDb
        every { XtreamDatabase.getInstance(any()) } returns mockk(relaxed = true)
        mockkConstructor(ProviderRepository::class)
        coEvery { anyConstructed<ProviderRepository>().getAllProvidersList() } returns emptyList()
        coEvery { profileDao.getAll() } returns listOf(ProfileEntity(ProfileEntity.DEFAULT_ID, "Me", 1L))
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `a file with an accent colour restores it`() {
        val settings = AppSettings(context)
        val file = encode(GlobalSettings(accentId = "pink"))

        assertNull(runBlocking { SettingsExportManager(context).importFromJson(file, options = options) }.error)

        assertEquals("pink", settings.accentId(settings.activeProfileId))
    }

    @Test
    fun `a file from before the accent colour leaves the profile's own`() {
        val settings = AppSettings(context)
        settings.setAccentId(settings.activeProfileId, "cyan")
        val file = encode(GlobalSettings())

        assertNull(runBlocking { SettingsExportManager(context).importFromJson(file, options = options) }.error)

        assertEquals("cyan", settings.accentId(settings.activeProfileId))
        assertFalse(file.contains("accentId"))
    }

    private fun encode(global: GlobalSettings) =
        SettingsExportManager.json.encodeToString(ExportedSettings.serializer(), ExportedSettings(global = global))
}
