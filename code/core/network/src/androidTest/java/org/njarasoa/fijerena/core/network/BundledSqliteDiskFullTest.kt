package org.njarasoa.fijerena.core.network

import android.database.sqlite.SQLiteFullException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.xmltv.epgindex.execPragma

/**
 * The bundled SQLite (requery) has no exception classes of its own: for SQLITE_FULL its native code
 * throws the framework [SQLiteFullException], which [isDiskFull] finds. A database at its page limit
 * gives the same SQLITE_FULL as a full disk.
 *
 * Instrumented: the native library of requery does not load on the JVM.
 */
@RunWith(AndroidJUnit4::class)
class BundledSqliteDiskFullTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test_bundled_disk_full.db"

    @Before
    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun aFullBundledDatabaseThrowsTheFrameworkClassAndReadsAsDiskFull() {
        val helper =
            BundledSqlite.factory().create(
                SupportSQLiteOpenHelper.Configuration
                    .builder(context)
                    .name(name)
                    .callback(
                        object : SupportSQLiteOpenHelper.Callback(1) {
                            override fun onCreate(db: SupportSQLiteDatabase) = db.execSQL("CREATE TABLE t (b BLOB)")

                            override fun onUpgrade(
                                db: SupportSQLiteDatabase,
                                oldVersion: Int,
                                newVersion: Int,
                            ) = Unit
                        },
                    ).build(),
            )
        try {
            val db = helper.writableDatabase
            val version = db.query("SELECT sqlite_version()").use { if (it.moveToFirst()) it.getString(0) else "" }
            assertTrue("not the bundled SQLite: $version", version.startsWith("3.49."))
            db.execPragma("PRAGMA max_page_count = 32")

            val thrown =
                try {
                    repeat(100) { db.execSQL("INSERT INTO t VALUES (zeroblob(65536))") }
                    null
                } catch (e: Exception) {
                    e
                }

            assertTrue("expected SQLiteFullException, got $thrown", thrown is SQLiteFullException)
            assertTrue(thrown!!.isDiskFull())
            assertEquals(ErrorKind.STORAGE_LOW, errorKind(thrown, context))
        } finally {
            helper.close()
        }
    }
}
