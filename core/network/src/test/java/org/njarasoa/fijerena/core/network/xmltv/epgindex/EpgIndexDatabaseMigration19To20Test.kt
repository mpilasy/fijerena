package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [EpgIndexDatabase.MIGRATION_19_20] keeps the guide and writes the normalised name of every guide
 * channel again with the current rules: Greek and Cyrillic names get a key, accents come off. The
 * v19 file is the current schema (19 → 20 changes no column) with the keys v19 wrote.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EpgIndexDatabaseMigration19To20Test {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "epg_index_migration_19_20_test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    private fun createV19File() {
        Room
            .databaseBuilder(context, EpgIndexDatabase::class.java, name)
            .build()
            .apply { openHelper.writableDatabase }
            .close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            // More rows than one page of the fill, with the keys of the v19 rules (a-z0-9 only).
            for (i in 1..6_000) {
                db.execSQL(
                    "INSERT INTO `epg_channel` VALUES (?, ?, NULL, 1, ?, ?)",
                    arrayOf<Any>("Ch$i.UK", "UK: Channel $i HD", "ch$i.uk", "channel$i"),
                )
            }
            db.execSQL("INSERT INTO `epg_channel` VALUES ('Skai.gr', 'GR: ΣΚΑΪ HD', NULL, 2, 'skai.gr', '')")
            db.execSQL("INSERT INTO `epg_channel` VALUES ('Perviy.ru', 'RU: Первый канал', NULL, 2, 'perviy.ru', '')")
            db.execSQL("INSERT INTO `epg_channel` VALUES ('Teva.fr', 'FR| TÉVA FHD', 'http://icon.test/t.png', 2, 'teva.fr', 'frtva')")
            db.execSQL("INSERT INTO `epg_channel_staging` VALUES ('TVM.mg', 'Télé Malagasy', NULL, 3, 'tvm.mg', 'tlmalagasy')")
            db.execSQL(
                "INSERT INTO `epg_programme` (channel_id, title, title_lowercase, start_epoch, end_epoch, source_id) " +
                    "VALUES ('Skai.gr', 'Ειδήσεις', 'ειδήσεις', 100, 200, 2)",
            )
            db.version = 19
        }
    }

    private fun keyOf(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        table: String,
        xmltvId: String,
    ): String =
        db.query("SELECT name_normalized FROM `$table` WHERE xmltv_id = ?", arrayOf<Any>(xmltvId)).use {
            it.moveToFirst()
            it.getString(0)
        }

    @Test
    fun `19 to 20 writes the normalised names again and keeps the guide`() {
        createV19File()

        val room =
            Room
                .databaseBuilder(context, EpgIndexDatabase::class.java, name)
                .addMigrations(EpgIndexDatabase.MIGRATION_19_20)
                .build()
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(20, db.version)
            assertEquals("σκαι", keyOf(db, "epg_channel", "Skai.gr"))
            assertEquals("первыиканал", keyOf(db, "epg_channel", "Perviy.ru"))
            assertEquals("frteva", keyOf(db, "epg_channel", "Teva.fr"))
            assertEquals("telemalagasy", keyOf(db, "epg_channel_staging", "TVM.mg"))
            assertEquals("channel6000", keyOf(db, "epg_channel", "Ch6000.UK"))
            db.query("SELECT icon_url FROM epg_channel WHERE xmltv_id = 'Teva.fr'").use {
                it.moveToFirst()
                assertEquals("http://icon.test/t.png", it.getString(0))
            }
            db.query("SELECT COUNT(*) FROM epg_programme").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
            val found = runBlocking { room.epgIndexDao().findByNormalizedName(listOf("σκαι"), listOf(2L)) }
            assertEquals("Skai.gr", found.single().xmltvId)
        } finally {
            room.close()
        }
    }
}
