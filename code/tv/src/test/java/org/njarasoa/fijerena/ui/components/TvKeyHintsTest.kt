package org.njarasoa.fijerena.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.R
import org.robolectric.RobolectricTestRunner

/** The TV key hints: one line that reads as one description, never a focus stop. */
@RunWith(RobolectricTestRunner::class)
class TvKeyHintsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val hints =
        listOf(
            KeyHint(KeyLabel.OK, R.string.key_hint_watch),
            KeyHint(KeyLabel.LEFT, R.string.search_tab_categories),
            KeyHint(KeyLabel.HOLD_OK, R.string.key_hint_options),
        )

    private val description = "OK Watch, ◀ Categories, Hold OK Options"

    @Test
    fun `the hints read their keys and words in order`() {
        composeTestRule.setContent { TvKeyHints(hints) }
        composeTestRule.onNodeWithContentDescription(description).assertExists()
    }

    @Test
    fun `no hint is focusable`() {
        composeTestRule.setContent { TvKeyHints(hints) }
        composeTestRule.onAllNodes(isFocusable(), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `hidden hints say nothing`() {
        composeTestRule.setContent { TvKeyHints(hints, visible = false) }
        composeTestRule.onAllNodesWithContentDescription(description).assertCountEquals(0)
    }

    @Test
    fun `the hints hide while a notice shows`() {
        val notice = TvNoticeState().apply { text = "Joined" }
        composeTestRule.setContent {
            CompositionLocalProvider(LocalTvNotice provides notice) { TvKeyHints(hints) }
        }
        composeTestRule.onAllNodesWithContentDescription(description).assertCountEquals(0)
    }
}
