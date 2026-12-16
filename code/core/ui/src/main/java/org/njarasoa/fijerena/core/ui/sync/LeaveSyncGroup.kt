package org.njarasoa.fijerena.core.ui.sync

import android.app.Application
import org.njarasoa.fijerena.core.network.sync.NowPlayingStore
import org.njarasoa.fijerena.core.network.sync.PinRequests
import org.njarasoa.fijerena.core.network.sync.PlayRequests
import org.njarasoa.fijerena.core.network.sync.SyncAccountManager

/**
 * Leaves the live sync group, the same steps from Live Sync and from the Danger Zone: a last
 * "stopped" for what plays (best effort, while still linked, so other devices drop this one's
 * line now), a last sync pass, then [SyncAccountManager.leave]. Local data stays. Returns true
 * when the server took this device off the group's list; see [SyncAccountManager.leave] for
 * [keepLinkOnFailure].
 */
suspend fun leaveSyncGroup(
    app: Application,
    keepLinkOnFailure: Boolean = false,
): Boolean {
    NowPlayingPublisher.getInstance(app).stopBeforeLeaving()
    val manager = SyncManager.getInstance(app)
    manager.flush()
    val removed = manager.whileLeaving { SyncAccountManager(app).leave(keepLinkOnFailure) }
    // Unlinked unless the link was kept: SyncAccountManager.leave decides it the same way.
    if (removed || !keepLinkOnFailure) {
        clearSyncSessionState()
        manager.onLinkChanged()
    }
    return removed
}

/** Drops volatile in-memory state from the group this device just left or was removed from. */
internal fun clearSyncSessionState() {
    NowPlayingStore.clear()
    PinRequests.clear()
    PlayRequests.clear()
}
