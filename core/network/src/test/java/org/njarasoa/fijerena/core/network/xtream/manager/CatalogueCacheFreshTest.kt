package org.njarasoa.fijerena.core.network.xtream.manager

import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.queue.RefreshQueue
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity

/**
 * A stored catalogue that the sync stamped a short time ago is read from the database without a
 * new full download. Before, the read checked a stamp that no sync wrote ("streams_ts_LIVE_ALL"),
 * so each category opened after a sync queued the full list again.
 */
class CatalogueCacheFreshTest {
    private val streamDao = mockk<XtreamStreamDao>(relaxed = true)
    private val prefs = FakeSharedPreferences()

    @Before
    fun setUp() = mockkObject(RefreshQueue)

    @After
    fun tearDown() = unmockkObject(RefreshQueue)

    private fun manager(): XtreamContentManager {
        val database = mockk<XtreamDatabase>(relaxed = true)
        every { database.streamDao() } returns streamDao
        return XtreamContentManager(mockk(relaxed = true), database, prefs, ProviderSettings(), mockk(relaxed = true), P) {
            CategoryFilters()
        }
    }

    private fun stored(type: String) =
        listOf(XtreamStreamEntity(streamId = 1, providerId = P, type = type, num = 1, name = "One", streamType = "live", categoryId = "c"))

    @Test
    fun `a freshly synced channel list opens a category without a new sync`() {
        prefs.edit().putLong("streams_ts_LIVE", System.currentTimeMillis()).commit()
        every { streamDao.getStreamsByCategory(P, XtreamStreamEntity.TYPE_LIVE, "c") } returns stored(XtreamStreamEntity.TYPE_LIVE)

        runBlocking { manager().getStreams("c") }

        coVerify(exactly = 0) { RefreshQueue.submit(any()) }
    }

    @Test
    fun `a freshly synced film list reads all films without a new sync`() {
        prefs.edit().putLong("streams_ts_VOD", System.currentTimeMillis()).commit()
        every { streamDao.getAllStreams(P, XtreamStreamEntity.TYPE_VOD) } returns stored(XtreamStreamEntity.TYPE_VOD)

        runBlocking { manager().getAllStreams(XtreamStreamEntity.TYPE_VOD) }

        coVerify(exactly = 0) { RefreshQueue.submit(any()) }
    }

    private companion object {
        const val P = 5L
    }
}
