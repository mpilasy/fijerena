package org.njarasoa.fijerena.core.player.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleStatTest {
    private fun track(
        label: String,
        selected: Boolean,
    ) = SubtitleTrackInfo(
        groupIndex = 0,
        trackIndex = 0,
        language = "en",
        label = label,
        mimeType = "application/x-subrip",
        isSelected = selected,
    )

    private val server = listOf(ServerSubtitle("English - SUBRIP"), ServerSubtitle("French - PGS"))

    @Test
    fun `the track the player shows wins`() {
        assertEquals("English · SRT", subtitleStat(listOf(track("English", true)), server, 1, "Off", "N/A"))
    }

    @Test
    fun `a burned in server choice shows when the player has no track`() {
        assertEquals("French - PGS", subtitleStat(emptyList(), server, 1, "Off", "N/A"))
    }

    @Test
    fun `off when tracks exist and none is chosen`() {
        assertEquals("Off", subtitleStat(listOf(track("English", false)), emptyList(), -1, "Off", "N/A"))
        assertEquals("Off", subtitleStat(emptyList(), server, -1, "Off", "N/A"))
    }

    @Test
    fun `unknown when nothing lists a subtitle`() {
        assertEquals("N/A", subtitleStat(emptyList(), emptyList(), -1, "Off", "N/A"))
    }

    @Test
    fun `a label that names the format is not given it twice`() {
        assertEquals("English SRT", subtitleStat(listOf(track("English SRT", true)), emptyList(), -1, "Off", "N/A"))
    }

    @Test
    fun `a track with no known format shows its label alone`() {
        val unknown = track("English", true).copy(mimeType = "unknown")
        assertEquals("English", subtitleStat(listOf(unknown), emptyList(), -1, "Off", "N/A"))
    }

    @Test
    fun `details of the selected track, with its flags`() {
        val forcedSdh =
            track("English", true).copy(
                languageCode = "en",
                selectionFlags = androidx.media3.common.C.SELECTION_FLAG_FORCED,
                roleFlags = androidx.media3.common.C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND,
            )
        assertEquals(
            SubtitleStatInfo("English", "en", "SRT · application/x-subrip", listOf(SubtitleFlag.Forced, SubtitleFlag.Sdh)),
            subtitleStatInfo(listOf(forcedSdh), emptyList(), -1),
        )
    }

    @Test
    fun `details of a server subtitle have no flags, and none when subtitles are off`() {
        val french = listOf(ServerSubtitle("French - PGS", "fre", "pgssub"))
        assertEquals(SubtitleStatInfo("French - PGS", "fre", "pgssub", null), subtitleStatInfo(emptyList(), french, 0))
        assertEquals(null, subtitleStatInfo(listOf(track("English", false)), french, -1))
    }
}
