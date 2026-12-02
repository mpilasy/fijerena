package org.njarasoa.fijerena.core.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The still image's stack blur and contrast: exact values on small images, the edges, and no
 * colour blocks from a sign error (an opaque colour has its top bit set, so a signed shift of it
 * gives a negative channel: another app's blur showed red, green and blue blocks from that).
 */
class StackBlurTest {
    private fun grey(v: Int) = argb(0xFF, v, v, v)

    private fun argb(
        a: Int,
        r: Int,
        g: Int,
        b: Int,
    ) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun channels(p: Int) = intArrayOf(p ushr 24, (p ushr 16) and 0xFF, (p ushr 8) and 0xFF, p and 0xFF)

    @Test
    fun `a row blurs with weights 1, 2, 1 and rounds`() {
        val pixels = intArrayOf(grey(0), grey(0), grey(255), grey(0), grey(0))
        stackBlur(pixels, width = 5, height = 1, radius = 1)
        // 255 / 4 = 63.75 and 510 / 4 = 127.5, rounded. One row: the column pass keeps each value.
        assertArrayEquals(intArrayOf(grey(0), grey(64), grey(128), grey(64), grey(0)), pixels)
    }

    @Test
    fun `the edge pixel repeats past the edge`() {
        val pixels = intArrayOf(grey(255), grey(0), grey(0), grey(0))
        stackBlur(pixels, width = 4, height = 1, radius = 2)
        // At x = 0 the window is 255, 255, 255, 0, 0 with weights 1, 2, 3, 2, 1: 1530 / 9 = 170.
        // At x = 1: 255, 255, 0, 0, 0 with weights 1, 2, 3, 2, 1: 765 / 9 = 85.
        // At x = 2: 255, 0, 0, 0, 0 (the last pixel repeats): 255 / 9 = 28.3.
        assertEquals(grey(170), pixels[0])
        assertEquals(grey(85), pixels[1])
        assertEquals(grey(28), pixels[2])
        assertEquals(grey(0), pixels[3])
    }

    @Test
    fun `a column blurs as a row does`() {
        val row = intArrayOf(grey(0), grey(0), grey(255), grey(0), grey(0))
        val column = row.copyOf()
        stackBlur(row, width = 5, height = 1, radius = 1)
        stackBlur(column, width = 1, height = 5, radius = 1)
        assertArrayEquals(row, column)
    }

    @Test
    fun `the same image always gives the same pixels`() {
        val image = IntArray(12 * 7) { argb(0xFF, (it * 37) % 256, (it * 91) % 256, (it * 13) % 256) }
        val first = image.copyOf().also { stackBlur(it, 12, 7, 3) }
        val second = image.copyOf().also { stackBlur(it, 12, 7, 3) }
        assertArrayEquals(first, second)
    }

    @Test
    fun `one colour all over stays the same, also a bright one`() {
        listOf(argb(0xFF, 255, 255, 255), argb(0xFF, 240, 200, 160), argb(0xFF, 255, 0, 128), argb(0x80, 10, 250, 90)).forEach { colour ->
            val pixels = IntArray(9 * 6) { colour }
            stackBlur(pixels, 9, 6, 4)
            pixels.forEach { assertEquals(Integer.toHexString(colour), colour, it) }
        }
    }

    @Test
    fun `channels stay apart and opaque stays opaque`() {
        val red = argb(0xFF, 255, 0, 0)
        val blue = argb(0xFF, 0, 0, 255)
        val pixels = IntArray(8 * 4) { if (it % 8 < 4) red else blue }
        stackBlur(pixels, 8, 4, 2)
        pixels.forEach { p ->
            val (a, _, g, _) = channels(p).toList()
            assertEquals(0xFF, a)
            assertEquals("no green comes from red and blue", 0, g)
        }
        // Red falls and blue rises from left to right, with no jump back (no blocks).
        val firstRow = pixels.copyOfRange(0, 8).map { channels(it) }
        firstRow.zipWithNext().forEach { (left, right) ->
            assertTrue(right[1] <= left[1])
            assertTrue(right[3] >= left[3])
        }
    }

    @Test
    fun `a bright gradient stays smooth`() {
        val pixels = IntArray(64) { argb(0xFF, 255, 192 + it, 255 - it) }
        stackBlur(pixels, 64, 1, 8)
        pixels.toList().zipWithNext().forEach { (left, right) ->
            val l = channels(left)
            val r = channels(right)
            assertEquals(255, l[1])
            assertTrue("green never falls: ${l[2]} then ${r[2]}", r[2] >= l[2])
            assertTrue("blue never rises: ${l[3]} then ${r[3]}", r[3] <= l[3])
        }
    }

    @Test
    fun `radius 0 and an empty image change nothing`() {
        val pixels = intArrayOf(grey(1), grey(200))
        stackBlur(pixels, 2, 1, 0)
        assertArrayEquals(intArrayOf(grey(1), grey(200)), pixels)
        stackBlur(IntArray(0), 0, 0, 5)
    }

    @Test
    fun `lower contrast moves each channel towards mid-grey and keeps alpha`() {
        val pixels = intArrayOf(argb(0xFF, 255, 0, 128), argb(0x40, 0, 255, 128))
        lowerContrast(pixels, 0.82f)
        // 128 + 127 x 0.82 = 232.1; 128 - 128 x 0.82 = 23.0; mid-grey stays.
        assertEquals(argb(0xFF, 232, 23, 128), pixels[0])
        assertEquals(argb(0x40, 23, 232, 128), pixels[1])
    }
}
