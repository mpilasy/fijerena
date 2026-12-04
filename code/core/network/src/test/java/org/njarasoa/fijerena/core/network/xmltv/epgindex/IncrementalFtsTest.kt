package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The incremental guide index (the pausable guide indexing plan, on texts since the guide database
 * footprint plan): after a refresh of one guide source, the search index finds that source's new
 * texts and no longer its old ones, the other source's stay found, the texts no airing uses are
 * gone, and SQLite's own check of the index passes. A run killed after its swap continues where it
 * stopped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncrementalFtsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var index: EpgIndexDatabase
    private lateinit var settings: SettingsDatabase
    private val indexer get() = EpgIndexer.getInstance(context)
    private val sdb get() = index.openHelper.writableDatabase

    @Before
    fun setup() {
        index = Room.inMemoryDatabaseBuilder(context, EpgIndexDatabase::class.java).allowMainThreadQueries().build()
        settings = Room.inMemoryDatabaseBuilder(context, SettingsDatabase::class.java).allowMainThreadQueries().build()
        mockkObject(EpgIndexDatabase.Companion, SettingsDatabase.Companion)
        every { EpgIndexDatabase.getInstance(any()) } returns index
        every { SettingsDatabase.getInstance(any()) } returns settings
    }

    @After
    fun tearDown() {
        unmockkAll()
        index.close()
        settings.close()
    }

    // One channel, one programme per title, an hour apart, far in the future.
    private fun guide(vararg titles: Pair<String, String>): String =
        """<?xml version="1.0" encoding="UTF-8"?><tv><channel id="a.uk"><display-name>A</display-name></channel>""" +
            titles
                .mapIndexed { i, (title, description) ->
                    val hour = (10 + i).toString().padStart(2, '0')
                    val end = (11 + i).toString().padStart(2, '0')
                    """<programme start="20990101${hour}0000 +0000" stop="20990101${end}0000 +0000" channel="a.uk">""" +
                        "<title>$title</title><desc>$description</desc></programme>"
                }.joinToString("") + "</tv>"

    private suspend fun live(
        sourceId: Long,
        vararg titles: Pair<String, String>,
    ) = indexer.ingestFromStream(guide(*titles).byteInputStream(), sourceId = sourceId)

    private suspend fun staged(
        sourceId: Long,
        vararg titles: Pair<String, String>,
    ) = indexer.ingestFromStream(guide(*titles).byteInputStream(), sourceId = sourceId, useStaging = true)

    // The sources of the airings whose text the index finds for [word], one per airing.
    private fun found(word: String): List<Long> =
        sdb
            .query(
                "SELECT p.source_id FROM epg_text_fts f JOIN epg_programme p ON p.text_id = f.docid " +
                    "WHERE epg_text_fts MATCH ? ORDER BY p.source_id",
                arrayOf(word),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    // The texts the index finds for [word], used or not.
    private fun indexed(word: String): List<String> =
        sdb
            .query("SELECT t.title FROM epg_text_fts f JOIN epg_text t ON t.id = f.docid WHERE epg_text_fts MATCH ?", arrayOf(word))
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    private fun texts(): List<String> =
        sdb.query("SELECT title FROM epg_text ORDER BY title").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    // SQLite's own check: throws when the index and the texts disagree.
    private fun integrityCheck() = sdb.execSQL("INSERT INTO epg_text_fts(epg_text_fts) VALUES('integrity-check')")

    private val noPlayback = PlaybackPause(isPlaying = { false })

    @Test
    fun `a refresh indexes the refreshed source's new texts, deletes its unused ones and keeps the other source's`() =
        runBlocking {
            live(1, "Oldtitle" to "first guide", "Kept" to "the same in both guides")
            live(2, "Othersource" to "stays as is")
            indexer.rebuildFtsAndUpdateState()
            staged(1, "Newtitle" to "second guide", "Another" to "with a Wordinside description", "Kept" to "the same in both guides")
            indexer.beginBulkIngestion(useStaging = true)

            var swapped = false
            indexer.swapAndIndexIncrementally(listOf(1L), noPlayback, onWaiting = {}, onSwapped = { swapped = true })
            indexer.endBulkIngestion(useStaging = true)

            assertTrue(swapped)
            assertEquals(listOf(1L), found("Newtitle"))
            assertEquals(listOf(1L), found("Wordinside"))
            assertEquals(listOf(1L), found("Kept"))
            assertEquals(emptyList<Long>(), found("Oldtitle"))
            assertEquals(listOf(2L), found("Othersource"))
            // The old guide's text is gone with its index entry; the text both guides have stayed.
            assertEquals(emptyList<String>(), indexed("Oldtitle"))
            assertEquals(listOf("Another", "Kept", "Newtitle", "Othersource"), texts())
            integrityCheck()
            assertNull(IncrementalFts.read(sdb))
            assertEquals(emptySet<Long>(), indexer.pendingIndexSourceIds())
        }

    @Test
    fun `refreshes leave the search index in one segment, without the removed texts`() =
        runBlocking {
            live(1, "Start" to "first guide")
            indexer.rebuildFtsAndUpdateState()
            // Each refresh adds new texts and deletes old ones; without a full merge at the end
            // the segments, and the removed entries in them, piled up (one TV: 41 segments,
            // 1,662 MB of index for 86 MB of text).
            repeat(5) { round ->
                staged(1, "Round$round" to "guide $round", "Extra$round" to "more $round")
                indexer.beginBulkIngestion(useStaging = true)
                indexer.swapAndIndexIncrementally(listOf(1L), noPlayback, onWaiting = {}, onSwapped = {})
                indexer.endBulkIngestion(useStaging = true)
            }

            val segments =
                sdb.query("SELECT COUNT(*) FROM epg_text_fts_segdir").use {
                    it.moveToFirst()
                    it.getLong(0)
                }
            assertEquals(1L, segments)
            assertEquals(listOf(1L), found("Round4"))
            assertEquals(emptyList<Long>(), found("Round3"))
            assertEquals(listOf("Extra4", "Round4"), texts())
            integrityCheck()
        }

    @Test
    fun `a run killed after its swap continues from where it stopped`() =
        runBlocking {
            live(1, "Oldtitle" to "first guide")
            indexer.rebuildFtsAndUpdateState()
            staged(1, "Newtitle" to "second guide")
            indexer.beginBulkIngestion(useStaging = true)
            // The swap as a run does it, then the process "dies" before Add.
            val boundary = IncrementalFts.textBoundary(sdb)
            index.epgIndexDao().executeSwap(listOf(1L), boundary)
            IncrementalFts.write(sdb, FtsProgress(FtsProgress.Phase.ADD, listOf(1L), cursor = boundary, boundary = boundary))
            indexer.endBulkIngestion(useStaging = true)

            assertTrue(indexer.resumeIncrementalIndex(noPlayback))

            assertEquals(listOf(1L), found("Newtitle"))
            assertEquals(emptyList<String>(), indexed("Oldtitle"))
            assertEquals(listOf("Newtitle"), texts())
            integrityCheck()
            assertNull(IncrementalFts.read(sdb))
        }

    @Test
    fun `a run killed in its clean-up continues it without deleting an entry twice`() =
        runBlocking {
            live(1, "Oldtitle" to "first guide", "Second" to "also old")
            indexer.rebuildFtsAndUpdateState()
            staged(1, "Newtitle" to "second guide")
            indexer.beginBulkIngestion(useStaging = true)
            val boundary = IncrementalFts.textBoundary(sdb)
            index.epgIndexDao().executeSwap(listOf(1L), boundary)
            var progress: FtsProgress? = FtsProgress(FtsProgress.Phase.ADD, listOf(1L), cursor = boundary, boundary = boundary)
            while (progress != null) progress = IncrementalFts.addBatch(sdb, progress)
            // The first clean-up batch is done and committed (the old texts have ids 1 and 2),
            // then the process "dies".
            IncrementalFts.write(sdb, FtsProgress(FtsProgress.Phase.CLEAN, listOf(1L), cursor = 0, boundary = boundary))
            IncrementalFts.cleanBatch(sdb, FtsProgress(FtsProgress.Phase.CLEAN, listOf(1L), cursor = 0, boundary = boundary))
            indexer.endBulkIngestion(useStaging = true)

            assertTrue(indexer.resumeIncrementalIndex(noPlayback))

            assertEquals(listOf("Newtitle"), texts())
            assertEquals(emptyList<String>(), indexed("Oldtitle"))
            integrityCheck()
            assertNull(IncrementalFts.read(sdb))
        }

    @Test
    fun `a failed swap leaves the previous guide and its index whole`() =
        runBlocking {
            live(1, "Oldtitle" to "first guide")
            indexer.rebuildFtsAndUpdateState()
            staged(1, "Newtitle" to "second guide")
            indexer.beginBulkIngestion(useStaging = true)
            // A text id the live table has already: the swap's move of the staging texts fails.
            sdb.execSQL("UPDATE sqlite_sequence SET seq = 0 WHERE name = 'epg_text'")

            val failed = runCatching { indexer.swapAndIndexIncrementally(listOf(1L), noPlayback, onWaiting = {}, onSwapped = {}) }
            indexer.endBulkIngestion(useStaging = true)

            assertTrue(failed.isFailure)
            assertEquals(listOf(1L), found("Oldtitle"))
            assertEquals(false, indexer.isFtsStale())
            assertEquals(emptySet<Long>(), indexer.pendingIndexSourceIds())
            integrityCheck()
        }

    @Test
    fun `initialize called again while a run adds entries leaves that run alone`() =
        runBlocking {
            live(1, "Oldtitle" to "first guide")
            indexer.initialize()
            // A run in its Add phase, as Guide Sources calls initialize() again meanwhile.
            val running = FtsProgress(FtsProgress.Phase.ADD, listOf(1L), 0, 0)
            IncrementalFts.write(sdb, running)

            indexer.initialize()

            assertEquals(running, IncrementalFts.read(sdb))
            assertEquals(false, indexer.isFtsStale())
        }

    @Test
    fun `nothing to resume without a run left unfinished`() =
        runBlocking {
            assertEquals(false, indexer.resumeIncrementalIndex(noPlayback))
        }

    @Test
    fun `a source still being indexed is searched in descriptions too`() =
        runBlocking {
            live(1, "Plain" to "the Hiddenword is here")
            val rows = index.epgIndexDao().searchByTextLike("hiddenword", listOf(1L), 0, Long.MAX_VALUE)
            assertEquals(listOf("Plain"), rows.map { it.title })
        }
}
