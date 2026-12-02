package org.njarasoa.fijerena.core.network.jellyfin

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.jellyfin.FakeCatalogueSource.Companion.id
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.system.measureTimeMillis

/**
 * The memory a first Jellyfin catalogue sync of 50,000 items holds (5,000 films, 1,000 shows, 44,000
 * episodes), and its time, against an in-memory `xtream_v2.db` under Robolectric. The heap is
 * measured after a GC at each page call, over the heap before the sync (which already holds the
 * server's items). The sync keeps one page of items and the id pass's maps, never the library: the
 * check fails when it holds more than [MAX_GROWTH_BYTES]. Made-up titles only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class JellyfinCatalogueSyncBenchmarkTest {
    private class Server(
        private val lists: Map<Pair<String, String>, List<JellyfinItem>>,
        private val onPage: () -> Unit,
    ) : JellyfinCatalogueSource {
        override suspend fun libraries() =
            listOf(
                FakeCatalogueSource.library(FILMS, "Films", "movies"),
                FakeCatalogueSource.library(SHOWS, "Shows", "tvshows"),
            )

        override suspend fun itemsPage(
            parentId: String?,
            type: String,
            startIndex: Int,
            limit: Int,
            fields: String?,
            minDateLastSaved: String?,
            ids: String?,
        ): JellyfinItemsPage {
            onPage()
            val all = lists[parentId.orEmpty() to type].orEmpty()
            val page = all.subList(startIndex.coerceAtMost(all.size), (startIndex + limit).coerceAtMost(all.size))
            return JellyfinItemsPage(page, all.size, FakeCatalogueSource.SERVER_DATE_MS)
        }
    }

    @Test
    fun `a first sync of 50,000 items holds one page, not the library`() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, XtreamDatabase::class.java).allowMainThreadQueries().build()
        val prefs = context.getSharedPreferences("jellyfin-benchmark", Context.MODE_PRIVATE)
        val films = (0 until FILMS_COUNT).map { n -> item(id(0x10000000L + n * 0x1000L), "Film $n", "Movie") }
        val shows = (0 until SHOWS_COUNT).map { n -> item(id(0x30000000L + n * 0x10000L), "Show $n", "Series") }
        val episodes =
            (0 until EPISODES_COUNT).map { n ->
                item(id(0x50000000L + n * 0x1000L), "Episode $n", "Episode").copy(
                    seriesId = shows[n % SHOWS_COUNT].id,
                    parentIndexNumber = 1,
                    indexNumber = n / SHOWS_COUNT + 1,
                )
            }
        val runtime = Runtime.getRuntime()

        fun used(): Long {
            System.gc()
            return runtime.totalMemory() - runtime.freeMemory()
        }
        val before = used()
        var peak = before
        val server =
            Server(
                mapOf((FILMS to "Movie") to films, (SHOWS to "Series") to shows, (SHOWS to "Episode") to episodes),
                onPage = { peak = maxOf(peak, used()) },
            )

        val ms =
            measureTimeMillis {
                runBlocking { JellyfinCatalogueSync(P, "http://example.invalid", "login", server, db, prefs, { CategoryFilters() }).run() }
            }

        val growth = peak - before
        println("Jellyfin catalogue sync, 50,000 items: $ms ms, peak heap growth ${growth / 1024 / 1024} MB")
        assertEquals(FILMS_COUNT, db.streamDao().countStreams(P, XtreamStreamEntity.TYPE_VOD))
        assertEquals(EPISODES_COUNT, db.episodeDao().countEpisodes(P))
        assertTrue("peak heap growth $growth bytes", growth < MAX_GROWTH_BYTES)
        db.close()
    }

    private fun item(
        id: String,
        name: String,
        type: String,
    ) = JellyfinItem(
        id = id,
        name = name,
        type = type,
        overview = "A short made-up plot for $name, about as long as a real one is on most servers.",
        productionYear = 2010,
        communityRating = 6.5f,
        runTimeTicks = 54_000_000_000L,
        genres = listOf("Drama"),
        imageTags = mapOf("Primary" to "0123456789abcdef0123456789abcdef"),
        container = "mkv",
        providerIds = mapOf("Tmdb" to "12345"),
        dateCreated = "2026-01-01T00:00:00.0000000Z",
        dateLastSaved = "2026-01-01T00:00:00.0000000Z",
        premiereDate = "2010-01-01T00:00:00.0000000Z",
    )

    private companion object {
        const val P = 5L
        const val FILMS = "lib-films"
        const val SHOWS = "lib-shows"
        const val FILMS_COUNT = 5_000
        const val SHOWS_COUNT = 1_000
        const val EPISODES_COUNT = 44_000

        // Measured 2026-12-01: 6 MB (the id maps of 50,000 ids, one page of items). Four times that fails.
        const val MAX_GROWTH_BYTES = 24L * 1024 * 1024
    }
}
