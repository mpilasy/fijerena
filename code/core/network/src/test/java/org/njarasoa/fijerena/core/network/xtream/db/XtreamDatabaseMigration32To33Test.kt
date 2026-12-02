package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [XtreamDatabase.MIGRATION_32_33] adds `serverItemId` (null) to the streams, series and episodes,
 * keeping their rows. On the JVM under Robolectric, against the exported schemas. See the Jellyfin
 * merge plan, JM-D4.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XtreamDatabaseMigration32To33Test {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), XtreamDatabase::class.java)

    @Test
    fun `32 to 33 adds an empty server item id to the catalogue rows`() {
        helper.createDatabase(TEST_DB, 32).apply {
            execSQL(
                "INSERT INTO `xtream_streams` (`streamId`, `providerId`, `type`, `num`, `name`, `streamType`, `categoryId`, " +
                    "`tvArchive`, `tvArchiveDuration`, `contentHash`, `excluded`) VALUES (1, 4, 'VOD', 1, 'Film', 'movie', 'c', 0, 0, 0, 0)",
            )
            execSQL(
                "INSERT INTO `xtream_series` (`seriesId`, `providerId`, `name`, `categoryId`, `contentHash`, `excluded`) " +
                    "VALUES (2, 4, 'Show', 'c', 0, 0)",
            )
            execSQL(
                "INSERT INTO `xtream_episodes` (`id`, `seriesId`, `providerId`, `episodeNum`, `title`, " +
                    "`containerExtension`, `contentHash`) VALUES ('3', 2, 4, 1, 'Pilot', 'mp4', 0)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 33, true, XtreamDatabase.MIGRATION_32_33)

        for ((table, name) in listOf("xtream_streams" to "Film", "xtream_series" to "Show", "xtream_episodes" to "Pilot")) {
            val column = if (table == "xtream_episodes") "title" else "name"
            db.query("SELECT `$column`, `serverItemId` FROM `$table`").use {
                assertTrue(it.moveToFirst())
                assertEquals(name, it.getString(0))
                assertTrue("$table.serverItemId", it.isNull(1))
            }
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "xtream-migration-32-33-test"
    }
}
