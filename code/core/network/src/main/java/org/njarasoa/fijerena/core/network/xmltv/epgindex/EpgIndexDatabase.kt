package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory

@Database(
    entities = [
        EpgChannelEntity::class,
        EpgChannelStagingEntity::class,
        EpgProgrammeEntity::class,
        EpgProgrammeStagingEntity::class,
        EpgTextEntity::class,
        EpgTextStagingEntity::class,
        EpgTextFts::class,
        EpgIndexMetadata::class,
    ],
    version = EpgIndexDatabase.VERSION,
    exportSchema = false,
)
abstract class EpgIndexDatabase : RoomDatabase() {
    abstract fun epgIndexDao(): EpgIndexDao

    companion object {
        private const val TAG = "EpgIndexDatabase"
        internal const val DB_NAME = "epg_index.db"

        /**
         * The schema version. 21 (the guide database footprint plan) stores each text once per
         * guide source and a channel number in each airing. No migration: an older index is
         * deleted and built again empty ([deleteIfOlder]), and the guide downloads again (GD-Q3).
         */
        const val VERSION = 21

        @Volatile
        private var INSTANCE: EpgIndexDatabase? = null

        // Whether this process deleted an index of an older version, or Room emptied one: the
        // guide sources then download again ([takeRebuilt]).
        @Volatile
        private var rebuilt = false

        fun getInstance(context: Context): EpgIndexDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    deleteIfOlder(context)
                    seedPageSize(context)
                    buildDatabase(context)
                }.also { INSTANCE = it }
            }

        /**
         * True once after this process found the index of an older version and built it again
         * empty: the guide sources' records of their last import describe rows that are gone.
         */
        fun takeRebuilt(): Boolean =
            synchronized(this) {
                rebuilt.also { rebuilt = false }
            }

        /**
         * Deletes the index file when its version is older than [VERSION], before Room opens it.
         * The guide is derived data and every source downloads again (GD-Q3); a migration would
         * need a second copy of the rows on a TV with little free space. A new file also gets the
         * 4 KB page size ([seedPageSize]), and the space of the old one goes back at once, where
         * Room's own destructive migration would leave it as free pages. Version 0 (a file that
         * [seedPageSize] made and Room has not opened yet) and newer versions stay.
         */
        internal fun deleteIfOlder(context: Context) {
            val dbFile = context.applicationContext.getDatabasePath(DB_NAME)
            if (!dbFile.exists()) return
            val version =
                try {
                    // Framework SQLite, read-only: a real read of the version, the WAL included.
                    android.database.sqlite.SQLiteDatabase
                        .openDatabase(
                            dbFile.path,
                            null,
                            android.database.sqlite.SQLiteDatabase.OPEN_READONLY or
                                android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                        ).use { it.version }
                } catch (e: Exception) {
                    // cancellation-ok: non-suspend
                    Log.w(TAG, "Could not read the guide index version — Room checks it on open", e)
                    return
                }
            if (version in 1 until VERSION) {
                Log.i(TAG, "Guide index version $version is older than $VERSION: deleted, the guide downloads again")
                deleteFiles(context)
                rebuilt = true
            }
        }

        /** Deletes the index file, its write-ahead log first: an old log beside a new file could be read into it. */
        private fun deleteFiles(context: Context) {
            val dbFile = context.applicationContext.getDatabasePath(DB_NAME)
            java.io.File(dbFile.path + "-wal").delete()
            java.io.File(dbFile.path + "-shm").delete()
            dbFile.delete()
        }

        /**
         * Creates the database file with a 4 KB page size before Room can put a table in it.
         *
         * The first `CREATE TABLE` fixes the page size, and on a WAL database not even `VACUUM`
         * changes it later, so the only chance is before the file exists. Requery applies a
         * hardcoded 1024 per connection; that is a no-op here because this writes the header first,
         * with a throwaway table.
         *
         * Existing files are left alone: nothing here can migrate them, only a delete-and-rebuild.
         */
        private fun seedPageSize(context: Context) {
            val dbFile = context.applicationContext.getDatabasePath(DB_NAME)
            if (dbFile.exists()) return
            try {
                dbFile.parentFile?.mkdirs()
                // Framework SQLite on purpose, not Requery: Requery forces its 1024 onto every
                // connection. The framework honours the requested size, as Room's other databases
                // on 4 KB pages show.
                android.database.sqlite.SQLiteDatabase
                    .openOrCreateDatabase(dbFile.path, null)
                    .use { raw ->
                        raw.execSQL("PRAGMA page_size = 4096")
                        raw.execSQL("CREATE TABLE _page_size_seed (x INTEGER)")
                        raw.execSQL("DROP TABLE _page_size_seed")
                    }
            } catch (e: Exception) {
                // cancellation-ok: non-suspend
                Log.w(TAG, "Could not seed page size — index will use the SQLite default", e)
            }
        }

        private fun buildDatabase(context: Context): EpgIndexDatabase =
            Room
                .databaseBuilder(
                    context.applicationContext,
                    EpgIndexDatabase::class.java,
                    DB_NAME,
                ).openHelperFactory(CreationPragmaFactory(RequerySQLiteOpenHelperFactory()))
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                // Any other version change: Room empties the file (every table, the ones it does
                // not manage too) and the guide downloads again, as after deleteIfOlder.
                .fallbackToDestructiveMigration(true)
                .addCallback(
                    object : RoomDatabase.Callback() {
                        override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                            rebuilt = true
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            try {
                                // page_size and auto_vacuum are not here: both are only settable
                                // before the first table exists, and this callback runs after Room
                                // has created the schema. See [CreationPragmaFactory].
                                db.execSQL("PRAGMA synchronous = NORMAL")
                                // Baseline of each pooled connection for its lifetime (not a temporary
                                // bump like EpgIndexer's): scaled down on 2 GB TV boxes so pooled
                                // connections stay well below the Low Memory Killer threshold.
                                val steadyCacheKb = steadyCacheSizeKb(totalDeviceRamBytes(context))
                                db.execSQL("PRAGMA cache_size = $steadyCacheKb")

                                // journal_size_limit echoes its new value — Requery rejects execSQL
                                // for any statement that produces rows, so it goes through
                                // execPragma, which steps the cursor so the statement actually runs.
                                db.execPragma("PRAGMA journal_size_limit = 10485760")
                            } catch (e: Exception) {
                                // cancellation-ok: non-suspend
                                Log.w(TAG, "Failed to run DB maintenance", e)
                            }
                        }
                    },
                ).build()

        /** Total device RAM in bytes at or below which EPG SQLite uses tighter native page caches. */
        internal const val LOW_RAM_THRESHOLD_BYTES = 2_684_354_560L // 2.5 GiB

        /** Steady-state SQLite `PRAGMA cache_size` (negative KiB) for [totalRamBytes]. */
        internal fun steadyCacheSizeKb(totalRamBytes: Long): Int = if (totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES) -4_000 else -8_000

        /** Bulk-ingestion SQLite `PRAGMA cache_size` (negative KiB) for [totalRamBytes]. */
        internal fun bulkCacheSizeKb(totalRamBytes: Long): Int = if (totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES) -12_000 else -32_000

        internal fun totalDeviceRamBytes(context: Context): Long {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val total =
                if (am != null) {
                    val info = android.app.ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    info.totalMem
                } else {
                    0L
                }
            return total
        }

        /**
         * Closes the database and deletes the file, before a new index.
         *
         * The deletes run inside the same `synchronized(this)` block as close()/INSTANCE=null: with
         * the lock released between them, a racing [getInstance] could build a new database at this
         * path and then lose its file to the deletes.
         */
        suspend fun destroy(context: Context) {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
                deleteFiles(context)
            }
        }
    }
}

/**
 * Turns on incremental auto-vacuum before the schema exists.
 *
 * `auto_vacuum` can only be enabled on a database with no tables in it; afterwards it takes a full
 * `VACUUM` to change. Room's [RoomDatabase.Callback.onOpen] fires *after* it has created the
 * schema, so setting it there is too late — `onConfigure` runs before Room touches the file.
 *
 * `page_size` is not set here: Requery applies a hardcoded 1024 to each connection before any
 * callback of ours runs. Only `PRAGMA page_size` and a one-time `VACUUM` change it on a file that
 * exists.
 */
private class CreationPragmaFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val inner = configuration.callback
        val callback =
            object : SupportSQLiteOpenHelper.Callback(inner.version) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    db.execPragma("PRAGMA auto_vacuum = INCREMENTAL")
                    // FILE, not MEMORY: temp B-trees for a large XMLTV ingest or FTS rebuild pushed
                    // native RSS past what the Low Memory Killer tolerates on 1-2GB TV devices. Set
                    // once, here, before Room creates its TEMP `room_table_modification_log`:
                    // changing temp_store drops every TEMP table, so switching it per ingest broke
                    // the invalidation tracker ("no such table: room_table_modification_log").
                    db.execSQL("PRAGMA temp_store = FILE")
                    inner.onConfigure(db)
                }

                override fun onCreate(db: SupportSQLiteDatabase) = inner.onCreate(db)

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = inner.onUpgrade(db, oldVersion, newVersion)

                override fun onDowngrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = inner.onDowngrade(db, oldVersion, newVersion)

                override fun onOpen(db: SupportSQLiteDatabase) = inner.onOpen(db)

                override fun onCorruption(db: SupportSQLiteDatabase) = inner.onCorruption(db)
            }
        return delegate.create(
            SupportSQLiteOpenHelper.Configuration
                .builder(configuration.context)
                .name(configuration.name)
                .callback(callback)
                .build(),
        )
    }
}
