package org.njarasoa.fijerena.core.network.sync

import android.util.Log
import androidx.work.ListenableWorker
import kotlinx.coroutines.CancellationException

/**
 * The call that the catalogue and guide jobs make when they end (the background sync ping plan): one
 * push-only live sync call, so a device that nobody opens still reports its version and its last
 * sync. The jobs live here, the sync manager in the UI module that depends on this one, so the app
 * puts the call in [handler] when it starts. Without a handler (a test, a build that has no live
 * sync) nothing happens.
 *
 * The jobs run it inline in `doWork()`, inside the foreground service they already hold: work
 * started anywhere else does not survive Doze.
 */
object BackgroundPing {
    private const val TAG = "BackgroundPing"

    @Volatile
    var handler: (suspend () -> Unit)? = null

    /**
     * Runs the ping when a job's [result] is a success, and returns [result] as it was: the ping
     * never changes what the job reports, and an error in it is only logged.
     */
    suspend fun after(result: ListenableWorker.Result): ListenableWorker.Result {
        if (result != ListenableWorker.Result.success()) return result
        val ping = handler ?: return result
        try {
            ping()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background ping failed: ${e.message}")
        }
        return result
    }
}
