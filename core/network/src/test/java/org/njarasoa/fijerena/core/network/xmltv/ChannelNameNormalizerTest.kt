package org.njarasoa.fijerena.core.network.xmltv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The normalised key and the "contains" rule ([ChannelNameNormalizer.holds]) of the guide data
 * plan, Phase 3. The names are from a real source and its guide (2026-11-30).
 */
class ChannelNameNormalizerTest {
    private fun key(name: String) = ChannelNameNormalizer.normalize(name)

    private fun holds(
        a: String,
        b: String,
    ) = ChannelNameNormalizer.holds(key(a), key(b))

    @Test
    fun `names in every script give a key`() {
        assertEquals("σκαι", key("GR: ΣΚΑΪ HD"))
        assertEquals("ερτ1", key("ΕΡΤ1 ᴴᴰ"))
        assertEquals("первыиканал", key("RU: Первый канал"))
        assertEquals("الجزيرة", key("الجزيرة"))
    }

    @Test
    fun `accents come off`() {
        assertEquals("frteva", key("FR| TÉVA FHD"))
        assertEquals(key("FR| TEVA FHD ᴿᴬᵂ"), key("FR| TÉVA FHD"))
        assertEquals("telemalagasy", key("Télé Malagasy"))
    }

    @Test
    fun `the existing rules stay`() {
        assertEquals("cnn", key("US: CNN [US] HD"))
        assertEquals("skysports1", key("UK: Sky Sports 1 FHD"))
        // Superscripts, also the ones outside the old ranges, are no letters or digits of the key.
        assertEquals("vsport", key("4K: V SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertEquals("tntsport1", key("VIP: TNT SPORT 1 ᴴᴰ ʰᵉᵛᶜ"))
        assertEquals("cartoonnetwork", key("HR: CARTOON NETWORK ⱽᴵᴾ ᴿᴬᵂ"))
        assertEquals("", key("◉ ▶ ⚽"))
    }

    @Test
    fun `different digits never match`() {
        assertFalse(holds("Sky Sports 1", "Sky Sports 10"))
        assertFalse(holds("Sky Sports 10", "Sky Sports 1"))
        assertFalse(holds("Arena Sport 1", "Arena Sport 2"))
        assertTrue(holds("Arena Sport 1", "Arena Sport 1 Premium"))
    }

    @Test
    fun `a short name in a long name does not match`() {
        // The guide channel ESPN.us ("US: ESPN HD") matched 3,323 event channels.
        assertFalse(holds("US: ESPN HD", "ENDED | THE GOLICS | Mon 30 Nov 10:00 EST (US) | 8K EXCLUSIVE | US: ESPN+ PPV 1"))
        // The guide channel prime.hu ("ONE: PRIME ᴿᴬᵂ") matched 652 channels named "PRIME: …".
        assertFalse(holds("ONE: PRIME ᴿᴬᵂ", "PRIME: ABC BALTIMORE NEWS (WMAR) ᴿᴬᵂ"))
        // "traspor" is in "grnovaextrasports1".
        assertFalse(holds("TR| A SPOR 4K", "GR| NOVA EXTRA SPORTS 1 HD"))
    }

    @Test
    fun `a correct contains match stays`() {
        assertTrue(holds("CAM: CRTV", "FR: CRTV NEWS HD"))
        assertTrue(holds("UGA: SUPERSPORT VARIETY 1", "DSTV: SUPERSPORT VARIETY 1 HD"))
        assertTrue(holds("MUSIC: TRACE AFRICA", "VIP: TRACE AFRICA ᴴᴰ"))
        assertTrue(holds("FR| TFX ᴿᴬᵂ", "AFR| TFX"))
        // A long guide name that starts with the channel's name and has its number.
        assertTrue(holds("DE| SKY SPORT 3 HD", "DE| SKY SPORT 3 HD (NUR WÄHREND DER LIVE SPIELE)"))
        // One name without digits: the digit rule does not apply.
        assertTrue(holds("FR: L`EQUIPE", "FR: L'EQUIPE 21 ᴿᴬᵂ"))
    }

    @Test
    fun `a key under 4 characters never matches`() {
        assertFalse(ChannelNameNormalizer.holds("abc", "abcd"))
        assertTrue(ChannelNameNormalizer.holds("abcd", "abcde"))
    }
}
