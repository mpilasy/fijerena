package org.njarasoa.fijerena.core.network.xtream.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/**
 * Measures the upgrade to v34 and [CatalogueImageCompaction] on a big catalogue: time, peak heap,
 * WAL peak and file size (the catalogue footprint plan). Skipped unless asked for:
 *
 * - FIJERENA_FOOTPRINT_SYNTHETIC=1: a v33 catalogue like the plan's (600,000 channels and films,
 *   122,000 shows, 4 sources), built here;
 * - FIJERENA_FOOTPRINT_DB=<path>: a copy of a real v33 `xtream_v2.db` (it is changed in place).
 *
 * Each prints its numbers; `sqlite3 <file> "SELECT … FROM dbstat"` gives the parts afterwards
 * (FIJERENA_FOOTPRINT_KEEP=<path> keeps the synthetic file there).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogueFootprintMeasureTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), XtreamDatabase::class.java)

    @Test
    fun `synthetic catalogue of 722,000 rows`() {
        assumeTrue(System.getenv("FIJERENA_FOOTPRINT_SYNTHETIC") != null)
        val name = "footprint-synthetic.db"
        context.deleteDatabase(name)
        helper.createDatabase(name, 33).apply {
            fill(this)
            execSQL("PRAGMA auto_vacuum = FULL")
            execSQL("VACUUM")
            close()
        }
        val file = context.getDatabasePath(name)
        measure(file.path)
        System.getenv("FIJERENA_FOOTPRINT_KEEP")?.let { file.copyTo(File(it), overwrite = true) }
    }

    @Test
    fun `real catalogue copy`() {
        val path = System.getenv("FIJERENA_FOOTPRINT_DB")
        assumeTrue(path != null)
        measure(path!!)
    }

    private fun measure(path: String) {
        val wal = File("$path-wal")
        val sizeBefore = File(path).length()
        val peak = Peak(wal).also { it.start() }

        val openStart = System.nanoTime()
        val db =
            Room
                .databaseBuilder(context, XtreamDatabase::class.java, path)
                .addMigrations(*XtreamDatabase.ALL_MIGRATIONS)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .allowMainThreadQueries()
                .build()
        val raw = db.openHelper.writableDatabase
        assertEquals(34, raw.version)
        // As XtreamDatabase's onOpen.
        raw.execSQL("PRAGMA synchronous = NORMAL")
        raw.query("PRAGMA journal_size_limit = 10485760").use { it.moveToFirst() }
        val openMs = (System.nanoTime() - openStart) / 1_000_000
        val rows = count(raw, "xtream_streams") + count(raw, "xtream_series")

        // As each source's next full sync: offer the best start of its addresses.
        val providers =
            raw.query("SELECT DISTINCT providerId FROM xtream_streams UNION SELECT providerId FROM xtream_series").use { c ->
                generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList()
            }
        val offerStart = System.nanoTime()
        for (p in providers) {
            for (type in listOf(XtreamStreamEntity.TYPE_LIVE, XtreamStreamEntity.TYPE_VOD)) {
                db.streamDao().offerImagePrefix(
                    p,
                    type,
                    sample(raw, "SELECT streamIcon FROM xtream_streams WHERE providerId = $p AND type = '$type'"),
                )
            }
            db.seriesDao().offerImagePrefix(
                p,
                CatalogueImagePrefix.KIND_COVER,
                sample(raw, "SELECT cover FROM xtream_series WHERE providerId = $p"),
            )
            db.seriesDao().offerImagePrefix(
                p,
                CatalogueImagePrefix.KIND_BACKDROP,
                sample(raw, "SELECT backdropPath FROM xtream_series WHERE providerId = $p"),
            )
        }
        val offerMs = (System.nanoTime() - offerStart) / 1_000_000
        val prefixes = db.catalogueImagePrefixDao().let { dao -> providers.flatMap { dao.imagePrefixes(it) } }

        System.gc()
        peak.resetHeap()
        val compactStart = System.nanoTime()
        runBlocking { providers.forEach { CatalogueImageCompaction.compact(db, it) } }
        val compactMs = (System.nanoTime() - compactStart) / 1_000_000
        val compactionWal = peak.walMb()
        val compactionHeap = peak.heapMb()
        val ftsStart = System.nanoTime()
        listOf("xtream_streams_fts", "xtream_series_fts").forEach { raw.execSQL("INSERT INTO `$it`(`$it`) VALUES('optimize')") }
        val ftsMs = (System.nanoTime() - ftsStart) / 1_000_000
        raw.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        peak.stopNow()
        val pages = long(raw, "PRAGMA page_count")
        val free = long(raw, "PRAGMA freelist_count")
        db.close()

        println(
            """
            |footprint: $path
            |  rows: $rows (streams and series), sources: ${providers.size}
            |  open with migration 33->34: $openMs ms
            |  offers (sampling every address): $offerMs ms
            |  starts: ${prefixes.joinToString { "${it.providerId}/${it.kind}=${it.prefix.length} chars" }}
            |  compaction: $compactMs ms, search index merge: $ftsMs ms
            |  compaction: peak heap above its start $compactionHeap MB, peak WAL $compactionWal MB
            |  with the search index merge: peak WAL ${peak.walMb()} MB
            |  file: ${sizeBefore / 1_000_000.0} MB before, ${pages * PAGE / 1_000_000.0} MB after ($free free pages)
            """.trimMargin(),
        )
    }

    private fun sample(
        raw: SupportSQLiteDatabase,
        sql: String,
    ) = CatalogueImagePrefix.Sample().apply {
        raw.query(sql).use { c -> while (c.moveToNext()) add(c.getString(0)) }
    }

    private fun count(
        raw: SupportSQLiteDatabase,
        table: String,
    ) = long(raw, "SELECT COUNT(*) FROM $table")

    private fun long(
        raw: SupportSQLiteDatabase,
        sql: String,
    ) = raw.query(sql).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /** Peaks of the heap and the WAL file, read every 20 ms. */
    private class Peak(
        private val wal: File,
    ) : Thread() {
        @Volatile private var running = true

        @Volatile private var base = used()

        @Volatile private var heap = 0L

        @Volatile private var walBytes = 0L

        private fun used() = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

        fun resetHeap() {
            base = used()
            heap = 0L
        }

        fun heapMb() = "%.1f".format(heap / 1e6)

        fun walMb() = "%.1f".format(walBytes / 1e6)

        override fun run() {
            while (running) {
                heap = maxOf(heap, used() - base)
                walBytes = maxOf(walBytes, wal.length())
                sleep(INTERVAL_MS)
            }
        }

        fun stopNow() {
            running = false
            join()
        }
    }

    /** Rows shaped like the plan's survey: address mix, text sizes and counts per source. */
    private fun fill(db: SupportSQLiteDatabase) {
        val random = Random(SEED)

        fun text(n: Int) = buildString { repeat(n / 5) { append(WORDS[random.nextInt(WORDS.size)]).append(' ') } }

        fun token(n: Int) = buildString { repeat(n) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
        db.beginTransaction()
        try {
            for (p in 1L..SOURCES) {
                val panel = "http://panel$p.example.invalid:8080"
                var id = 0
                repeat(LIVE_PER_SOURCE) {
                    id++
                    val icon =
                        when (random.nextInt(100)) {
                            in 0..85 -> "$panel/stalker_portal/misc/logos/320/$id.png?ver=${random.nextInt(99_999)}"
                            in 86..95 -> "https://logos$p.example.invalid/picons/${token(10)}.png"
                            else -> null
                        }
                    db.insert("xtream_streams", SQLiteDatabase.CONFLICT_NONE, stream(id, p, "LIVE", "Channel ${text(16)}", icon, null))
                }
                repeat(VOD_PER_SOURCE) {
                    id++
                    val icon =
                        when (random.nextInt(100)) {
                            in 0..67 -> "https://image.tmdb.example.invalid/t/p/w600_and_h900_bestv2/${token(27)}.jpg"
                            in 68..97 -> "$panel/stalker_portal/screenshots/${id / 100}/$id.jpg"
                            else -> null
                        }
                    db.insert("xtream_streams", SQLiteDatabase.CONFLICT_NONE, stream(id, p, "VOD", "Film ${text(24)}", icon, text(40)))
                }
                repeat(SERIES_PER_SOURCE) { n ->
                    val cover =
                        if (random.nextInt(100) < 68) {
                            "https://image.tmdb.example.invalid/t/p/w600_and_h900_bestv2/${token(27)}.jpg"
                        } else {
                            "$panel/stalker_portal/screenshots/${n / 100}/$n.jpg"
                        }
                    val backdrop =
                        if (random.nextInt(100) < 80) {
                            (1..3).joinToString(",") { "https://image.tmdb.example.invalid/t/p/w1280/${token(27)}.jpg" }
                        } else {
                            null
                        }
                    db.insert(
                        "xtream_series",
                        SQLiteDatabase.CONFLICT_NONE,
                        ContentValues().apply {
                            put("seriesId", n + 1)
                            put("providerId", p)
                            put("num", n + 1)
                            put("name", "Show ${text(24)}")
                            put("cover", cover)
                            put("plot", text(300))
                            put("cast", text(60))
                            put("genre", "Drama")
                            put("releaseDate", "2020-01-01")
                            put("rating", "7.1")
                            put("categoryId", "${n % 40}")
                            put("backdropPath", backdrop)
                            put("contentHash", random.nextInt())
                            put("excluded", 0)
                            put("allowed", 0)
                        },
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun stream(
        id: Int,
        p: Long,
        type: String,
        name: String,
        icon: String?,
        description: String?,
    ) = ContentValues().apply {
        put("streamId", id)
        put("providerId", p)
        put("type", type)
        put("num", id)
        put("name", name)
        put("streamType", if (type == "LIVE") "live" else "movie")
        put("streamIcon", icon)
        put("epgChannelId", if (type == "LIVE") "ch$id.example" else null)
        put("added", "1700000000")
        put("categoryId", "${id % 120}")
        put("tvArchive", 0)
        put("tvArchiveDuration", 0)
        put("contentHash", id * 31 + p.toInt())
        put("description", description)
        put("excluded", 0)
        put("allowed", 0)
    }

    private companion object {
        const val SEED = 7
        const val PAGE = 4096L
        const val INTERVAL_MS = 20L
        const val SOURCES = 4L
        const val LIVE_PER_SOURCE = 54_000
        const val VOD_PER_SOURCE = 96_000
        const val SERIES_PER_SOURCE = 30_500
        const val ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val WORDS = listOf("the", "night", "river", "story", "of", "a", "man", "who", "found", "light", "city", "war", "love")
    }
}
