package org.njarasoa.fijerena.core.ui.components

import android.content.ComponentCallbacks2
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.ui.theme.CinemaGlass

/**
 * Where a glass panel finds its part of the still image (panel bounds to image slice, the centre
 * crop of the backdrop), the size of the still image, and which method each device uses.
 */
class StillFrostMathTest {
    private val slice = FrostSlice()

    /** A 1920 x 1080 backdrop at the top left of the screen with a 400 x 225 still image. */
    private fun mapOnFullScreen(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ) = slice.map(left, top, width, height, 0f, 0f, 1920f, 1080f, 400, 225)

    @Test
    fun `a panel takes the image pixels under it`() {
        assertTrue(mapOnFullScreen(960f, 0f, 480f, 108f))
        assertEquals(listOf(200, 0, 100, 23), listOf(slice.srcX, slice.srcY, slice.srcWidth, slice.srcHeight))
        assertEquals(listOf(0, 0, 480, 108), listOf(slice.dstX, slice.dstY, slice.dstWidth, slice.dstHeight))
    }

    @Test
    fun `a dark theme dims the still image towards black, a light theme towards white`() {
        // The still image's lightest and darkest channel after its contrast is lowered: 232 and 23.
        assertEquals(104, dimChannel(232, CinemaGlass.STILL_DIM_DARK, light = false))
        assertEquals(10, dimChannel(23, CinemaGlass.STILL_DIM_DARK, light = false))
        assertEquals(162, dimChannel(23, CinemaGlass.STILL_DIM_LIGHT, light = true))
        assertEquals(246, dimChannel(232, CinemaGlass.STILL_DIM_LIGHT, light = true))
        assertEquals(0, dimChannel(0, 0.5f, light = false))
        assertEquals(255, dimChannel(255, 0.5f, light = true))
    }

    @Test
    fun `the dim matrix does what dimChannel does, and keeps alpha`() {
        listOf(false to CinemaGlass.STILL_DIM_DARK, true to CinemaGlass.STILL_DIM_LIGHT).forEach { (light, scale) ->
            val m = stillDimMatrix(scale, light)
            assertEquals(20, m.size)
            listOf(0, 23, 128, 232, 255).forEach { v ->
                val red = m[0] * v + m[1] * v + m[2] * v + m[3] * 255 + m[4]
                assertEquals(dimChannel(v, scale, light).toFloat(), red, 0.51f)
            }
            assertEquals(listOf(0f, 0f, 0f, 1f, 0f), m.slice(15..19))
        }
    }

    @Test
    fun `a full-screen panel takes the whole image`() {
        assertTrue(mapOnFullScreen(0f, 0f, 1920f, 1080f))
        assertEquals(listOf(0, 0, 400, 225), listOf(slice.srcX, slice.srcY, slice.srcWidth, slice.srcHeight))
        assertTrue(slice.whole)
    }

    @Test
    fun `a scaled-up card takes the pixels under its place on the screen, drawn in its own pixels`() {
        // A 480 x 108 strip scaled by 1.1 about its centre covers 528 x 118.8 px on the screen.
        assertTrue(slice.map(936f, 534.6f, 528f, 118.8f, 0f, 0f, 1920f, 1080f, 400, 225, ownWidth = 480f, ownHeight = 108f))
        assertEquals(listOf(195, 111, 110, 26), listOf(slice.srcX, slice.srcY, slice.srcWidth, slice.srcHeight))
        assertEquals(listOf(0, 0, 480, 108), listOf(slice.dstX, slice.dstY, slice.dstWidth, slice.dstHeight))
        assertTrue(slice.whole)
    }

    @Test
    fun `a panel partly off the backdrop takes only the part over it`() {
        // 100 px of the panel are left of the screen.
        assertTrue(mapOnFullScreen(-100f, 540f, 300f, 100f))
        assertEquals(0, slice.srcX)
        assertEquals(112, slice.srcY) // 540 x 225 / 1080 = 112.5
        assertEquals(100, slice.dstX)
        assertEquals(0, slice.dstY)
        assertEquals(200, slice.dstWidth)
        assertEquals(100, slice.dstHeight)
        assertFalse(slice.whole)
    }

    @Test
    fun `a panel off the backdrop takes nothing`() {
        assertFalse(mapOnFullScreen(2000f, 0f, 100f, 100f))
        assertFalse(mapOnFullScreen(0f, 1080f, 100f, 100f))
        assertFalse(slice.map(0f, 0f, 0f, 100f, 0f, 0f, 1920f, 1080f, 400, 225))
        assertFalse(slice.map(0f, 0f, 100f, 100f, 0f, 0f, 1920f, 1080f, 0, 0))
    }

    @Test
    fun `a backdrop that does not start at the screen corner moves the slice`() {
        // The backdrop starts 100 px down (under a bar); the panel is at its top left.
        assertTrue(slice.map(0f, 100f, 192f, 98f, 0f, 100f, 1920f, 980f, 400, 204))
        assertEquals(listOf(0, 0, 40, 21), listOf(slice.srcX, slice.srcY, slice.srcWidth, slice.srcHeight))
    }

    @Test
    fun `a tall poster is cut at its middle for a wide box`() {
        // 1000 x 1500 into 400 x 225: all the width, 562 rows from the middle.
        assertEquals(IntRect(0, 469, 1000, 1031), centreCrop(1000, 1500, 400, 225))
    }

    @Test
    fun `a wide image is cut at its middle for a tall box`() {
        // 1920 x 1080 into 225 x 400 (a phone held upright): all the height, 607 columns.
        assertEquals(IntRect(656, 0, 1263, 1080), centreCrop(1920, 1080, 225, 400))
    }

    @Test
    fun `an image of the box's shape is not cut`() {
        assertEquals(IntRect(0, 0, 1280, 720), centreCrop(1280, 720, 400, 225))
    }

    @Test
    fun `the still image is 400 px wide in the backdrop's shape`() {
        assertEquals(StillFrostRequest("u", 400, 225), stillFrostRequest("u", 1920, 1080))
        assertEquals(StillFrostRequest("u", 400, 866), stillFrostRequest("u", 1080, 2340))
        // A box narrower than 400 px keeps its own width.
        assertEquals(StillFrostRequest("u", 300, 200), stillFrostRequest("u", 300, 200))
    }

    @Test
    fun `no still image without an image or before the box has a size`() {
        assertNull(stillFrostRequest(null, 1920, 1080))
        assertNull(stillFrostRequest(" ", 1920, 1080))
        assertNull(stillFrostRequest("u", 0, 0))
    }

    @Test
    fun `the live blur is for phones with Android 12 and later, the still image for the rest`() {
        assertEquals(GlassFrostMode.StillImage, glassFrostMode(sdkInt = 28, isTv = false))
        assertEquals(GlassFrostMode.StillImage, glassFrostMode(sdkInt = 30, isTv = false))
        assertEquals(GlassFrostMode.Live, glassFrostMode(sdkInt = 31, isTv = false))
        assertEquals(GlassFrostMode.Live, glassFrostMode(sdkInt = 36, isTv = false))
        // TV keeps the still image on every version: Shields (11) and newer boxes alike.
        assertEquals(GlassFrostMode.StillImage, glassFrostMode(sdkInt = 30, isTv = true))
        assertEquals(GlassFrostMode.StillImage, glassFrostMode(sdkInt = 31, isTv = true))
        assertEquals(GlassFrostMode.StillImage, glassFrostMode(sdkInt = 34, isTv = true))
    }

    @Test
    fun `the live blur frosts the screens, but not full-screen video, and never a panel`() {
        val frost = GlassFrost(GlassFrostMode.Live, haze = null, still = null)
        assertTrue(frost.liveFrosts(GlassOver.Content))
        assertFalse(frost.liveFrosts(GlassOver.Backdrop))
        assertFalse(frost.liveFrosts(GlassOver.Video))
        frost.showBackdrop(Any(), "poster", 0, 0)
        assertFalse(frost.liveFrosts(GlassOver.Backdrop))
        frost.screensShowVideo = true
        assertFalse(frost.liveFrosts(GlassOver.Content))
        // The still image never frosts live.
        val still = GlassFrost(GlassFrostMode.StillImage, haze = null, still = null)
        assertFalse(still.liveFrosts(GlassOver.Content))
    }

    @Suppress("DEPRECATION")
    @Test
    fun `a memory warning frees the image when memory is short or the app is in the background`() {
        assertTrue(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertTrue(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertTrue(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
        assertFalse(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertFalse(dropsGlassImage(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
    }
}
