package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarSubtitleTest {
    @Test
    fun `matches exact base name and language suffixes case-insensitively`() {
        val siblings =
            listOf(
                "Film.srt" to "content://sub/1",
                "film.en.srt" to "content://sub/2",
                "FILM.fr.forced.ass" to "content://sub/3",
                "Film.commentary.vtt" to "content://sub/4",
                "Film 2.srt" to "content://sub/5",
                "Film.txt" to "content://sub/6",
            )

        val matched = SidecarSubtitles.matchForVideo("Film.mkv", siblings)

        assertEquals(4, matched.size)
        val byUri = matched.associateBy { it.uri }

        assertEquals(MimeTypes.APPLICATION_SUBRIP, byUri["content://sub/1"]?.mimeType)
        assertNull(byUri["content://sub/1"]?.language)

        assertEquals(MimeTypes.APPLICATION_SUBRIP, byUri["content://sub/2"]?.mimeType)
        assertEquals("en", byUri["content://sub/2"]?.language)
        assertEquals("en", byUri["content://sub/2"]?.label)

        assertEquals(MimeTypes.TEXT_SSA, byUri["content://sub/3"]?.mimeType)
        assertEquals("fr", byUri["content://sub/3"]?.language)
        assertEquals("fr.forced", byUri["content://sub/3"]?.label)

        assertEquals(MimeTypes.TEXT_VTT, byUri["content://sub/4"]?.mimeType)
        assertNull(byUri["content://sub/4"]?.language)
        assertEquals("commentary", byUri["content://sub/4"]?.label)
    }

    @Test
    fun `encode and decode round-trip preserves subtitles and ignores malformed input`() {
        val list =
            listOf(
                SidecarSubtitle("content://sub/1", MimeTypes.APPLICATION_SUBRIP, "en", "en"),
                SidecarSubtitle("smb://1/dir/movie.ass", MimeTypes.TEXT_SSA, null, "movie.ass"),
            )

        val decoded = SidecarSubtitles.decode(SidecarSubtitles.encode(list))

        assertEquals(list, decoded)
        assertTrue(SidecarSubtitles.decode(null).isEmpty())
        assertTrue(SidecarSubtitles.decode("not json").isEmpty())
    }
}
