package org.njarasoa.fijerena.core.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.player.domain.ProviderType

class AddSourceTypesTest {
    @Test
    fun `phone release build offers Local and hides SMB`() {
        assertEquals(
            listOf(ProviderType.XTREAM, ProviderType.LOCAL, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U),
            addSourceTypes(debugBuild = false, isTv = false),
        )
    }

    @Test
    fun `phone debug build offers every type`() {
        assertEquals(ProviderType.entries.toList(), addSourceTypes(debugBuild = true, isTv = false))
    }

    @Test
    fun `TV release build hides both SMB and Local`() {
        assertEquals(
            listOf(ProviderType.XTREAM, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U),
            addSourceTypes(debugBuild = false, isTv = true),
        )
    }

    @Test
    fun `TV debug build offers SMB and never Local`() {
        assertEquals(
            listOf(ProviderType.XTREAM, ProviderType.SMB, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U),
            addSourceTypes(debugBuild = true, isTv = true),
        )
    }

    @Test
    fun `the type of a source being edited is kept`() {
        assertEquals(
            listOf(ProviderType.XTREAM, ProviderType.SMB, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U),
            addSourceTypes(debugBuild = false, editedType = ProviderType.SMB, isTv = true),
        )
        assertEquals(
            listOf(ProviderType.XTREAM, ProviderType.LOCAL, ProviderType.JELLYFIN, ProviderType.REMOTE_M3U),
            addSourceTypes(debugBuild = false, editedType = ProviderType.LOCAL, isTv = true),
        )
    }
}
