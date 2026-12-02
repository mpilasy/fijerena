package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [XtreamDatabase.MIGRATION_33_34] drops the two indexes that start another index and adds an empty
 * `catalogue_image_prefix`, keeping every row as it was: a row without a marker reads whole. On the
 * JVM under Robolectric, against the exported schemas. See the catalogue footprint plan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XtreamDatabaseMigration33To34Test {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), XtreamDatabase::class.java)

    @Test
    fun `33 to 34 drops the prefix indexes and keeps the rows whole`() {
        helper.createDatabase(TEST_DB, 33).apply {
            execSQL(
                "INSERT INTO `xtream_streams` (`streamId`, `providerId`, `type`, `num`, `name`, `streamType`, `streamIcon`, " +
                    "`categoryId`, `tvArchive`, `tvArchiveDuration`, `contentHash`, `excluded`, `allowed`) " +
                    "VALUES (1, 4, 'VOD', 1, 'Film', 'movie', '$ICON', 'c', 0, 0, 7, 0, 0)",
            )
            execSQL(
                "INSERT INTO `xtream_series` (`seriesId`, `providerId`, `name`, `cover`, `categoryId`, `backdropPath`, " +
                    "`contentHash`, `excluded`, `allowed`) VALUES (2, 4, 'Show', '$ICON', 'c', '$ICON,$ICON', 8, 0, 0)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 34, true, XtreamDatabase.MIGRATION_33_34)

        val indexes =
            db.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
                generateSequence {
                    if (c.moveToNext()) c.getString(0) else null
                }.toList()
            }
        assertFalse(indexes.toString(), "index_xtream_streams_providerId_type" in indexes)
        assertFalse(indexes.toString(), "index_xtream_series_providerId" in indexes)
        assertTrue(indexes.toString(), "index_xtream_streams_providerId_type_categoryId" in indexes)
        db.query("SELECT COUNT(*) FROM `catalogue_image_prefix`").use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
        db.query("SELECT `streamIcon`, `contentHash` FROM `xtream_streams`").use {
            assertTrue(it.moveToFirst())
            assertEquals(ICON, it.getString(0))
            assertEquals(7, it.getInt(1))
        }
        db.query("SELECT `cover`, `backdropPath` FROM `xtream_series`").use {
            assertTrue(it.moveToFirst())
            assertEquals(ICON, it.getString(0))
            assertEquals("$ICON,$ICON", it.getString(1))
        }
        db.close()
    }

    private companion object {
        const val TEST_DB = "xtream-migration-33-34-test"
        const val ICON = "https://image.example.invalid/t/p/w600_and_h900_bestv2/a.jpg"
    }
}
