package org.njarasoa.fijerena.ui.components

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyPress
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.components.MenuAction
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.robolectric.RobolectricTestRunner
import android.view.KeyEvent as AndroidKeyEvent

/**
 * A held OK opens a row's menu while the key is still down: its repeats and its release must not
 * run the first action. A new press still does.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class TvActionMenuHeldOkTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var ran = 0

    private fun setMenu() {
        composeTestRule.setContent {
            TvActionMenu(
                title = "RTP 1 HD",
                actions = listOf(MenuAction(CinemaIcons.CheckCircle, "Mark as watched") { ran++ }),
                onDismiss = {},
            )
        }
        composeTestRule.waitForIdle()
    }

    private fun ok(
        action: Int,
        repeat: Int,
    ) {
        composeTestRule
            .onNode(isFocused())
            .performKeyPress(KeyEvent(AndroidKeyEvent(0L, 0L, action, AndroidKeyEvent.KEYCODE_DPAD_CENTER, repeat)))
        composeTestRule.waitForIdle()
    }

    @Test
    fun `the repeats and the release of the opening press run nothing`() {
        setMenu()
        ok(AndroidKeyEvent.ACTION_DOWN, 3)
        ok(AndroidKeyEvent.ACTION_DOWN, 4)
        ok(AndroidKeyEvent.ACTION_UP, 0)
        assertEquals(0, ran)
    }

    @Test
    fun `a new press after that runs the action`() {
        setMenu()
        ok(AndroidKeyEvent.ACTION_DOWN, 3)
        ok(AndroidKeyEvent.ACTION_UP, 0)
        ok(AndroidKeyEvent.ACTION_DOWN, 0)
        ok(AndroidKeyEvent.ACTION_UP, 0)
        assertEquals(1, ran)
    }

    @Test
    fun `a first press with no held key runs the action`() {
        setMenu()
        ok(AndroidKeyEvent.ACTION_DOWN, 0)
        ok(AndroidKeyEvent.ACTION_UP, 0)
        assertEquals(1, ran)
    }
}
