package org.njarasoa.fijerena.feature.profile

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.feature.settings.MobileProfileEditScreen
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/**
 * While a profile switch runs, Back leaves neither the profile sheet nor the profile page: a
 * screen that closes mid-switch cancelled the switch and left the previous profile's lists on
 * screen. Both leave on Back when no switch runs.
 */
@RunWith(RobolectricTestRunner::class)
class ProfileSwitchBackTest {
    @get:Rule
    val rule = createComposeRule()

    private val switchingTo = MutableStateFlow<String?>(null)
    private val profiles =
        listOf(
            ProfileUi(id = "main", name = "Main", colorIndex = 0, isActive = true),
            ProfileUi(id = "kid", name = "Kid", colorIndex = 1, isActive = false),
        )
    private val viewModel =
        mockk<ProfilesViewModel>(relaxed = true) {
            every { this@mockk.profiles } returns MutableStateFlow(this@ProfileSwitchBackTest.profiles)
            every { this@mockk.switchingTo } returns this@ProfileSwitchBackTest.switchingTo
            every { leavingChild } returns MutableStateFlow(null)
            every { filterSources(any()) } returns flowOf(emptyList())
            every { profileSources(any()) } returns flowOf(emptyList())
        }

    @Test
    fun `the profile sheet stays open on Back while a switch runs`() {
        var dismissed = 0
        rule.setContent { ProfileSheet(viewModel, onProfileChosen = {}, onDismiss = { dismissed++ }, onSettings = {}) }
        rule.onNodeWithText("Kid").assertExists()

        switchingTo.value = "Kid"
        rule.waitForIdle()
        rule.onNodeWithText("Switching to Kid…").assertExists()
        pressBackOnSheet()
        assertEquals("Back closed the sheet while the switch ran", 0, dismissed)

        switchingTo.value = null
        rule.waitForIdle()
        pressBackOnSheet()
        rule.waitForIdle()
        assertEquals("Back closes the sheet when no switch runs", 1, dismissed)
    }

    @Test
    fun `the profile page stays on Back while a switch runs`() {
        var left = 0
        lateinit var dispatcher: OnBackPressedDispatcher
        rule.setContent {
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            MobileProfileEditScreen(profileId = "kid", viewModel = viewModel, onBack = { left++ }, onProfileSwitched = {})
        }

        switchingTo.value = "Kid"
        rule.waitForIdle()
        rule.runOnUiThread { dispatcher.onBackPressed() }
        assertEquals("Back left the page while the switch ran", 0, left)

        switchingTo.value = null
        rule.waitForIdle()
        rule.runOnUiThread { dispatcher.onBackPressed() }
        assertEquals("Back leaves the page when no switch runs", 1, left)
    }

    private fun pressBackOnSheet() {
        rule.runOnUiThread { checkNotNull(ShadowDialog.getLatestDialog()).onBackPressed() }
        rule.waitForIdle()
    }
}
