package org.njarasoa.fijerena.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.utils.TmdbPageLink
import org.njarasoa.fijerena.testing.FocusWalk
import org.robolectric.RobolectricTestRunner

/**
 * The Details tab's TMDB row: every profile sees the link; OK opens its QR code and Close brings
 * focus back to the row. Without a TMDB id only a Nerd sees the row, with "None".
 */
@RunWith(RobolectricTestRunner::class)
class TvTmdbLinkRowTest {
    @get:Rule
    val rule =
        androidx.compose.ui.test.junit4
            .createComposeRule()

    private val walk = FocusWalk(rule)

    @Test
    fun `OK opens the QR code and Close returns to the row`() {
        rule.setContent { TvTmdbLinkRow(link = TmdbPageLink.of("9502", isShow = false)) }
        rule.onNodeWithContentDescription("Open the TMDB page").performSemanticsAction(SemanticsActions.RequestFocus)
        assertTrue(walk.focusedText().contains("Open the TMDB page"))

        walk.press(Key.DirectionCenter)
        walk.assertFocused("Close")
        rule.onNodeWithText("Scan the code with a phone camera to open this page.").assertExists()

        walk.press(Key.DirectionCenter)
        rule.waitForIdle()
        assertTrue(walk.focusedText().contains("Open the TMDB page"))
    }

    @Test
    fun `without an id only a Nerd sees the row`() {
        rule.setContent {
            CompositionLocalProvider(LocalNerd provides true) { TvTmdbLinkRow(link = null) }
        }
        rule.onNodeWithText("None").assertExists()
    }

    @Test
    fun `without an id a profile that is not a Nerd sees no row`() {
        rule.setContent { TvTmdbLinkRow(link = null) }
        rule.onNodeWithText("TMDB:").assertDoesNotExist()
    }
}
