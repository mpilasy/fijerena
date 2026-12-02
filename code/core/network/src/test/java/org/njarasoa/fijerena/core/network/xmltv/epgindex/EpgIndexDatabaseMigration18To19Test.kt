package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [EpgIndexDatabase.MIGRATION_18_19] keeps the guide and writes the match keys of the channels
 * already indexed, so matching works without a new download. epg_index.db exports no schema, so
 * the v18 file is made here: the current schema, with both channel tables as v18 had them. The
 * file then goes on to the current version (19 → 20 writes the keys again with the current rules).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EpgIndexDatabaseMigration18To19Test {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "epg_index_migration_test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    private fun v18ChannelTable(table: String) =
        "CREATE TABLE `$table` (`xmltv_id` TEXT NOT NULL, `display_name` TEXT NOT NULL, `icon_url` TEXT, " +
            "`source_id` INTEGER NOT NULL, PRIMARY KEY(`xmltv_id`, `source_id`))"

    private fun createV18File() {
        Room
            .databaseBuilder(context, EpgIndexDatabase::class.java, name)
            .build()
            .apply { openHelper.writableDatabase }
            .close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE `epg_channel`")
            db.execSQL("DROP TABLE `epg_channel_staging`")
            db.execSQL(v18ChannelTable("epg_channel"))
            db.execSQL("CREATE INDEX `idx_channel_source` ON `epg_channel` (`source_id`)")
            db.execSQL(v18ChannelTable("epg_channel_staging"))
            db.execSQL("CREATE INDEX `idx_channel_staging_source` ON `epg_channel_staging` (`source_id`)")
            // More rows than one page of the fill.
            for (i in 1..12_000) {
                db.execSQL("INSERT INTO `epg_channel` VALUES (?, ?, NULL, 1)", arrayOf<Any>("Ch$i.UK", "UK: Channel $i HD"))
            }
            db.execSQL("INSERT INTO `epg_channel` VALUES ('Ä.Kanal', 'Ärger Kanal', 'http://icon.test/a.png', 2)")
            db.execSQL("INSERT INTO `epg_channel_staging` VALUES ('CNN.us', 'CNN [US]', NULL, 3)")
            db.execSQL(
                "INSERT INTO `epg_programme` (channel_id, title, title_lowercase, start_epoch, end_epoch, source_id) " +
                    "VALUES ('Ch1.UK', 'News', 'news', 100, 200, 1)",
            )
            db.version = 18
        }
    }

    @Test
    fun `18 to 19 writes the match keys and keeps the guide`() {
        createV18File()

        val room =
            Room
                .databaseBuilder(context, EpgIndexDatabase::class.java, name)
                .addMigrations(EpgIndexDatabase.MIGRATION_18_19, EpgIndexDatabase.MIGRATION_19_20)
                .build()
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(20, db.version)
            db.query("SELECT xmltv_id_lower, name_normalized, icon_url FROM epg_channel WHERE xmltv_id = 'Ä.Kanal'").use {
                assertTrue(it.moveToFirst())
                assertEquals("ä.kanal", it.getString(0))
                assertEquals("argerkanal", it.getString(1))
                assertEquals("http://icon.test/a.png", it.getString(2))
            }
            db.query("SELECT COUNT(*) FROM epg_channel WHERE name_normalized = '' OR xmltv_id_lower = ''").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            db.query("SELECT xmltv_id_lower, name_normalized FROM epg_channel_staging").use {
                assertTrue(it.moveToFirst())
                assertEquals("cnn.us", it.getString(0))
                assertEquals("cnn", it.getString(1))
            }
            db.query("SELECT COUNT(*) FROM epg_programme").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
            val indexes =
                db.query("PRAGMA index_list(`epg_channel`)").use { c ->
                    buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
                }
            assertTrue(indexes.containsAll(listOf("idx_channel_source", "idx_channel_id_lower", "idx_channel_name_norm")))

            val dao = room.epgIndexDao()
            runBlocking {
                assertEquals(
                    listOf(GuideChannelKeyRow("channel12000", "Ch12000.UK")),
                    dao.findByNormalizedName(listOf("channel12000"), listOf(1L)),
                )
                assertEquals("Ch1.UK", dao.findByIdLower(listOf("ch1.uk"), listOf(1L)).single().xmltvId)
            }
        } finally {
            room.close()
        }
    }
}
