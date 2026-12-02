package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.BundledSqlite
import org.njarasoa.fijerena.core.network.profile.ProfileEntity

/**
 * Verifies real migrations (not re-implementations of them) against databases shaped like actual
 * pre-migration installs: built fresh at the current schema via Room — guaranteeing every other
 * table/column matches exactly what Room expects — then rolled back to the old shape of just what
 * the migration under test changes.
 *
 * Reopening through Room afterward exercises Room's own post-migration schema validation, the same
 * check that decides whether a real device's data survives a migration — a mismatch there fails
 * the open on every launch. ([XtreamDatabase]'s destructive fallback only covers pre-v7 files, so
 * `watch_state`/`favorite_state`, neither re-fetchable from the server, are never dropped by it.)
 *
 * Uses its own on-disk file (never the app's real `xtream_v2.db`), deleted before and after.
 */
@RunWith(AndroidJUnit4::class)
class XtreamDatabaseMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testDbName = "test_xtream_migration_17_18.db"

    @Before
    fun deleteTestDbBefore() {
        context.deleteDatabase(testDbName)
    }

    @After
    fun deleteTestDbAfter() {
        context.deleteDatabase(testDbName)
    }

    /**
     * [XtreamDatabase.MIGRATION_17_18] only creates two indices. The current schema is several
     * versions past v18, so a fresh database can't be rolled back to a true v17 and reopened
     * through Room. Instead the migration runs directly against a fresh database with those two
     * indices dropped, and the indices it creates are compared with the ones Room itself creates
     * — the same names and columns Room's post-migration validation checks.
     */
    @Test
    fun migration17To18_addsIndicesWithoutLosingData() {
        val indexNames = listOf("index_xtream_series_providerId_tmdbId", "index_xtream_episodes_providerId_season_episodeNum")
        val seedDb =
            Room.databaseBuilder(context, XtreamDatabase::class.java, testDbName).openHelperFactory(BundledSqlite.factory()).build()
        seedDb.seriesDao().insertAll(
            listOf(
                XtreamSeriesEntity(
                    seriesId = 1,
                    providerId = 42L,
                    name = "Test Show",
                    categoryId = "cat1",
                    tmdbId = "tt123",
                ),
            ),
        )
        seedDb.episodeDao().insertAll(
            listOf(
                XtreamEpisodeEntity(
                    id = "ep1",
                    seriesId = 1,
                    providerId = 42L,
                    season = 1,
                    episodeNum = 1,
                    title = "Pilot",
                    containerExtension = "mp4",
                ),
            ),
        )
        val rawDb = seedDb.openHelper.writableDatabase
        val expected = indexNames.associateWith { indexSql(rawDb, it) }
        indexNames.forEach { rawDb.execSQL("DROP INDEX `$it`") }

        XtreamDatabase.MIGRATION_17_18.migrate(rawDb)

        indexNames.forEach { name ->
            assertTrue("$name missing after migration", expected[name] != null)
            assertEquals(expected[name], indexSql(rawDb, name))
        }
        assertEquals("Test Show", seedDb.seriesDao().getSeriesById(42L, 1)?.name)
        assertEquals(1, seedDb.episodeDao().getEpisodes(42L, 1).size)
        seedDb.close()
    }

    private fun stream(
        id: Int,
        categoryId: String,
    ) = XtreamStreamEntity(id, 42L, XtreamStreamEntity.TYPE_LIVE, id, "Channel $id", "live", categoryId = categoryId)

    private fun indexSql(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        name: String,
    ): String? =
        db.query("SELECT sql FROM sqlite_master WHERE type = 'index' AND name = ?", arrayOf(name)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    /**
     * Rolls a fresh database back to v33: without `catalogue_image_prefix`, with the two indexes v34
     * dropped. The seeded rows have no image address, so no row holds a marker of a start.
     */
    private fun undoCatalogueFootprint(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `catalogue_image_prefix`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_xtream_streams_providerId_type` ON `xtream_streams` (`providerId`, `type`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_xtream_series_providerId` ON `xtream_series` (`providerId`)")
    }

    /**
     * Rolls a fresh database back to v32: without the streams', series' and episodes'
     * `serverItemId` columns. `DROP COLUMN` needs SQLite 3.35 (the bundled SQLite is 3.49).
     */
    private fun dropServerItemIdColumns(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `xtream_streams` DROP COLUMN `serverItemId`")
        db.execSQL("ALTER TABLE `xtream_series` DROP COLUMN `serverItemId`")
        db.execSQL("ALTER TABLE `xtream_episodes` DROP COLUMN `serverItemId`")
    }

    /** Rolls a fresh database back to v31: without `new_episode`. */
    private fun dropNewEpisodeTable(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `new_episode`")
    }

    /**
     * Rolls a fresh database back to v30: without the favourites' `tags` column. `DROP COLUMN`
     * needs SQLite 3.35 (the bundled SQLite is 3.49).
     */
    private fun dropFavoriteTagsColumn(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `favorite_state` DROP COLUMN `tags`")
    }

    /** Rolls a fresh database back to v29: without `game_reminder` (its index goes with it). */
    private fun dropGameReminderTable(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `game_reminder`")
    }

    /** Rolls a fresh database back to v28: without `followed_sport`. */
    private fun dropFollowedSportTable(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `followed_sport`")
    }

    /**
     * Rolls a fresh database back to v27: without the streams' and series' `facts` columns.
     * `DROP COLUMN` needs SQLite 3.35 (the bundled SQLite is 3.49).
     */
    private fun dropFactsColumns(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `xtream_streams` DROP COLUMN `facts`")
        db.execSQL("ALTER TABLE `xtream_series` DROP COLUMN `facts`")
    }

    /**
     * Rolls a fresh database back to v25: without `wanted_title` and the favourites' `tmdbId`
     * column. `DROP COLUMN` needs SQLite 3.35 (the bundled SQLite is 3.49).
     */
    private fun dropWishlistSchema(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `wanted_title`")
        db.execSQL("ALTER TABLE `favorite_state` DROP COLUMN `tmdbId`")
    }

    /**
     * Rolls a fresh database back to the v24 streams and series: without the `allowed` columns and
     * their indexes. `DROP COLUMN` needs SQLite 3.35 (the bundled SQLite is 3.49).
     */
    private fun dropAllowedColumns(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX `index_xtream_streams_providerId_allowed`")
        db.execSQL("DROP INDEX `index_xtream_series_providerId_allowed`")
        db.execSQL("ALTER TABLE `xtream_streams` DROP COLUMN `allowed`")
        db.execSQL("ALTER TABLE `xtream_series` DROP COLUMN `allowed`")
    }

    /**
     * [XtreamDatabase.MIGRATION_24_25] adds the `allowed` flag and its index to streams and series,
     * 0 on every row, keeping the rows.
     */
    @Test
    fun migration24To25_addsAllowedFlagKeepingRows() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        seedDb.categoryDao().insertAll(listOf(XtreamCategoryEntity("c1", 42L, "News", type = XtreamCategoryEntity.TYPE_LIVE)))
        seedDb.streamDao().insertAll(listOf(stream(1, "c1")))
        seedDb.seriesDao().insertAll(listOf(XtreamSeriesEntity(seriesId = 2, providerId = 42L, name = "Show", categoryId = "c2")))
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        val expected =
            listOf("index_xtream_streams_providerId_allowed", "index_xtream_series_providerId_allowed").associateWith {
                indexSql(rawDb, it)
            }
        dropAllowedColumns(rawDb)
        rawDb.execSQL("PRAGMA user_version = 24")
        seedDb.close()

        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        val db = migratedDb.openHelper.writableDatabase
        assertEquals(XtreamDatabase.DB_VERSION, db.version)
        expected.forEach { (name, sql) -> assertEquals(sql, indexSql(db, name)) }
        assertEquals(listOf(1), migratedDb.streamDao().getAllStreams(42L, XtreamStreamEntity.TYPE_LIVE).map { it.streamId })
        assertEquals(false, migratedDb.seriesDao().getSeriesById(42L, 2)?.allowed)
        migratedDb.close()
    }

    /**
     * [XtreamDatabase.MIGRATION_19_20] rebuilds `watch_state` and `favorite_state` with
     * `profileId` in the primary key. Same approach as above: fresh v20 install, both tables rolled
     * back to their exact v19 DDL (copied from MIGRATION_14_15/15_16, which is what every real
     * device has) with rows in them, then reopened through the real migration.
     */
    @Test
    fun migration19To20_assignsEveryRowToTheDefaultProfile() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        rawDb.execSQL("DROP TABLE `watch_state`")
        rawDb.execSQL("DROP TABLE `favorite_state`")
        rawDb.execSQL("DROP TABLE `sync_tombstone`") // v21, recreated by MIGRATION_20_21
        rawDb.execSQL("DROP TABLE `sync_version`") // v23, recreated via MIGRATION_21_22 and 22_23
        rawDb.execSQL("DROP TABLE `sync_clock`")
        rawDb.execSQL(
            "CREATE TABLE `watch_state` (" +
                "`providerId` INTEGER NOT NULL, `itemId` TEXT NOT NULL, `contentType` TEXT NOT NULL, " +
                "`itemName` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, " +
                "`durationMs` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`lastPlayedAt` INTEGER, `seriesId` TEXT, `episodeId` TEXT, `seriesName` TEXT, " +
                "`episodeExtension` TEXT, `audioTrackIndex` INTEGER, `subtitleTrackIndex` INTEGER, " +
                "PRIMARY KEY(`providerId`, `itemId`, `contentType`))",
        )
        rawDb.execSQL(
            "CREATE INDEX `index_watch_state_providerId_contentType_lastPlayedAt` " +
                "ON `watch_state` (`providerId`, `contentType`, `lastPlayedAt`)",
        )
        rawDb.execSQL("CREATE INDEX `index_watch_state_providerId_seriesId` ON `watch_state` (`providerId`, `seriesId`)")
        rawDb.execSQL(
            "CREATE TABLE `favorite_state` (" +
                "`providerId` INTEGER NOT NULL, `itemId` TEXT NOT NULL, `contentType` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, `name` TEXT NOT NULL, `parentCategoryId` TEXT, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `itemId`, `contentType`, `kind`))",
        )
        rawDb.execSQL(
            "CREATE INDEX `index_favorite_state_providerId_kind_contentType_createdAt` " +
                "ON `favorite_state` (`providerId`, `kind`, `contentType`, `createdAt`)",
        )
        rawDb.execSQL(
            "INSERT INTO `watch_state` VALUES " +
                "(42, 'm1', 'MOVIES', 'Film', 'c1', 1000, 5000, 0, 111, 222, NULL, NULL, NULL, NULL, 1, NULL), " +
                "(42, 'e1', 'TV_SHOWS', 'Ep', 'c2', 0, 0, 1, 333, NULL, 's1', 'e1', 'Show', 'mkv', NULL, 2)",
        )
        rawDb.execSQL(
            "INSERT INTO `favorite_state` VALUES " +
                "(42, 'm1', 'MOVIES', 'STREAM', 'Film', 'c1', 444), (42, 'c9', 'LIVE_TV', 'CATEGORY', 'News', NULL, 555)",
        )
        dropAllowedColumns(rawDb) // v25, added back by MIGRATION_24_25
        rawDb.execSQL("PRAGMA user_version = 19")
        seedDb.close()

        // No fallbackToDestructiveMigration: a schema mismatch must throw, not silently wipe.
        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        assertEquals(XtreamDatabase.DB_VERSION, migratedDb.openHelper.writableDatabase.version)

        val default = ProfileEntity.DEFAULT_ID
        runBlocking {
            val movie = migratedDb.watchStateDao().getItem(42L, default, "m1", "MOVIES")!!
            assertEquals(1000L, movie.positionMs)
            assertEquals(222L, movie.lastPlayedAt)
            assertEquals(1, movie.audioTrackIndex)
            val episode = migratedDb.watchStateDao().getItem(42L, default, "e1", "TV_SHOWS")!!
            assertTrue(episode.isCompleted)
            assertEquals("s1", episode.seriesId)
            assertEquals(2, episode.subtitleTrackIndex)
            assertTrue(migratedDb.watchStateDao().getAll(42L, "someone-else").isEmpty())
        }
        val favorites = migratedDb.favoriteStateDao().getAll(42L, default)
        assertEquals(listOf("c9", "m1"), favorites.map { it.itemId })
        assertTrue(migratedDb.favoriteStateDao().getAll(42L, "someone-else").isEmpty())

        migratedDb.close()
    }

    /** [XtreamDatabase.MIGRATION_20_21] adds `sync_tombstone`; a v20 install is the current schema without it. */
    @Test
    fun migration20To21_addsTombstoneTableWithoutLosingData() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        seedDb.favoriteStateDao().upsert(
            FavoriteStateEntity(42L, ProfileEntity.DEFAULT_ID, "m1", "MOVIES", FavoriteKind.STREAM, "Film", "c1", 1L),
        )
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        rawDb.execSQL("DROP TABLE `sync_tombstone`")
        rawDb.execSQL("DROP TABLE `sync_version`")
        rawDb.execSQL("DROP TABLE `sync_clock`")
        dropAllowedColumns(rawDb) // v25, added back by MIGRATION_24_25
        rawDb.execSQL("PRAGMA user_version = 20")
        seedDb.close()

        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        assertEquals(XtreamDatabase.DB_VERSION, migratedDb.openHelper.writableDatabase.version)

        val dao = migratedDb.favoriteStateDao()
        assertEquals(listOf("m1"), dao.getAll(42L, ProfileEntity.DEFAULT_ID).map { it.itemId })
        dao.deleteRecordingTombstone(42L, ProfileEntity.DEFAULT_ID, "m1", "MOVIES", FavoriteKind.STREAM, 99L)
        runBlocking {
            val tombstone = migratedDb.syncTombstoneDao().getAll(42L).single()
            assertEquals("m1", tombstone.itemId)
            assertEquals(99L, tombstone.deletedAt)
        }
        migratedDb.close()
    }

    /** [XtreamDatabase.MIGRATION_21_22] adds `sync_outbox` and `sync_clock`; a v21 install is the current schema without them. */
    @Test
    fun migration21To22_addsOutboxAndClock() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        rawDb.execSQL("DROP TABLE `sync_version`")
        rawDb.execSQL("DROP TABLE `sync_clock`")
        dropAllowedColumns(rawDb) // v25, added back by MIGRATION_24_25
        rawDb.execSQL("PRAGMA user_version = 21")
        seedDb.close()

        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        assertEquals(XtreamDatabase.DB_VERSION, migratedDb.openHelper.writableDatabase.version)
        runBlocking { assertTrue(migratedDb.syncVersionDao().getPending(10).isEmpty()) }
        migratedDb.close()
    }

    /** [XtreamDatabase.MIGRATION_22_23] turns `sync_outbox` into `sync_version`, keeping unsent entries pending. */
    @Test
    fun migration22To23_keepsQueuedChangesAsPendingVersions() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        rawDb.execSQL("DROP TABLE `sync_version`")
        rawDb.execSQL(
            "CREATE TABLE `sync_outbox` (`providerId` INTEGER NOT NULL, `profileId` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                "`itemId` TEXT NOT NULL, `contentType` TEXT NOT NULL, `hlc` INTEGER NOT NULL, " +
                "PRIMARY KEY(`providerId`, `profileId`, `kind`, `itemId`, `contentType`))",
        )
        rawDb.execSQL("CREATE INDEX `index_sync_outbox_hlc` ON `sync_outbox` (`hlc`)")
        rawDb.execSQL("INSERT INTO `sync_outbox` VALUES (42, 'p', 'watch', 'm1', 'MOVIES', 123)")
        dropAllowedColumns(rawDb) // v25, added back by MIGRATION_24_25
        rawDb.execSQL("PRAGMA user_version = 22")
        seedDb.close()

        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        assertEquals(XtreamDatabase.DB_VERSION, migratedDb.openHelper.writableDatabase.version)
        val version = runBlocking { migratedDb.syncVersionDao().getPending(10) }.single()
        assertEquals(123L, version.hlc)
        assertTrue(version.pending)
        migratedDb.close()
    }

    /**
     * [XtreamDatabase.MIGRATION_23_24] drops the two indexes on the item-level `excluded` flags
     * (streams and series now follow their category's flag), keeping every row.
     */
    @Test
    fun migration23To24_dropsItemExclusionIndexesKeepingRows() {
        val seedDb =
            Room
                .databaseBuilder(
                    context,
                    XtreamDatabase::class.java,
                    testDbName,
                ).openHelperFactory(BundledSqlite.factory())
                .build()
        seedDb.categoryDao().insertAll(listOf(XtreamCategoryEntity("c1", 42L, "News", type = XtreamCategoryEntity.TYPE_LIVE)))
        seedDb.streamDao().insertAll(listOf(stream(1, "c1")))
        val rawDb = seedDb.openHelper.writableDatabase
        undoCatalogueFootprint(rawDb) // v34, added back by MIGRATION_33_34
        dropServerItemIdColumns(rawDb) // v33, added back by MIGRATION_32_33
        dropWishlistSchema(rawDb) // v26 and v27, added back by MIGRATION_25_26 and 26_27
        dropFactsColumns(rawDb) // v28, added back by MIGRATION_27_28
        dropFollowedSportTable(rawDb) // v29, added back by MIGRATION_28_29
        dropGameReminderTable(rawDb) // v30, added back by MIGRATION_29_30
        dropNewEpisodeTable(rawDb) // v32, added back by MIGRATION_31_32
        dropFavoriteTagsColumn(rawDb) // v31, added back by MIGRATION_30_31
        rawDb.execSQL(
            "CREATE INDEX `index_xtream_streams_providerId_type_categoryId_excluded` " +
                "ON `xtream_streams` (`providerId`, `type`, `categoryId`, `excluded`)",
        )
        rawDb.execSQL(
            "CREATE INDEX `index_xtream_series_providerId_categoryId_excluded` " +
                "ON `xtream_series` (`providerId`, `categoryId`, `excluded`)",
        )
        dropAllowedColumns(rawDb) // v25, added back by MIGRATION_24_25
        rawDb.execSQL("PRAGMA user_version = 23")
        seedDb.close()

        val migratedDb =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, testDbName)
                .openHelperFactory(BundledSqlite.factory())
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .build()
        val db = migratedDb.openHelper.writableDatabase
        assertEquals(XtreamDatabase.DB_VERSION, db.version)
        db
            .query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name IN " +
                    "('index_xtream_streams_providerId_type_categoryId_excluded', 'index_xtream_series_providerId_categoryId_excluded')",
            ).use { assertEquals(0, it.count) }
        assertEquals(listOf(1), migratedDb.streamDao().getAllStreams(42L, XtreamStreamEntity.TYPE_LIVE).map { it.streamId })
        migratedDb.close()
    }
}
