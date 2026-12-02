package org.njarasoa.fijerena.core.network

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import java.io.File
import java.security.KeyStore

/**
 * Reset App (Admin → This Device → Danger Zone): deletes everything the app keeps on this device,
 * as a fresh install has nothing. The caller leaves the sync group first and starts the app again
 * at once after [wipe]: the files of the running process are gone.
 */
object AppDataReset {
    private const val TAG = "AppDataReset"

    /** The app's native libraries: part of the install, not of its data. */
    private const val LIB_DIR = "lib"

    /**
     * Cancels the background work, deletes the app's keys in the Android Keystore (the secrets of
     * the encrypted files) and then every file in [dataDirs]: databases (sources, profiles,
     * history, favourites, guide), settings, caches and downloads. Off the main thread.
     */
    fun wipe(context: Context) {
        try {
            WorkManager.getInstance(context).cancelAllWork()
        } catch (e: Exception) {
            // cancellation-ok: non-suspend
            Log.w(TAG, "Couldn't cancel the background work", e)
        }
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            keyStore.aliases().toList().forEach(keyStore::deleteEntry)
        } catch (e: Exception) {
            // cancellation-ok: non-suspend
            Log.w(TAG, "Couldn't delete the keys", e)
        }
        dataDirs(context).forEach { dir ->
            if (!dir.deleteRecursively()) Log.w(TAG, "Couldn't delete all of ${dir.name}")
        }
    }

    /** What [wipe] deletes: every folder of the app's data folder but [LIB_DIR], and its folders on shared storage. */
    fun dataDirs(context: Context): List<File> {
        val own = File(context.applicationInfo.dataDir).listFiles().orEmpty().filter { it.name != LIB_DIR }
        return own + listOfNotNull(context.externalCacheDir, context.getExternalFilesDir(null))
    }
}
