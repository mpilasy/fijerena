package org.njarasoa.fijerena.core.ui.di

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesStore

/**
 * A profile switch moves no source (multi-source plan, Phase 6): it clears cached repositories and
 * in-memory profile stores, recomputes hidden categories, and writes `activeProfileId` last so no
 * observer or screen can read a stale repository under the new profile.
 */
class AppContainerProfileSwitchTest {
    private val context = mockk<Context>(relaxed = true)
    private val repository = mockk<MediaRepository>(relaxed = true)
    private val wantedTitles = mockk<WantedTitles>(relaxed = true)
    private val newEpisodesStore = mockk<NewEpisodesStore>(relaxed = true)
    private lateinit var container: AppContainer
    private var activeProfile = ADULT

    @Before
    fun setup() {
        activeProfile = ADULT
        every { context.applicationContext } returns context
        every { repository.getProfileId() } returns ADULT
        mockkConstructor(AppSettings::class)
        every { anyConstructed<AppSettings>().activeProfileId } answers { activeProfile }
        every { anyConstructed<AppSettings>().activeProfileId = any() } answers { activeProfile = firstArg() }
        mockkObject(MediaProviderFactory)
        mockkConstructor(ProviderRepository::class)
        coEvery { anyConstructed<ProviderRepository>().applyCategoryFiltersForSwitch(any(), any()) } just runs
        mockkObject(WantedTitles.Companion)
        every { WantedTitles.getInstance(any()) } returns wantedTitles
        mockkObject(NewEpisodesStore.Companion)
        every { NewEpisodesStore.getInstance(any()) } returns newEpisodesStore
        container = AppContainer(context)
        container.mediaRepositories[SOURCE] = repository
    }

    @After
    fun tearDown() {
        MediaProviderFactory.providerChangedListener = null
        unmockkAll()
    }

    @Test
    fun `a profile switch drops the cached repositories and moves no source`() =
        runBlocking {
            container.switchProfile(KIDS)

            assertEquals(KIDS, activeProfile)
            assertTrue(container.mediaRepositories.isEmpty())
            verify { repository.close() }
            verify { wantedTitles.clear() }
            verify { newEpisodesStore.clear() }
            coVerify { anyConstructed<ProviderRepository>().applyCategoryFiltersForSwitch(ADULT, KIDS) }
            coVerify(exactly = 0) { anyConstructed<ProviderRepository>().getAllProvidersList() }
            coVerify(exactly = 0) { anyConstructed<ProviderRepository>().profileSourcesList(any()) }
        }

    @Test
    fun `switchProfile clears caches and applies filters before persisting activeProfileId`() =
        runBlocking {
            val events = mutableListOf<String>()
            every { repository.close() } answers { events.add("close") }
            coEvery { anyConstructed<ProviderRepository>().applyCategoryFiltersForSwitch(ADULT, KIDS) } answers {
                assertTrue(container.mediaRepositories.isEmpty())
                assertEquals(ADULT, activeProfile)
                events.add("filters")
            }
            every { anyConstructed<AppSettings>().activeProfileId = any() } answers {
                activeProfile = firstArg()
                assertTrue(container.mediaRepositories.isEmpty())
                events.add("setActive:$activeProfile")
            }

            container.switchProfile(KIDS)

            assertEquals(listOf("close", "filters", "setActive:$KIDS"), events)
        }

    @Test
    fun `cancelling the caller mid-switch still finishes cleanly without leaving stale repositories`() =
        runBlocking {
            val enteredFilters = CompletableDeferred<Unit>()
            val releaseFilters = CompletableDeferred<Unit>()
            coEvery { anyConstructed<ProviderRepository>().applyCategoryFiltersForSwitch(ADULT, KIDS) } coAnswers {
                enteredFilters.complete(Unit)
                releaseFilters.await()
            }

            val switchJob = launch { container.switchProfile(KIDS) }
            enteredFilters.await()
            switchJob.cancel()
            releaseFilters.complete(Unit)
            switchJob.join()

            assertTrue(container.mediaRepositories.isEmpty())
            assertEquals(KIDS, activeProfile)
            verify { repository.close() }
        }

    @Test
    fun `a filter failure clears stale repositories and keeps the previous activeProfileId`() =
        runBlocking {
            coEvery { anyConstructed<ProviderRepository>().applyCategoryFiltersForSwitch(ADULT, KIDS) } throws
                IllegalStateException("db busy")

            val failed =
                try {
                    container.switchProfile(KIDS)
                    false
                } catch (_: IllegalStateException) {
                    true
                }

            assertTrue(failed)
            assertEquals(ADULT, activeProfile)
            assertTrue(container.mediaRepositories.isEmpty())
            verify { repository.close() }
        }

    @Test
    fun `getStoredDataRepository evicts a cached repository belonging to another profile`() =
        runBlocking {
            mockkObject(XtreamDatabase.Companion)
            every { XtreamDatabase.getInstance(any()) } returns mockk(relaxed = true)
            coEvery { anyConstructed<ProviderRepository>().getProviderSettings(SOURCE) } returns ProviderSettings.DEFAULT
            coEvery { anyConstructed<ProviderRepository>().getProviderById(SOURCE) } returns null
            activeProfile = KIDS

            val fetched = container.getStoredDataRepository(SOURCE)

            assertNotSame(repository, fetched)
            assertEquals(KIDS, fetched.getProfileId())
            verify { repository.close() }
        }

    private companion object {
        const val SOURCE = 7L
        const val ADULT = "default"
        const val KIDS = "kids"
    }
}
