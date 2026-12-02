package org.njarasoa.fijerena.core.ui.components

import androidx.compose.ui.unit.IntRect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The arithmetic of the still-image frosted glass (GlassFrost): plain functions on pixels and
// rectangles, without Android, so the unit tests can check them on the JVM.

/** Mid-grey: [lowerContrast] moves each colour towards it. */
private const val MID_GREY = 128

private const val CHANNEL_MAX = 255
private const val CHANNEL_MASK = 0xFF
private const val ALPHA_MASK = -0x1000000 // 0xFF000000

/**
 * Blurs [pixels] in place with a stack blur of [radius] pixels. [pixels] holds a [width] x [height]
 * image, row by row, one ARGB colour in each `Int`.
 *
 * A stack blur weights each neighbour by its distance: the pixel itself by `radius + 1`, the
 * pixels next to it by `radius`, and so on down to 1. One pass along each row, then one along each
 * column. At an edge, the edge pixel repeats. Each channel is read with an unsigned shift and a
 * mask, so a colour with its top bit set (every opaque colour) never gives a negative channel.
 */
fun stackBlur(
    pixels: IntArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    require(width >= 0 && height >= 0 && pixels.size >= width * height) { "The image is $width x $height: ${pixels.size} pixels" }
    if (radius < 1 || width == 0 || height == 0) return
    val line = IntArray(max(width, height))
    for (y in 0 until height) blurLine(pixels, start = y * width, step = 1, length = width, radius = radius, line = line)
    for (x in 0 until width) blurLine(pixels, start = x, step = width, length = height, radius = radius, line = line)
}

/**
 * One line of [stackBlur]: [length] pixels from [start], [step] apart. [line] holds a copy of the
 * line, so the pixels written do not change the pixels still to read.
 *
 * For an output pixel x, `sum` is the weighted sum of the window from x - radius to x + radius,
 * `out` the sum of its left half (x included) and `in` the sum of its right half. One step to the
 * right takes 1 from each weight on the left and adds 1 to each weight on the right:
 * `sum += in - out + p[x + radius + 1]`; then the halves move by one pixel.
 */
private fun blurLine(
    pixels: IntArray,
    start: Int,
    step: Int,
    length: Int,
    radius: Int,
    line: IntArray,
) {
    for (i in 0 until length) line[i] = pixels[start + i * step]
    val last = length - 1
    val divisor = (radius + 1) * (radius + 1)
    val half = divisor / 2
    var sumA = 0
    var sumR = 0
    var sumG = 0
    var sumB = 0
    var outA = 0
    var outR = 0
    var outG = 0
    var outB = 0
    var inA = 0
    var inR = 0
    var inG = 0
    var inB = 0
    for (i in -radius..radius) {
        val p = line[i.coerceIn(0, last)]
        val weight = radius + 1 - abs(i)
        val a = p ushr 24
        val r = (p ushr 16) and CHANNEL_MASK
        val g = (p ushr 8) and CHANNEL_MASK
        val b = p and CHANNEL_MASK
        sumA += a * weight
        sumR += r * weight
        sumG += g * weight
        sumB += b * weight
        if (i <= 0) {
            outA += a
            outR += r
            outG += g
            outB += b
        } else {
            inA += a
            inR += r
            inG += g
            inB += b
        }
    }
    for (x in 0 until length) {
        pixels[start + x * step] =
            (((sumA + half) / divisor) shl 24) or
            (((sumR + half) / divisor) shl 16) or
            (((sumG + half) / divisor) shl 8) or
            ((sumB + half) / divisor)
        val leaving = line[max(x - radius, 0)]
        val next = line[min(x + 1, last)]
        val entering = line[min(x + radius + 1, last)]
        val enteringA = entering ushr 24
        val enteringR = (entering ushr 16) and CHANNEL_MASK
        val enteringG = (entering ushr 8) and CHANNEL_MASK
        val enteringB = entering and CHANNEL_MASK
        val nextA = next ushr 24
        val nextR = (next ushr 16) and CHANNEL_MASK
        val nextG = (next ushr 8) and CHANNEL_MASK
        val nextB = next and CHANNEL_MASK
        sumA += inA - outA + enteringA
        sumR += inR - outR + enteringR
        sumG += inG - outG + enteringG
        sumB += inB - outB + enteringB
        outA += nextA - (leaving ushr 24)
        outR += nextR - ((leaving ushr 16) and CHANNEL_MASK)
        outG += nextG - ((leaving ushr 8) and CHANNEL_MASK)
        outB += nextB - (leaving and CHANNEL_MASK)
        inA += enteringA - nextA
        inR += enteringR - nextR
        inG += enteringG - nextG
        inB += enteringB - nextB
    }
}

/**
 * Lowers the contrast of [pixels] in place: each colour channel moves towards mid-grey, keeping
 * [amount] of its distance from it (1 changes nothing, 0 makes every pixel grey). Alpha stays.
 */
fun lowerContrast(
    pixels: IntArray,
    amount: Float,
) {
    val table = IntArray(CHANNEL_MAX + 1) { (MID_GREY + (it - MID_GREY) * amount).roundToInt().coerceIn(0, CHANNEL_MAX) }
    for (i in pixels.indices) {
        val p = pixels[i]
        pixels[i] =
            (p and ALPHA_MASK) or
            (table[(p ushr 16) and CHANNEL_MASK] shl 16) or
            (table[(p ushr 8) and CHANNEL_MASK] shl 8) or
            table[p and CHANNEL_MASK]
    }
}

// The Rec. 709 weights of red, green and blue in a colour's lightness: the saturation boost keeps it.
private const val WEIGHT_RED = 0.2126f
private const val WEIGHT_GREEN = 0.7152f
private const val WEIGHT_BLUE = 0.0722f

/**
 * The colour matrix that a glass panel draws the still image through (4 x 5, row by row, the
 * offsets in 0 to 255; alpha stays). It first makes the colours [saturation] times as strong,
 * keeping each pixel's lightness (Rec. 709 weights), then dims them so the theme's text reads: in a
 * dark theme ([light] false) towards black, keeping [scale] of each value; in a light theme towards
 * white, keeping [scale] of each distance from white. The GPU clamps each channel to 0 to 255 at
 * the end, as [stillPanelPixel] does.
 */
fun stillPanelMatrix(
    saturation: Float,
    scale: Float,
    light: Boolean,
): FloatArray {
    val grey = 1f - saturation
    val offset = if (light) CHANNEL_MAX * (1f - scale) else 0f
    val weights = floatArrayOf(WEIGHT_RED * grey, WEIGHT_GREEN * grey, WEIGHT_BLUE * grey)
    val matrix = FloatArray(MATRIX_SIZE)
    for (row in 0 until 3) {
        for (column in 0 until 3) {
            val saturated = weights[column] + if (row == column) saturation else 0f
            matrix[row * MATRIX_ROW + column] = saturated * scale
        }
        matrix[row * MATRIX_ROW + MATRIX_OFFSET] = offset
    }
    matrix[3 * MATRIX_ROW + 3] = 1f
    return matrix
}

/**
 * The opaque [red], [green], [blue] pixel of the still image as a glass panel draws it, through
 * [stillPanelMatrix] ([saturation], [scale], [light]), as an ARGB colour. The contrast tests read
 * the final pixels here.
 */
fun stillPanelPixel(
    red: Int,
    green: Int,
    blue: Int,
    saturation: Float,
    scale: Float,
    light: Boolean,
): Int {
    val m = stillPanelMatrix(saturation, scale, light)

    fun channel(row: Int): Int {
        val base = row * MATRIX_ROW
        val value = m[base] * red + m[base + 1] * green + m[base + 2] * blue + m[base + MATRIX_OFFSET]
        return value.roundToInt().coerceIn(0, CHANNEL_MAX)
    }
    return ALPHA_MASK or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
}

private const val MATRIX_ROW = 5
private const val MATRIX_OFFSET = 4
private const val MATRIX_SIZE = 20

/**
 * The part of a [sourceWidth] x [sourceHeight] image that shows in a [width] x [height] box when
 * the image fills the box and is cut at the centre (as `ContentScale.Crop` draws the backdrop).
 */
fun centreCrop(
    sourceWidth: Int,
    sourceHeight: Int,
    width: Int,
    height: Int,
): IntRect {
    require(sourceWidth > 0 && sourceHeight > 0 && width > 0 && height > 0) { "Empty image or box" }
    return if (sourceWidth.toLong() * height > width.toLong() * sourceHeight) {
        // The image is wider than the box: all its height, the middle of its width.
        val cropWidth = (sourceHeight.toLong() * width / height).toInt().coerceIn(1, sourceWidth)
        val left = (sourceWidth - cropWidth) / 2
        IntRect(left, 0, left + cropWidth, sourceHeight)
    } else {
        val cropHeight = (sourceWidth.toLong() * height / width).toInt().coerceIn(1, sourceHeight)
        val top = (sourceHeight - cropHeight) / 2
        IntRect(0, top, sourceWidth, top + cropHeight)
    }
}

/**
 * The part of the still image that a glass panel draws: the image pixels under the panel
 * ([srcX], [srcY], [srcWidth], [srcHeight]) and where they go in the panel ([dstX], [dstY],
 * [dstWidth], [dstHeight], in the panel's own pixels). [whole] tells if the backdrop is under all
 * of the panel. [map] sets it in place, so the panel's draw allocates nothing.
 */
class FrostSlice {
    var srcX = 0
        private set
    var srcY = 0
        private set
    var srcWidth = 0
        private set
    var srcHeight = 0
        private set
    var dstX = 0
        private set
    var dstY = 0
        private set
    var dstWidth = 0
        private set
    var dstHeight = 0
        private set
    var whole = false
        private set

    /**
     * Sets the slice for a panel at [panelLeft], [panelTop] of [panelWidth] x [panelHeight] over a
     * backdrop at [backdropLeft], [backdropTop] of [backdropWidth] x [backdropHeight] (all on the
     * screen, in pixels), whose still image is [imageWidth] x [imageHeight] and covers the backdrop
     * exactly. [ownWidth] x [ownHeight] is the panel's size in its own pixels: smaller than on the
     * screen while a focused card is scaled up. Returns false when the panel is not over the
     * backdrop (the slice is not set).
     */
    fun map(
        panelLeft: Float,
        panelTop: Float,
        panelWidth: Float,
        panelHeight: Float,
        backdropLeft: Float,
        backdropTop: Float,
        backdropWidth: Float,
        backdropHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        ownWidth: Float = panelWidth,
        ownHeight: Float = panelHeight,
    ): Boolean {
        if (panelWidth <= 0f || panelHeight <= 0f || backdropWidth <= 0f || backdropHeight <= 0f) return false
        if (imageWidth <= 0 || imageHeight <= 0) return false
        val left = max(panelLeft, backdropLeft)
        val top = max(panelTop, backdropTop)
        val right = min(panelLeft + panelWidth, backdropLeft + backdropWidth)
        val bottom = min(panelTop + panelHeight, backdropTop + backdropHeight)
        if (right <= left || bottom <= top) return false
        // Multiply before the division: a whole number of pixels stays whole.
        srcX = floor((left - backdropLeft) * imageWidth / backdropWidth).toInt().coerceIn(0, imageWidth - 1)
        srcY = floor((top - backdropTop) * imageHeight / backdropHeight).toInt().coerceIn(0, imageHeight - 1)
        srcWidth = (ceil((right - backdropLeft) * imageWidth / backdropWidth).toInt() - srcX).coerceIn(1, imageWidth - srcX)
        srcHeight = (ceil((bottom - backdropTop) * imageHeight / backdropHeight).toInt() - srcY).coerceIn(1, imageHeight - srcY)
        // From the screen's pixels to the panel's own.
        val scaleX = ownWidth / panelWidth
        val scaleY = ownHeight / panelHeight
        dstX = ((left - panelLeft) * scaleX).roundToInt()
        dstY = ((top - panelTop) * scaleY).roundToInt()
        dstWidth = ((right - left) * scaleX).roundToInt().coerceAtLeast(1)
        dstHeight = ((bottom - top) * scaleY).roundToInt().coerceAtLeast(1)
        whole = left == panelLeft && top == panelTop && right == panelLeft + panelWidth && bottom == panelTop + panelHeight
        return true
    }
}
