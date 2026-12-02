package org.njarasoa.fijerena.core.player.device

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareCodecTest {
    @Test
    fun `codecs that Google and FFmpeg ship are software`() {
        listOf(
            "OMX.google.h264.decoder",
            "OMX.ffmpeg.hevc.decoder",
            "OMX.SEC.avc.sw.dec",
            "OMX.qcom.video.decoder.hevcswvdec",
            "c2.android.avc.decoder",
            "c2.google.av1.decoder",
            "some.vendor.decoder",
        ).forEach { assertTrue(it, isSoftwareCodecName(it)) }
    }

    @Test
    fun `vendor codecs are hardware`() {
        listOf(
            "OMX.qcom.video.decoder.avc",
            "OMX.qcom.video.decoder.hevc",
            "OMX.SEC.avc.dec",
            "OMX.MTK.VIDEO.DECODER.AVC",
            "c2.qti.avc.decoder",
            "OMX.Nvidia.h264.decode",
        ).forEach { assertFalse(it, isSoftwareCodecName(it)) }
    }
}
