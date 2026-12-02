package org.njarasoa.fijerena.core.player.device

import android.media.MediaCodecInfo
import android.os.Build
import java.util.Locale

/**
 * True when the codec runs on the device's hardware. Android 10 and later tell; Android 9 does not
 * (`MediaCodecInfo.isHardwareAccelerated` is API 29), so there the name decides, as Media3's
 * `MediaCodecUtil` does: the codecs that Google and FFmpeg ship are software.
 */
fun MediaCodecInfo.isHardwareCodec(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isHardwareAccelerated else !isSoftwareCodecName(name)

/** True for an alias of another codec. Aliases came with Android 10: before, there are none. */
fun MediaCodecInfo.isCodecAlias(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isAlias

/** The Android 9 rule of [isHardwareCodec], by name only. */
internal fun isSoftwareCodecName(name: String): Boolean {
    val lower = name.lowercase(Locale.ROOT)
    return lower.startsWith("omx.google.") ||
        lower.startsWith("omx.ffmpeg.") ||
        (lower.startsWith("omx.sec.") && lower.contains(".sw.")) ||
        lower == "omx.qcom.video.decoder.hevcswvdec" ||
        lower.startsWith("c2.android.") ||
        lower.startsWith("c2.google.") ||
        (!lower.startsWith("omx.") && !lower.startsWith("c2."))
}
