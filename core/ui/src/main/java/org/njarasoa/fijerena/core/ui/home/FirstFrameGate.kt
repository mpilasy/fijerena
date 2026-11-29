package org.njarasoa.fijerena.core.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CompletableDeferred

/**
 * Opens when Home has drawn its rows for the first time (the Home load plan, Phase 3). The loads
 * that this frame does not need (the sports sources, the TMDB charts under other rows, the
 * channels' Now lines, the reloads on return) wait for it, so the frame that composes every row
 * gets the CPU. It does not close again: a later reload starts at once.
 */
@Stable
class FirstFrameGate {
    private val drawn = CompletableDeferred<Unit>()

    /** Returns at once when the gate is open, else when [open] is called. */
    suspend fun await() {
        drawn.await()
    }

    fun open() {
        drawn.complete(Unit)
    }
}

/**
 * Opens [gate] at the frame after the one that shows the rows ([shown] true). This effect starts
 * when that frame's composition is applied; the next frame starts only after that frame was laid
 * out and drawn.
 */
@Composable
fun OpenAfterFirstFrame(
    gate: FirstFrameGate,
    shown: Boolean,
) {
    LaunchedEffect(gate, shown) {
        if (shown) {
            withFrameNanos { }
            gate.open()
        }
    }
}
