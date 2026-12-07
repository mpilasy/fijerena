package org.njarasoa.fijerena.core.network.jellyfin

import org.junit.Assert.assertEquals
import org.junit.Test

/** The saved subtitle choice, a place in the item's subtitle list, becomes Jellyfin's stream index. */
class JellyfinSubtitleChoiceTest {
    private fun stream(
        index: Int,
        type: String = "Subtitle",
    ) = JellyfinMediaStream(index = index, type = type)

    private val streams = listOf(stream(6), stream(7), stream(10))

    @Test
    fun `a saved place maps to the stream index at that place`() {
        assertEquals(6, jellyfinSubtitleStreamIndex(streams, 0))
        assertEquals(10, jellyfinSubtitleStreamIndex(streams, 2))
    }

    @Test
    fun `nothing saved, off, or a place the item lacks asks for no subtitle`() {
        assertEquals(NO_SUBTITLE, jellyfinSubtitleStreamIndex(streams, null))
        assertEquals(NO_SUBTITLE, jellyfinSubtitleStreamIndex(streams, -1))
        assertEquals(NO_SUBTITLE, jellyfinSubtitleStreamIndex(streams, 3))
        assertEquals(NO_SUBTITLE, jellyfinSubtitleStreamIndex(null, 0))
    }

    @Test
    fun `the subtitle list holds only subtitle streams, in stream order`() {
        val item =
            JellyfinItem(
                id = "a",
                name = "A",
                type = "Movie",
                mediaSources =
                    listOf(
                        JellyfinMediaSource(id = "s", mediaStreams = listOf(stream(9), stream(0, "Video"), stream(3), stream(1, "Audio"))),
                    ),
            )
        assertEquals(listOf(3, 9), item.firstSubtitleStreams().map { it.index })
    }

    @Test
    fun `a stream with no title is named by its language, else its place`() {
        assertEquals("fra", JellyfinMediaStream(type = "Subtitle", language = "fra").toServerSubtitle(0).label)
        assertEquals("English - PGS", JellyfinMediaStream(type = "Subtitle", displayTitle = "English - PGS").toServerSubtitle(0).label)
        assertEquals("3", JellyfinMediaStream(type = "Subtitle").toServerSubtitle(2).label)
    }
}

class MediaSourceIdTest {
    @Test
    fun `a media source id is lower case without dashes`() {
        assertEquals("1a2b3c4d00000000000000000000abcd", mediaSourceIdOf("1A2B3C4D-0000-0000-0000-00000000ABCD"))
    }
}
