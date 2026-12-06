package org.njarasoa.fijerena.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.sync.MoveBlock
import org.njarasoa.fijerena.core.network.sync.MoveState
import org.njarasoa.fijerena.core.network.sync.OldServerState
import org.njarasoa.fijerena.core.ui.viewmodels.SyncSettingsViewModel.MoveUi
import org.njarasoa.fijerena.testing.FocusWalk
import org.njarasoa.fijerena.testing.down
import org.njarasoa.fijerena.testing.left
import org.njarasoa.fijerena.testing.right
import org.njarasoa.fijerena.testing.up
import org.njarasoa.fijerena.ui.components.buttons.CinemaDangerButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaSecondaryButton
import org.njarasoa.fijerena.ui.components.input.rememberNavReturnFocus
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.theme.FirstVideoPlayerTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TV Live Sync, the move rows (the sync server move plan) above Leave, laid out as SyncSettingsScreen
 * lays them out (in a scrolling column): Down from the control above goes to Purge old server (or
 * Forget old server), then to Move to another server (disabled, but still a focus stop so its reason
 * shows), then to Leave; Up goes back the same way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class LiveSyncMoveFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private val walk = FocusWalk(rule)

    @Test
    fun `old server and move rows sit above Leave`() =
        walkOldServerRow(OldServerState.NotMoved(listOf("Living Room TV")), "Purge old server")

    @Test
    fun `an old server without purge offers Forget in the same place`() = walkOldServerRow(OldServerState.NoPurge, "Forget old server")

    private fun walkOldServerRow(
        state: OldServerState,
        button: String,
    ) {
        val moveUi =
            MoveUi(
                block = MoveBlock.OldServerLeft,
                blockLoaded = true,
                oldServer = "https://old.example.com",
                oldServerState = state,
            )
        rule.setContent {
            FirstVideoPlayerTheme {
                val moveFocus = remember { FocusRequester() }
                val start = remember { FocusRequester() }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CinemaSecondaryButton(onClick = {}, text = "Start", modifier = Modifier.focusRequester(start))
                    OldServerPanel(
                        address = moveUi.oldServer!!,
                        moveUi = moveUi,
                        action = oldServerAction(moveUi),
                        onPurge = {},
                        onForget = {},
                    )
                    MovePanel(moveUi = moveUi, onMove = {}, onCancel = {}, moveFocus = moveFocus)
                    CinemaDangerButton(onClick = {}, text = "Leave the sync group", modifier = Modifier.focusProperties { up = moveFocus })
                }
                LaunchedEffect(Unit) { start.requestFocusWithRetry() }
            }
        }

        walk.awaitFocused("Start")
        walk.run(
            down(button),
            down("Move to another server"),
            down("Leave the sync group"),
            up("Move to another server"),
            up(button),
            up("Start"),
        )
    }

    @Test
    fun `without an old server, Move follows the control above and Leave follows Move`() {
        val moveUi = MoveUi(block = MoveBlock.UpdateFirst(listOf("Living Room TV")), blockLoaded = true)
        rule.setContent {
            FirstVideoPlayerTheme {
                val moveFocus = remember { FocusRequester() }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CinemaSecondaryButton(onClick = {}, text = "Start")
                    MovePanel(moveUi = moveUi, onMove = {}, onCancel = {}, moveFocus = moveFocus)
                    CinemaDangerButton(onClick = {}, text = "Leave the sync group", modifier = Modifier.focusProperties { up = moveFocus })
                }
                LaunchedEffect(Unit) { moveFocus.requestFocusWithRetry() }
            }
        }

        walk.awaitFocused("Move to another server")
        walk.run(
            up("Start"),
            down("Move to another server"),
            down("Leave the sync group"),
            up("Move to another server"),
        )
    }

    @Test
    fun `while a move runs, Cancel move sits right of Move, and Down from it goes to Leave`() = walkCancelRow(canCancel = true)

    @Test
    fun `a disabled Cancel move is still a focus stop, so its reason shows`() = walkCancelRow(canCancel = false)

    private fun walkCancelRow(canCancel: Boolean) {
        val moveUi = MoveUi(move = MoveState.Running(MoveState.Stage.COPYING, canCancel = canCancel), blockLoaded = true)
        rule.setContent {
            FirstVideoPlayerTheme {
                val moveFocus = remember { FocusRequester() }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MovePanel(moveUi = moveUi, onMove = {}, onCancel = {}, moveFocus = moveFocus)
                    CinemaDangerButton(onClick = {}, text = "Leave the sync group", modifier = Modifier.focusProperties { up = moveFocus })
                }
                LaunchedEffect(Unit) { moveFocus.requestFocusWithRetry() }
            }
        }

        walk.awaitFocused("Move to another server")
        walk.run(
            right("Cancel move"),
            down("Leave the sync group"),
            up("Move to another server"),
            right("Cancel move"),
        )
    }

    @Test
    fun `when a move started from the dialog ends, focus lands on Move, never on nothing`() {
        var moveUi by mutableStateOf(MoveUi(move = MoveState.Running(MoveState.Stage.COPYING, canCancel = true), blockLoaded = true))
        var startedHere by mutableStateOf(true)
        lateinit var focusManager: FocusManager
        rule.setContent {
            FirstVideoPlayerTheme {
                focusManager = LocalFocusManager.current
                val moveFocus = remember { FocusRequester() }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    moveUi.oldServer?.let { address ->
                        OldServerPanel(
                            address = address,
                            moveUi = moveUi,
                            action = oldServerAction(moveUi),
                            onPurge = {},
                            onForget = {},
                        )
                    }
                    MovePanel(moveUi = moveUi, onMove = {}, onCancel = {}, moveFocus = moveFocus)
                    CinemaDangerButton(onClick = {}, text = "Leave the sync group", modifier = Modifier.focusProperties { up = moveFocus })
                }
                MoveStartFocusEffect(
                    dialogOpen = false,
                    move = moveUi.move,
                    startedHere = startedHere,
                    moveFocus = moveFocus,
                    onEnded = { startedHere = false },
                )
            }
        }
        walk.awaitFocused("Move to another server")

        // Focus goes away during the move; then the move ends and the Old Server row comes in above.
        rule.runOnIdle { focusManager.clearFocus(force = true) }
        moveUi =
            MoveUi(
                move = MoveState.Done,
                block = MoveBlock.OldServerLeft,
                blockLoaded = true,
                oldServer = "https://old.example.com",
                oldServerState = OldServerState.NotMoved(listOf("Living Room TV")),
            )

        walk.awaitFocused("Move to another server")
        walk.run(down("Leave the sync group"), up("Move to another server"), up("Purge old server"))
        rule.runOnIdle { assertFalse(startedHere) }
    }

    @Test
    fun `when a move ends and the Old Server row comes in above, the focused Move stays on screen`() {
        var moveUi by mutableStateOf(MoveUi(move = MoveState.Running(MoveState.Stage.COPYING, canCancel = true), blockLoaded = true))
        rule.setContent {
            FirstVideoPlayerTheme {
                val moveFocus = remember { FocusRequester() }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    // The rows above the move rows (status, switches, devices).
                    Spacer(Modifier.height(ROWS_ABOVE))
                    moveUi.oldServer?.let { address ->
                        // A tall Old Server row: many devices not moved yet.
                        Spacer(Modifier.height(ROWS_ABOVE))
                        OldServerPanel(
                            address = address,
                            moveUi = moveUi,
                            action = oldServerAction(moveUi),
                            onPurge = {},
                            onForget = {},
                        )
                    }
                    MovePanel(moveUi = moveUi, onMove = {}, onCancel = {}, moveFocus = moveFocus)
                    CinemaDangerButton(onClick = {}, text = "Leave the sync group", modifier = Modifier.focusProperties { up = moveFocus })
                }
                LaunchedEffect(Unit) { moveFocus.requestFocusWithRetry() }
            }
        }
        walk.awaitFocused("Move to another server")
        rule.onNodeWithText("Move to another server").assertIsDisplayed()

        // In one frame: Done, Move disabled by the old server's block, and the Old Server row above.
        moveUi =
            MoveUi(
                move = MoveState.Done,
                block = MoveBlock.OldServerLeft,
                blockLoaded = true,
                oldServer = "https://old.example.com",
                oldServerState = OldServerState.NotMoved(listOf("Living Room TV")),
            )

        walk.assertFocused("Move to another server")
        rule.onNodeWithText("Move to another server").assertIsDisplayed()
        walk.run(down("Leave the sync group"), up("Move to another server"))
    }

    private companion object {
        val ROWS_ABOVE = 400.dp
    }
}
