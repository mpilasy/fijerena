package org.njarasoa.fijerena.core.network.smb

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbClientTest {
    @Test
    fun `disconnect for an old generation leaves a newer connection alone`() {
        val client = SmbClient(host = "nas.local", shareName = "media")
        val before = client.connectionGeneration()

        client.disconnect(onlyIfGeneration = before + 1)
        assertEquals(before, client.connectionGeneration())

        client.disconnect(onlyIfGeneration = before)
        assertEquals(before + 1, client.connectionGeneration())
    }
}
