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
}
