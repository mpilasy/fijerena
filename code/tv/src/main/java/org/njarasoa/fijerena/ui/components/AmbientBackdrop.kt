package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.ui.components.GlassStillWash
import org.njarasoa.fijerena.core.ui.components.glassBackdrop
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.LocalPosterBackdrop
import org.njarasoa.fijerena.core.ui.theme.cinemaGround

/**
 * Full-bleed decorative background: a blurred wash of the given image (channel logo / poster art)
 * over a theme-accent gradient. Visual only (no focus or clicks), so it can go behind any screen's
 * root content.
 *
 * On Android TV, every version uses the small CPU-blurred still image ([GlassStillWash], shared
 * with frosted glass panels) over a [Palette]-tinted gradient decoded at 64 px. A full-screen GPU
 * `RenderEffect` blur held ~85 MB of Skia scratch render targets in `GL mtrack` on 2 GB TV boxes
 * even after switching to full-screen video playback.
 *
 * - [blur] true with a non-blank [imageUrl]: tinted gradient plus [GlassStillWash] once ready.
 * - [blur] false: tinted gradient only (for screens with live video in front).
 * - No image: the theme gradient only.
 */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    imageAlpha: Float = CinemaAlpha.imageOverlay,
    blur: Boolean = true,
) {
    // Off (the profile's poster background setting): the theme's background alone, nothing decoded.
    val shownUrl = imageUrl.takeIf { LocalPosterBackdrop.current }
    val palette = CinemaTheme.colors
    val context = LocalContext.current

    val extractedTint by
        produceState<Color?>(initialValue = null, shownUrl) {
            value = null
            if (!shownUrl.isNullOrBlank()) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val request =
                                ImageRequest
                                    .Builder(context)
                                    .data(shownUrl)
                                    .allowHardware(false)
                                    .size(64)
                                    .build()
                            val result = SingletonImageLoader.get(context).execute(request)
                            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
                            bitmap?.let { bmp ->
                                val swatch =
                                    Palette.from(bmp).generate().let {
                                        it.dominantSwatch ?: it.vibrantSwatch ?: it.mutedSwatch
                                    }
                                swatch?.let { Color(it.rgb) }
                            }
                        }.getOrNull()
                    }
            }
        }

    // The backdrop that glass panels frost. Not with live video in front ([blur] false): a panel over
    // the video would cover it with the image.
    Box(modifier = modifier.glassBackdrop(shownUrl.takeIf { blur }).fillMaxSize().cinemaGround(palette, extractedTint)) {
        // The frosted glass's small CPU-blurred still image serves as the backdrop wash on every TV
        // version, under a scrim that keeps white and grey text readable over bright logos.
        if (blur) {
            GlassStillWash(alpha = imageAlpha, scrim = palette.background.copy(alpha = BACKDROP_SCRIM_ALPHA))
        }
    }
}

/** How much of the theme's background covers the image wash: enough that white text always reads. */
private const val BACKDROP_SCRIM_ALPHA = 0.75f
