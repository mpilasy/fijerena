package org.njarasoa.fijerena.core.player.model

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoRangeTest {
    private val dv = MimeTypes.VIDEO_DOLBY_VISION
    private val pq = C.COLOR_TRANSFER_ST2084
    private val hlg = C.COLOR_TRANSFER_HLG

    @Test
    fun `dolby vision profiles 4, 5, 7 and 8 read from the codecs string`() {
        assertEquals("Dolby Vision P4", videoRangeLabel(dv, "dvhe.04.09", null))
        assertEquals("Dolby Vision P5", videoRangeLabel(dv, "dvhe.05.06", null))
        assertEquals("Dolby Vision P7 (BL HDR10)", videoRangeLabel(dv, "dvhe.07.06", pq))
        assertEquals("Dolby Vision P8.1", videoRangeLabel(dv, "dvh1.08.06", pq))
        assertEquals("Dolby Vision P8.4", videoRangeLabel(dv, "dvh1.08.06", hlg))
        assertEquals("Dolby Vision P8.2", videoRangeLabel(dv, "dvh1.08.06", C.COLOR_TRANSFER_SDR))
        assertEquals("Dolby Vision P8", videoRangeLabel(dv, "dvh1.08.06", null))
    }

    @Test
    fun `a dolby vision stream on a plain hevc decoder still names its profile`() {
        assertEquals("Dolby Vision P5", videoRangeLabel(MimeTypes.VIDEO_H265, "dvhe.05.06", pq))
    }

    @Test
    fun `dolby vision mime without a profile`() {
        assertEquals("Dolby Vision", videoRangeLabel(dv, null, null))
    }

    @Test
    fun `hdr10, hlg and sdr come from the colour transfer`() {
        assertEquals("HDR10", videoRangeLabel(MimeTypes.VIDEO_H265, "hvc1.2.4.L150.B0", pq))
        assertEquals("HLG", videoRangeLabel(MimeTypes.VIDEO_H265, null, hlg))
        assertEquals("SDR", videoRangeLabel(MimeTypes.VIDEO_H264, "avc1.640028", C.COLOR_TRANSFER_SDR))
        assertEquals("SDR", videoRangeLabel(MimeTypes.VIDEO_H264, null, C.COLOR_TRANSFER_GAMMA_2_2))
    }

    @Test
    fun `missing values give null`() {
        assertNull(videoRangeLabel(null, null, null))
        assertNull(videoRangeLabel(MimeTypes.VIDEO_H264, "avc1.640028", null))
        assertNull(videoRangeLabel(MimeTypes.VIDEO_H264, null, androidx.media3.common.Format.NO_VALUE))
    }

    @Test
    fun `method of a jellyfin url`() {
        val base = "https://j.test/Videos/abc"
        assertEquals(StreamMethod(StreamMethod.Kind.DIRECT_PLAY), streamMethod("$base/stream.mkv?Static=true&api_key=k"))
        assertEquals(
            StreamMethod(StreamMethod.Kind.TRANSCODE, "VideoRangeTypeNotSupported, AudioCodecNotSupported"),
            streamMethod(
                "$base/master.m3u8?VideoCodec=h264&TranscodeReasons=VideoRangeTypeNotSupported,AudioCodecNotSupported&api_key=k",
            ),
        )
        assertEquals(
            StreamMethod(StreamMethod.Kind.DIRECT_STREAM, "ContainerNotSupported"),
            streamMethod("$base/master.m3u8?VideoCodec=hevc&TranscodeReasons=ContainerNotSupported&api_key=k"),
        )
        assertEquals(StreamMethod(StreamMethod.Kind.TRANSCODE), streamMethod("$base/master.m3u8?api_key=k"))
    }

    @Test
    fun `the method carries the bitrate limit the app sent for that url`() {
        val url = "https://j.test/Videos/limit/master.m3u8?TranscodeReasons=ContainerBitrateExceedsLimit&api_key=k"
        StreamBitrateLimits.record(url, 14_000_000)
        assertEquals(
            StreamMethod(StreamMethod.Kind.TRANSCODE, "ContainerBitrateExceedsLimit", 14_000_000),
            streamMethod(url),
        )
    }

    @Test
    fun `other streams have no method`() {
        assertNull(streamMethod("http://iptv.test/live/u/p/123.ts"))
        assertNull(streamMethod(""))
    }
}
