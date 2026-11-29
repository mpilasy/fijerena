package org.njarasoa.fijerena.feature.home

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.home.FirstFrameGate
import org.njarasoa.fijerena.core.ui.home.OpenAfterFirstFrame
import org.robolectric.RobolectricTestRunner

/**
 * Home's loads that its first frame does not need (the sports reads, the charts under other rows,
 * the Now lines) wait for that frame: they start in the frame after the one that composes the
 * rows, so that frame was laid out and drawn first.
 */
@RunWith(RobolectricTestRunner::class)
class HomeFirstFrameTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var ready by mutableStateOf(false)

    // The frame count, the frame that composed the rows and the frame in which the load started.
    private var frame = 0
    private var rowsFrame: Int? = null
    private var loadFrame: Int? = null

    private fun setHome() {
        composeTestRule.mainClock.autoAdvance = false
        val gate = FirstFrameGate()
        composeTestRule.setContent {
            LaunchedEffect(Unit) { while (true) withFrameNanos { frame++ } }
            val shown = rememberHomeRowsShown(ready)
            OpenAfterFirstFrame(gate, shown)
            if (shown) SideEffect { if (rowsFrame == null) rowsFrame = frame }
            LaunchedEffect(Unit) {
                gate.await()
                loadFrame = frame
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `a secondary load does not start while the placeholder rows show`() {
        setHome()
        composeTestRule.mainClock.advanceTimeBy(HOME_ROWS_WAIT_MS - 100)

        assertNull(rowsFrame)
        assertNull(loadFrame)
    }

    @Test
    fun `a secondary load starts in the frame after the one that shows the rows`() {
        setHome()

        ready = true
        Snapshot.sendApplyNotifications()
        composeTestRule.mainClock.advanceTimeBy(100)

        assertEquals(rowsFrame!! + 1, loadFrame)
    }

    @Test
    fun `a secondary load starts after the rows show at the wait's cap`() {
        setHome()
        composeTestRule.mainClock.advanceTimeBy(HOME_ROWS_WAIT_MS + 100)

        assertEquals(rowsFrame!! + 1, loadFrame)
    }

    @Test
    fun `an open gate does not hold a later load`() =
        runBlocking {
            val gate = FirstFrameGate()
            gate.open()

            withTimeout(1_000) { gate.await() }
        }
}
