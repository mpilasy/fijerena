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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The guide database footprint plan (v21): each text is stored once per guide source, airings keep
 * a channel number and a text id, the texts no airing uses go after a refresh and with their
 * source, an airing on a channel the guide does not list is not stored, and every guide read
 * (search, its fallbacks, the TV Guide page) joins the channels and texts back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideTextsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var index: EpgIndexDatabase
    private lateinit var settings: SettingsDatabase
    private val indexer get() = EpgIndexer.getInstance(context)
    private val dao get() = index.epgIndexDao()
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

    /** An airing of [guide]: channel, hour of 2099-01-01 (UTC), title, description. */
    private data class A(
        val channel: String,
        val hour: Int,
        val title: String,
        val description: String? = null,
    )

    private fun guide(
        channels: List<String>,
        vararg airings: A,
    ): String =
        buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><tv>""")
            channels.forEach { append("""<channel id="$it"><display-name>${it.uppercase()}</display-name></channel>""") }
            for (a in airings) {
                val start = "20990101" + a.hour.toString().padStart(2, '0') + "0000 +0000"
                val stop = "20990101" + (a.hour + 1).toString().padStart(2, '0') + "0000 +0000"
                append("""<programme start="$start" stop="$stop" channel="${a.channel}"><title>${a.title}</title>""")
                a.description?.let { append("<desc>$it</desc>") }
                append("</programme>")
            }
            append("</tv>")
        }

    private suspend fun direct(
        sourceId: Long,
        xml: String,
    ) = indexer.ingestFromStream(xml.byteInputStream(), sourceId = sourceId)

    private suspend fun staged(
        sourceId: Long,
        xml: String,
    ) {
        indexer.beginBulkIngestion(useStaging = true)
        indexer.ingestFromStream(xml.byteInputStream(), sourceId = sourceId, useStaging = true)
        indexer.swapAndIndexIncrementally(listOf(sourceId), PlaybackPause({ false }), onWaiting = {}, onSwapped = {})
        indexer.endBulkIngestion(useStaging = true)
    }

    private fun strings(sql: String): List<String> = sdb.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    private fun count(sql: String): Int = sdb.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun integrityCheck() = sdb.execSQL("INSERT INTO epg_text_fts(epg_text_fts) VALUES('integrity-check')")

    private val news = A("a", 10, "News", "The day's news")

    @Test
    fun `airings with the same text share one text in their source, and each source keeps its own`() =
        runBlocking {
            val xml = guide(listOf("a", "b"), news, news.copy(hour = 12), news.copy(channel = "b"), A("a", 11, "Film", "A film"))
            direct(1, xml)
            staged(2, xml)

            assertEquals(4, count("SELECT COUNT(*) FROM epg_programme WHERE source_id = 1"))
            assertEquals(listOf("Film", "News"), strings("SELECT title FROM epg_text WHERE source_id = 1 ORDER BY title"))
            assertEquals(listOf("Film", "News"), strings("SELECT title FROM epg_text WHERE source_id = 2 ORDER BY title"))
        }

    @Test
    fun `the same title with another description or none is another text`() =
        runBlocking {
            direct(1, guide(listOf("a"), news, news.copy(hour = 11, description = "Other news"), news.copy(hour = 12, description = null)))

            assertEquals(3, count("SELECT COUNT(*) FROM epg_text WHERE title = 'News'"))
        }

    @Test
    fun `a staged refresh stages only the texts its source does not have yet`() =
        runBlocking {
            staged(1, guide(listOf("a"), news, A("a", 11, "Film", "A film")))
            indexer.beginBulkIngestion(useStaging = true)
            indexer.ingestFromStream(
                guide(listOf("a"), news.copy(hour = 14), A("a", 15, "Sport", "A match")).byteInputStream(),
                sourceId = 1,
                useStaging = true,
            )

            assertEquals(listOf("Sport"), strings("SELECT title FROM epg_text_staging"))
            assertEquals(1, count("SELECT COUNT(*) FROM epg_programme_staging WHERE text_id > 0"))
            indexer.endBulkIngestion(useStaging = true)
            Unit
        }

    @Test
    fun `a direct refresh and its rebuild delete the texts no airing uses, and keep the others`() =
        runBlocking {
            direct(1, guide(listOf("a"), news, A("a", 11, "Film", "A film")))
            direct(2, guide(listOf("a"), A("a", 11, "Film", "A film")))
            indexer.rebuildFtsAndUpdateState()

            indexer.beginBulkIngestion(useStaging = false)
            val before = indexer.maxProgrammeId()
            direct(1, guide(listOf("a"), news.copy(hour = 12), A("a", 13, "Quiz", "Questions")))
            indexer.deleteProgrammesNotRewritten(1, before)
            indexer.rebuildFtsAndUpdateState()
            indexer.endBulkIngestion(useStaging = false)

            assertEquals(listOf("News", "Quiz"), strings("SELECT title FROM epg_text WHERE source_id = 1 ORDER BY title"))
            // Source 2's own copy of the same text is used, so it stays.
            assertEquals(listOf("Film"), strings("SELECT title FROM epg_text WHERE source_id = 2"))
            assertEquals(1, dao.searchByTitleFts("film", listOf(1L, 2L), 0, Long.MAX_VALUE).size)
            integrityCheck()
        }

    @Test
    fun `the clean-up keeps the texts of a source whose staged airings use them`() =
        runBlocking {
            direct(1, guide(listOf("a"), news))
            val textId = strings("SELECT id FROM epg_text").single().toLong()
            sdb.execSQL("INSERT INTO epg_channel_staging (xmltv_id, display_name, source_id, channel_ref) VALUES ('a', 'A', 1, 1)")
            sdb.execSQL(
                "INSERT INTO epg_programme_staging (source_id, channel_ref, text_id, start_epoch, end_epoch) VALUES (1, 1, $textId, 1, 2)",
            )
            dao.deleteProgrammesBySourceId(1)

            dao.deleteUnusedTexts()

            assertEquals(listOf("News"), strings("SELECT title FROM epg_text"))
        }

    @Test
    fun `removing a source deletes its texts and their index entries, and no other source's`() =
        runBlocking {
            direct(1, guide(listOf("a"), news))
            direct(2, guide(listOf("a"), news))
            indexer.rebuildFtsAndUpdateState()

            dao.deleteBySourceIds(listOf(1L))

            assertEquals(listOf("2"), strings("SELECT source_id FROM epg_text"))
            assertEquals(1, count("SELECT COUNT(*) FROM epg_text_fts WHERE epg_text_fts MATCH 'news'"))
            assertEquals(listOf(2L), dao.getIndexedSourceIds())
            integrityCheck()
        }

    @Test
    fun `clearing a source deletes its texts too`() =
        runBlocking {
            direct(1, guide(listOf("a"), news, A("a", 11, "Film", "A film")))
            direct(2, guide(listOf("a"), news))
            indexer.rebuildFtsAndUpdateState()

            indexer.clearSource(1)

            assertEquals(listOf("2"), strings("SELECT source_id FROM epg_text"))
            assertEquals(0, count("SELECT COUNT(*) FROM epg_text_fts WHERE epg_text_fts MATCH 'film'"))
            integrityCheck()
        }

    @Test
    fun `an airing on a channel the guide does not list is not stored`() =
        runBlocking {
            for (staging in listOf(false, true)) {
                index.clearAllTables()
                val stats =
                    indexer.ingestFromStream(
                        guide(listOf("a"), news, A("unlisted", 11, "Lost", "No channel")).byteInputStream(),
                        sourceId = 1,
                        useStaging = staging,
                    )
                val table = if (staging) "epg_programme_staging" else "epg_programme"
                assertEquals(1, count("SELECT COUNT(*) FROM $table"))
                assertEquals(1, stats.programmesIngested)
            }
        }

    @Test
    fun `an airing listed before its channel is kept`() =
        runBlocking {
            val xml =
                """<?xml version="1.0" encoding="UTF-8"?><tv>""" +
                    """<programme start="20990101100000 +0000" stop="20990101110000 +0000" channel="late">""" +
                    "<title>Early</title></programme>" +
                    """<channel id="late"><display-name>Late</display-name></channel></tv>"""
            direct(1, xml)

            val rows = dao.getProgrammesInWindow(listOf("late"), listOf(1L), 0, Long.MAX_VALUE)
            assertEquals(listOf("late" to "Early"), rows.map { it.channelId to it.title })
        }

    @Test
    fun `a direct refresh keeps the channel numbers it gave before`() =
        runBlocking {
            direct(1, guide(listOf("a", "b"), news))
            direct(1, guide(listOf("c", "b", "a"), news.copy(channel = "c"), news.copy(channel = "b")))

            assertEquals(
                listOf("a:1", "b:2", "c:3"),
                strings("SELECT xmltv_id || ':' || channel_ref FROM epg_channel WHERE source_id = 1 ORDER BY xmltv_id"),
            )
            val rows = dao.getProgrammesInWindow(listOf("a", "b", "c"), listOf(1L), 0, Long.MAX_VALUE)
            assertEquals(listOf("a", "b", "c"), rows.map { it.channelId })
        }

    @Test
    fun `the TV Guide page reads each asked channel's airings in the window, with their texts`() =
        runBlocking {
            direct(1, guide(listOf("a", "b"), news, A("a", 11, "Film", "A film"), A("b", 10, "Cartoon"), A("a", 13, "Late")))
            direct(2, guide(listOf("a"), news))
            val ten =
                java.time.Instant
                    .parse("2099-01-01T10:00:00Z")
                    .epochSecond

            val rows = dao.getProgrammesInWindow(listOf("a", "b"), listOf(1L, 2L), ten, ten + 2 * 3600)

            assertEquals(
                listOf("a" to "News", "a" to "News", "a" to "Film", "b" to "Cartoon"),
                rows.map { it.channelId to it.title },
            )
            assertEquals("A film", rows[2].description)
            assertEquals(ten + 4 * 3600, dao.getLatestEndForChannels(listOf("a"), listOf(1L)))
            assertEquals(listOf("News"), dao.getNowPlayingForChannels(listOf("a"), listOf(1L), ten + 60).map { it.title })
        }

    @Test
    fun `search finds a prefix, a phrase and a word that only a description has`() =
        runBlocking {
            direct(1, guide(listOf("a"), A("a", 10, "World Cup Final", "Live football"), A("a", 11, "Cooking", "An archaeologist cooks")))
            indexer.rebuildFtsAndUpdateState()

            fun titles(query: String) = runBlocking { dao.searchByTitleFts(query, listOf(1L), 0, Long.MAX_VALUE).map { it.title } }
            assertEquals(listOf("World Cup Final"), titles("wor*"))
            assertEquals(listOf("World Cup Final"), titles("\"cup final\"*"))
            assertEquals(emptyList<String>(), titles("\"final cup\""))
            assertEquals(listOf("Cooking"), titles("archaeologist"))
            val row = dao.searchByTitleFts("archaeologist", listOf(1L), 0, Long.MAX_VALUE).single()
            assertEquals("a" to "A", row.channelId to row.channelDisplayName)
            assertEquals(listOf("Cooking"), titles("arch*"))
        }

    @Test
    fun `the fallbacks without the index search titles, and titles and descriptions`() =
        runBlocking {
            direct(1, guide(listOf("a"), A("a", 10, "World Cup Final", "Live football"), A("a", 11, "Cooking", "An archaeologist cooks")))

            assertEquals(listOf("World Cup Final"), dao.searchByTitleLike("cup fin", listOf(1L), 0, Long.MAX_VALUE).map { it.title })
            assertEquals(emptyList<String>(), dao.searchByTitleLike("archaeologist", listOf(1L), 0, Long.MAX_VALUE).map { it.title })
            assertEquals(listOf("Cooking"), dao.searchByTextLike("archaeologist", listOf(1L), 0, Long.MAX_VALUE).map { it.title })
            assertEquals(emptyList<String>(), dao.searchByTextLike("archaeologist", listOf(2L), 0, Long.MAX_VALUE).map { it.title })
        }

    @Test
    fun `an index of an older version is deleted before it opens, and every guide source downloads again`() =
        runBlocking {
            val file = context.getDatabasePath(EpgIndexDatabase.DB_NAME)
            file.parentFile?.mkdirs()

            fun writeVersion(version: Int) =
                android.database.sqlite.SQLiteDatabase
                    .openOrCreateDatabase(file, null)
                    .use { it.version = version }

            writeVersion(EpgIndexDatabase.VERSION)
            EpgIndexDatabase.deleteIfOlder(context)
            assertTrue(file.exists())
            assertFalse(EpgIndexDatabase.takeRebuilt())

            File(file.path + "-wal").writeText("an old log")
            file.delete()
            writeVersion(20)
            EpgIndexDatabase.deleteIfOlder(context)
            assertFalse(file.exists())
            assertFalse(File(file.path + "-wal").exists())

            val sourceId = settings.epgSourceDao().insertSource(EpgSourceEntity(url = "http://epg.test/g.xml", lastIngestedAtMs = 1234))
            indexer.markFtsStale()
            indexer.initialize()
            assertEquals(0L, settings.epgSourceDao().getSourceById(sourceId)!!.lastIngestedAtMs)
            assertFalse(indexer.isFtsStale())
            assertFalse(EpgIndexDatabase.takeRebuilt())
        }
}
