package org.njarasoa.fijerena.core.network.xtream.manager

import io.ktor.client.plugins.ClientRequestException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.xtream.CatalogSyncException
import org.njarasoa.fijerena.core.network.xtream.ProviderSyncRunner
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamSyncState
import org.njarasoa.fijerena.core.network.xtream.manager.FakeXtreamPanel.Answer
import org.njarasoa.fijerena.core.network.xtream.manager.FakeXtreamPanel.Companion.category
import org.njarasoa.fijerena.core.network.xtream.manager.FakeXtreamPanel.Companion.series
import org.njarasoa.fijerena.core.network.xtream.manager.FakeXtreamPanel.Companion.stream
import org.njarasoa.fijerena.core.player.api.XtreamApiService

/**
 * A full list that the server cuts off is read again by category, against a local panel
 * ([FakeXtreamPanel]). Items missing from the source are deleted only when every category came
 * back complete, and only in the categories read.
 */
class CutOffListSyncTest {
    private val streamDao = mockk<XtreamStreamDao>(relaxed = true)
    private val seriesDao = mockk<XtreamSeriesDao>(relaxed = true)
    private var panel: FakeXtreamPanel? = null
    private var api: XtreamApiService? = null

    // What the panel has: categories "1" and "2". Stored before the sync: 1 to 6 in those
    // categories (6 is gone from the source) and 7 in category "9", which is not listed.
    private val categories = listOf(category("1"), category("2"))
    private val category1 = listOf(1, 2, 3)
    private val category2 = listOf(4, 5, 8)
    private val stored = listOf(1, 2, 3, 4, 5, 6, 7)

    @After
    fun tearDown() {
        api?.close()
        panel?.close()
    }

    private fun manager(answer: (Map<String, String>) -> Answer): XtreamContentManager {
        val fake = FakeXtreamPanel(answer).also { panel = it }
        val service = XtreamApiService(fake.baseUrl, "user", "pass").also { api = it }
        val session = mockk<XtreamSessionManager>()
        every { session.apiService } returns service
        val database = mockk<XtreamDatabase>(relaxed = true)
        every { database.streamDao() } returns streamDao
        every { database.seriesDao() } returns seriesDao
        every { streamDao.getStreamSyncState(P, any()) } returns stored.map { XtreamStreamSyncState(it, it, 0) }
        every { streamDao.getStreamIds(P, any()) } returns stored
        every { streamDao.getStreamIdsInCategories(P, any(), listOf("1", "2")) } returns stored - 7
        every { seriesDao.getSeriesHashes(P) } returns stored.associateWith { 0 }
        every { seriesDao.getSeriesIds(P) } returns stored
        every { seriesDao.getSeriesIdsInCategories(P, listOf("1", "2")) } returns stored - 7
        return XtreamContentManager(session, database, FakeSharedPreferences(), ProviderSettings(), mockk(relaxed = true), P)
    }

    /** The answer of a panel that cuts the full list of [action] off after two items. */
    private fun cutsFullList(
        action: String,
        item: (Int, String) -> String,
        lengthKnown: Boolean = true,
        categoryAnswer: (String, List<String>) -> Answer = { _, items -> Answer.Items(items) },
    ): (Map<String, String>) -> Answer =
        { params ->
            val all = category1.map { item(it, "1") } + category2.map { item(it, "2") }
            when {
                params["action"]?.endsWith("_categories") == true -> Answer.Items(categories)
                params["action"] != action -> Answer.Status(404, "Not Found")
                params["category_id"] == "1" -> categoryAnswer("1", category1.map { item(it, "1") })
                params["category_id"] == "2" -> categoryAnswer("2", category2.map { item(it, "2") })
                else -> Answer.CutOff(all, keep = 2, lengthKnown = lengthKnown)
            }
        }

    private fun storedStreamIds(): List<Int> {
        val batches = mutableListOf<List<XtreamStreamEntity>>()
        verify { streamDao.insertKeepingDetailCache(P, any(), capture(batches)) }
        return batches.flatten().map { it.streamId }
    }

    private fun storedSeriesIds(): List<Int> {
        val batches = mutableListOf<List<XtreamSeriesEntity>>()
        verify { seriesDao.insertKeepingDetailCache(P, capture(batches)) }
        return batches.flatten().map { it.seriesId }
    }

    private fun failureOf(block: suspend () -> Unit): Exception {
        try {
            runBlocking { withTimeout(TIMEOUT_MS) { block() } }
        } catch (e: Exception) {
            return e
        }
        fail("expected the sync to fail")
        throw AssertionError()
    }

    @Test
    fun `a cut-off film list is read by category and the gone film is deleted`() {
        val manager = manager(cutsFullList("get_vod_streams", ::stream))

        runBlocking { withTimeout(TIMEOUT_MS) { manager.syncStreams(VOD).await() } }

        // Each film once: 1 and 2 came before the cut and are not stored again.
        assertEquals(listOf(1, 2, 3, 4, 5, 8), storedStreamIds().sorted())
        // 6 is gone from its category; 7 is in no category read, so it stays.
        verify(exactly = 1) { streamDao.deleteByIds(P, VOD, listOf(6)) }
        val read = panel!!.requests.filter { it["action"] == "get_vod_streams" }.map { it["category_id"] }
        assertEquals(listOf(null, "1", "2"), read)
    }

    @Test
    fun `a channel list that stops mid-array is read by category`() {
        val manager = manager(cutsFullList("get_live_streams", ::stream, lengthKnown = false))

        runBlocking { withTimeout(TIMEOUT_MS) { manager.syncStreams(LIVE).await() } }

        assertEquals(listOf(1, 2, 3, 4, 5, 8), storedStreamIds().sorted())
        verify(exactly = 1) { streamDao.deleteByIds(P, LIVE, listOf(6)) }
    }

    @Test
    fun `a cut-off show list is read by category and the gone show is deleted`() {
        val manager = manager(cutsFullList("get_series", ::series))

        runBlocking { withTimeout(TIMEOUT_MS) { manager.syncSeries().await() } }

        assertEquals(listOf(1, 2, 3, 4, 5, 8), storedSeriesIds().sorted())
        verify(exactly = 1) { seriesDao.deleteByIds(P, listOf(6)) }
    }

    @Test
    fun `a category also cut off keeps what was read, deletes nothing and fails the sync`() {
        val manager =
            manager(
                cutsFullList("get_vod_streams", ::stream) { id, items ->
                    if (id == "2") Answer.CutOff(items, keep = 1) else Answer.Items(items)
                },
            )

        val failure = failureOf { manager.syncStreams(VOD).await() }

        assertTrue("got $failure", failure.message.orEmpty().contains("category 2 (2 of 2) failed"))
        // Category 1 complete, category 2 only up to its cut: the last item read before a cut can
        // be lost with the connection, so the test does not count them.
        val kept = storedStreamIds()
        assertTrue("got $kept", kept.containsAll(category1) && 8 !in kept)
        verify(exactly = 0) { streamDao.deleteByIds(any(), any(), any()) }
        // Recorded as a network failure, so the run is tried again as before.
        assertTrue(ProviderSyncRunner.isTransient(CatalogSyncException(listOf(failure))))
    }

    @Test
    fun `a show category also cut off deletes nothing`() {
        val manager =
            manager(
                cutsFullList("get_series", ::series) { id, items ->
                    if (id == "1") Answer.CutOff(items, keep = 1) else Answer.Items(items)
                },
            )

        failureOf { manager.syncSeries().await() }

        val kept = storedSeriesIds()
        assertTrue("got $kept", kept.isNotEmpty() && 3 !in kept)
        verify(exactly = 0) { seriesDao.deleteByIds(any(), any()) }
        // The read by category stops at the first category that fails.
        assertFalse(panel!!.requests.any { it["category_id"] == "2" })
    }

    @Test
    fun `a panel that ignores category_id is read once and deletes source-wide`() {
        val all = category1.map { stream(it, "1") } + category2.map { stream(it, "2") }
        val manager =
            manager { params ->
                when {
                    params["action"] == "get_vod_categories" -> Answer.Items(categories)
                    params["category_id"] != null -> Answer.Items(all)
                    else -> Answer.CutOff(all, keep = 2)
                }
            }

        runBlocking { withTimeout(TIMEOUT_MS) { manager.syncStreams(VOD).await() } }

        assertEquals(listOf(1, 2, 3, 4, 5, 8), storedStreamIds().sorted())
        val read = panel!!.requests.filter { it["action"] == "get_vod_streams" }.map { it["category_id"] }
        assertEquals(listOf(null, "1"), read)
        // The full list came back complete: 6 and 7 are both gone from the source.
        verify(exactly = 1) { streamDao.deleteByIds(P, VOD, listOf(6, 7)) }
        verify(exactly = 0) { streamDao.getStreamIdsInCategories(any(), any(), any()) }
    }

    @Test
    fun `a small first category with other primary categories is not the full list`() {
        // Items with more than one category: category "1" is the second category of 1 and 2, whose
        // category_id is "2". The full list is cut after 5 items, more than category "1" has.
        val all = (category1 + category2).map { stream(it, "2") }
        val manager =
            manager { params ->
                when {
                    params["action"] == "get_vod_categories" -> Answer.Items(categories)
                    params["category_id"] == "1" -> Answer.Items(listOf(stream(1, "2"), stream(2, "2")))
                    params["category_id"] == "2" -> Answer.Items(listOf(3, 4, 5, 8).map { stream(it, "2") })
                    else -> Answer.CutOff(all, keep = 5)
                }
            }

        runBlocking { withTimeout(TIMEOUT_MS) { manager.syncStreams(VOD).await() } }

        assertEquals(listOf(1, 2, 3, 4, 5, 8), storedStreamIds().sorted())
        val read = panel!!.requests.filter { it["action"] == "get_vod_streams" }.map { it["category_id"] }
        assertEquals(listOf(null, "1", "2"), read)
        // Category-scoped: 7 is in no category read, so it stays.
        verify(exactly = 1) { streamDao.deleteByIds(P, VOD, listOf(6)) }
    }

    @Test
    fun `a refused login fails as before, with no read by category`() {
        val manager = manager { Answer.Status(401, "Unauthorized") }

        val failure = failureOf { manager.syncStreams(VOD).await() }

        assertTrue("got $failure", failure is ClientRequestException)
        assertEquals(listOf("get_vod_streams"), panel!!.requests.map { it["action"] })
        verify(exactly = 0) { streamDao.insertKeepingDetailCache(any(), any(), any()) }
        verify(exactly = 0) { streamDao.deleteByIds(any(), any(), any()) }
    }

    @Test
    fun `a full list cut off before its first item fails as before`() {
        val manager = manager { Answer.CutOff(listOf(stream(1, "1"), stream(2, "1")), keep = 0) }

        failureOf { manager.syncStreams(VOD).await() }

        assertEquals(listOf("get_vod_streams"), panel!!.requests.map { it["action"] })
        verify(exactly = 0) { streamDao.deleteByIds(any(), any(), any()) }
    }

    private companion object {
        const val P = 7L
        const val VOD = XtreamStreamEntity.TYPE_VOD
        const val LIVE = XtreamStreamEntity.TYPE_LIVE
        const val TIMEOUT_MS = 20_000L
    }
}
