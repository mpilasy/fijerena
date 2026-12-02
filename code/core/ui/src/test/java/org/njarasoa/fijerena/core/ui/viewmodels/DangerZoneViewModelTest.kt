package org.njarasoa.fijerena.core.ui.viewmodels

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.ui.R

/** The Danger Zone's dialogs and steps (Admin → This Device), with a fake app behind them. */
@OptIn(ExperimentalCoroutinesApi::class)
class DangerZoneViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    /** Records each call in [calls], in order; "restart" is the screen's restart. */
    private class Fake : DangerZoneGateway {
        val calls = mutableListOf<String>()
        val group = MutableStateFlow(false)
        var playing = false
        var pin = false
        var leaveWorks = true
        var failClear = false
        var leaveGate: CompletableDeferred<Unit>? = null

        override val inSyncGroup = group

        override suspend fun isInSyncGroup() = group.value

        override fun isPlaying() = playing

        override fun hasPin() = pin

        override suspend fun flushPendingWrites() {
            calls += "flush"
        }

        override suspend fun clearImageCache() {
            calls += "clearImageCache"
        }

        override suspend fun clearCatalogue() {
            calls += "clearCatalogue"
            if (failClear) error("disk")
        }

        override suspend fun leaveSyncGroup(keepLinkOnFailure: Boolean): Boolean {
            calls += "leave(keep=$keepLinkOnFailure)"
            leaveGate?.await()
            return leaveWorks
        }

        override suspend fun resetSettings() {
            calls += "resetSettings"
        }

        override suspend fun wipeAppData() {
            calls += "wipe"
        }

        override fun notify(text: Int) {
            calls += "notify:$text"
        }
    }

    private val fake = Fake()
    private val restart = { fake.calls += "restart" }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun run(test: suspend TestScope.(DangerZoneViewModel) -> Unit) =
        runTest(dispatcher) {
            val viewModel = DangerZoneViewModel(fake)
            runCurrent()
            test(viewModel)
        }

    @Test
    fun `Restart App says that playback stops only while something plays`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESTART_APP)
            assertEquals(DangerDialog.RestartApp(playing = false), viewModel.dialog.value)
            assertEquals(R.string.settings_restart_app_confirm_message, dangerDialogText(viewModel.dialog.value!!)?.messageRes)

            viewModel.dismiss()
            fake.playing = true
            viewModel.open(DangerAction.RESTART_APP)
            assertEquals(DangerDialog.RestartApp(playing = true), viewModel.dialog.value)
            assertEquals(R.string.settings_restart_app_confirm_message_playing, dangerDialogText(viewModel.dialog.value!!)?.messageRes)
        }

    @Test
    fun `Cancel does nothing`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESTART_APP)
            viewModel.dismiss()
            runCurrent()
            assertNull(viewModel.dialog.value)
            assertEquals(emptyList<String>(), fake.calls)
        }

    @Test
    fun `Restart App saves the queued writes, then restarts`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESTART_APP)
            viewModel.confirm(restart)
            runCurrent()
            assertNull(viewModel.dialog.value)
            assertEquals(listOf("flush", "restart"), fake.calls)
        }

    @Test
    fun `a second OK while a step runs does nothing`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESTART_APP)
            viewModel.confirm(restart)
            viewModel.open(DangerAction.RESTART_APP)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("flush", "restart"), fake.calls)
        }

    @Test
    fun `the clears tell the result and do not restart`() =
        run { viewModel ->
            viewModel.open(DangerAction.CLEAR_IMAGE_CACHE)
            viewModel.confirm(restart)
            runCurrent()
            viewModel.open(DangerAction.CLEAR_CATALOGUE)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(
                listOf(
                    "clearImageCache",
                    "notify:${R.string.device_info_image_cache_cleared}",
                    "clearCatalogue",
                    "notify:${R.string.settings_clear_catalogue_done}",
                ),
                fake.calls,
            )
        }

    @Test
    fun `a failed clear says so`() =
        run { viewModel ->
            fake.failClear = true
            viewModel.open(DangerAction.CLEAR_CATALOGUE)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("clearCatalogue", "notify:${R.string.settings_clear_catalogue_failed}"), fake.calls)
        }

    @Test
    fun `Clear Guide Data only closes, the screen runs the guide's own clear`() =
        run { viewModel ->
            viewModel.open(DangerAction.CLEAR_GUIDE)
            viewModel.confirm(restart)
            runCurrent()
            assertNull(viewModel.dialog.value)
            assertEquals(emptyList<String>(), fake.calls)
        }

    @Test
    fun `Leave Sync Group shows only in a group, and leaves as Live Sync does`() =
        run { viewModel ->
            assertEquals(false, DangerAction.LEAVE_SYNC_GROUP in DangerAction.visible(viewModel.inSyncGroup.value))
            fake.group.value = true
            runCurrent()
            assertEquals(true, DangerAction.LEAVE_SYNC_GROUP in DangerAction.visible(viewModel.inSyncGroup.value))

            fake.leaveWorks = false
            viewModel.open(DangerAction.LEAVE_SYNC_GROUP)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("leave(keep=false)", "notify:${R.string.settings_leave_sync_group_unlisted}"), fake.calls)
        }

    @Test
    fun `Reset Settings resets, saves, then restarts`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESET_SETTINGS)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("resetSettings", "flush", "restart"), fake.calls)
        }

    @Test
    fun `Reset App asks the PIN when the profile has one, leaves the group, then wipes and restarts`() =
        run { viewModel ->
            fake.pin = true
            fake.group.value = true
            viewModel.open(DangerAction.RESET_APP)
            viewModel.confirm(restart)
            assertEquals(DangerDialog.ResetAppPin, viewModel.dialog.value)
            assertEquals(emptyList<String>(), fake.calls)

            fake.leaveGate = CompletableDeferred()
            viewModel.pinAccepted(restart)
            runCurrent()
            // No way out while it leaves the group.
            assertEquals(DangerDialog.ResetAppLeaving, viewModel.dialog.value)
            viewModel.dismiss()
            assertEquals(DangerDialog.ResetAppLeaving, viewModel.dialog.value)

            fake.leaveGate?.complete(Unit)
            runCurrent()
            assertEquals(listOf("leave(keep=true)", "wipe", "restart"), fake.calls)
        }

    @Test
    fun `Reset App without a PIN asks a second time, and out of a group does not leave`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESET_APP)
            viewModel.confirm(restart)
            assertEquals(DangerDialog.ResetAppConfirm, viewModel.dialog.value)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("wipe", "restart"), fake.calls)
        }

    @Test
    fun `Reset App asks whether to reset anyway when it can't leave the group`() =
        run { viewModel ->
            fake.group.value = true
            fake.leaveWorks = false
            viewModel.open(DangerAction.RESET_APP)
            viewModel.confirm(restart)
            viewModel.confirm(restart)
            runCurrent()
            assertEquals(DangerDialog.ResetAppLeaveFailed, viewModel.dialog.value)
            assertEquals(listOf("leave(keep=true)"), fake.calls)

            viewModel.confirm(restart)
            runCurrent()
            assertEquals(listOf("leave(keep=true)", "wipe", "restart"), fake.calls)
        }

    @Test
    fun `Cancel after a failed leave keeps everything`() =
        run { viewModel ->
            fake.group.value = true
            fake.leaveWorks = false
            viewModel.open(DangerAction.RESET_APP)
            viewModel.confirm(restart)
            viewModel.confirm(restart)
            runCurrent()
            viewModel.dismiss()
            runCurrent()
            assertNull(viewModel.dialog.value)
            assertEquals(listOf("leave(keep=true)"), fake.calls)
        }

    @Test
    fun `Back Up First's saved backup shows in the Reset App dialog`() =
        run { viewModel ->
            viewModel.open(DangerAction.RESET_APP)
            assertNull(dangerDialogText(viewModel.dialog.value!!)?.backedUpRes)
            viewModel.backedUp()
            assertEquals(DangerDialog.ResetApp(backedUp = true), viewModel.dialog.value)
            assertEquals(R.string.settings_reset_app_backed_up, dangerDialogText(viewModel.dialog.value!!)?.backedUpRes)
        }
}
