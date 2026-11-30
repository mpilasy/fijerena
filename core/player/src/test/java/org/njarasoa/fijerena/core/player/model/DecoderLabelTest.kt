package org.njarasoa.fijerena.core.player.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderLabelTest {
    private fun label(hardware: Boolean?) =
        decoderLabel(DecoderInfo("c2.android.avc.decoder", hardware), "%1\$s · hardware", "%1\$s · software")

    @Test
    fun `says hardware, software, or only the name`() {
        val name = "c2.​android.​avc.​decoder"
        assertEquals("$name · hardware", label(true))
        assertEquals("$name · software", label(false))
        assertEquals(name, label(null))
    }
}
