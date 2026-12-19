package org.njarasoa.fijerena.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.MediaMetadata

/** Autoplay next episode: when the "Up next" card shows, and what an episode's end does. */
class UpNextTest {
    private val next = EpisodeItem(id = "ep-2", episodeNumber = 2, title = "The Return", seasonNumber = 1)

    private val longEpisode = 47 * 60_000L // 12% = 5 min 38.4 s, capped at 4 min
    private val midEpisode = 22 * 60_000L // lead 12% = 2 min 38.4 s
    private val shortEpisode = 5 * 60_000L // lead 90 s

    private fun shows(
        positionMs: Long,
        durationMs: Long = longEpisode,
        autoplay: Boolean = true,
        xtream: Boolean = true,
        nextEpisode: EpisodeItem? = next,
        dismissed: Boolean = false,
        outroStartMs: Long? = null,
    ) = showUpNext(autoplay, xtream, nextEpisode, positionMs, durationMs, dismissed, outroStartMs)

    @Test
    fun `lead is 12 percent, at least 90 s and at most 4 min, none for an unknown length`() {
        assertEquals(240_000L, upNextLeadMs(longEpisode))
        assertEquals(158_400L, upNextLeadMs(midEpisode))
        assertEquals(90_000L, upNextLeadMs(shortEpisode))
        assertEquals(0L, upNextLeadMs(0L))
        assertEquals(0L, upNextLeadMs(-1L))
    }

    @Test
    fun `no credits start - the lead and the card are the same as without the argument`() {
        for (duration in listOf(longEpisode, midEpisode, shortEpisode, 0L, -1L)) {
            assertEquals(upNextLeadMs(duration), upNextLeadMs(duration, null))
            for (left in listOf(0L, 1L, 89_999L, 90_000L, 158_400L, 158_401L, 240_000L, 240_001L, 600_000L)) {
                val position = duration - left
                assertEquals(
                    showUpNext(true, true, next, position, duration, false),
                    showUpNext(true, true, next, position, duration, false, null),
                )
            }
        }
    }

    @Test
    fun `credits start - the lead is what is left from there, at most 4 min, never negative`() {
        assertEquals(60_000L, upNextLeadMs(longEpisode, longEpisode - 60_000L))
        assertEquals(240_000L, upNextLeadMs(longEpisode, longEpisode - 240_000L))
        assertEquals(240_000L, upNextLeadMs(longEpisode, longEpisode - 900_000L))
        assertEquals(0L, upNextLeadMs(longEpisode, longEpisode))
        assertEquals(0L, upNextLeadMs(longEpisode, longEpisode + 5_000L))
        assertEquals(0L, upNextLeadMs(0L, 1_000L))
    }

    @Test
    fun `credits start - the card appears at the start of the credits, not before`() {
        val credits = longEpisode - 100_000L
        assertFalse(shows(credits - 1L, outroStartMs = credits))
        assertTrue(shows(credits, outroStartMs = credits))
        assertTrue(shows(longEpisode - 5_000L, outroStartMs = credits))
        // The time rule alone would have shown it 140 s earlier.
        assertTrue(shows(longEpisode - 240_000L))
        assertFalse(shows(longEpisode - 240_000L, outroStartMs = credits))
    }

    @Test
    fun `credits start - long credits still show the card at most 4 min before the end`() {
        val credits = longEpisode - 900_000L
        assertFalse(shows(longEpisode - 240_001L, outroStartMs = credits))
        assertTrue(shows(longEpisode - 240_000L, outroStartMs = credits))
    }

    @Test
    fun `credits start - the other rules still apply`() {
        val credits = longEpisode - 100_000L
        val inCredits = longEpisode - 50_000L
        assertFalse(shows(inCredits, autoplay = false, outroStartMs = credits))
        assertFalse(shows(inCredits, nextEpisode = null, outroStartMs = credits))
        assertFalse(shows(inCredits, xtream = false, outroStartMs = credits))
        assertFalse(shows(inCredits, dismissed = true, outroStartMs = credits))
        assertFalse(shows(positionMs = 0L, durationMs = 0L, outroStartMs = 0L))
    }

    @Test
    fun `long episode - shows in the last 4 min, not before`() {
        assertFalse(shows(longEpisode - 240_001L))
        assertTrue(shows(longEpisode - 240_000L))
        assertTrue(shows(longEpisode - 5_000L))
    }

    @Test
    fun `mid-length episode - shows in the last 12 percent, not before`() {
        assertFalse(shows(midEpisode - 158_401L, midEpisode))
        assertTrue(shows(midEpisode - 158_400L, midEpisode))
    }

    @Test
    fun `short episode - shows in the last 90 s, not before`() {
        assertFalse(shows(shortEpisode - 90_001L, shortEpisode))
        assertTrue(shows(shortEpisode - 90_000L, shortEpisode))
    }

    @Test
    fun `unknown duration - never shows early`() {
        assertFalse(shows(positionMs = 0L, durationMs = 0L))
        assertFalse(shows(positionMs = 10_000L, durationMs = 0L))
    }

    @Test
    fun `cancelled - hidden for that episode`() {
        assertFalse(shows(longEpisode - 5_000L, dismissed = true))
    }

    @Test
    fun `setting off, no next episode, or a provider without autoplay - never shows`() {
        assertFalse(shows(longEpisode - 5_000L, autoplay = false))
        assertFalse(shows(longEpisode - 5_000L, nextEpisode = null))
        assertFalse(shows(longEpisode - 5_000L, xtream = false))
    }

    @Test
    fun `end of episode - plays the next one only with the setting on, an Xtream provider and no cancel`() {
        assertEquals(
            next,
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = true,
                nextEpisode = next,
                dismissed = false,
                unansweredInARow = 0,
            ),
        )
        assertNull(
            upNextOnEnd(
                autoplayEnabled = false,
                providerSupportsAutoplay = true,
                nextEpisode = next,
                dismissed = false,
                unansweredInARow = 0,
            ),
        )
        assertNull(
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = false,
                nextEpisode = next,
                dismissed = false,
                unansweredInARow = 0,
            ),
        )
        assertNull(
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = true,
                nextEpisode = null,
                dismissed = false,
                unansweredInARow = 0,
            ),
        )
        assertNull(
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = true,
                nextEpisode = next,
                dismissed = true,
                unansweredInARow = 0,
            ),
        )
    }

    @Test
    fun `end of episode - stops after 4 episodes in a row with no answer`() {
        assertEquals(
            next,
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = true,
                nextEpisode = next,
                dismissed = false,
                unansweredInARow = 3,
            ),
        )
        assertNull(
            upNextOnEnd(
                autoplayEnabled = true,
                providerSupportsAutoplay = true,
                nextEpisode = next,
                dismissed = false,
                unansweredInARow = 4,
            ),
        )
    }

    @Test
    fun `countdown is the playback time left, rounded up`() {
        assertEquals(90, upNextSecondsLeft(longEpisode - 90_000L, longEpisode))
        assertEquals(1, upNextSecondsLeft(longEpisode - 1L, longEpisode))
        assertEquals(0, upNextSecondsLeft(longEpisode, longEpisode))
    }

    @Test
    fun `the countdown reads as minutes and seconds`() {
        assertEquals("5:38", upNextCountdown(338))
        assertEquals("1:00", upNextCountdown(60))
        assertEquals("0:09", upNextCountdown(9))
        assertEquals("0:00", upNextCountdown(0))
    }

    @Test
    fun `the card names season and episode`() {
        assertEquals("S1:E2", upNextCode(next))
        assertEquals("E2", upNextCode(next.copy(seasonNumber = null)))
    }

    @Test
    fun `details panel - the episode's own title and synopsis, null when missing`() {
        assertEquals("The Pilot", upNextTitle(next.copy(title = "EN - Some Show - S01E02 - The Pilot")))
        assertNull(upNextTitle(next.copy(title = "EN - Some Show - S01E02")))
        assertNull(upNextPlot(next))
        assertNull(upNextPlot(next.copy(metadata = MediaMetadata(plot = "  "))))
        assertEquals("A plot.", upNextPlot(next.copy(metadata = MediaMetadata(plot = " A plot. "))))
    }
}
