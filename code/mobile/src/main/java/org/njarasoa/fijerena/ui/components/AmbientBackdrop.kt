package org.njarasoa.fijerena.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.njarasoa.fijerena.core.ui.components.GlassStillWash
import org.njarasoa.fijerena.core.ui.components.glassBackdrop
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.LocalPosterBackdrop
import org.njarasoa.fijerena.core.ui.theme.cinemaGround

/**
 * Full-bleed decorative background: a heavily blurred, saturation-boosted wash of the given
 * image (poster/thumbnail art) over a theme-accent gradient fallback. Cross-dissolves when
 * [imageUrl] changes instead of popping.
 *
 * Purely visual — no touch/click handling — so it is safe to place behind any screen's root
 * content without touching that screen's state logic.
 *
 * - API 31+ with a non-blank [imageUrl]: blurred, saturated image wash over the gradient.
 * - API < 31 with a non-blank [imageUrl]: the frosted glass's still image (blurred once on the CPU,
 *   [GlassStillWash]) over the gradient, once it is ready.
 * - No image: gradient wash only.
 *
 * It is the backdrop that glass panels frost ([glassBackdrop]).
 */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    blurRadius: Float = 140f,
    imageAlpha: Float = CinemaAlpha.imageOverlay,
) {
    // Off (the profile's poster background setting): the theme's background alone, nothing decoded.
    val shownUrl = imageUrl.takeIf { LocalPosterBackdrop.current }
    val palette = CinemaTheme.colors

    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val crossfadeTarget = shownUrl.takeIf { !it.isNullOrBlank() && supportsBlur }

    Box(modifier = modifier.glassBackdrop(shownUrl).fillMaxSize().cinemaGround(palette, null)) {
        // Before Android 12 the still image is the wash. It gets the TV's scrim: a light image (a
        // white channel logo) otherwise makes the tabs and labels over it hard to read.
        if (!supportsBlur) GlassStillWash(alpha = imageAlpha, scrim = palette.background.copy(alpha = STILL_WASH_SCRIM_ALPHA))
        Crossfade(
            targetState = crossfadeTarget,
            animationSpec = tween(600),
            label = "ambient_backdrop",
        ) { url ->
            if (url != null) {
                val context = LocalContext.current
                @Suppress("NewApi")
                AsyncImage(
                    model = remember(context, url) { ImageRequest.Builder(context).data(url).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = imageAlpha,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val saturationMatrix = ColorMatrix().apply { setSaturation(1.35f) }
                                val blurEffect =
                                    android.graphics.RenderEffect
                                        .createBlurEffect(
                                            blurRadius,
                                            blurRadius,
                                            android.graphics.Shader.TileMode.CLAMP,
                                        )
                                renderEffect =
                                    android.graphics.RenderEffect
                                        .createColorFilterEffect(
                                            ColorMatrixColorFilter(saturationMatrix),
                                            blurEffect,
                                        ).asComposeRenderEffect()
                            },
                )
            }
        }
    }
}

/** The scrim over the still-image wash before Android 12; the same value as the TV backdrop's. */
private const val STILL_WASH_SCRIM_ALPHA = 0.75f
