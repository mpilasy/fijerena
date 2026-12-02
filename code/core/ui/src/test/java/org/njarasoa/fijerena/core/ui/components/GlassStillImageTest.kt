package org.njarasoa.fijerena.core.ui.components

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The still image's work: it waits for the backdrop to settle (focus moving along a TV row changes
 * it at each step), a newer backdrop cancels the work in progress, and a replaced image is
 * recycled.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GlassStillImageTest {
    private class FakeImage(
        val request: StillFrostRequest,
    ) : ImageBitmap {
        override val width = request.width
        override val height = request.height
        override val config = ImageBitmapConfig.Argb8888
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha = false

        override fun prepareToDraw() = Unit

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
    }

    private val a = StillFrostRequest("a", 400, 225)
    private val b = StillFrostRequest("b", 400, 225)
    private val c = StillFrostRequest("c", 400, 225)

    private val rendered = mutableListOf<StillFrostRequest>()
    private val finished = mutableListOf<StillFrostRequest>()
    private val recycled = mutableListOf<ImageBitmap>()

    private fun TestScope.start(renderMs: Long = 0L): GlassStillImage {
        val still =
            GlassStillImage(
                render = { request ->
                    rendered += request
                    delay(renderMs)
                    finished += request
                    FakeImage(request)
                },
                recycle = { recycled += it },
                debounceMs = DEBOUNCE_MS,
            )
        backgroundScope.launch { still.run() }
        runCurrent()
        return still
    }

    private fun shown(still: GlassStillImage) = (still.image as FakeImage?)?.request

    @Test
    fun `backdrops that change quickly make one image, of the last`() =
        runTest {
            val still = start()
            still.request(a)
            advanceTimeBy(100)
            still.request(b)
            advanceTimeBy(100)
            still.request(c)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertEquals(listOf(c), rendered)
            assertEquals(c, shown(still))
        }

    @Test
    fun `nothing is made before the backdrop has settled`() =
        runTest {
            val still = start()
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS - 1)
            assertEquals(emptyList<StillFrostRequest>(), rendered)
            assertNull(still.image)
            advanceTimeBy(2)
            assertEquals(a, shown(still))
        }

    @Test
    fun `a new backdrop cancels the image in progress`() =
        runTest {
            val still = start(renderMs = 1_000)
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 500)
            assertEquals(listOf(a), rendered)
            still.request(b)
            advanceTimeBy(DEBOUNCE_MS + 1_001)
            assertEquals(listOf(a, b), rendered)
            assertEquals("the work for a never finished", listOf(b), finished)
            assertEquals(b, shown(still))
        }

    @Test
    fun `a replaced image is recycled, and no image clears it`() =
        runTest {
            val still = start()
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 1)
            val first = still.image
            still.request(b)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertEquals(listOf(first), recycled)
            val second = still.image
            still.request(null)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertNull(still.image)
            assertEquals(listOf(first, second), recycled)
        }

    @Test
    fun `the same backdrop again makes no new image`() =
        runTest {
            val still = start()
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 1)
            val first = still.image
            still.request(b)
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertEquals(listOf(a), rendered)
            assertSame(first, still.image)
        }

    @Test
    fun `a memory warning frees the image`() =
        runTest {
            val still = start()
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 1)
            val first = still.image
            still.drop()
            assertNull(still.image)
            assertEquals(listOf(first), recycled)
        }

    @Test
    fun `an image that fails leaves no image`() =
        runTest {
            val still =
                GlassStillImage(
                    render = { error("not an image") },
                    recycle = { recycled += it },
                    debounceMs = DEBOUNCE_MS,
                )
            backgroundScope.launch { still.run() }
            still.request(a)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertNull(still.image)
        }

    @Test
    fun `only the backdrop in front sets the image`() =
        runTest {
            val still = start()
            val frost = GlassFrost(GlassFrostMode.StillImage, haze = null, still = still)
            val home = Any()
            val details = Any()
            frost.showBackdrop(home, "a", 1920, 1080)
            frost.showBackdrop(details, "b", 1920, 1080)
            // Home leaves after the details screen came in front: the details backdrop stays.
            frost.releaseBackdrop(home)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertEquals("b", shown(still)?.url)
            frost.releaseBackdrop(details)
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertNull(still.image)
        }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}
