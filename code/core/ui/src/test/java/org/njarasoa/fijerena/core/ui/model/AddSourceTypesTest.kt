package org.njarasoa.fijerena.core.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ProviderType

class AddSourceTypesTest {
    @Test
    fun `phone release and debug builds offer every source type`() {
        assertEquals(ProviderType.entries.toList(), addSourceTypes(debugBuild = false, isTv = false))
        assertEquals(ProviderType.entries.toList(), addSourceTypes(debugBuild = true, isTv = false))
    }

    @Test
    fun `TV release and debug builds offer SMB and never Local`() {
        val expected = listOf(ProviderType.XTREAM, ProviderType.SMB, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U)
        assertEquals(expected, addSourceTypes(debugBuild = false, isTv = true))
        assertEquals(expected, addSourceTypes(debugBuild = true, isTv = true))
    }

    @Test
    fun `the type of a source being edited is kept`() {
        assertEquals(
            ProviderType.entries.toList(),
            addSourceTypes(debugBuild = false, editedType = ProviderType.LOCAL, isTv = true),
        )
    }
}
