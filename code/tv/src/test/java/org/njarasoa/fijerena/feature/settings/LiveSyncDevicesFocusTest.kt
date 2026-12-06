package org.njarasoa.fijerena.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.sync.SyncWire
import org.njarasoa.fijerena.testing.FocusWalk
import org.njarasoa.fijerena.testing.down
import org.njarasoa.fijerena.testing.up
import org.njarasoa.fijerena.ui.components.buttons.CinemaSecondaryButton
import org.njarasoa.fijerena.ui.components.input.rememberNavReturnFocus
import org.njarasoa.fijerena.ui.theme.FirstVideoPlayerTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TV Live Sync, the Devices header inside the status card: it opens and closes with OK. Closed, Down
 * from it goes to Sync now (not to the nearest button, which was Full resync); Up comes back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class LiveSyncDevicesFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private val walk = FocusWalk(rule)

    @Test
    fun `a closed Devices header goes Down to Sync now, and OK opens the list again`() {
        rule.setContent {
            FirstVideoPlayerTheme {
                val syncNow = remember { FocusRequester() }
                val start = remember { FocusRequester() }
                Column {
                    CinemaSecondaryButton(onClick = {}, text = "Start", modifier = Modifier.focusRequester(start))
                    DevicesPanel(
                        devices = DEVICES,
                        nowPlaying = emptyMap(),
                        builds = emptyMap(),
                        reports = null,
                        returnFocus = rememberNavReturnFocus(),
                        downWhenClosed = syncNow,
                        onRename = {},
                        onLogs = {},
                        onRemove = {},
                    )
                    Row {
                        CinemaSecondaryButton(onClick = {}, text = "Full resync")
                        CinemaSecondaryButton(onClick = {}, text = "Sync now", modifier = Modifier.focusRequester(syncNow))
                    }
                }
                androidx.compose.runtime.LaunchedEffect(Unit) { start.requestFocus() }
            }
        }

        walk.awaitFocused("Start")
        // Open at first: Down goes to the header, then to the first row's action.
        walk.run(down("Devices"), down("Rename"))
        walk.run(up("Devices"))
        walk.press(Key.DirectionCenter)
        rule.onNodeWithText("Phone").assertDoesNotExist()
        walk.run(down("Sync now"), up("Devices"))
        walk.press(Key.DirectionCenter)
        rule.onNodeWithText("Phone").assertExists()
    }

    private companion object {
        const val NOW = 1_800_000_000_000L

        val DEVICES =
            listOf(
                SyncWire.Device("this-device", "Living room TV", createdAt = 1, lastSeen = NOW, revoked = false, current = true),
                SyncWire.Device("other-device", "Phone", createdAt = 2, lastSeen = NOW, revoked = false, current = false),
            )
    }
}
