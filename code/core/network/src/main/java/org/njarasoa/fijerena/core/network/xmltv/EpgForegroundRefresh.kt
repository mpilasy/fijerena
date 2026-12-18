package org.njarasoa.fijerena.core.network.xmltv

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import java.util.concurrent.TimeUnit
import androidx.work.NetworkType as WorkNetworkType

/**
 * While the app is open, refreshes the guides that run out soon. The periodic `epg_sync` work can
 * wait for an idle device (a device with little memory), and a device in use is rarely idle, so
 * its guides went empty or stale.
 *
 * [FIRST_CHECK_DELAY_MS] after the app comes to the foreground, and then each [CHECK_EVERY_MS]
 * while it stays there, [check] looks at the guide sources that [EpgSyncWorker] keeps fresh (the
 * enabled ones of the profile's sources, [GuideScope]). When one is due by
 * [EpgRefreshSchedule.isDueInForeground], it enqueues one [EpgSyncWorker] run without the idle
 * constraint: unique work [WORK_NAME] with `KEEP`, so a run that waits or runs is not doubled, and
 * at most one each [MIN_GAP_MS]. The periodic work does not change.
 *
 * A source that has no download yet (an index built again empty for a new version, a new source)
 * downloads on any network, mobile data too: an empty guide must not wait for Wi-Fi.
 */
class EpgForegroundRefresh internal constructor(
    private val dueSources: suspend () -> List<EpgSourceEntity>,
    private val enqueue: (anyNetwork: Boolean) -> Unit,
    private val isPlaybackActive: () -> Boolean = { false },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private var lastEnqueuedAtMs: Long? = null

    /**
     * Enqueues the refresh when no playback is active, a guide source is due, and the last one is
     * [MIN_GAP_MS] or more ago; true when it did.
     */
    internal suspend fun check(): Boolean =
        mutex.withLock {
            val now = nowMs()
            val last = lastEnqueuedAtMs
            val enqueued =
                if (isPlaybackActive()) {
                    Log.i(TAG, "Playback active: deferring foreground guide refresh")
                    false
                } else if (last != null && now - last < MIN_GAP_MS) {
                    false
                } else {
                    val sources = dueSources()
                    if (sources.isEmpty()) {
                        false
                    } else {
                        Log.i(TAG, "${sources.size} guide source(s) run out soon or are due: refresh enqueued")
                        enqueue(sources.any { it.lastIngestedAtMs == 0L })
                        lastEnqueuedAtMs = now
                        true
                    }
                }
            enqueued
        }

    /** The checks while the app is in the foreground: the first one after a delay, so not during start-up. */
    private suspend fun checkWhileOpen() {
        delay(FIRST_CHECK_DELAY_MS)
        while (true) {
            val deferredForPlayback = isPlaybackActive()
            try {
                if (deferredForPlayback) {
                    Log.i(TAG, "Playback active: deferring foreground guide refresh")
                } else {
                    check()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Guide check failed", e)
                CrashLog.record("guide check (app open) failed", e)
            }
            delay(if (deferredForPlayback) DEFER_WHILE_PLAYING_MS else CHECK_EVERY_MS)
        }
    }

    companion object {
        private const val TAG = "EpgForegroundRefresh"

        /** The unique work name of the refresh this class enqueues. */
        const val WORK_NAME = "epg_sync_foreground"

        /** The minimum time between two refreshes this class enqueues. */
        internal const val MIN_GAP_MS = 60 * 60_000L

        /** The wait after the app comes to the foreground: start-up and the first screen come first. */
        internal const val FIRST_CHECK_DELAY_MS = 30_000L

        /** The time between two checks while the app stays in the foreground. */
        internal const val CHECK_EVERY_MS = 60 * 60_000L

        /** Retry delay when a foreground guide refresh was deferred because playback is active. */
        internal const val DEFER_WHILE_PLAYING_MS = 5 * 60_000L

        /** Starts the checks each time the app comes to the foreground and stops them when it leaves. */
        fun install(
            app: Application,
            isPlaybackActive: () -> Boolean = { false },
        ) {
            val refresh =
                EpgForegroundRefresh(
                    dueSources = { dueSources(app) },
                    enqueue = { anyNetwork -> enqueue(WorkManager.getInstance(app), anyNetwork) },
                    isPlaybackActive = isPlaybackActive,
                )
            val scope = AppScopes.create("EpgForegroundRefresh", Dispatchers.IO)
            app.registerActivityLifecycleCallbacks(
                object : Application.ActivityLifecycleCallbacks {
                    // Main thread only, like every lifecycle callback.
                    private var started = 0
                    private var job: Job? = null

                    override fun onActivityStarted(activity: Activity) {
                        if (started++ == 0) job = scope.launch { refresh.checkWhileOpen() }
                    }

                    override fun onActivityStopped(activity: Activity) {
                        if (--started == 0) {
                            job?.cancel()
                            job = null
                        }
                    }

                    override fun onActivityCreated(
                        activity: Activity,
                        savedInstanceState: Bundle?,
                    ) = Unit

                    override fun onActivityResumed(activity: Activity) = Unit

                    override fun onActivityPaused(activity: Activity) = Unit

                    override fun onActivitySaveInstanceState(
                        activity: Activity,
                        outState: Bundle,
                    ) = Unit

                    override fun onActivityDestroyed(activity: Activity) = Unit
                },
            )
        }

        /** The due guide sources of the profile in use, each one time. */
        private suspend fun dueSources(context: Context): List<EpgSourceEntity> {
            val providerIds = GuideScope.searchedProviders(ProviderRepository(context).profileSourcesList()).map { it.id }
            val fileManager = EpgFileManager.getInstance(context)
            return EpgSyncWorker.sourcesToRefresh(providerIds) { fileManager.getForegroundDueSources(it) }
        }

        /**
         * One [EpgSyncWorker] run in foreground mode: a network that is not metered (Wi-Fi or
         * Ethernet, so no guide download on mobile data) and storage that is not low, but no idle
         * device. `KEEP`: a run that waits, retries or runs stays the only one.
         *
         * [anyNetwork]: a guide source has no download yet, so any network does. A run that
         * waits for Wi-Fi is then replaced; a run that runs stays.
         */
        internal fun enqueue(
            workManager: WorkManager,
            anyNetwork: Boolean = false,
        ) {
            val policy =
                if (anyNetwork && !isRunning(workManager)) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            val request =
                OneTimeWorkRequestBuilder<EpgSyncWorker>()
                    .setInputData(workDataOf(EpgSyncWorker.KEY_FOREGROUND to true))
                    .setConstraints(
                        Constraints
                            .Builder()
                            .setRequiredNetworkType(if (anyNetwork) WorkNetworkType.CONNECTED else WorkNetworkType.UNMETERED)
                            .setRequiresStorageNotLow(true)
                            .build(),
                    ).setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
                    .build()
            workManager.enqueueUniqueWork(WORK_NAME, policy, request)
        }

        private fun isRunning(workManager: WorkManager): Boolean =
            workManager.getWorkInfosForUniqueWork(WORK_NAME).get().any { it.state == WorkInfo.State.RUNNING }
    }
}
