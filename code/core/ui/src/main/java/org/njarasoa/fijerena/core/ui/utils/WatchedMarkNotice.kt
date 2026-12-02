package org.njarasoa.fijerena.core.ui.utils

import android.content.Context
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.ui.R

/**
 * Says that a watched mark failed ([AppNotices]): the server of a source that keeps watched state
 * there (Jellyfin) refused it or did not answer. The same words as a failed season or show mark,
 * then the cause in plain words (raw for a Nerd). Nothing changed.
 */
fun showWatchedMarkFailure(
    context: Context,
    error: Throwable,
) {
    val appContext = context.applicationContext
    AppNotices.show(
        appContext.getString(R.string.watched_mark_many_failed) + "\n" +
            friendlyErrorMessage(error, appContext, AppSettings(appContext).isNerdMode),
    )
}
