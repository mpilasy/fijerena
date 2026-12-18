package org.njarasoa.fijerena.core.ui.components

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.ui.theme.CinemaGlass
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import kotlin.math.roundToInt

/**
 * How a glass surface shows what is behind it (the frosted glass plan row of the future UI ideas).
 *
 * - [Live]: the GPU blurs the screens behind the bottom bar, a sheet or a dialog on each frame,
 *   with the Haze library, also a list that scrolls under them. Phone, Android 12+. The glass panels
 *   in a screen keep the glass colour: the phone has almost none over a backdrop image.
 * - [StillImage]: the backdrop image is blurred once on the CPU ([GlassStillImage]) and each glass
 *   panel draws the part of it that is under the panel. No GPU time per frame. Phone on Android 9 to
 *   11, and TV on every version (a TV box's GPU is weak).
 * - [Tint]: the glass colour only (previews and tests, before the app provides [LocalGlassFrost]).
 */
enum class GlassFrostMode { Live, StillImage, Tint }

/** The first Android version with the GPU blur that [GlassFrostMode.Live] needs (Android 12). */
private const val LIVE_BLUR_MIN_SDK = Build.VERSION_CODES.S

/** The frost method for this device: [GlassFrostMode.Live] on a phone with Android 12+, else [GlassFrostMode.StillImage]. */
fun glassFrostMode(
    sdkInt: Int,
    isTv: Boolean,
): GlassFrostMode = if (!isTv && sdkInt >= LIVE_BLUR_MIN_SDK) GlassFrostMode.Live else GlassFrostMode.StillImage

/** What a glass surface is over, which decides what it can frost. */
enum class GlassOver {
    /**
     * The screen's backdrop: a glass panel in a screen. It frosts the backdrop image as the still
     * image; over a backdrop without an image, and on the live blur, it keeps the glass colour.
     */
    Backdrop,

    /**
     * The screens themselves: the bottom bar, a sheet or a dialog, with lists that scroll under
     * them. Only the live blur frosts them; elsewhere they keep their plain fill. Never use it in a
     * screen (inside [glassContentSource]): the blur cannot draw the content it is part of.
     */
    Content,

    /**
     * Video: player controls and other overlays over a playing video. Video draws on its own surface,
     * which the app cannot read, so these keep the plain glass colour, always.
     */
    Video,
}

/**
 * The frosted glass of one app window: its [mode], the Haze state of the live blur, the still image
 * holder, and which backdrop is in front. Each app's `MainActivity` provides it with
 * [ProvideGlassFrost]; the backdrop reports to it with [glassBackdrop].
 */
@Stable
class GlassFrost internal constructor(
    val mode: GlassFrostMode,
    internal val haze: HazeState?,
    internal val still: GlassStillImage?,
) {
    /** Whether the screen in front is full-screen video ([glassContentSource]): nothing frosts it. */
    internal var screensShowVideo by mutableStateOf(false)

    private var owner: Any? = null

    /** Whether the live blur frosts a surface over [over] now. */
    internal fun liveFrosts(over: GlassOver): Boolean =
        mode == GlassFrostMode.Live &&
            when (over) {
                GlassOver.Content -> !screensShowVideo
                GlassOver.Backdrop, GlassOver.Video -> false
            }

    /**
     * [owner]'s backdrop is in front: its [imageUrl] (null for none) in a [width] x [height] px box.
     * A new screen's backdrop drops the image of the screen before it at once: its panels show
     * their plain fill until their own image is ready, not the colours of the other screen.
     */
    internal fun showBackdrop(
        owner: Any,
        imageUrl: String?,
        width: Int,
        height: Int,
    ) {
        if (owner !== this.owner) still?.drop()
        this.owner = owner
        still?.request(stillFrostRequest(imageUrl, width, height))
    }

    /** [owner]'s backdrop is at [bounds] on the screen; ignored when another backdrop is in front. */
    internal fun placeBackdrop(
        owner: Any,
        bounds: Rect,
    ) {
        if (owner === this.owner) still?.place(bounds)
    }

    /** [owner]'s backdrop left the screen; ignored when another backdrop came in front first. */
    internal fun releaseBackdrop(owner: Any) {
        if (owner !== this.owner) return
        this.owner = null
        still?.request(null)
    }
}

/** The window's frosted glass; the default frosts nothing (the glass colour only). */
val LocalGlassFrost = staticCompositionLocalOf { GlassFrost(GlassFrostMode.Tint, haze = null, still = null) }

/**
 * Gives [content] the frosted glass of this device ([glassFrostMode]): [isTv] for the TV app. Runs
 * the still image's work while composed, and frees its image when the system is short of memory.
 */
@Composable
fun ProvideGlassFrost(
    isTv: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val frost =
        remember(isTv) {
            when (glassFrostMode(Build.VERSION.SDK_INT, isTv)) {
                GlassFrostMode.Live -> {
                    GlassFrost(GlassFrostMode.Live, HazeState(), still = null)
                }

                else -> {
                    GlassFrost(
                        GlassFrostMode.StillImage,
                        haze = null,
                        still = GlassStillImage(render = { renderStillFrost(context, it) }, recycle = ::recycleAfterFrames),
                    )
                }
            }
        }
    val still = frost.still
    if (still != null) {
        DisposableEffect(still) {
            val job = scope.launch { still.run() }
            val callbacks =
                object : ComponentCallbacks2 {
                    override fun onTrimMemory(level: Int) {
                        if (dropsGlassImage(level)) still.drop()
                    }

                    override fun onConfigurationChanged(newConfig: Configuration) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onLowMemory() = still.drop()
                }
            context.registerComponentCallbacks(callbacks)
            onDispose {
                context.unregisterComponentCallbacks(callbacks)
                job.cancel()
                still.drop()
            }
        }
    }
    CompositionLocalProvider(LocalGlassFrost provides frost, content = content)
}

/**
 * Whether a memory warning of [level] (`ComponentCallbacks2.onTrimMemory`) frees the still image:
 * the system is short of memory while the app runs, or the app is in the background. Not when its
 * screen only hid (a short trip to another app keeps the frost).
 */
@Suppress("DEPRECATION")
fun dropsGlassImage(level: Int): Boolean =
    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL

// Hoisted: Haze compares styles by identity.
private val GlassBlurStyle = HazeBlurStyle { blurRadius(CinemaGlass.liveBlurRadius) }

/**
 * Marks this node as the screen's backdrop, which glass panels frost, with its [imageUrl] (null or
 * blank for none, as when the profile's poster background is off). On the still image, a new
 * image starts the still image's work. On the live blur it is no Haze source: the screens are the
 * one source ([glassContentSource]), as in Haze's own bar-over-a-list pattern.
 */
@Composable
fun Modifier.glassBackdrop(imageUrl: String?): Modifier {
    val frost = LocalGlassFrost.current
    val owner = remember { Any() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(frost, owner) { onDispose { frost.releaseBackdrop(owner) } }
    LaunchedEffect(frost, owner, imageUrl, size) { frost.showBackdrop(owner, imageUrl, size.width, size.height) }
    return when (frost.mode) {
        GlassFrostMode.StillImage -> {
            onGloballyPositioned { coordinates ->
                size = coordinates.size
                frost.placeBackdrop(owner, Rect(coordinates.positionOnScreen(), coordinates.size.toSize()))
            }
        }

        GlassFrostMode.Live, GlassFrostMode.Tint -> {
            this
        }
    }
}

/**
 * Marks this node as the screens (the phone's nav host): the bottom bar, the sheets and the
 * dialogs frost it on the live blur. A glass surface inside it must not use [GlassOver.Content].
 *
 * [showsVideo]: the screen in front is full-screen video, which draws on a `SurfaceView`. The
 * screens are then no source, and the bottom bar, sheets and dialogs keep their plain fill: the
 * blur would draw the video's view a second time, which moves the video.
 */
@Composable
fun Modifier.glassContentSource(showsVideo: Boolean): Modifier {
    val frost = LocalGlassFrost.current
    val haze = frost.haze ?: return this
    SideEffect { frost.screensShowVideo = showsVideo }
    return if (showsVideo) this else hazeSource(haze)
}

/**
 * The fill of a glass surface in [shape]: [fill] where nothing can be frosted, else the frost of
 * what is behind under a tint of [fill] ([CinemaGlass.stillFrostTint] on the still image,
 * [CinemaGlass.liveFrostTint] on the live blur, at most [liveMaxAlpha] opaque; [over] says what is
 * behind). Every glass surface takes its fill from here: no screen has blur code of its own.
 *
 * The fill keeps to [shape]; the content is not clipped, except on the live blur, which clips the
 * node to [shape].
 */
@Composable
fun Modifier.glassFill(
    shape: Shape,
    fill: Color,
    over: GlassOver = GlassOver.Backdrop,
    liveMaxAlpha: Float = CinemaGlass.LIVE_FROST_ALPHA,
): Modifier {
    val frost = LocalGlassFrost.current
    val haze = frost.haze
    val still = frost.still
    return when {
        over == GlassOver.Video -> {
            background(fill, shape)
        }

        haze != null && frost.liveFrosts(over) -> {
            clip(shape)
                .hazeBlur(HazeInput.Sources(haze), GlassBlurStyle)
                .background(CinemaGlass.liveFrostTint(fill, CinemaTheme.colors.glass, liveMaxAlpha))
        }

        still != null && over == GlassOver.Backdrop -> {
            val colors = CinemaTheme.colors
            then(
                StillFrostElement(
                    still,
                    shape,
                    fill,
                    CinemaGlass.stillFrostTint(fill, colors.glass),
                    if (colors.isLight) StillDimLight else StillDimDark,
                ),
            )
        }

        else -> {
            background(fill, shape)
        }
    }
}

/**
 * The still image as the backdrop's own blurred wash, where the backdrop has no GPU blur (phone
 * before Android 12 and TV on every version), at [alpha] and under [scrim]: the glass panels then
 * show the image that is behind them. Draws nothing until the image is ready, or without the still
 * image.
 */
@Composable
fun GlassStillWash(
    alpha: Float,
    scrim: Color,
    modifier: Modifier = Modifier,
) {
    val still = LocalGlassFrost.current.still ?: return
    Spacer(
        modifier =
            modifier.fillMaxSize().drawBehind {
                val image = still.image ?: return@drawBehind
                drawImage(
                    image = image,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    alpha = alpha,
                    filterQuality = FilterQuality.Low,
                )
                drawRect(scrim)
            },
    )
}

/**
 * The still image under a panel in a dark theme: stronger colours ([CinemaGlass.STILL_SATURATION]),
 * dimmed ([CinemaGlass.STILL_DIM_DARK]); one filter, made once.
 */
private val StillDimDark =
    ColorFilter.colorMatrix(ColorMatrix(stillPanelMatrix(CinemaGlass.STILL_SATURATION, CinemaGlass.STILL_DIM_DARK, light = false)))

/** The same in a light theme ([CinemaGlass.STILL_DIM_LIGHT]). */
private val StillDimLight =
    ColorFilter.colorMatrix(ColorMatrix(stillPanelMatrix(CinemaGlass.STILL_SATURATION, CinemaGlass.STILL_DIM_LIGHT, light = true)))

private class StillFrostElement(
    val still: GlassStillImage,
    val shape: Shape,
    val fill: Color,
    val frost: Color,
    val dim: ColorFilter,
) : ModifierNodeElement<StillFrostNode>() {
    override fun create() = StillFrostNode(still, shape, fill, frost, dim)

    override fun update(node: StillFrostNode) {
        node.update(still, shape, fill, frost, dim)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "stillFrost"
    }

    override fun equals(other: Any?): Boolean =
        other is StillFrostElement &&
            other.still === still &&
            other.shape == shape &&
            other.fill == fill &&
            other.frost == frost &&
            other.dim === dim

    override fun hashCode(): Int =
        (((still.hashCode() * 31 + shape.hashCode()) * 31 + fill.hashCode()) * 31 + frost.hashCode()) * 31 + dim.hashCode()
}

/**
 * Draws the part of the still image that is under this node through [dim] (stronger colours,
 * dimmed so the text reads; the backdrop's own wash keeps the image as it is), then [frost] over
 * it, in [shape];
 * without the image, or off the backdrop, [fill]. A part of the node off the backdrop takes the
 * image's edge, stretched, so the screen's own content never shows through it (the open TV rail
 * over a detail page's art) and no line shows where the backdrop ends.
 *
 * The draw reads the node's place on the screen, with the scale of a focused card. A new place
 * from the layout (a list that scrolls) draws again; a scale alone does not start a new draw (the
 * layout does not report it), so the image scales with the card until the next draw. The draw
 * allocates nothing: the shape's outline is made again only when the size changes.
 */
private class StillFrostNode(
    private var still: GlassStillImage,
    private var shape: Shape,
    private var fill: Color,
    private var frost: Color,
    private var dim: ColorFilter,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode {
    private var left = 0f
    private var top = 0f
    private val slice = FrostSlice()
    private var outline: Outline? = null
    private var outlineSize = Size.Unspecified
    private var outlineDirection: LayoutDirection? = null
    private var clipPath: Path? = null

    fun update(
        still: GlassStillImage,
        shape: Shape,
        fill: Color,
        frost: Color,
        dim: ColorFilter,
    ) {
        if (shape != this.shape) outline = null
        this.still = still
        this.shape = shape
        this.fill = fill
        this.frost = frost
        this.dim = dim
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val position = coordinates.positionOnScreen()
        if (position.x != left || position.y != top) {
            left = position.x
            top = position.y
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val shapeOutline = outlineFor(this)
        val image = still.image
        val backdrop = still.backdropBounds
        val coordinates = requireLayoutCoordinates()
        val topLeft = coordinates.positionOnScreen()
        val bottomRight = coordinates.localToScreen(Offset(size.width, size.height))
        if (image != null &&
            slice.map(
                topLeft.x,
                topLeft.y,
                bottomRight.x - topLeft.x,
                bottomRight.y - topLeft.y,
                backdrop.left,
                backdrop.top,
                backdrop.width,
                backdrop.height,
                image.width,
                image.height,
                ownWidth = size.width,
                ownHeight = size.height,
            )
        ) {
            if (!slice.whole) drawOutline(shapeOutline, fill)
            val path = clipPath
            if (path == null) {
                drawFrost(image)
            } else {
                clipPath(path) { drawFrost(image) }
            }
        } else {
            drawOutline(shapeOutline, fill)
        }
        drawContent()
    }

    private fun DrawScope.drawFrost(image: ImageBitmap) {
        drawImage(
            image = image,
            srcOffset = IntOffset(slice.srcX, slice.srcY),
            srcSize = IntSize(slice.srcWidth, slice.srcHeight),
            dstOffset = IntOffset(slice.dstX, slice.dstY),
            dstSize = IntSize(slice.dstWidth, slice.dstHeight),
            colorFilter = dim,
            filterQuality = FilterQuality.Low,
        )
        if (!slice.whole) drawEdges(image)
        drawRect(frost)
    }

    /**
     * The parts of the node off the backdrop: the image's edge row or column under them, stretched
     * (the blur also repeats the edge pixel), so no line shows where the backdrop ends. A corner
     * off two edges keeps the fill.
     */
    private fun DrawScope.drawEdges(image: ImageBitmap) {
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        val right = slice.dstX + slice.dstWidth
        val bottom = slice.dstY + slice.dstHeight
        if (slice.dstY > 0) {
            drawEdge(image, slice.srcX, slice.srcY, slice.srcWidth, 1, slice.dstX, 0, slice.dstWidth, slice.dstY)
        }
        if (bottom < height) {
            drawEdge(
                image,
                slice.srcX,
                slice.srcY + slice.srcHeight - 1,
                slice.srcWidth,
                1,
                slice.dstX,
                bottom,
                slice.dstWidth,
                height - bottom,
            )
        }
        if (slice.dstX > 0) {
            drawEdge(image, slice.srcX, slice.srcY, 1, slice.srcHeight, 0, slice.dstY, slice.dstX, slice.dstHeight)
        }
        if (right < width) {
            drawEdge(
                image,
                slice.srcX + slice.srcWidth - 1,
                slice.srcY,
                1,
                slice.srcHeight,
                right,
                slice.dstY,
                width - right,
                slice.dstHeight,
            )
        }
    }

    private fun DrawScope.drawEdge(
        image: ImageBitmap,
        srcX: Int,
        srcY: Int,
        srcWidth: Int,
        srcHeight: Int,
        dstX: Int,
        dstY: Int,
        dstWidth: Int,
        dstHeight: Int,
    ) {
        drawImage(
            image = image,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcWidth, srcHeight),
            dstOffset = IntOffset(dstX, dstY),
            dstSize = IntSize(dstWidth, dstHeight),
            colorFilter = dim,
            filterQuality = FilterQuality.Low,
        )
    }

    /** The shape's outline at this size (and the clip path for a shape that is not a rectangle). */
    private fun outlineFor(scope: DrawScope): Outline {
        val current = outline
        if (current != null && outlineSize == scope.size && outlineDirection == scope.layoutDirection) return current
        val created = shape.createOutline(scope.size, scope.layoutDirection, scope)
        outline = created
        outlineSize = scope.size
        outlineDirection = scope.layoutDirection
        clipPath =
            when (created) {
                is Outline.Rectangle -> null
                is Outline.Rounded -> Path().apply { addRoundRect(created.roundRect) }
                is Outline.Generic -> created.path
            }
        return created
    }
}
