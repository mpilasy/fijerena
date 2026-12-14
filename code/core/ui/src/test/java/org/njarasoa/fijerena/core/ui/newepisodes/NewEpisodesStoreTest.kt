package org.njarasoa.fijerena.core.ui.newepisodes

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.ui.history.MergedLists
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A profile switch clears [NewEpisodesStore]; a refresh already running must not fill it again with the old profile's list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewEpisodesStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    // Its own instance per test: Robolectric gives each test a new context, and the singleton keeps the first.
    private val store by lazy { NewEpisodesStore(context) }

    @Before
    fun setUp() {
        AppSettings(context).activeProfileId = PROFILE
        AppSettings(context).setNewEpisodesToldAt(PROFILE, TOLD_AT)
        mockkObject(MergedLists.Companion)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `a refresh publishes the profile's state`() =
        runBlocking {
            coEvery { MergedLists.forSections(any(), any()) } returns null

            store.refresh()

            assertEquals(NewEpisodesState(toldAt = TOLD_AT), store.state.value)
        }

    @Test
    fun `a refresh that began before clear does not publish its result`() =
        runBlocking {
            coEvery { MergedLists.forSections(any(), any()) } answers {
                store.clear()
                null
            }

            store.refresh()

            assertEquals(NewEpisodesState(), store.state.value)
        }

    private companion object {
        const val PROFILE = "p"
        const val TOLD_AT = 5L
    }
}
