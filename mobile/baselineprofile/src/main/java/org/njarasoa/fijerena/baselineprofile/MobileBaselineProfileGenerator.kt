package org.njarasoa.fijerena.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The phone app's baseline profile journeys (docs/plans/20261129_baseline-profile-plan.md). They
 * need a source on the emulator, but no particular source: they find the screens by their
 * structure and by test tags, never by titles (the emulator shows Malagasy). They never start
 * playback on purpose and never open Settings (it asks a PIN). The phone has no profile picker at
 * start.
 *
 * Run them with scripts/generate-baseline-profiles.sh, not by hand.
 */
@RunWith(AndroidJUnit4::class)
class MobileBaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** Cold start to Home's rows: this part also goes into the start-up profile. */
    @Test
    fun startup() =
        rule.collect(packageName = PACKAGE, maxIterations = STARTUP_MAX_ITERATIONS, includeInStartupProfile = true) {
            val startedAt = SystemClock.uptimeMillis()
            startToHome()
            outliveSafeMode(startedAt)
        }

    /** Home's rows, then the bottom bar's sections. */
    @Test
    fun browse() =
        rule.collect(packageName = PACKAGE, maxIterations = BROWSE_MAX_ITERATIONS) {
            val startedAt = SystemClock.uptimeMillis()
            startToHome()
            repeat(HOME_SWIPES) { swipeUp() }
            for (tab in listOf("MOVIES", "TV_SHOWS", "SPORTS")) {
                if (openTab(tab)) repeat(SECTION_SWIPES) { swipeUp() }
            }
            // No Live TV: it plays a docked preview of the last channel, and a journey never plays.
            outliveSafeMode(startedAt)
        }

    /** Starts the app cold and opens the Home tab (the app opens on the tab used last). */
    private fun MacrobenchmarkScope.startToHome() {
        pressHome()
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.res(tabTag("HOME"))), START_TIMEOUT_MS)) {
            "The bottom bar did not show (no source on this device?)"
        }
        openTab("HOME")
        check(device.wait(Until.hasObject(By.scrollable(true)), START_TIMEOUT_MS)) { "Home shows no rows" }
    }

    /** Taps [tab] (a MobileTab name) on the bottom bar. False when the bar does not offer it. */
    private fun MacrobenchmarkScope.openTab(
        tab: String,
        settleMs: Long = SETTLE_MS,
    ): Boolean {
        val button = device.findObject(By.res(tabTag(tab))) ?: return false
        button.click()
        Thread.sleep(settleMs)
        return true
    }

    /** One slow swipe up in the middle of the screen, clear of the bottom bar. */
    private fun MacrobenchmarkScope.swipeUp() {
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight * 7 / 10, x, device.displayHeight * 3 / 10, SWIPE_STEPS)
        Thread.sleep(STEP_MS)
    }

    /**
     * Keeps the app open until [SAFE_MODE_HEALTHY_MS] after [startedAt]. The rule stops the app
     * after each run, and the app goes into safe mode after 3 launches in a row that end within
     * 30 s (SafeMode.HEALTHY_AFTER_MS in core/player).
     */
    private fun outliveSafeMode(startedAt: Long) {
        val left = startedAt + SAFE_MODE_HEALTHY_MS - SystemClock.uptimeMillis()
        if (left > 0) Thread.sleep(left)
    }

    private companion object {
        const val PACKAGE = "org.njarasoa.fijerena.mobile"

        /** MobileBottomBar's tag for each tab: tab_<MobileTab name>. */
        fun tabTag(tab: String) = "tab_$tab"

        const val BROWSE_MAX_ITERATIONS = 5
        const val STARTUP_MAX_ITERATIONS = 5

        // SafeMode.HEALTHY_AFTER_MS (30 s) and a margin.
        const val SAFE_MODE_HEALTHY_MS = 31_000L
        const val HOME_SWIPES = 6
        const val SECTION_SWIPES = 2

        /** About 0.1 s a swipe (5 ms a step): a scroll, not a fling. */
        const val SWIPE_STEPS = 20
        const val START_TIMEOUT_MS = 30_000L
        const val STEP_MS = 500L
        const val SETTLE_MS = 2_500L
    }
}
