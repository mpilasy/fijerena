package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarSubtitleTest {
    private fun match(
        video: String,
        vararg siblings: String,
    ) = SidecarSubtitles.matchForVideo(video, siblings.map { it to "content://$it" })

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

        assertEquals(3, matched.size)
        val byUri = matched.associateBy { it.uri }

        assertEquals(MimeTypes.APPLICATION_SUBRIP, byUri["content://sub/1"]?.mimeType)
        assertNull(byUri["content://sub/1"]?.language)
        assertNull(byUri["content://sub/1"]?.label)

        assertEquals(MimeTypes.APPLICATION_SUBRIP, byUri["content://sub/2"]?.mimeType)
        assertEquals("en", byUri["content://sub/2"]?.language)
        assertEquals("en", byUri["content://sub/2"]?.label)

        assertEquals(MimeTypes.TEXT_SSA, byUri["content://sub/3"]?.mimeType)
        assertEquals("fr", byUri["content://sub/3"]?.language)
        assertEquals("fr.forced", byUri["content://sub/3"]?.label)
    }

    @Test
    fun `a subtitle of a sibling video with a longer name is not attached`() {
        val siblings = arrayOf("Movie.srt", "Movie.Part2.srt", "Movie.en.srt")

        assertEquals(listOf("content://Movie.en.srt", "content://Movie.srt"), match("Movie.mkv", *siblings).map { it.uri }.sorted())
        assertEquals(listOf("content://Movie.Part2.srt"), match("Movie.Part2.mkv", *siblings).map { it.uri })
    }

    @Test
    fun `words that are not language codes or known flags do not match`() {
        assertTrue(match("Dune.mkv", "Dune.Part.Two.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film.mkv.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film.commentary.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film.en.commentary.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film2.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film..srt").isEmpty())
    }

    @Test
    fun `flags match and are not taken as a language`() {
        val sdh = match("Film.mkv", "Film.sdh.srt").single()
        assertNull(sdh.language)
        assertEquals("sdh", sdh.label)

        val hi = match("Film.mkv", "Film.hi.srt").single()
        assertNull(hi.language)

        val full = match("Film.mkv", "Film.en.sdh.forced.srt").single()
        assertEquals("en", full.language)
        assertEquals("en.sdh.forced", full.label)
    }

    @Test
    fun `reads two-letter, three-letter and region language codes`() {
        assertEquals("en-US", match("Film.mkv", "Film.en-US.srt").single().language)
        assertEquals("pt-BR", match("Film.mkv", "Film.pt_BR.srt").single().language)
        assertEquals("fr", match("Film.mkv", "Film.fra.srt").single().language)
        assertEquals("fr", match("Film.mkv", "Film.fre.srt").single().language)
        assertEquals("en", match("Film.mkv", "Film.EN.srt").single().language)
        assertTrue(match("Film.mkv", "Film.xx.srt").isEmpty())
        assertTrue(match("Film.mkv", "Film.en-USA.srt").isEmpty())
    }

    @Test
    fun `subtitle extension is case-insensitive`() {
        val matched = match("Film.mkv", "Film.SRT", "Film.en.Ass", "Film.fr.VTT")

        assertEquals(
            listOf(MimeTypes.APPLICATION_SUBRIP, MimeTypes.TEXT_SSA, MimeTypes.TEXT_VTT).sorted(),
            matched.map { it.mimeType }.sorted(),
        )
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
