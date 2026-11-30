package org.njarasoa.fijerena.core.network.xmltv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity

class EpgChannelMatcherTest {
    private fun createStream(
        id: Int,
        name: String,
        epgId: String? = null,
    ): XtreamStreamEntity =
        XtreamStreamEntity(
            streamId = id,
            name = name,
            categoryId = "1",
            providerId = 1L,
            epgChannelId = epgId,
            streamType = "live",
            streamIcon = "",
            num = id,
            added = "0",
            type = XtreamStreamEntity.TYPE_LIVE,
        )

    @Test
    fun `match by exact epgChannelId`() {
        val streams = listOf(createStream(1, "Channel 1", "epg_1"))
        val matcher = EpgChannelMatcher(streams)

        val match = matcher.match("epg_1", "Unknown Name")
        assertNotNull(match)
        assertEquals(1, match?.streamId)
    }

    @Test
    fun `match by exact stream name`() {
        val streams = listOf(createStream(1, "Channel 1"))
        val matcher = EpgChannelMatcher(streams)

        val match = matcher.match("epg_unknown", "Channel 1")
        assertNotNull(match)
        assertEquals(1, match?.streamId)
    }

    @Test
    fun `match by normalized name`() {
        val streams = listOf(createStream(1, "UK: Channel 1 HD"))
        val matcher = EpgChannelMatcher(streams)

        // ChannelNameNormalizer removes UK: and HD and spaces => "channel1"
        val match = matcher.match("epg_unknown", "channel 1")
        assertNotNull(match)
        assertEquals(1, match?.streamId)
    }

    @Test
    fun `match by contains`() {
        val streams = listOf(createStream(1, "Sports Network Extra"))
        val matcher = EpgChannelMatcher(streams)

        // Normalized stream: "sportsnetworkextra"
        // Normalized query: "sportsnetwork"
        val match = matcher.match("epg_unknown", "Sports Network")
        assertNotNull(match)
        assertEquals(1, match?.streamId)

        // Reverse contains
        // Normalized query: "sportsnetworkextrahd"
        val match2 = matcher.match("epg_unknown", "Sports Network Extra HD")
        assertNotNull(match2)
        assertEquals(1, match2?.streamId)
    }

    @Test
    fun `does not match by contains if length less than 4`() {
        val streams = listOf(createStream(1, "ABC"))
        val matcher = EpgChannelMatcher(streams)

        val match = matcher.match("epg_unknown", "ABC Extra")
        assertNull(match)
    }

    @Test
    fun `a Greek or Cyrillic name matches`() {
        val matcher = EpgChannelMatcher(listOf(createStream(1, "GR: ΣΚΑΪ HD"), createStream(2, "RU: Первый канал")))

        assertEquals(1, matcher.match("unknown.id", "ΣΚΑΪ")?.streamId)
        assertEquals(2, matcher.match("unknown.id", "Первый канал HD")?.streamId)
    }

    @Test
    fun `contains needs the same digits`() {
        val matcher = EpgChannelMatcher(listOf(createStream(10, "UK: Sky Sports 10 HD"), createStream(1, "UK: Sky Sports 1 Extra")))

        // "skysports1" is in "skysports10", but the numbers differ: the stream with 1 is found.
        assertEquals(1, matcher.match("unknown.id", "Sky Sports 1")?.streamId)
        assertNull(EpgChannelMatcher(listOf(createStream(10, "UK: Sky Sports 10 HD"))).match("unknown.id", "Sky Sports 1"))
    }

    @Test
    fun `a short guide name is not matched in a long channel name`() {
        // Real names: "TR| A SPOR" ("traspor") is in "GR| NOVA EXTRA SPORTS 1" ("grnovaextrasports1").
        val matcher = EpgChannelMatcher(listOf(createStream(1, "GR| NOVA EXTRA SPORTS 1 HD")))

        assertNull(matcher.match("ASpor.tr", "TR| A SPOR 4K"))
    }

    @Test
    fun `a short African channel name in a longer guide name still matches`() {
        // Real names: the guide channel CRTV.cm is "FR: CRTV NEWS HD", the channel "CAM: CRTV".
        val matcher = EpgChannelMatcher(listOf(createStream(1, "CAM: CRTV")))

        assertEquals(1, matcher.match("CRTV.cm", "FR: CRTV NEWS HD")?.streamId)
    }

    @Test
    fun `a separator row never matches by name`() {
        val streams =
            listOf(
                createStream(1, "#### ΑΘΛΗΤΙΚΑ/SPORTS ⱽᴵᴾ ####"),
                createStream(2, "NOW: SKY SPORTS RACING ᴿᴬᵂ", "skysportsracing.uk"),
            )
        val matcher = EpgChannelMatcher(streams)

        // By guide id: the channel.
        assertEquals(2, matcher.match("skysportsracing.uk", "NOW: SKY SPORTS RACING ᴿᴬᵂ")?.streamId)
        // By name: the real channel, never the separator, whose normalized name "sports" is
        // contained in "skysportsracing" and equals "Sports".
        assertEquals(2, matcher.match("unknown.id", "UK: SKY SPORTS RACING SD")?.streamId)

        // With the channel left out (a hidden category, before the cache held every stream), nothing.
        val separatorOnly = EpgChannelMatcher(listOf(createStream(1, "#### ΑΘΛΗΤΙΚΑ/SPORTS ⱽᴵᴾ ####")))
        assertNull(separatorOnly.match("skysportsracing.uk", "NOW: SKY SPORTS RACING ᴿᴬᵂ"))
        assertNull(separatorOnly.match("unknown.id", "Sports"))
    }
}
