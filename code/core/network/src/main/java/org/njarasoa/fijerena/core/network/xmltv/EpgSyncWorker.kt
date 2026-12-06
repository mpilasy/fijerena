package org.njarasoa.fijerena.core.network.xmltv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.njarasoa.fijerena.core.network.ErrorKind
import org.njarasoa.fijerena.core.network.R
import org.njarasoa.fijerena.core.network.StoredError
import org.njarasoa.fijerena.core.network.isDiskFull
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.sync.BackgroundPing
import org.njarasoa.fijerena.core.network.trySetForeground
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog

/**
 * WorkManager worker for background EPG sync (all device types).
 *
 * Refreshes the guide sources of every source of the profile in use that Search the guide reads
 * ([GuideScope]), all in one run: those due by their own interval ([EpgRefreshSchedule.isDue]).
 * A guide source that several sources read is in the run one time. It runs at the shortest
 * interval among every provider's guide sources (`EpgFileManager.scheduleAutoRefresh`).
 *
 * The one-time run that [EpgForegroundRefresh] starts while the app is open has [KEY_FOREGROUND]
 * set: it refreshes the sources [EpgRefreshSchedule.isDueInForeground] picks, read again when it
 * runs.
 *
 * Runs as a foreground service (setForeground()) to get past Doze, which blocks DNS on
 * Ethernet-connected TV boxes in overnight maintenance windows. WorkManager holds a wake lock for
 * all of doWork(), so processAllSources is called directly, not through RefreshQueue, to stay
 * inside it.
 */
class EpgSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.epg_sync_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                },
            )
        }
        val notification =
            NotificationCompat
                .Builder(applicationContext, CHANNEL_ID)
                .setContentTitle(applicationContext.getString(R.string.epg_sync_notification_title))
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
        return if (Build.VERSION.SDK_INT >= 34) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result = BackgroundPing.after(work())

    private suspend fun work(): Result {
        trySetForeground(TAG)

        // ConnectivityManager.activeNetwork can return null briefly on cold start while
        // the network stack initialises for the new process. Wait up to 15s before proceeding.
        val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val networkDeadline = System.currentTimeMillis() + 15_000L
        while (cm?.activeNetwork == null && System.currentTimeMillis() < networkDeadline) {
            Log.d(TAG, "doWork: waiting for active network...")
            delay(1_000L)
        }
        if (cm?.activeNetwork == null) {
            Log.w(TAG, "doWork: no active network after 15s — returning retry")
            CrashLog.note("guide refresh (background) failed", "No network after 15 s (attempt ${runAttemptCount + 1})")
            return if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }

        Log.i(TAG, "doWork: starting (attempt ${runAttemptCount + 1})")
        val fileManager = EpgFileManager.getInstance(applicationContext)
        val force = inputData.getBoolean("force", false)
        val foreground = inputData.getBoolean(KEY_FOREGROUND, false)

        val providerRepo = ProviderRepository(applicationContext)
        val providerIds = GuideScope.searchedProviders(providerRepo.profileSourcesList()).map { it.id }
        if (providerIds.isEmpty()) {
            Log.i(TAG, "doWork: the profile has no source with a guide, nothing to sync")
            return Result.success()
        }

        return try {
            // Routine maintenance: sweep orphaned catalog data left by deleted providers. Never
            // throws, so a full disk can't fail the guide refresh along with it. Not in the run
            // that starts while the app is open: the periodic run does it.
            if (!foreground) providerRepo.sweepOrphanedCatalogData(onlyIfPending = false)
            if (force) Log.i(TAG, "doWork: force=true, refreshing all sources of providers $providerIds")
            val staleSources =
                sourcesToRefresh(providerIds) {
                    when {
                        force -> fileManager.getAllSources(it)
                        foreground -> fileManager.getForegroundDueSources(it)
                        else -> fileManager.getStaleSources(it)
                    }
                }
            if (staleSources.isEmpty()) {
                Log.i(TAG, "doWork: all sources fresh, nothing to do")
                Result.success()
            } else {
                // Inline: the work must stay inside doWork() to keep the wake lock (Doze kills
                // local work too).
                Log.i(TAG, "doWork: refreshing ${staleSources.size} stale source(s)")
                fileManager.processAllSources(staleSources)
                val completed = fileManager.state.value as? EpgFileManager.MultiSourceState.Completed
                val errorCount = completed?.errors ?: 0

                if (errorCount == staleSources.size) {
                    val sourceDao = SettingsDatabase.getInstance(applicationContext).epgSourceDao()
                    val diskFull = anyStorageLow(staleSources.map { sourceDao.getSourceById(it.id)?.lastError })
                    Log.w(TAG, "doWork: all ${staleSources.size} source(s) failed (disk full: $diskFull)")
                    failedRunResult(diskFull, runAttemptCount, MAX_RETRIES)
                } else {
                    Log.i(TAG, "doWork: refresh complete")
                    Result.success()
                }
            }
        } catch (e: CancellationException) {
            // WorkManager stopped this run (constraints lost, timeout, replaced): not a sync
            // failure. Rethrown, so WorkManager sees a cancellation.
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "doWork: failed — ${e.message}", e)
            CrashLog.record("guide refresh (background) failed", e)
            failedRunResult(e.isDiskFull(), runAttemptCount, MAX_RETRIES)
        }
    }

    companion object {
        private const val TAG = "EpgSyncWorker"
        private const val CHANNEL_ID = "epg_sync"
        private const val NOTIFICATION_ID = 0x4570_0001
        const val MAX_RETRIES = 5

        /** The periodic guide refresh's unique work name (`EpgFileManager` schedules it). */
        const val WORK_NAME = "epg_sync"

        /** Input key: true for the run that [EpgForegroundRefresh] starts while the app is open. */
        const val KEY_FOREGROUND = "foreground"

        /** The guide sources to refresh for all of [providerIds], in one list, each one time. */
        internal suspend fun sourcesToRefresh(
            providerIds: List<Long>,
            sourcesOf: suspend (providerId: Long) -> List<EpgSourceEntity>,
        ): List<EpgSourceEntity> = providerIds.flatMap { sourcesOf(it) }.distinctBy { it.id }

        /** True when one of the stored source errors ([StoredError.encode] values) is [ErrorKind.STORAGE_LOW]. */
        internal fun anyStorageLow(storedErrors: List<String?>): Boolean =
            storedErrors.any { it != null && StoredError.decode(it).kind == ErrorKind.STORAGE_LOW }
    }
}

/**
 * The result of a guide worker run that failed. A full disk ([diskFull]) is not tried again: the
 * sources keep their storage-low error, and the storage-not-low rule and the next period start the
 * work again. Other failures are tried again up to [maxRetries] times.
 */
internal fun failedRunResult(
    diskFull: Boolean,
    runAttemptCount: Int,
    maxRetries: Int,
): ListenableWorker.Result =
    if (!diskFull && runAttemptCount < maxRetries) ListenableWorker.Result.retry() else ListenableWorker.Result.failure()
