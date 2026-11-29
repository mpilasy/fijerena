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
import java.util.regex.Pattern

/**
 * The TV app's baseline profile journeys (docs/plans/20261129_baseline-profile-plan.md). They need
 * a source and a profile on the emulator, but no particular source: they find the screens by their
 * structure and by test tags, never by titles (the emulator shows Malagasy). They never start
 * playback on purpose and never open Settings (it asks a PIN).
 *
 * Run them with scripts/generate-baseline-profiles.sh, not by hand.
 */
@RunWith(AndroidJUnit4::class)
class TvBaselineProfileGenerator {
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

    /** Home's rows, then the sections on the rail. */
    @Test
    fun browse() =
        rule.collect(packageName = PACKAGE, maxIterations = BROWSE_MAX_ITERATIONS) {
            val startedAt = SystemClock.uptimeMillis()
            startToHome()
            repeat(HOME_ROW_STEPS) {
                device.pressDPadDown()
                Thread.sleep(STEP_MS)
            }
            for (item in listOf("MOVIES", "TV_SHOWS", "SPORTS")) {
                if (openFromRail(item)) {
                    repeat(SECTION_ROW_STEPS) {
                        device.pressDPadDown()
                        Thread.sleep(STEP_MS)
                    }
                }
            }
            openFromRail("SEARCH")
            // No Live TV: it plays a preview of the last channel, and a journey never plays.
            outliveSafeMode(startedAt)
        }

    /** Starts the app cold and goes to Home: through "Who's Watching?" (OK on its focused profile) when it shows. */
    private fun MacrobenchmarkScope.startToHome() {
        pressHome()
        startActivityAndWait()
        val picker = By.res(PICKER_TAG)
        val home = By.res(railTag("HOME"))
        val deadline = SystemClock.uptimeMillis() + START_TIMEOUT_MS
        while (!device.hasObject(picker) && !device.hasObject(home)) {
            check(SystemClock.uptimeMillis() < deadline) { "Neither the profile picker nor Home showed" }
            Thread.sleep(POLL_MS)
        }
        if (device.hasObject(picker)) {
            check(device.wait(Until.hasObject(By.res(PICKER_TAG).hasDescendant(By.focused(true))), FOCUS_TIMEOUT_MS)) {
                "No profile has focus on the profile picker"
            }
            device.pressDPadCenter()
            check(device.wait(Until.gone(picker), START_TIMEOUT_MS)) { "The profile picker did not close" }
        }
        check(device.wait(Until.hasObject(home), START_TIMEOUT_MS)) { "Home did not open" }
        check(device.wait(Until.hasObject(By.scrollable(true)), START_TIMEOUT_MS)) { "Home shows no rows" }
        Thread.sleep(SETTLE_MS)
    }

    /**
     * Opens [item] (a RailItem name) from the rail: Left until focus is on the rail, Up to its top
     * (Profile; Up does not wrap), Down to the item by its place among the items shown, then OK.
     * The steps are counted: on a section screen UI Automator can read the rail's focus late, and
     * a journey that steered by it went past the item. False when the rail does not offer [item]
     * (the source has no such section, or the profile follows no team).
     */
    private fun MacrobenchmarkScope.openFromRail(
        item: String,
        settleMs: Long = SETTLE_MS,
    ): Boolean {
        val shown = RAIL_ORDER.filter { device.hasObject(By.res(railTag(it))) }
        val place = shown.indexOf(item)
        if (place < 0) return false
        focusRail()
        repeat(shown.size) {
            device.pressDPadUp()
            Thread.sleep(STEP_MS)
        }
        repeat(place) {
            device.pressDPadDown()
            Thread.sleep(STEP_MS)
        }
        device.pressDPadCenter()
        Thread.sleep(settleMs)
        return true
    }

    /** Left until a rail item has focus. Back once on the way closes a keyboard (Search). */
    private fun MacrobenchmarkScope.focusRail() {
        repeat(LEFT_STEPS) { step ->
            if (device.hasObject(By.res(RAIL_TAGS).focused(true))) return
            if (step == LEFT_STEPS / 2) device.pressBack() else device.pressDPadLeft()
            Thread.sleep(STEP_MS)
        }
        check(device.hasObject(By.res(RAIL_TAGS).focused(true))) { "Focus did not reach the rail" }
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
        const val PACKAGE = "org.njarasoa.fijerena"

        /** ProfilePickerScreen's tag. */
        const val PICKER_TAG = "profile_picker"

        /** TvNavRail's tag for each item: rail_<RailItem name>. */
        fun railTag(item: String) = "rail_$item"

        val RAIL_TAGS: Pattern = Pattern.compile("rail_.*")

        /** TvNavRail's items from the top, without Settings (at the bottom). */
        val RAIL_ORDER = listOf("PROFILE", "HOME", "SEARCH", "LIVE_TV", "MOVIES", "TV_SHOWS", "SPORTS")

        const val BROWSE_MAX_ITERATIONS = 5
        const val STARTUP_MAX_ITERATIONS = 5

        // SafeMode.HEALTHY_AFTER_MS (30 s) and a margin.
        const val SAFE_MODE_HEALTHY_MS = 31_000L
        const val HOME_ROW_STEPS = 10
        const val SECTION_ROW_STEPS = 3
        const val LEFT_STEPS = 20
        const val START_TIMEOUT_MS = 30_000L
        const val FOCUS_TIMEOUT_MS = 10_000L
        const val POLL_MS = 200L
        const val STEP_MS = 400L
        const val SETTLE_MS = 2_500L
    }
}
