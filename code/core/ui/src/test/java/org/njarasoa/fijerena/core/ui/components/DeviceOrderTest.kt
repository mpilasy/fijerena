package org.njarasoa.fijerena.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.network.sync.SyncWire

class DeviceOrderTest {
    private fun device(
        name: String,
        current: Boolean = false,
    ) = SyncWire.Device(name, name, createdAt = 1, lastSeen = 1, revoked = false, current = current)

    @Test
    fun `this device comes first, then the others by name ignoring case`() {
        val devices = listOf(device("bravia"), device("Xperia"), device("Zeta", current = true), device("Darcy"), device("Alpha"))

        assertEquals(listOf("Zeta", "Alpha", "bravia", "Darcy", "Xperia"), devices.currentFirstByName().map { it.name })
    }

    @Test
    fun `no device is lost or doubled`() {
        val devices = listOf(device("b"), device("a", current = true))

        assertEquals(2, devices.currentFirstByName().size)
    }
}
