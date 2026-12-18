package org.njarasoa.fijerena.core.network

import android.util.Log
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import java.io.File

/**
 * The SQLite library that opens the app's databases: the bundled requery build (3.49), one known
 * version on every device. The system SQLite changes with the device (3.28 on Android 11), and
 * `WatchStateDao` needs 3.24 (upsert) and 3.25 (`ROW_NUMBER() OVER`). Lint does not check SQL, so a
 * query that needs a newer SQLite than the device has fails only on that device.
 *
 * Tests on the JVM (Robolectric or plain) cannot load the native library of requery. There, this
 * object gives the framework SQLite (Robolectric has one). On a device (ART, whose VM name is
 * "Dalvik"), it always gives the bundled SQLite.
 */
object BundledSqlite {
    private const val TAG = "BundledSqlite"

    private val onJvm: Boolean = System.getProperty("java.vm.name") != "Dalvik"

    /** The factory that Room and the channel index open their databases with. */
    internal fun factory(): SupportSQLiteOpenHelper.Factory =
        if (onJvm) FrameworkSQLiteOpenHelperFactory() else RequerySQLiteOpenHelperFactory()

    /** The `user_version` of the database file at [path], opened read-only. Throws when it cannot read it. */
    internal fun version(path: String): Int =
        if (onJvm) {
            android.database.sqlite.SQLiteDatabase
                .openDatabase(path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY)
                .use { it.version }
        } else {
            io.requery.android.database.sqlite.SQLiteDatabase
                .openDatabase(path, null, io.requery.android.database.sqlite.SQLiteDatabase.OPEN_READONLY)
                .use { it.version }
        }

    /**
     * Creates [file] when it does not exist, with the header that the system SQLite gives a new file
     * on Android: 4 KB pages and `auto_vacuum = FULL`. Call it before the database opens.
     *
     * Requery sets 1024-byte pages on each connection, and the first table or the switch to WAL
     * fixes the page size of a new file. `auto_vacuum` is also fixed by the first table. Thus a file
     * that requery creates gets 1 KB pages and maybe no auto-vacuum (`xtream_v2.db` needs FULL, see
     * docs/developer/DATABASE_SCHEMA.md). The framework SQLite writes only this empty header here; requery does
     * all reads and writes after it. A file that exists is not changed.
     */
    internal fun createFile(file: File) {
        if (file.exists()) return
        try {
            file.parentFile?.mkdirs()
            android.database.sqlite.SQLiteDatabase
                .openOrCreateDatabase(file.path, null)
                .use { raw ->
                    raw.execSQL("PRAGMA page_size = 4096")
                    raw.execSQL("PRAGMA auto_vacuum = FULL")
                    raw.execSQL("CREATE TABLE _header_seed (x INTEGER)")
                    raw.execSQL("DROP TABLE _header_seed")
                }
        } catch (e: Exception) {
            // cancellation-ok: non-suspend
            Log.w(TAG, "Could not create ${file.name} with 4 KB pages; it gets the SQLite default", e)
        }
    }

    /**
     * Asks the bundled SQLite library to free cached pages across every open connection.
     * Returns the bytes freed, or 0 on JVM tests where the native library is not loaded.
     */
    fun releaseMemory(): Int {
        val freed =
            if (onJvm) {
                0
            } else {
                try {
                    io.requery.android.database.sqlite.SQLiteDatabase
                        .releaseMemory()
                } catch (e: Exception) {
                    // cancellation-ok: non-suspend native memory trim
                    Log.w(TAG, "Failed to release bundled SQLite memory", e)
                    0
                }
            }
        return freed
    }
}
