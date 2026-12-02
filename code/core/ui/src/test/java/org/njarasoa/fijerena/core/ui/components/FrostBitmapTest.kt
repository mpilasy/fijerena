package org.njarasoa.fijerena.core.ui.components

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The still image made from a real bitmap: the backdrop's shape and centre crop, the lower
 * contrast and the blur, with the source left as it was.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FrostBitmapTest {
    /** 100 x 50: red on the left half, blue on the right half. */
    private fun halves(): Bitmap =
        Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 100) for (y in 0 until 50) setPixel(x, y, if (x < 50) Color.RED else Color.BLUE)
        }

    @Test
    fun `the still image has the asked size and shows the middle of the source`() =
        runTest {
            val source = halves()
            // A square box: the middle 50 x 50 of the source, from x = 25 to x = 75.
            val frosted = frostBitmap(source, width = 40, height = 40, contrast = 1f, radius = 0)
            assertEquals(40, frosted.width)
            assertEquals(40, frosted.height)
            assertEquals(Color.RED, frosted.getPixel(2, 20))
            assertEquals(Color.BLUE, frosted.getPixel(37, 20))
            assertFalse(source.isRecycled)
            assertEquals(Color.RED, source.getPixel(0, 0))
        }

    @Test
    fun `the still image is softer and blurred, with no colour blocks`() =
        runTest {
            val frosted = frostBitmap(halves(), width = 40, height = 20, contrast = 0.82f, radius = 6)
            val row = (0 until 40).map { frosted.getPixel(it, 10) }
            row.forEach { p ->
                assertEquals(0xFF, Color.alpha(p))
                // Contrast lowered to 0.82: no channel reaches 0 or 255.
                assertTrue(Color.red(p) in 23..232)
                assertTrue(Color.blue(p) in 23..232)
                // Green stays at the grey that 0 moved to: red and blue never make green.
                assertEquals(23, Color.green(p))
            }
            // Red falls and blue rises across the middle, with no jump.
            row.zipWithNext().forEach { (left, right) ->
                assertTrue(Color.red(right) <= Color.red(left))
                assertTrue(Color.blue(right) >= Color.blue(left))
            }
            assertTrue("the middle is a mix", Color.red(row[20]) in 100..160)
        }
}
