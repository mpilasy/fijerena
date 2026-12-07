package org.njarasoa.fijerena.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.isSpecified
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.network.ClockBackground
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.PanelCorner
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.theme.TimeFormat
import org.njarasoa.fijerena.ui.theme.Spacing
import java.util.Date

/**
 * The clock at the top right of every TV screen, at the player controls' clock's place
 * (the TV clock plan).
 *
 * - The nav host owns one [TvClockState], provides it as [LocalTvClock] and draws [TvClockOverlay]
 *   over the screens.
 * - Full-screen playback calls [HideTvClock]: the player's controls have their own clock.
 * - What a screen puts at the top right takes [clearOfTvClock] (moves left) or [belowTvClock]
 *   (moves down), so the clock never covers it.
 *
 * Without a provider (previews, tests) [LocalTvClock] is null and all of this does nothing.
 */
@Stable
class TvClockState {
    private var hideCount by mutableIntStateOf(0)

    /** Off for the whole app: Show Clock is off. */
    var off by mutableStateOf(false)

    /** Backing plate of the screens' clock and the player's top-of-hour clock. */
    var background by mutableStateOf(ClockBackground.DEFAULT)

    /** The clock's drawn width and height, for [clearOfTvClock] and [belowTvClock]. */
    var width by mutableStateOf(Dp.Unspecified)
        internal set
    var height by mutableStateOf(Dp.Unspecified)
        internal set

    /** False while off or while any screen holds [HideTvClock]. */
    val visible: Boolean get() = !off && hideCount == 0

    internal fun hide() {
        hideCount++
    }

    internal fun show() {
        hideCount = (hideCount - 1).coerceAtLeast(0)
    }
}

val LocalTvClock = staticCompositionLocalOf<TvClockState?> { null }

/** Hides the clock while this is composed (full-screen playback). */
@Composable
fun HideTvClock() {
    val clock = LocalTvClock.current ?: return
    DisposableEffect(clock) {
        clock.hide()
        onDispose { clock.show() }
    }
}

/**
 * Keeps the clock's corner free: an end padding of the clock's width while it shows. For the row
 * at the top right of a screen inside the safe margins (a header's buttons).
 */
fun Modifier.clearOfTvClock(): Modifier =
    composed {
        val clock = LocalTvClock.current
        if (clock == null || !clock.visible || !clock.width.isSpecified) {
            this
        } else {
            this.padding(end = clockClearance(clock.width))
        }
    }

/**
 * Keeps the clock's corner free: a top padding of the clock's height while it shows. For a column
 * at the top right of a screen inside the safe margins, too narrow to move left (the Live TV
 * preview's channel list).
 */
fun Modifier.belowTvClock(): Modifier =
    composed {
        val clock = LocalTvClock.current
        if (clock == null || !clock.visible || !clock.height.isSpecified) {
            this
        } else {
            // The clock's top is Spacing.xl from the top edge, the safe margin's top too.
            this.padding(top = clock.height + Spacing.xl - Spacing.tvSafeMarginVertical + Spacing.sm)
        }
    }

/**
 * The clock over the screens, at the top right; nothing while [TvClockState.visible] is false. The
 * time in the accent colour, with the date under it in a smaller, secondary text, on a translucent
 * plate.
 */
@Composable
fun TvClockOverlay(state: TvClockState) {
    if (state.visible) {
        val density = LocalDensity.current
        TvClockPlate(
            showDate = true,
            alignment = Alignment.TopEnd,
            background = state.background,
            onPlateSizeChanged = {
                with(density) {
                    state.width = it.width.toDp()
                    state.height = it.height.toDp()
                }
            },
        )
    }
}

/**
 * The clock plate shared by [TvClockOverlay] (top right, time and date) and the player's
 * top-of-hour clock (top left, time only). [background] chooses the backing plate (None, Light,
 * Medium, or Glass); [overVideo] keeps [GlassPanel] from frosting live video.
 */
@Composable
fun TvClockPlate(
    modifier: Modifier = Modifier,
    showDate: Boolean = true,
    alignment: Alignment = Alignment.TopEnd,
    background: ClockBackground = LocalTvClock.current?.background ?: ClockBackground.DEFAULT,
    overVideo: Boolean = false,
    onPlateSizeChanged: ((IntSize) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val tick = rememberClockTick()
    val time = TimeFormat.formatClockTime(Date(tick))
    val date = if (showDate) TimeFormat.formatClockDate(tick) else null
    val description = if (date != null) "$time, $date" else time
    Box(modifier.fillMaxSize().padding(horizontal = Spacing.xxl, vertical = Spacing.xl)) {
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * CLOCK_TEXT_SCALE)) {
            val baseModifier =
                Modifier
                    .align(alignment)
                    .clearAndSetSemantics { contentDescription = description }
                    .then(if (onPlateSizeChanged != null) Modifier.onSizeChanged(onPlateSizeChanged) else Modifier)
            val platePadding =
                Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.xs,
                    bottom = if (showDate) Spacing.sm else Spacing.xs,
                )
            if (background == ClockBackground.GLASS) {
                GlassPanel(modifier = baseModifier, overVideo = overVideo) {
                    Column(
                        // Both lines centred: the date is wider than the time, so right-aligned the time sat off to one side.
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = platePadding,
                    ) {
                        CinemaText(text = time, role = TextRole.Display, tone = TextTone.Accent)
                        if (date != null) {
                            CinemaText(text = date, role = TextRole.BodySmall, tone = TextTone.Secondary)
                        }
                    }
                }
            } else {
                val fillModifier =
                    when (background) {
                        ClockBackground.NONE -> Modifier
                        ClockBackground.LIGHT -> Modifier.panel(PanelFill.Veil, PanelCorner.Card).then(platePadding)
                        ClockBackground.MEDIUM -> Modifier.panel(PanelFill.Dim, PanelCorner.Card).then(platePadding)
                        ClockBackground.GLASS -> Modifier
                    }
                Column(
                    // Both lines centred: the date is wider than the time, so right-aligned the time sat off to one side.
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = baseModifier.then(fillModifier),
                ) {
                    TvClockHaloText(text = time, role = TextRole.Display, tone = TextTone.Accent)
                    if (date != null) {
                        TvClockHaloText(text = date, role = TextRole.BodySmall, tone = TextTone.Secondary)
                    }
                }
            }
        }
    }
}

/**
 * Stacked [TvBackdropText] halo: one blurred shadow is too faint on bright artwork or video, so
 * drawing it [CLOCK_HALO_LAYERS] times darkens the halo behind the text (as MobileClock's HaloText).
 */
@Composable
private fun TvClockHaloText(
    text: String,
    role: TextRole,
    tone: TextTone,
) {
    Box {
        repeat(CLOCK_HALO_LAYERS) {
            TvBackdropText(text = text, role = role, tone = tone)
        }
    }
}

/** The time, in the system's 12/24 h format, ticking each second. For the player's controls. */
@Composable
fun TvClockText(modifier: Modifier = Modifier) {
    val time = TimeFormat.formatClockTime(Date(rememberClockTick()))
    CinemaText(text = time, role = TextRole.Heading, modifier = modifier)
}

/** The wall-clock time in milliseconds, new each second. */
@Composable
private fun rememberClockTick(): Long {
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            tick = System.currentTimeMillis()
            delay(1000L)
        }
    }
    return tick
}

/**
 * How far a screen's top-right item moves left for the clock: see [clearOfTvClock]. The clock sits
 * Spacing.xxl from the right edge, the safe margin a little further in.
 */
internal fun clockClearance(clockWidth: Dp): Dp = clockWidth + Spacing.xxl - Spacing.tvSafeMarginHorizontal + Spacing.lg

/** The clock's text size, as a multiple of the text's own size. */
private const val CLOCK_TEXT_SCALE = 1.25f

/** How many halo layers the clock draws behind its text, matching MobileClock. */
private const val CLOCK_HALO_LAYERS = 3
