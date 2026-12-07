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
import androidx.compose.ui.unit.isSpecified
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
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
 * time in the accent colour, with the date under it in a smaller, secondary text, on a glass plate.
 */
@Composable
fun TvClockOverlay(state: TvClockState) {
    if (!state.visible) return
    val density = LocalDensity.current
    val tick = rememberClockTick()
    val time = TimeFormat.formatClockTime(Date(tick))
    val date = TimeFormat.formatClockDate(tick)
    Box(Modifier.fillMaxSize().padding(horizontal = Spacing.xxl, vertical = Spacing.xl)) {
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * CLOCK_TEXT_SCALE)) {
            GlassPanel(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .clearAndSetSemantics { contentDescription = "$time, $date" }
                        .onSizeChanged {
                            with(density) {
                                state.width = it.width.toDp()
                                state.height = it.height.toDp()
                            }
                        },
            ) {
                Column(
                    // Both lines centred: the date is wider than the time, so right-aligned the time sat off to one side.
                    horizontalAlignment = Alignment.CenterHorizontally,
                    // The time's line leaves more room above its digits than the date does below its
                    // letters: a smaller top padding centres the text in the plate.
                    modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.sm),
                ) {
                    CinemaText(text = time, role = TextRole.Display, tone = TextTone.Accent)
                    CinemaText(text = date, role = TextRole.BodySmall, tone = TextTone.Secondary)
                }
            }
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
