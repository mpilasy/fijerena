package org.njarasoa.fijerena.core.network.xtream

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.R
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndex
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.sync.BackgroundPing
import org.njarasoa.fijerena.core.network.trySetForeground

/**
 * WorkManager worker for periodic catalogue sync of the Xtream and Jellyfin sources (all device types).
 *
 * Runs as a foreground service (setForeground()) to get past Doze, which blocks DNS on
 * Ethernet-connected TV boxes in overnight maintenance windows, as for EpgSyncWorker. WorkManager
 * holds a wake lock for all of doWork(), so DNS and the network stay available.
 */
class XtreamSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.xtream_sync_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                },
            )
        }
        val notification =
            NotificationCompat
                .Builder(applicationContext, CHANNEL_ID)
                .setContentTitle(applicationContext.getString(R.string.xtream_sync_notification_title))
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

        val providerRepo = ProviderRepository(applicationContext)
        val providers = providerRepo.getAllProvidersList()

        var anyTransientFailure = false
        providers.filter { MediaProviderFactory.syncsCatalogue(it.type) }.forEach { provider ->
            val password = ProviderSyncRunner.syncPassword(provider, providerRepo)
            if (password != null) {
                val startTime = System.currentTimeMillis()
                val outcome = ProviderSyncRunner.syncProvider(applicationContext, provider, password)
                if (outcome is ProviderSyncRunner.Outcome.Transient) {
                    anyTransientFailure = true
                }
                val endTime = System.currentTimeMillis()
                val delta = (outcome as? ProviderSyncRunner.Outcome.Success)?.delta
                providerRepo.updateSyncStats(
                    provider.id,
                    endTime,
                    endTime - startTime,
                    outcome.errorOrNull()?.encode(),
                    inserted = delta?.inserted,
                    updated = delta?.updated,
                    deleted = delta?.deleted,
                )
                if (outcome is ProviderSyncRunner.Outcome.Success && MediaProviderFactory.hasLiveTv(provider)) {
                    ChannelIndex.refreshAfterSync(applicationContext, provider.id)
                }
            }
        }

        // Only a transient failure is worth a WorkManager-backed retry; permanent failures
        // (bad credentials) won't fix themselves, and their error is already recorded.
        return if (anyTransientFailure && runAttemptCount < MAX_RETRIES) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val TAG = "XtreamSyncWorker"
        private const val CHANNEL_ID = "xtream_sync"
        private const val NOTIFICATION_ID = 0x5854_0001
        const val MAX_RETRIES = 5
    }
}
