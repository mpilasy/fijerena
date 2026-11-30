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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A guide file with XML errors that feeds have (a bare "&", an entity the file does not define, an
 * end tag that does not match) still gives its other programmes: the parser is relaxed, and an
 * entry it cannot read is skipped, not the whole source (the guide data plan, Phase 1).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EpgIndexerBrokenXmlTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: EpgIndexDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, EpgIndexDatabase::class.java).allowMainThreadQueries().build()
        mockkObject(EpgIndexDatabase.Companion)
        every { EpgIndexDatabase.getInstance(any()) } returns db
    }

    @After
    fun tearDown() {
        unmockkAll()
        db.close()
    }

    private fun programme(
        hour: Int,
        title: String,
    ) = """<programme start="20990101${hour.toString().padStart(2, '0')}0000 +0000" """ +
        """stop="20990101${(hour + 1).toString().padStart(2, '0')}0000 +0000" channel="a.uk"><title>$title</title></programme>"""

    @Test
    fun `xml errors in some entries do not lose the other programmes`() =
        runBlocking {
            val guide =
                """<?xml version="1.0" encoding="UTF-8"?><tv><channel id="a.uk"><display-name>A</display-name></channel>""" +
                    programme(10, "Before") +
                    programme(11, "Sport & News") +
                    programme(12, "Caf&eacute; Live&nbsp;Now") +
                    // An end tag that does not match its start tag.
                    """<programme start="20990101130000 +0000" stop="20990101140000 +0000" channel="a.uk">""" +
                    "<title>Broken</desc></programme>" +
                    programme(14, "After") +
                    "</tv>"

            val stats = EpgIndexer.getInstance(context).ingestFromStream(guide.byteInputStream(), sourceId = 1)

            val titles = db.epgIndexDao().getProgrammesInWindow(listOf("a.uk"), listOf(1L), 0, Long.MAX_VALUE).map { it.title }
            assertEquals(1, stats.channelsIngested)
            // The good programmes on both sides of the errors are kept.
            assertEquals(true, "Before" in titles && "After" in titles)
            assertEquals(true, titles.any { it.startsWith("Sport") })
        }
}
