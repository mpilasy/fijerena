package org.njarasoa.fijerena.feature.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.components.PinSession
import org.njarasoa.fijerena.testing.FocusStep
import org.njarasoa.fijerena.testing.SettingsFixture
import org.njarasoa.fijerena.testing.SettingsFocusTest
import org.njarasoa.fijerena.testing.back
import org.njarasoa.fijerena.testing.center
import org.njarasoa.fijerena.testing.down
import org.njarasoa.fijerena.testing.left
import org.njarasoa.fijerena.testing.right
import org.njarasoa.fijerena.testing.up
import org.robolectric.RobolectricTestRunner

/**
 * TV Settings → search (the browse polish plan, Phase 5): the field tops the rail; the results
 * show in the pane as the query is typed; Right enters them, OK opens the result's group with
 * focus on the result's row, scrolled into view (or the row's picker), Back clears the search with
 * focus back on the field. A result with no row on its page lands on the page's first row. An
 * Admin page asks the PIN first; a grown-up who is not an Admin finds no Admin row.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsSearchFocusTest : SettingsFocusTest() {
    /** From the focused resting field: OK opens it, [query] replaces the text, Search closes the keyboard. */
    private fun type(query: String) {
        walk.press(Key.DirectionCenter)
        val field = rule.onNode(hasSetTextAction())
        field.performTextReplacement(query)
        field.performImeAction()
        rule.waitForIdle()
        // The resting field again, not the text field.
        assertTrue(rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `an Admin finds a row, opens its section, and Back clears the search`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        type("night audio")
        // Focus is back on the field, which shows the query.
        walk.assertFocused("night audio")
        walk.run(
            // The result: the setting's name and its page.
            right("Night Audio / This Device"),
            // Down at the end of the results stays put.
            down("Night Audio"),
            // Back clears the search, focus on the field.
            back("Search Settings"),
            down("Your Profile"),
        )
        walk.run(up("Search Settings"))
        type("night audio")
        walk.run(
            right("Night Audio"),
            // OK shows This Device, focus on the Night Audio row; Left goes to its rail row.
            center("Night Audio"),
            left("This Device"),
        )
    }

    @Test
    fun `a result low on its page scrolls its row into view`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        type("shrink")
        walk.run(
            right("Shrink Database / Sources & Guide"),
            // The last row of Sources & Guide, below the pane's first screen.
            center("Shrink Database"),
        )
        rule.onNode(isFocused()).assertIsDisplayed()
        walk.run(
            up("Sports"),
            left("Sources & Guide"),
        )
    }

    @Test
    fun `a Parental Controls list result lands on its row`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        type("hidden titles")
        walk.run(
            right("Hidden Titles / Parental Controls"),
            center("Hidden Titles"),
            down("Exceptions"),
        )
    }

    @Test
    fun `a result with no row on its page lands on the page's first row`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        // The group's own name: Sync & Backup, on its first row.
        type("sync backup")
        walk.run(
            right("Sync & Backup"),
            center("Live Sync"),
        )
    }

    @Test
    fun `a result with a picker opens it, and the picker closes on its row`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        type("reminder")
        walk.run(
            right("Reminder Time / This Device"),
            center("10 minutes before"),
            left("Reminder Time"),
            left("This Device"),
        )
    }

    @Test
    fun `Left from the results goes back to the field`() {
        open(SettingsFixture.ADMIN)
        walk.run(up("Search Settings"))
        type("clock")
        walk.run(
            right("Show Clock / This Device"),
            left("clock"),
            right("Show Clock"),
        )
    }

    @Test
    fun `a grown-up finds its own rows and no Admin row`() {
        open(SettingsFixture.GUEST)
        walk.run(up("Search Settings"))
        type("night audio")
        rule.onNodeWithText("No setting matches").assertExists()
        // Nothing to enter: Right stays on the field.
        walk.run(right("night audio"))
        type("poster")
        walk.run(
            right("Poster in the Background / Your Profile"),
            // Your Profile's page, on the row.
            center("Poster in the Background"),
            left("Your Profile"),
        )
    }

    @Test
    fun `a result that opens a screen opens it`() {
        var logsOpened = false
        seed(SettingsFixture.GUEST)
        showSettings { SettingsScreen(onBack = {}, onDiagnostics = { logsOpened = true }, onProviderChanged = {}) }
        walk.run(up("Search Settings"))
        type("logs")
        walk.run(right("Logs / About"))
        walk.press(Key.DirectionCenter)
        assertTrue(logsOpened)
    }

    @Test
    fun `an Admin result asks the PIN first, and Cancel stays on the result`() {
        seed(SettingsFixture.ADMIN, pins = setOf(SettingsFixture.ADMIN))
        PinSession.onActiveProfile("")
        showSettings()
        walk.run(up("Search Settings"))
        type("night audio")
        walk.run(
            right("Night Audio"),
            center("1"),
            down("4"),
            down("7"),
            down("Erase"),
            down("Cancel"),
            center("Night Audio"),
            center("1"),
            FocusStep(Key.One, "1"),
            FocusStep(Key.Two, "1"),
            FocusStep(Key.Three, "1"),
            FocusStep(Key.Four, "Night Audio"),
        )
    }
}
