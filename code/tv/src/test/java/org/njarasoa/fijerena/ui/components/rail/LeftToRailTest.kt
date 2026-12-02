package org.njarasoa.fijerena.ui.components.rail

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.testing.FocusWalk
import org.robolectric.RobolectricTestRunner

/**
 * [leftToRail] remembers the item for the rail's Right, and forgets it when the item leaves the
 * screen (an empty state that the content replaces), so the rail never returns to a gone item.
 */
@RunWith(RobolectricTestRunner::class)
class LeftToRailTest {
    @get:Rule
    val rule = createComposeRule()

    private val walk = FocusWalk(rule)

    @Test
    fun `the rail forgets an item that leaves the screen`() {
        val rail = TvNavRailState()
        val shown = mutableStateOf(true)
        val item = FocusRequester()
        rule.setContent {
            CompositionLocalProvider(LocalTvNavRail provides rail) {
                Row {
                    if (shown.value) {
                        Box(modifier = Modifier.focusRequester(item).leftToRail().focusable()) { BasicText("Empty") }
                    }
                    Box(modifier = Modifier.focusable()) { BasicText("Other") }
                }
            }
        }
        rule.runOnIdle { item.requestFocus() }
        walk.awaitFocused("Empty")
        rule.runOnIdle { assertNotNull(rail.returnTo) }

        rule.runOnIdle { shown.value = false }

        rule.runOnIdle { assertNull(rail.returnTo) }
    }
}
