package org.njarasoa.fijerena.core.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ProviderType

class AddSourceTypesTest {
    @Test
    fun `phone offers every source type`() {
        assertEquals(ProviderType.entries.toList(), addSourceTypes(isTv = false))
    }

    @Test
    fun `TV offers SMB and never Local`() {
        val expected = listOf(ProviderType.XTREAM, ProviderType.SMB, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U)
        assertEquals(expected, addSourceTypes(isTv = true))
    }

    @Test
    fun `the type of a source being edited is kept`() {
        assertEquals(
            ProviderType.entries.toList(),
            addSourceTypes(isTv = true, editedType = ProviderType.LOCAL),
        )
    }
}
