package org.njarasoa.fijerena.core.network.provider

import android.content.Context
import android.content.SharedPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.profile.ProfileEntity

/**
 * The app builds many ProviderRepository objects, and the settings cache is one for the process:
 * a category filter received through sync's instance would otherwise leave
 * `AppContainer.providerRepository` serving the old one until a restart. See the next level rock
 * solid resilience plan → R-06 step 1.
 */
class ProviderSettingsCacheTest {
    private val prefsFiles = mutableMapOf<String, SharedPreferences>()
    private val context = mockk<Context>(relaxed = true)
    private val dao = mockk<ProviderDao>(relaxed = true)
    private val settingsDb = mockk<SettingsDatabase>(relaxed = true)

    // SMB: no catalogue on the device, so applying its filters touches no catalogue flags.
    private val provider = ProviderEntity(id = PROVIDER_ID, name = "Share", url = "smb://share.test", username = "me", type = "SMB")

    private val adult = CategoryFilters(rules = listOf(CategoryMatcher("Adult")))

    @Before
    fun setup() {
        every { context.getSharedPreferences(any(), any()) } answers { prefsFiles.getOrPut(firstArg()) { FakeSharedPreferences() } }
        every { settingsDb.providerDao() } returns dao
        mockkObject(SettingsDatabase.Companion)
        every { SettingsDatabase.getInstance(any()) } returns settingsDb
        coEvery { dao.getProviderById(PROVIDER_ID) } returns provider
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `filters received through one instance reach another that had cached the old ones`() =
        runBlocking {
            val app = ProviderRepository(context)
            val sync = ProviderRepository(context)
            assertEquals(CategoryFilters(), app.getProviderSettings(PROVIDER_ID).categoryFilters)

            sync.applyRemoteCategoryFilters(PROVIDER_ID, ProfileEntity.DEFAULT_ID, adult)

            assertEquals(adult, app.getProviderSettings(PROVIDER_ID).categoryFilters)
        }

    @Test
    fun `a slow read that started before a write does not put the old settings back`() =
        runBlocking {
            var row = provider.copy(id = RACE_PROVIDER_ID)
            val readStarted = CompletableDeferred<Unit>()
            val releaseRead = CompletableDeferred<Unit>()
            var calls = 0
            coEvery { dao.getProviderById(RACE_PROVIDER_ID) } coAnswers {
                val seen = row
                if (calls++ == 0) {
                    readStarted.complete(Unit)
                    releaseRead.await()
                }
                seen
            }
            coEvery { dao.updateProvider(any()) } coAnswers { row = firstArg() }
            val repository = ProviderRepository(context)

            val slowRead = launch { repository.getProviderSettings(RACE_PROVIDER_ID) }
            readStarted.await()
            repository.setProvidesGuide(RACE_PROVIDER_ID, enabled = false, byUser = true)
            releaseRead.complete(Unit)
            slowRead.join()

            assertFalse(repository.getProviderSettings(RACE_PROVIDER_ID).providesGuideOn)
        }

    private companion object {
        const val PROVIDER_ID = 4242L
        const val RACE_PROVIDER_ID = 4243L
    }
}
