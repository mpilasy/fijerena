package org.njarasoa.fijerena.core.ui.sync

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.utils.AppNotices

/**
 * Shows the one-time notice when another device removed this one from its sync group, once
 * [canShow] is true. Lives in its own composable and maps to the boolean alone, so sync progress
 * updates never recompose the host screen.
 */
@Composable
fun SyncRemovedNotice(canShow: Boolean) {
    val app = LocalContext.current.applicationContext as Application
    val resources = LocalResources.current
    val manager = remember(app) { SyncManager.getInstance(app) }
    val removed by remember(manager) { manager.status.map { it.removedFromGroup }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(removed, canShow) {
        if (removed && canShow) {
            manager.acknowledgeRemoved()
            AppNotices.show(resources.getString(R.string.sync_error_revoked))
        }
    }
}
