package org.njarasoa.fijerena.core.ui.image

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCacheMemoryTest {
    private val mb = 1024L * 1024

    @Test
    fun `normal RAM uses 15 percent of heap capped at 64 MB`() {
        assertEquals((256L * mb * 0.15).toLong(), ImageCache.maxMemoryBytes(256L * mb, lowRam = false))
        assertEquals(64L * mb, ImageCache.maxMemoryBytes(1024L * mb, lowRam = false))
    }

    @Test
    fun `low RAM uses 10 percent of heap capped at 32 MB`() {
        assertEquals((128L * mb * 0.10).toLong(), ImageCache.maxMemoryBytes(128L * mb, lowRam = true))
        assertEquals(32L * mb, ImageCache.maxMemoryBytes(512L * mb, lowRam = true))
    }
}
