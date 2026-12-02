package org.njarasoa.fijerena.core.network.sports

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.sports.GameChannelFixtures.epoch
import org.njarasoa.fijerena.core.network.xmltv.GuideScope
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDatabase
import org.njarasoa.fijerena.core.network.xmltv.epgindex.TestAiring
import org.njarasoa.fijerena.core.network.xmltv.epgindex.TestChannel
import org.njarasoa.fijerena.core.network.xmltv.epgindex.writeGuide
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [EpgGuideLookup] on an in-memory guide index: the window is bounded both ways, the FTS query and the LIKE fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameChannelGuideLookupTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: EpgIndexDatabase

    // Guide source 11 is read by source 1; guide source 99 is not in the profile.
    private val scope = GuideScope(emptyList(), mapOf(11L to listOf(1L)))

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, EpgIndexDatabase::class.java).allowMainThreadQueries().build()
        db.writeGuide(
            listOf(
                TestChannel("DAZN1.fr", "DAZN 1", sourceId = 11),
                TestChannel("CANAL+FOOT.fr", "CANAL+FOOT", sourceId = 11),
                TestChannel("Other.fr", "Other", sourceId = 99),
            ),
            listOf(
                row("DAZN1.fr", "Live: Ligue 1 – PSG / OM", "2026-11-08T19:30:00Z", "2026-11-08T22:00:00Z"),
                row("CANAL+FOOT.fr", "Paris FC / Paris-SG", "2026-11-08T19:00:00Z", "2026-11-08T21:00:00Z"),
                // Running at the window's start but started long before: not returned.
                row("CANAL+FOOT.fr", "Le Mag PSG", "2026-11-08T14:00:00Z", "2026-11-08T19:00:00Z"),
                // After the window.
                row("DAZN1.fr", "PSG / OM : le débrief", "2026-11-08T22:00:00Z", "2026-11-08T23:00:00Z"),
                // Not a guide source of the profile.
                row("Other.fr", "PSG / OM", "2026-11-08T19:30:00Z", "2026-11-08T22:00:00Z", sourceId = 99),
                // The team only in the description.
                row("DAZN1.fr", "Ligue 1 Live", "2026-11-08T21:00:00Z", "2026-11-08T21:30:00Z", description = "Marseille at Lorient"),
            ),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun row(
        channelId: String,
        title: String,
        start: String,
        end: String,
        sourceId: Long = 11,
        description: String? = null,
    ) = TestAiring(
        channelId = channelId,
        title = title,
        startEpoch = epoch(start),
        endEpoch = epoch(end),
        sourceId = sourceId,
        description = description,
    )

    private val from = epoch("2026-11-08T18:45:00Z")
    private val to = epoch("2026-11-08T21:45:00Z")

    @Test
    fun `the FTS search finds any of the terms in the window, on the profile's guide sources`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope)
            val found = lookup.searchTitles(listOf("Paris Saint-Germain", "Paris SG", "PSG", "OM"), from, to)
            assertEquals(listOf("Paris FC / Paris-SG", "Live: Ligue 1 – PSG / OM"), found.map { it.title })
            assertEquals(listOf(1L, 1L), found.map { it.providerId })
            assertEquals("DAZN 1", found[1].channelName)
        }

    @Test
    fun `a guide source read by two sources gives one programme per source`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), GuideScope(emptyList(), mapOf(11L to listOf(1L, 2L))))
            val found = lookup.searchTitles(listOf("OM"), from, to)
            assertEquals(
                listOf("Live: Ligue 1 – PSG / OM" to 1L, "Live: Ligue 1 – PSG / OM" to 2L),
                found.map { it.title to it.providerId },
            )
        }

    @Test
    fun `the LIKE fallback searches titles for each term while the FTS index is stale`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope, isFtsStale = { true })
            val found = lookup.searchTitles(listOf("Paris SG", "PSG"), from, to)
            // A substring of the raw title: the folded "paris sg" does not find "Paris-SG".
            assertEquals(listOf("Live: Ligue 1 – PSG / OM"), found.map { it.title })
        }

    @Test
    fun `the FTS search finds a term that only the description has, in a past window`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope)
            val found = lookup.searchTitles(listOf("Marseille"), from, to)
            assertEquals(listOf("Ligue 1 Live"), found.map { it.title })
            assertEquals("Marseille at Lorient", found.single().description)
        }

    @Test
    fun `a source still being indexed is searched in titles and descriptions without FTS`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope, pendingSourceIds = { setOf(11L) })
            assertEquals(listOf("Ligue 1 Live"), lookup.searchTitles(listOf("Marseille"), from, to).map { it.title })
        }

    @Test
    fun `programmes on channels keep the ones that start in the window`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope)
            val found = lookup.programmesOnChannels(listOf("DAZN1.fr", "CANAL+FOOT.fr"), from, to)
            assertEquals(listOf("Paris FC / Paris-SG", "Live: Ligue 1 – PSG / OM", "Ligue 1 Live"), found.map { it.title })
        }

    @Test
    fun `no index means no programmes`() =
        runBlocking {
            val lookup = EpgGuideLookup(db.epgIndexDao(), scope, isIndexed = { false })
            assertEquals(emptyList<GuideProgramme>(), lookup.searchTitles(listOf("PSG"), from, to))
        }

    @Test
    fun `the FTS query quotes each folded term and joins them with OR`() {
        assertEquals(
            "\"paris saint germain\" OR \"psg\" OR \"barca\"",
            EpgGuideLookup.ftsQuery(listOf("Paris Saint-Germain", "PSG", "psg", "Barça")),
        )
    }
}
