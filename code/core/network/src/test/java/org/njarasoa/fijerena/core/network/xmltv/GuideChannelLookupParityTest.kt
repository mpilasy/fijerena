package org.njarasoa.fijerena.core.network.xmltv

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgChannelEntity
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgChannelStagingEntity
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDatabase
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * [GuideChannelLookup] (database lookups) gives the same item → guide channel map as the in-memory
 * maps it replaces ([OldGuideChannelMaps], the old `XmltvEpgService` code), on an in-memory guide
 * index: odd casing, duplicate names and ids across sources, short names, names to normalise,
 * names that normalise to nothing, channels without an id. Level 6 is checked both ways: one scan
 * per item, and one read for all items.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideChannelLookupParityTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: EpgIndexDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, EpgIndexDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun item(
        id: String,
        name: String,
        epgChannelId: String? = null,
    ) = MediaItem(
        id = id,
        name = name,
        mediaType = MediaType.LIVE_CHANNEL,
        categoryId = "1",
        providerData = epgChannelId?.let { mapOf("epgChannelId" to it) } ?: emptyMap(),
    )

    /** The rows the old maps were built from: the old query, in the order SQLite gives them. */
    private fun oldRows(sourceIds: List<Long>): List<EpgChannelEntity> =
        db.openHelper.readableDatabase
            .query("SELECT xmltv_id, display_name FROM epg_channel WHERE source_id IN (${sourceIds.joinToString(",")})")
            .use { c -> buildList { while (c.moveToNext()) add(EpgChannelEntity(c.getString(0), c.getString(1), channelRef = 0)) } }

    private fun newMatch(
        sourceIds: List<Long>,
        items: List<MediaItem>,
        perItemContainsMax: Int,
    ): Map<String, String> {
        val found = runBlocking { GuideChannelLookup.match(db.epgIndexDao(), sourceIds, items, perItemContainsMax) }
        val result = mutableMapOf<String, String>()
        items.forEachIndexed { i, item -> found[i]?.let { result[item.id] = it } }
        return result
    }

    private fun assertParity(
        sourceIds: List<Long>,
        items: List<MediaItem>,
    ): Map<String, String> {
        val old = OldGuideChannelMaps.build(oldRows(sourceIds)).matchItems(items)
        assertEquals("one scan per item", old, newMatch(sourceIds, items, perItemContainsMax = Int.MAX_VALUE))
        assertEquals("one read for all items", old, newMatch(sourceIds, items, perItemContainsMax = 0))
        return old
    }

    private fun insert(vararg channels: EpgChannelEntity) = runBlocking { db.epgIndexDao().insertChannels(channels.toList()) }

    private var nextRef = 1

    // A guide channel with a number of its own, as the import gives.
    private fun channel(
        xmltvId: String,
        displayName: String,
        sourceId: Long,
    ) = EpgChannelEntity(xmltvId, displayName, sourceId = sourceId, channelRef = nextRef++)

    private fun fixture() {
        // Source 2 first, so the row order and the source order differ.
        insert(
            channel("BBC1.uk", "BBC One", sourceId = 2),
            channel("bbc1.uk", "BBC One HD", sourceId = 2),
            channel("Sky.Sports.Main", "UK: Sky Sports Main Event FHD", sourceId = 2),
            channel("", "No Id Channel", sourceId = 2),
            channel("TF1.fr", "TF1", sourceId = 2),
            channel("arabic.1", "قناة الجزيرة", sourceId = 2),
        )
        insert(
            channel("BBC1.UK", "BBC One", sourceId = 1),
            channel("CNN.us", "CNN [US]", sourceId = 1),
            channel("cnn.int", "CNN International", sourceId = 1),
            channel("Eurosport1.fr", "Eurosport 1 ᴴᴰ", sourceId = 1),
            channel("Eurosport2.fr", "Eurosport 2", sourceId = 1),
            channel("France2.fr", "FR: France 2 HEVC", sourceId = 1),
            channel("abc", "ABC", sourceId = 1),
            channel("arabic.2", "قناة الجزيرة", sourceId = 1),
            channel("Ä.Kanal", "Ärger Kanal", sourceId = 1),
        )
        // Not a guide source of this provider.
        insert(channel("Other.Sports", "Sky Sports Main Event", sourceId = 9))
        // A source refreshed later: its rows get higher row ids than source 1's.
        runBlocking { db.epgIndexDao().deleteChannelsBySourceId(2) }
        insert(
            channel("BBC1.uk", "BBC One", sourceId = 2),
            channel("bbc1.uk", "BBC One HD", sourceId = 2),
            channel("Sky.Sports.Main", "UK: Sky Sports Main Event FHD", sourceId = 2),
            channel("", "No Id Channel", sourceId = 2),
            channel("TF1.fr", "TF1", sourceId = 2),
            channel("arabic.1", "قناة الجزيرة", sourceId = 2),
            channel("sport.news", "Sports News Network", sourceId = 2),
        )
    }

    private val fixtureItems =
        listOf(
            // 1: the id as written; 2: the id in another case.
            item("1", "anything", "BBC1.uk"),
            item("2", "anything", "bBc1.Uk"),
            item("3", "Some name", "ä.kanal"),
            // A blank id is no id: the name decides.
            item("4", "No Id Channel", " "),
            // 3: the name as written, on two sources.
            item("5", "BBC One"),
            item("6", "قناة الجزيرة"),
            // A name that normalises to nothing, with no exact name: no match.
            item("7", "قناة أخرى"),
            // 4: the normalised name.
            item("8", "US: CNN HD"),
            item("9", "Eurosport 1"),
            item("10", "France 2"),
            // 5: the normalised id.
            item("11", "Unknown", "TF-1"),
            // 6: the item holds a name, or a name holds the item.
            item("12", "Eurosport 2 Extra"),
            item("13", "Sky Sports Main"),
            item("14", "Sports News"),
            item("15", "CNN Intern"),
            // Below 4 characters: no contains match.
            item("16", "AB"),
            item("17", "ABC"),
            item("18", "Nothing Like It"),
            // The same id twice: the later match is kept.
            item("19", "TF1"),
            item("19", "Nothing Like It"),
            item("20", "Nothing Like It"),
            item("20", "TF1"),
        )

    @Test
    fun theFixtureMatchesAsTheMapsDid() {
        fixture()
        val result = assertParity(listOf(1L, 2L), fixtureItems)

        // The fixture reaches the levels and the tie-breaks it is for.
        assertEquals("BBC1.uk", result["1"])
        assertEquals("bbc1.uk", result["2"])
        assertEquals("Ä.Kanal", result["3"])
        assertEquals("", result["4"])
        assertEquals("BBC1.uk", result["5"])
        assertEquals("arabic.1", result["6"])
        assertEquals(null, result["7"])
        assertEquals("CNN.us", result["8"])
        assertEquals("Eurosport1.fr", result["9"])
        assertEquals("France2.fr", result["10"])
        assertEquals("TF1.fr", result["11"])
        assertEquals("Eurosport2.fr", result["12"])
        assertEquals("Sky.Sports.Main", result["13"])
        assertEquals("sport.news", result["14"])
        assertEquals("cnn.int", result["15"])
        assertEquals(null, result["16"])
        assertEquals("abc", result["17"])
        assertEquals("TF1.fr", result["19"])
        assertEquals("TF1.fr", result["20"])
    }

    @Test
    fun theSourceOrderOfTheCallDoesNotChangeTheMatch() {
        fixture()
        assertEquals(assertParity(listOf(1L, 2L), fixtureItems), assertParity(listOf(2L, 1L), fixtureItems))
    }

    @Test
    fun oneSourceOnly() {
        fixture()
        assertParity(listOf(1L), fixtureItems)
        assertParity(listOf(2L), fixtureItems)
    }

    @Test
    fun randomGuidesMatchAsTheMapsDid() {
        val words =
            listOf("BBC", "bbc", "One", "Sky", "Sports", "Sport", "News", "CNN", "TV", "HD", "FHD", "UK:", "[US]", "1", "2", "+", "ᴴᴰ", "Ä")
        val random = Random(20261129)

        fun name() = List(random.nextInt(1, 4)) { words.random(random) }.joinToString(" ")

        fun id() = if (random.nextInt(8) == 0) "" else List(random.nextInt(1, 3)) { words.random(random) }.joinToString(".")
        repeat(5) { round ->
            db.clearAllTables()
            for (source in listOf(3L, 1L, 2L, 1L)) {
                val channels = List(60) { channel(id(), name(), sourceId = source) }
                runBlocking { db.epgIndexDao().insertChannelsIgnore(channels) }
                if (random.nextBoolean()) runBlocking { db.epgIndexDao().deleteChannelsBySourceId(3L - source) }
            }
            val items = List(80) { i -> item("$round-${i % 70}", name(), id().takeIf { random.nextBoolean() }) }
            assertParity(listOf(1L, 2L), items)
            assertParity(listOf(2L, 3L), items)
        }
    }

    @Test
    fun realNamesMatchByTheContainsRule() {
        insert(
            channel("ESPN.us", "US: ESPN HD", sourceId = 1),
            channel("prime.hu", "ONE: PRIME ᴿᴬᵂ", sourceId = 1),
            channel("SkySports10.uk", "UK: Sky Sports 10 HD", sourceId = 1),
            channel("CRTV.cm", "FR: CRTV NEWS HD", sourceId = 1),
            channel("Skai.gr", "GR: ΣΚΑΪ HD", sourceId = 1),
        )
        val items =
            listOf(
                item("1", "ENDED | THE GOLICS | Mon 30 Nov 10:00 EST (US) | 8K EXCLUSIVE | US: ESPN+ PPV 1"),
                item("2", "PRIME: ABC BALTIMORE NEWS (WMAR) ᴿᴬᵂ"),
                item("3", "Sky Sports 1"),
                item("4", "CAM: CRTV"),
                item("5", "ΣΚΑΪ"),
            )
        assertEquals(mapOf("4" to "CRTV.cm", "5" to "Skai.gr"), assertParity(listOf(1L), items))
    }

    @Test
    fun theSwapKeepsTheMatchKeys() {
        runBlocking {
            val dao = db.epgIndexDao()
            dao.insertChannelsStagingIgnore(listOf(EpgChannelStagingEntity("CNN.us", "US: CNN HD", sourceId = 1, channelRef = 1)))
            dao.executeSwap(listOf(1L), textBoundary = 0)
        }
        assertEquals(mapOf("1" to "CNN.us", "2" to "CNN.us"), assertParity(listOf(1L), listOf(item("1", "CNN"), item("2", "x", "cnn.US"))))
    }
}

/** The old in-memory maps of `XmltvEpgService` (before the guide channel lookups), for the parity check. */
private class OldGuideChannelMaps(
    val byId: Map<String, String>,
    val byIdLower: Map<String, String>,
    val byName: Map<String, String>,
    val byNormalized: Map<String, String>,
    val normalizedNames: Array<String>,
    val normalizedIds: Array<String>,
) {
    companion object {
        fun build(allXmltvChannels: List<EpgChannelEntity>): OldGuideChannelMaps {
            val byId = mutableMapOf<String, String>()
            val byIdLower = mutableMapOf<String, String>()
            val byName = mutableMapOf<String, String>()
            val byNormalized = mutableMapOf<String, String>()
            val normalizedNamesList = ArrayList<String>(allXmltvChannels.size)
            val normalizedIdsList = ArrayList<String>(allXmltvChannels.size)
            for (ch in allXmltvChannels) {
                if (ch.xmltvId.isNotBlank()) {
                    byId[ch.xmltvId] = ch.xmltvId
                    byIdLower[ch.xmltvId.lowercase()] = ch.xmltvId
                }
                byName[ch.displayName] = ch.xmltvId
                val norm = ChannelNameNormalizer.normalize(ch.displayName)
                if (norm.isNotEmpty()) {
                    byNormalized[norm] = ch.xmltvId
                    if (norm.length >= 4) {
                        normalizedNamesList.add(norm)
                        normalizedIdsList.add(ch.xmltvId)
                    }
                }
            }
            return OldGuideChannelMaps(
                byId,
                byIdLower,
                byName,
                byNormalized,
                normalizedNamesList.toTypedArray(),
                normalizedIdsList.toTypedArray(),
            )
        }
    }

    fun matchItems(items: List<MediaItem>): Map<String, String> {
        val matchedIds = mutableMapOf<String, String>()
        for (item in items) {
            val matched = matchChannel(item)
            if (matched != null) matchedIds[item.id] = matched
        }
        return matchedIds
    }

    private fun matchChannel(item: MediaItem): String? {
        val epgChannelId = item.providerData["epgChannelId"]?.takeIf { it.isNotBlank() }
        if (epgChannelId != null) byId[epgChannelId]?.let { return it }
        if (epgChannelId != null) byIdLower[epgChannelId.lowercase()]?.let { return it }
        byName[item.name]?.let { return it }
        val normalizedItemName = ChannelNameNormalizer.normalize(item.name)
        if (normalizedItemName.isEmpty()) return null
        byNormalized[normalizedItemName]?.let { return it }
        if (epgChannelId != null) {
            val normalizedEpgId = ChannelNameNormalizer.normalize(epgChannelId)
            if (normalizedEpgId.isNotEmpty()) byNormalized[normalizedEpgId]?.let { return it }
        }
        // Level 6 with the contains rule of the guide data plan, Phase 3 (the old maps had a plain
        // contains): the parity is for the lookups, not for that rule.
        if (normalizedItemName.length >= 4) {
            for (i in normalizedNames.indices) {
                if (ChannelNameNormalizer.holds(normalizedItemName, normalizedNames[i])) return normalizedIds[i]
            }
        }
        return null
    }
}
