package org.njarasoa.fijerena.core.network

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteKind
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteStateEntity
import org.njarasoa.fijerena.core.network.xtream.db.WatchStateDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase

/**
 * Installs from before 2026-11-30 wrote `xtream_v2.db` and `providers.db` with the system SQLite.
 * The app now opens them with the bundled SQLite ([BundledSqlite]). These tests write each file
 * with the system SQLite, then open it the way the app does and read every row of every table
 * back: watch history, favourites and sources must stay. A new file must also get the header that
 * the system SQLite gives it (4 KB pages, `auto_vacuum = FULL`).
 *
 * Instrumented: the native library of requery does not load on the JVM. Uses files of its own,
 * deleted before and after, never the app's real databases.
 */
@RunWith(AndroidJUnit4::class)
class BundledSqliteUpgradeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val xtreamName = "test_bundled_xtream.db"
    private val settingsName = "test_bundled_providers.db"

    @Before
    @After
    fun cleanUp() {
        context.deleteDatabase(xtreamName)
        context.deleteDatabase(settingsName)
    }

    @Test
    fun xtreamRowsWrittenByTheSystemSqliteAreAllReadByTheBundledOne() {
        val before =
            XtreamDatabase.build(context, xtreamName, FrameworkSQLiteOpenHelperFactory()).run {
                watchStateDao().progress("m1", "MOVIES", "Film", 600_000, completed = false, now = 5, audioTrack = 2)
                watchStateDao().progress("e7", "SERIES", "Episode 7", 30_000, completed = true, now = 6, seriesId = "s1")
                favoriteStateDao().upsert(FavoriteStateEntity(1, "p", "ch1", "LIVE_TV", FavoriteKind.STREAM, "News Ä", "c", 7))
                favoriteStateDao().upsert(FavoriteStateEntity(1, "p", "m1", "MOVIES", FavoriteKind.STREAM, "Film", null, 8, tmdbId = "603"))
                dump(openHelper.writableDatabase).also { close() }
            }

        val after = XtreamDatabase.build(context, xtreamName)
        try {
            val db = after.openHelper.writableDatabase
            assertBundled(db)
            assertEquals(before, dump(db))
            assertEquals("ok", integrityCheck(db))
            val watched = runBlocking { after.watchStateDao().getAll(1, "p") }.associateBy { it.itemId }
            assertEquals(600_000L, watched.getValue("m1").positionMs)
            assertEquals(true, watched.getValue("e7").isCompleted)
            assertEquals(
                listOf("ch1", "m1"),
                after
                    .favoriteStateDao()
                    .getAll(1, "p")
                    .map { it.itemId }
                    .sorted(),
            )
            // The upsert also works on the bundled SQLite: the empty name keeps the stored one.
            after.watchStateDao().progress("m1", "MOVIES", "", 900_000, completed = false, now = 9)
            val updated = runBlocking { after.watchStateDao().getAll(1, "p") }.single { it.itemId == "m1" }
            assertEquals(900_000L, updated.positionMs)
            assertEquals("Film", updated.itemName)
            assertEquals(2, updated.audioTrackIndex)
        } finally {
            after.close()
        }
    }

    @Test
    fun sourcesWrittenByTheSystemSqliteAreAllReadByTheBundledOne() {
        val before =
            SettingsDatabase.build(context, settingsName, FrameworkSQLiteOpenHelperFactory()).run {
                runBlocking {
                    profileDao().insert(ProfileEntity("kid", "Kid", createdAt = 3, colorIndex = 2))
                    providerDao().insertProvider(ProviderEntity(name = "Provider Ä", url = "http://a.test", username = "u"))
                    providerDao().insertProvider(ProviderEntity(name = "Other", url = "http://b.test", username = "v", type = "M3U"))
                    epgSourceDao().insertSource(EpgSourceEntity(url = "http://epg.test/a.xml"))
                }
                dump(openHelper.writableDatabase).also { close() }
            }

        val after = SettingsDatabase.build(context, settingsName)
        try {
            val db = after.openHelper.writableDatabase
            assertBundled(db)
            assertEquals(before, dump(db))
            assertEquals("ok", integrityCheck(db))
            val providers = runBlocking { after.providerDao().getAllProvidersList() }
            assertEquals(listOf("Other", "Provider Ä"), providers.map { it.name }.sorted())
            assertEquals(1, runBlocking { after.epgSourceDao().getAllSourcesOnce() }.size)
        } finally {
            after.close()
        }
    }

    @Test
    fun aNewFileGetsTheHeaderOfTheSystemSqlite() {
        XtreamDatabase.build(context, xtreamName).apply { openHelper.writableDatabase }.close()
        SettingsDatabase.build(context, settingsName).apply { openHelper.writableDatabase }.close()

        for (name in listOf(xtreamName, settingsName)) {
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                assertEquals("page size of $name", 4096L, db.longFor("PRAGMA page_size"))
                assertEquals("auto_vacuum of $name (1 = FULL)", 1L, db.longFor("PRAGMA auto_vacuum"))
            }
        }
    }

    @Test
    fun aFileCreatedByRequeryAloneWouldGetSmallPages() {
        // Shows why BundledSqlite.createFile is there: without it, requery makes 1 KB pages.
        val helper =
            RequerySQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration
                    .builder(context)
                    .name(xtreamName)
                    .callback(
                        object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                            override fun onCreate(db: SupportSQLiteDatabase) = db.execSQL("CREATE TABLE t (x INTEGER)")

                            override fun onUpgrade(
                                db: SupportSQLiteDatabase,
                                oldVersion: Int,
                                newVersion: Int,
                            ) = Unit
                        },
                    ).build(),
            )
        val pageSize =
            helper.writableDatabase.query("PRAGMA page_size").use {
                it.moveToFirst()
                it.getLong(0)
            }
        helper.close()
        assertEquals(1024L, pageSize)
    }

    /** One `upsertProgress` (an upsert, SQLite 3.24) for provider 1, profile "p". */
    private fun WatchStateDao.progress(
        itemId: String,
        contentType: String,
        itemName: String,
        positionMs: Long,
        completed: Boolean,
        now: Long,
        seriesId: String? = null,
        audioTrack: Int? = null,
    ) = upsertProgress(
        providerId = 1,
        profileId = "p",
        itemId = itemId,
        contentType = contentType,
        itemName = itemName,
        categoryId = "c",
        positionMs = positionMs,
        durationMs = 7_200_000,
        isCompleted = completed,
        now = now,
        seriesId = seriesId,
        episodeId = seriesId?.let { itemId },
        seriesName = seriesId?.let { "Show" },
        episodeExtension = seriesId?.let { "mkv" },
        audioTrackIndex = audioTrack,
        subtitleTrackIndex = seriesId?.let { 1 },
    )

    private fun assertBundled(db: SupportSQLiteDatabase) {
        val version =
            db.query("SELECT sqlite_version()").use {
                it.moveToFirst()
                it.getString(0)
            }
        assertTrue("the app must open it with the bundled SQLite 3.49, not $version", version.startsWith("3.49."))
    }

    private fun SQLiteDatabase.longFor(sql: String): Long =
        rawQuery(sql, null).use {
            it.moveToFirst()
            it.getLong(0)
        }

    private fun integrityCheck(db: SupportSQLiteDatabase): String =
        db.query("PRAGMA integrity_check").use {
            it.moveToFirst()
            it.getString(0)
        }

    /** Every row of every table (FTS tables too), as text, sorted; `android_metadata` is left out. */
    private fun dump(db: SupportSQLiteDatabase): Map<String, List<String>> {
        val tables =
            db
                .query(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'",
                ).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }
        assertTrue(tables.isNotEmpty())
        return tables.sorted().associateWith { table ->
            db.query("SELECT * FROM `$table`").use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.text(it) }) }.sorted()
            }
        }
    }

    private fun Cursor.text(column: Int): String =
        when (getType(column)) {
            Cursor.FIELD_TYPE_NULL -> "null"
            Cursor.FIELD_TYPE_BLOB -> getBlob(column).joinToString(",")
            else -> getString(column)
        }
}
