package org.njarasoa.fijerena.feature.contentselection

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.feature.contentselection.components.HomeRow
import org.robolectric.RobolectricTestRunner

/** Down from the Home header returns to the first row, also after that row scrolled its first card out of the list. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeHeaderDownFocusTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `down from the header returns to the card the row had last`() {
        rule.setContent {
            val first = remember { FocusRequester() }
            val state = rememberLazyListState()
            Column(Modifier.size(width = 100.dp, height = 200.dp)) {
                Box(
                    Modifier
                        .size(10.dp)
                        .testTag("header")
                        .focusProperties { down = first }
                        .focusable(),
                )
                HomeRow(
                    title = "Shows",
                    items = (0 until 40).map { "c$it" },
                    key = { it },
                    listState = state,
                    firstItemFocus = first,
                ) { item, rowModifier ->
                    Box(
                        Modifier
                            .then(rowModifier)
                            .size(40.dp)
                            .testTag(item)
                            .focusable(),
                    )
                }
            }
            LaunchedEffect(Unit) { state.scrollToItem(30) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("c30").requestFocus()
        rule.waitForIdle()
        rule.onNodeWithTag("c30").assertIsFocused()

        rule.onNodeWithTag("c30").performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onNodeWithTag("header").assertIsFocused()

        rule.onNodeWithTag("header").performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithTag("c30").assertIsFocused()
    }
}
