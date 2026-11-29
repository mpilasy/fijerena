package org.njarasoa.fijerena.core.network.channelindex

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.sports.guideChannel
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The channel index finds a guide channel's stream as [EpgChannelMatcher] does, level by level:
 * the guide id as written, in any case, the name as written, the normalized name, then a
 * normalized name that holds the other. Each level takes the first stream in list order.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuideChannelParityTest {
    private lateinit var catalogue: XtreamDatabase
    private lateinit var index: ChannelIndexDatabase
    private lateinit var streams: List<XtreamStreamEntity>

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        catalogue = Room.inMemoryDatabaseBuilder(context, XtreamDatabase::class.java).allowMainThreadQueries().build()
        index = ChannelIndexDatabase(context, name = null)
        streams =
            listOf(
                stream(10, "#### UK SPORTS ####", epg = "sep.uk"),
                stream(11, "UK: Sky Sports Main Event FHD", epg = "SkySportsMainEvent.uk"),
                stream(12, "UK: Sky Sports Main Event HD", epg = "skysportsmainevent.uk"),
                stream(13, "BBC One", epg = null),
                stream(14, "BBC One HD", epg = null),
                stream(15, "TNT Sports 1 ᴿᴬᵂ", epg = ""),
                stream(16, "ESPN", epg = "espn.us"),
                stream(17, "ESPN 2 [US]", epg = null),
                stream(18, "Eurosport 1", epg = "Eurosport1.de"),
                stream(19, "CANAL+ SPORT 360", epg = "canal.fr", excluded = true),
            )
        catalogue.streamDao().insertAll(streams)
        ChannelIndex.build(index, catalogue, P, "test")
    }

    @After
    fun tearDown() {
        index.close()
        catalogue.close()
    }

    @Test
    fun `every level finds the stream the in-memory matcher finds`() {
        val old = EpgChannelMatcher(streams, P)
        val asked =
            listOf(
                "sep.uk" to "Separator",
                "SkySportsMainEvent.uk" to "Sky Sports Main Event",
                "SKYSPORTSMAINEVENT.UK" to "Anything",
                "unknown.id" to "BBC One",
                "unknown.id" to "BBC ONE HD",
                "unknown.id" to "TNT Sports 1",
                "unknown.id" to "ESPN2",
                "unknown.id" to "Eurosport 1 Germany",
                "unknown.id" to "Euro",
                "unknown.id" to "Canal+ Sport 360",
                "canal.fr" to "Canal",
                "unknown.id" to "Nothing like it",
                "" to "",
            )
        for ((id, name) in asked) {
            val expected = old.match(id, name)?.streamId
            val found = guideChannel(index, P, id, name)?.streamId
            assertEquals("$id / $name", expected, found)
        }
    }

    @Test
    fun `another source's streams are never found`() {
        assertEquals(null, guideChannel(index, P + 1, "espn.us", "ESPN"))
    }

    private fun stream(
        id: Int,
        name: String,
        epg: String?,
        excluded: Boolean = false,
    ) = XtreamStreamEntity(
        streamId = id,
        providerId = P,
        type = XtreamStreamEntity.TYPE_LIVE,
        num = id,
        name = name,
        streamType = "live",
        epgChannelId = epg,
        categoryId = "c",
        excluded = excluded,
    )

    private companion object {
        const val P = 1L
    }
}
