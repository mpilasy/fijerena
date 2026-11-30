package org.njarasoa.fijerena.core.network.xmltv.epgindex

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * After an import the guide database's WAL is truncated, also when there are no free pages to
 * vacuum: on a Shield it stayed at 231 MB.
 */
class EpgIndexerWalTruncateTest {
    private val sdb = mockk<SupportSQLiteDatabase>(relaxed = true)

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `the vacuum after an import truncates the WAL with no free pages`() =
        runBlocking {
            every { sdb.query(any<String>()) } answers { MatrixCursor(arrayOf("n")).apply { addRow(arrayOf(0L)) } }
            val helper = mockk<SupportSQLiteOpenHelper> { every { writableDatabase } returns sdb }
            val db = mockk<EpgIndexDatabase> { every { openHelper } returns helper }
            mockkObject(EpgIndexDatabase.Companion)
            every { EpgIndexDatabase.getInstance(any()) } returns db
            val context = mockk<Context> { every { applicationContext } returns this }

            EpgIndexer.getInstance(context).incrementalVacuum()

            verify { sdb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
        }

    @Test
    fun `the vacuum after an import waits while something plays, then frees every page`() =
        runBlocking {
            // freelist_count: 4000 free pages, then 2000, then none.
            val free = ArrayDeque(listOf(4000L, 2000L, 0L))
            val events = mutableListOf<String>()
            every { sdb.query(any<String>()) } answers {
                val sql = firstArg<String>()
                if (sql.startsWith("PRAGMA incremental_vacuum")) events += "step"
                val n = if (sql == "PRAGMA freelist_count") free.removeFirstOrNull() ?: 0L else 0L
                // A mock, not MatrixCursor: android.jar's stubs return 0 for every value in a JVM test.
                mockk<Cursor>(relaxed = true) {
                    every { moveToFirst() } returns true
                    every { getLong(0) } returns n
                }
            }
            val helper = mockk<SupportSQLiteOpenHelper> { every { writableDatabase } returns sdb }
            val db = mockk<EpgIndexDatabase> { every { openHelper } returns helper }
            mockkObject(EpgIndexDatabase.Companion)
            every { EpgIndexDatabase.getInstance(any()) } returns db
            val context = mockk<Context> { every { applicationContext } returns this }
            // Plays for the first two checks, then stops; a fake clock, no real sleep.
            var checks = 0
            var now = 0L
            val pause =
                PlaybackPause(
                    isPlaying = { (checks++ < 2).also { if (it) events += "playing" } },
                    quietMs = 10,
                    pollMs = 10,
                    clock = { now },
                    sleep = { now += it },
                )

            EpgIndexer.getInstance(context).incrementalVacuum(pause)

            assertEquals(listOf("playing", "playing", "step", "step"), events)
            verify { sdb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
        }
}
