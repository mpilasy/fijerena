package org.njarasoa.fijerena.feature.profile

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModelFactory
import org.njarasoa.fijerena.feature.settings.SettingsScreen
import org.njarasoa.fijerena.testing.BackProbe
import org.njarasoa.fijerena.testing.SettingsFixture
import org.njarasoa.fijerena.testing.SettingsFocusTest
import org.njarasoa.fijerena.testing.SwitchHold
import org.robolectric.RobolectricTestRunner

/**
 * While a profile switch runs, Back leaves neither the picker nor Settings: a screen that closes
 * mid-switch cancelled the switch and left the previous profile's lists on screen.
 */
@RunWith(RobolectricTestRunner::class)
class ProfileSwitchBackTest : SettingsFocusTest() {
    private val hold = SwitchHold()
    private val probe = BackProbe()

    @After
    fun stopHold() = hold.stop()

    @Test
    fun `the picker holds Back while a switch runs and lets it go after`() {
        seed(SettingsFixture.ADMIN)
        hold.start()
        show { probe.Provide { ProfilePickerScreen(onProfileChosen = {}) } }
        rule.waitUntil(WAIT_MS) { rule.onAllNodesWithText("Guest").fetchSemanticsNodes().isNotEmpty() }
        assertFalse(probe.held)

        walk.press(Key.DirectionRight)
        walk.press(Key.DirectionCenter)
        rule.onNodeWithText("Switching to Guest…").assertExists()
        assertTrue(probe.held)

        hold.release()
        rule.waitUntil(WAIT_MS) { rule.runOnIdle { !probe.held } }
    }

    @Test
    fun `Settings holds Back while a switch runs and lets it go after`() {
        seed(SettingsFixture.ADMIN)
        hold.start()
        lateinit var owner: ViewModelStoreOwner
        showSettings {
            owner = checkNotNull(LocalViewModelStoreOwner.current)
            probe.Provide { SettingsScreen(onBack = {}, onProviderChanged = {}) }
        }
        val profiles = ViewModelProvider(owner, SettingsViewModelFactory(context))[ProfilesViewModel::class.java]
        // Focus is on the rail: Back there leaves Settings, so no handler is on.
        assertFalse(probe.held)

        rule.runOnUiThread { profiles.switchTo(SettingsFixture.GUEST, onSwitched = {}) }
        rule.waitUntil(WAIT_MS) { rule.runOnIdle { profiles.switchingTo.value != null } }
        rule.waitForIdle()
        assertTrue(probe.held)

        hold.release()
        rule.waitUntil(WAIT_MS) { rule.runOnIdle { profiles.switchingTo.value == null } }
        rule.waitForIdle()
        assertFalse(probe.held)
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
