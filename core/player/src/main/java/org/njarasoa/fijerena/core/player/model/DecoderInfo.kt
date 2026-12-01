package org.njarasoa.fijerena.core.player.model

import android.media.MediaCodecList
import org.njarasoa.fijerena.core.player.device.isHardwareCodec
import java.util.concurrent.ConcurrentHashMap

/**
 * A decoder the player opened, for Stats for Nerds: its name ("c2.android.avc.decoder") and
 * whether it is hardware, as Android lists it; null when Android does not list it (a decoder of
 * the app's own, such as an FFmpeg one).
 */
data class DecoderInfo(
    val name: String,
    val hardware: Boolean?,
) {
    companion object {
        // Android's list does not change while the app runs: read each name once.
        private val hardwareByName = ConcurrentHashMap<String, Boolean>()

        fun of(name: String): DecoderInfo = DecoderInfo(name, hardware(name))

        private fun hardware(name: String): Boolean? {
            hardwareByName[name]?.let { return it }
            val info =
                try {
                    MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { !it.isEncoder && it.name == name }
                } catch (e: RuntimeException) {
                    null
                } ?: return null
            return info.isHardwareCodec().also { hardwareByName[name] = it }
        }
    }
}

/**
 * "name · hardware", "name · software", or the name alone when that is not known. A long name
 * wraps after a dot, not inside a word ("c2.goldfish.h264.d / ecoder"): a zero-width space follows
 * each dot.
 */
fun decoderLabel(
    decoder: DecoderInfo,
    hardwareFormat: String,
    softwareFormat: String,
): String {
    val name = decoder.name.replace(".", ".\u200B")
    return when (decoder.hardware) {
        true -> hardwareFormat.format(name)
        false -> softwareFormat.format(name)
        null -> name
    }
}
