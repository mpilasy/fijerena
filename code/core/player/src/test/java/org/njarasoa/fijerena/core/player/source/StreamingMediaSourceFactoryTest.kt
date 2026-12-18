package org.njarasoa.fijerena.core.player.source

import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.model.SidecarSubtitle
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sidecar subtitle files reach Media3 as the media item's subtitle configurations. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StreamingMediaSourceFactoryTest {
    private val factory = StreamingMediaSourceFactory(ApplicationProvider.getApplicationContext())

    @Test
    fun `sidecar subtitles become subtitle configurations with uri, type, language and label`() {
        val metadata =
            PlayerMetadata(
                title = "Film",
                streamUrl = "https://example.com/film.mp4",
                sidecarSubtitles =
                    listOf(
                        SidecarSubtitle("content://sub/1", MimeTypes.APPLICATION_SUBRIP, "en", "en"),
                        SidecarSubtitle("smb://1/dir/film.fr.forced.ass", MimeTypes.TEXT_SSA, "fr", "fr.forced"),
                        SidecarSubtitle("content://sub/3", MimeTypes.TEXT_VTT),
                    ),
            )

        val source = factory.createMediaSource(metadata.streamUrl, metadata = metadata)

        val configs = source.mediaItem.localConfiguration!!.subtitleConfigurations
        assertEquals(3, configs.size)
        assertEquals("content://sub/1", configs[0].uri.toString())
        assertEquals(MimeTypes.APPLICATION_SUBRIP, configs[0].mimeType)
        assertEquals("en", configs[0].language)
        assertEquals("en", configs[0].label)
        assertEquals("smb://1/dir/film.fr.forced.ass", configs[1].uri.toString())
        assertEquals(MimeTypes.TEXT_SSA, configs[1].mimeType)
        assertEquals("fr", configs[1].language)
        assertEquals("fr.forced", configs[1].label)
        assertEquals(MimeTypes.TEXT_VTT, configs[2].mimeType)
        assertNull(configs[2].language)
        assertNull(configs[2].label)
    }

    @Test
    fun `no sidecar subtitles gives no subtitle configurations`() {
        val metadata = PlayerMetadata(title = "Film", streamUrl = "https://example.com/film.mp4")

        val source = factory.createMediaSource(metadata.streamUrl, metadata = metadata)

        assertTrue(
            source.mediaItem.localConfiguration!!
                .subtitleConfigurations
                .isEmpty(),
        )
    }
}
