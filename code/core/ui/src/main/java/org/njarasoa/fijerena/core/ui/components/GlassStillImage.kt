package org.njarasoa.fijerena.core.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Choreographer
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.ui.theme.CinemaGlass
import kotlin.math.min
import android.graphics.Rect as AndroidRect

/** A still image to make: the backdrop image at [url], as a [width] x [height] px copy. */
data class StillFrostRequest(
    val url: String,
    val width: Int,
    val height: Int,
)

/**
 * The still image request for a backdrop of [boxWidth] x [boxHeight] px that shows [url]: a copy
 * [CinemaGlass.STILL_WIDTH_PX] wide (less for a smaller box), of the box's shape. Null without an
 * image or before the box has a size.
 */
fun stillFrostRequest(
    url: String?,
    boxWidth: Int,
    boxHeight: Int,
): StillFrostRequest? {
    if (url.isNullOrBlank() || boxWidth <= 0 || boxHeight <= 0) return null
    val width = min(CinemaGlass.STILL_WIDTH_PX, boxWidth)
    val height = (width.toLong() * boxHeight / boxWidth).toInt().coerceAtLeast(1)
    return StillFrostRequest(url, width, height)
}

/**
 * The still image of the frosted glass: one blurred copy of the backdrop image, shared by every
 * glass panel of the window ([GlassFrost]).
 *
 * A new request waits [debounceMs] (focus that moves along a TV row changes the backdrop at each
 * step), then [render] makes the image, off the main thread. A newer request cancels the wait or
 * the work in progress. A replaced image goes to [recycle]. [run] does the work; it runs while the
 * app's window is composed.
 */
@Stable
class GlassStillImage(
    private val render: suspend (StillFrostRequest) -> ImageBitmap?,
    private val recycle: (ImageBitmap) -> Unit,
    private val debounceMs: Long = CinemaGlass.STILL_DEBOUNCE_MS,
) {
    /** The blurred copy of the backdrop image, or null (no image, or not ready yet). */
    var image: ImageBitmap? by mutableStateOf(null)
        private set

    /** Where the backdrop is on the screen, in px: [image] covers it exactly. */
    var backdropBounds: Rect by mutableStateOf(Rect.Zero)
        private set

    private val requests = MutableStateFlow<StillFrostRequest?>(null)

    /** The request that [image] shows; null after [drop]. */
    private var shown: StillFrostRequest? = null

    /** Asks for the image of [request]; null clears the image. */
    fun request(request: StillFrostRequest?) {
        requests.value = request
    }

    /** The backdrop moved to [bounds]. */
    fun place(bounds: Rect) {
        if (bounds != backdropBounds) backdropBounds = bounds
    }

    /** Makes the image of each request, until cancelled. Call on the main thread. */
    suspend fun run() {
        requests.collectLatest { request ->
            if (request == shown && (request == null || image != null)) return@collectLatest
            delay(debounceMs)
            val next =
                request?.let {
                    try {
                        render(it)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // A poster that does not decode leaves the plain glass colour.
                        null
                    }
                }
            replace(next)
            shown = request
        }
    }

    /** Frees the image (the system is short of memory); the next backdrop change makes a new one. */
    fun drop() {
        replace(null)
        shown = null
    }

    private fun replace(next: ImageBitmap?) {
        val old = image
        image = next
        if (old != null && old !== next) recycle(old)
    }
}

/**
 * Makes the still image of [request]: loads the backdrop image small (Coil), then [frostBitmap]
 * on [Dispatchers.Default].
 */
internal suspend fun renderStillFrost(
    context: Context,
    request: StillFrostRequest,
): ImageBitmap? {
    val result =
        SingletonImageLoader.get(context).execute(
            ImageRequest
                .Builder(context)
                .data(request.url)
                .size(request.width, request.height)
                .scale(Scale.FILL)
                // The pixels are read on the CPU.
                .allowHardware(false)
                // A small copy for one blur: not worth a place in the memory cache.
                .memoryCachePolicy(CachePolicy.READ_ONLY)
                .build(),
        )
    val source = (result as? SuccessResult)?.image?.toBitmap() ?: return null
    return withContext(Dispatchers.Default) { frostBitmap(source, request.width, request.height).asImageBitmap() }
}

/**
 * The frosted copy of [source]: cut at the centre to the shape of [width] x [height] and scaled to
 * it (as the backdrop draws it), its contrast lowered to [contrast] ([lowerContrast]), then
 * blurred by [radius] px ([stackBlur]). [source] does not change. Checks for cancellation between
 * the steps.
 */
suspend fun frostBitmap(
    source: Bitmap,
    width: Int,
    height: Int,
    contrast: Float = CinemaGlass.STILL_CONTRAST,
    radius: Int = CinemaGlass.STILL_BLUR_RADIUS_PX,
): Bitmap {
    // A bitmap in GPU memory cannot be drawn on a CPU canvas.
    val readable = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    val crop = centreCrop(readable.width, readable.height, width, height)
    val out = createBitmap(width, height)
    Canvas(out).drawBitmap(
        readable,
        AndroidRect(crop.left, crop.top, crop.right, crop.bottom),
        AndroidRect(0, 0, width, height),
        Paint(Paint.FILTER_BITMAP_FLAG),
    )
    currentCoroutineContext().ensureActive()
    val pixels = IntArray(width * height)
    out.getPixels(pixels, 0, width, 0, 0, width, height)
    lowerContrast(pixels, contrast)
    currentCoroutineContext().ensureActive()
    stackBlur(pixels, width, height, radius)
    currentCoroutineContext().ensureActive()
    out.setPixels(pixels, 0, width, 0, 0, width, height)
    return out
}

/**
 * Recycles a replaced still image two frames later, on the main thread: by then no frame that drew
 * it is still in use, so the GPU never reads a freed bitmap.
 */
internal fun recycleAfterFrames(image: ImageBitmap) {
    val bitmap = image.asAndroidBitmap()
    val choreographer = Choreographer.getInstance()
    choreographer.postFrameCallback { choreographer.postFrameCallback { bitmap.recycle() } }
}
