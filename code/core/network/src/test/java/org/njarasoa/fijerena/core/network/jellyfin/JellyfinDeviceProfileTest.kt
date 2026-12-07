package org.njarasoa.fijerena.core.network.jellyfin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.player.device.DeviceCapabilities

/** The Jellyfin device profile offers only what the device decodes, so the server transcodes the rest. */
class JellyfinDeviceProfileTest {
    private val api = JellyfinApiService("https://j.test", "device")

    private fun directPlayVideoCodecs(profile: JsonObject): String =
        profile["DirectPlayProfiles"]!!
            .jsonArray
            .map { it.jsonObject }
            .first { it["Container"]!!.jsonPrimitive.content == "mkv" }["VideoCodec"]!!
            .jsonPrimitive.content

    private fun excludedRangeTypes(profile: JsonObject): List<String> =
        (profile["CodecProfiles"] as JsonArray)
            .map { it.jsonObject }
            .filter { it["Codec"]!!.jsonPrimitive.content == "hevc" }
            .flatMap { it["Conditions"]!!.jsonArray }
            .map { it.jsonObject }
            .filter { it["Property"]!!.jsonPrimitive.content == "VideoRangeType" }
            .map { it["Value"]!!.jsonPrimitive.content }

    @Test
    fun `a device without an AV1 decoder gets no AV1 direct play`() {
        val caps = DeviceCapabilities(supportsHevc = true, supportsAv1 = false)
        assertEquals("h264,hevc,vp9,mpeg4", directPlayVideoCodecs(api.buildDeviceProfile(caps)))
    }

    @Test
    fun `a device with AV1 and HEVC decoders keeps both`() {
        val caps = DeviceCapabilities(supportsHevc = true, supportsAv1 = true)
        assertEquals("h264,hevc,vp9,av1,mpeg4", directPlayVideoCodecs(api.buildDeviceProfile(caps)))
    }

    @Test
    fun `unknown capabilities offer every codec and exclude no range`() {
        val profile = api.buildDeviceProfile(null)
        assertEquals("h264,hevc,vp9,av1,mpeg4", directPlayVideoCodecs(profile))
        assertTrue(excludedRangeTypes(profile).isEmpty())
    }

    @Test
    fun `without a dolby vision decoder profile 5 and 7 are excluded`() {
        val excluded = excludedRangeTypes(api.buildDeviceProfile(DeviceCapabilities(supportsHevc = true)))
        assertEquals(listOf("DOVIInvalid", "DOVI", "DOVIWithEL", "DOVIWithELHDR10Plus"), excluded)
    }

    @Test
    fun `a decoder with profile 5 and 7 excludes neither`() {
        val caps = DeviceCapabilities(supportsHevc = true, dolbyVisionProfiles = setOf(5, 7, 8))
        val excluded = excludedRangeTypes(api.buildDeviceProfile(caps))
        assertEquals(listOf("DOVIInvalid"), excluded)
        assertFalse("DOVI" in excluded)
    }

    @Test
    fun `image subtitles in the file are embedded, so the server does not burn them in`() {
        val embedded =
            api
                .buildDeviceProfile(null)["SubtitleProfiles"]!!
                .jsonArray
                .map { it.jsonObject }
                .filter { it["Method"]!!.jsonPrimitive.content == "Embed" }
                .map { it["Format"]!!.jsonPrimitive.content }
        assertEquals(listOf("pgssub", "dvdsub", "dvbsub"), embedded)
    }
}
