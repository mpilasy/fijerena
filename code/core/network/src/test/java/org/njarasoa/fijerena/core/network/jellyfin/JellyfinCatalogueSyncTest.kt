package org.njarasoa.fijerena.core.network.jellyfin

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.jellyfin.FakeCatalogueSource.Companion.id
import org.njarasoa.fijerena.core.network.jellyfin.FakeCatalogueSource.Companion.library
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.xtream.SyncDelta
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * [JellyfinCatalogueSync] against a server in memory ([FakeCatalogueSource]) and a real in-memory
 * `xtream_v2.db` under Robolectric: the mapping, the local ids, the pages, the later syncs that ask
 * only for changes, removals, library moves, the empty-server guard and the search index. Made-up
 * titles only. See the Jellyfin merge plan → Phase 1.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class JellyfinCatalogueSyncTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: XtreamDatabase
    private lateinit var prefs: SharedPreferences
    private val server = FakeCatalogueSource()
    private var clockMs = Instant.parse("2026-11-20T12:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(context, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        prefs = context.getSharedPreferences("jellyfin-sync-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        server.libraries =
            listOf(
                library(FILMS, "Films", "movies"),
                library(SHOWS, "Shows", "tvshows"),
                library("lib-music", "Music", "music"),
                library("lib-live", "Live TV", "livetv"),
                library("lib-sets", "Collections", "boxsets"),
            )
    }

    @After
    fun tearDown() = db.close()

    private fun sync(loginKey: String = "login-1"): SyncDelta =
        runBlocking {
            JellyfinCatalogueSync(P, "http://example.invalid:8096/", loginKey, server, db, prefs, { CategoryFilters() }, { clockMs }).run()
        }

    private fun movie(
        id: String,
        name: String,
        saved: String = "2026-11-01T08:00:00.0000000Z",
        providerIds: Map<String, String> = emptyMap(),
    ) = JellyfinItem(
        id = id,
        name = name,
        type = "Movie",
        overview = "Plot of $name.",
        productionYear = 2001,
        communityRating = 7.25f,
        officialRating = "PG",
        runTimeTicks = 63_000_000_000L,
        genres = listOf("Drama", "Comedy"),
        imageTags = mapOf("Primary" to "tag$name"),
        container = "mkv,webm",
        providerIds = providerIds,
        dateCreated = "2026-10-01T00:00:00.0000000Z",
        dateLastSaved = saved,
        premiereDate = "2001-05-04T00:00:00.0000000Z",
        studios = listOf(JellyfinStudio("Studio One")),
    )

    private fun show(
        id: String,
        name: String,
    ) = JellyfinItem(
        id = id,
        name = name,
        type = "Series",
        overview = "Plot of $name.",
        communityRating = 8f,
        imageTags = mapOf("Primary" to "p"),
        backdropImageTags = listOf("b"),
        providerIds = mapOf("Tmdb" to "4242"),
        dateLastSaved = "2026-11-01T08:00:00.0000000Z",
        dateLastMediaAdded = "2026-11-02T00:00:00Z",
        status = "Continuing",
    )

    private fun episode(
        id: String,
        name: String,
        showId: String,
        number: Int,
        container: String? = "mp4",
    ) = JellyfinItem(
        id = id,
        name = name,
        type = "Episode",
        seriesId = showId,
        parentIndexNumber = 1,
        indexNumber = number,
        container = container,
        runTimeTicks = 13_000_000_000L,
        premiereDate = "2026-01-0${number}T00:00:00.0000000Z",
        dateLastSaved = "2026-11-01T08:00:00.0000000Z",
    )

    private fun filmRow(serverId: String): XtreamStreamEntity? = db.streamDao().getStreamById(P, JellyfinLocalIds.hash(serverId))

    @Test
    fun `a full sync maps the films, shows and episodes and skips the other libraries`() {
        val filmId = id(0x1a2b3c4d)
        val showId = id(0x2b3c4d5e)
        server.add(FILMS, movie(filmId, "Paper Lantern", providerIds = mapOf("tmdb" to "603")))
        server.add(SHOWS, show(showId, "Harbour Lights"))
        server.add(SHOWS, episode(id(0x3c4d5e6f), "Arrival", showId, 1), episode(id(0x4d5e6f70), "Departure", showId, 2, container = null))
        server.add("lib-music", JellyfinItem(id = id(0x5e6f7081), name = "Song", type = "Movie"))

        val delta = sync()

        val film = filmRow(filmId)!!
        assertEquals(0x1a2b3c4d, film.streamId)
        assertEquals("Paper Lantern", film.name)
        assertEquals(XtreamStreamEntity.TYPE_VOD, film.type)
        assertEquals(FILMS, film.categoryId)
        assertEquals(filmId, film.serverItemId)
        assertEquals("603", film.tmdbId)
        assertEquals("mkv", film.containerExtension)
        assertEquals("2001-05-04", film.releaseDate)
        assertEquals("7.3", film.rating)
        assertEquals("01:45:00", film.duration)
        assertEquals("Drama, Comedy", film.genre)
        assertEquals("PG", film.contentRating)
        assertEquals(Instant.parse("2026-10-01T00:00:00Z").epochSecond.toString(), film.added)
        assertEquals("http://example.invalid:8096/Items/$filmId/Images/Primary?maxHeight=400&tag=tagPaper Lantern", film.streamIcon)
        assertFalse(film.streamIcon!!.contains("api_key"))
        assertTrue(film.facts!!.contains("Studio One"))

        val showRow = db.seriesDao().getSeriesById(P, JellyfinLocalIds.hash(showId))!!
        assertEquals("Harbour Lights", showRow.name)
        assertEquals(SHOWS, showRow.categoryId)
        assertEquals("4242", showRow.tmdbId)
        assertEquals(Instant.parse("2026-11-02T00:00:00Z").epochSecond.toString(), showRow.lastModified)
        assertTrue(showRow.backdropPath!!.endsWith("/Images/Backdrop/0?maxWidth=1280&tag=b"))

        val episodes = db.episodeDao().getEpisodes(P, showRow.seriesId)
        assertEquals(listOf("Arrival", "Departure"), episodes.map { it.title })
        assertEquals(JellyfinLocalIds.hash(id(0x3c4d5e6f)).toString(), episodes[0].id)
        assertEquals("mp4", episodes[0].containerExtension)
        assertEquals("", episodes[1].containerExtension)
        assertEquals(1300, episodes[0].durationSecs)
        assertEquals("2026-01-01", episodes[0].airDate)

        assertEquals(listOf(FILMS), db.categoryDao().getCategoryIds(P, XtreamCategoryEntity.TYPE_VOD))
        assertEquals(listOf(SHOWS), db.categoryDao().getCategoryIds(P, XtreamCategoryEntity.TYPE_SERIES))
        assertNull(db.streamDao().getStreamById(P, 0x5e6f7081))
        assertEquals(SyncDelta(inserted = 4), delta)
        // Never the user's state, and the content pages ask for the dates and the TMDB id.
        assertTrue(server.calls.filter { it.fields != null }.all { "ProviderIds" in it.fields!! && "DateLastSaved" in it.fields!! })
    }

    @Test
    fun `a mixed library gives films and shows`() {
        server.libraries = listOf(library("lib-mixed", "Everything", null))
        server.add("lib-mixed", movie(id(0x11111111), "Stone Garden"), show(id(0x22222222), "Night Ferry"))

        sync()

        assertEquals("lib-mixed", filmRow(id(0x11111111))?.categoryId)
        assertEquals("lib-mixed", db.seriesDao().getSeriesById(P, 0x22222222)?.categoryId)
        assertEquals(listOf("lib-mixed"), db.categoryDao().getCategoryIds(P, XtreamCategoryEntity.TYPE_VOD))
        assertEquals(listOf("lib-mixed"), db.categoryDao().getCategoryIds(P, XtreamCategoryEntity.TYPE_SERIES))
    }

    @Test
    fun `two ids with the same hash take the next slot, and keep their ids in later syncs`() {
        val first = id(0x0abcdef0, 1)
        val second = id(0x0abcdef0, 2)
        server.add(FILMS, movie(first, "Alpha Road"), movie(second, "Beta Road"))

        sync()
        assertEquals(first, db.streamDao().getStreamById(P, 0x0abcdef0)?.serverItemId)
        assertEquals(second, db.streamDao().getStreamById(P, 0x0abcdef1)?.serverItemId)

        // Names swapped: the server now lists them in the other order. A full sync again.
        server.items[FILMS] = mutableListOf(movie(first, "Zulu Road"), movie(second, "Alpha Road"))
        prefs.edit().clear().commit()
        val delta = sync()

        assertEquals("Zulu Road", db.streamDao().getStreamById(P, 0x0abcdef0)?.name)
        assertEquals("Alpha Road", db.streamDao().getStreamById(P, 0x0abcdef1)?.name)
        assertEquals(SyncDelta(updated = 2), delta)
    }

    @Test
    fun `an unchanged item is not written again`() {
        server.add(FILMS, movie(id(0x12345678), "Quiet Hill"))
        sync()
        prefs.edit().clear().commit()

        assertEquals(SyncDelta(), sync())
    }

    @Test
    fun `the items come in pages of 300 and the ids in pages of 1000`() {
        repeat(650) { n -> server.add(FILMS, movie(id(0x01000000L + n * 0x10000L), "Film %04d".format(n))) }

        sync()

        val content = server.calls.filter { it.type == "Movie" && it.fields != null }
        assertEquals(listOf(0, 300, 600), content.map { it.startIndex })
        assertTrue(content.all { it.limit == JellyfinCatalogueSync.PAGE_SIZE && it.parentId == FILMS })
        assertEquals(listOf(0), server.calls.filter { it.type == "Movie" && it.fields == null }.map { it.startIndex })
        assertEquals(650, db.streamDao().countStreams(P, XtreamStreamEntity.TYPE_VOD))
    }

    @Test
    fun `a later sync asks only for changes and deletes what the server dropped`() {
        val kept = id(0x10000001)
        val changed = id(0x10000002)
        val dropped = id(0x10000003)
        server.add(FILMS, movie(kept, "Kept Film"), movie(changed, "Old Name"), movie(dropped, "Dropped Film"))
        sync()
        assertEquals(FakeCatalogueSource.SERVER_DATE_MS, prefs.getLong(JellyfinCatalogueSync.KEY_WATERMARK, 0L))

        server.remove(dropped)
        server.remove(changed)
        server.add(FILMS, movie(changed, "New Name", saved = "2026-11-21T09:00:00.0000000Z"))
        server.calls.clear()
        clockMs += 3600_000L
        val delta = sync()

        val since = Instant.ofEpochMilli(FakeCatalogueSource.SERVER_DATE_MS - JellyfinCatalogueSync.WATERMARK_MARGIN_MS).toString()
        assertTrue(server.calls.filter { it.fields != null && it.ids == null }.all { it.minDateLastSaved == since })
        assertEquals("New Name", filmRow(changed)?.name)
        assertEquals("Kept Film", filmRow(kept)?.name)
        assertNull(filmRow(dropped))
        assertEquals(SyncDelta(updated = 1, deleted = 1), delta)
    }

    @Test
    fun `a removed show takes its episodes with it`() {
        val showId = id(0x20000001)
        server.add(FILMS, movie(id(0x20000003), "Staying Film"))
        server.add(SHOWS, show(showId, "Gone Show"), episode(id(0x20000002), "One", showId, 1))
        sync()

        server.items[SHOWS] = mutableListOf()
        assertEquals(SyncDelta(deleted = 2), sync())

        assertNull(db.seriesDao().getSeriesById(P, 0x20000001))
        assertEquals(0, db.episodeDao().countEpisodes(P))
    }

    @Test
    fun `an episode whose show has no row is left out`() {
        server.add(SHOWS, episode(id(0x30000001), "Stray", id(0x30000002), 1))

        sync()

        assertEquals(0, db.episodeDao().countEpisodes(P))
    }

    @Test
    fun `a server that lists nothing deletes nothing`() {
        server.add(FILMS, movie(id(0x40000001), "Safe Film"))
        server.add(SHOWS, show(id(0x40000002), "Safe Show"))
        sync()

        server.items.clear()
        assertEquals(SyncDelta(), sync())
        server.libraries = emptyList()
        assertEquals(SyncDelta(), sync())

        assertEquals("Safe Film", filmRow(id(0x40000001))?.name)
        assertEquals("Safe Show", db.seriesDao().getSeriesById(P, 0x40000002)?.name)
        assertEquals(listOf(FILMS), db.categoryDao().getCategoryIds(P, XtreamCategoryEntity.TYPE_VOD))
    }

    @Test
    fun `an item moved to another library follows it, and one in two libraries goes in the first by name`() {
        server.libraries = listOf(library("lib-b", "B Films", "movies"), library("lib-a", "A Films", "movies"))
        val both = id(0x50000001)
        val moving = id(0x50000002)
        server.add("lib-b", movie(both, "Shared Film"), movie(moving, "Moving Film"))
        server.add("lib-a", movie(both, "Shared Film"))
        sync()
        assertEquals("lib-a", filmRow(both)?.categoryId)
        assertEquals("lib-b", filmRow(moving)?.categoryId)

        // Moved with no change of its own: only the id pass sees it.
        server.remove(moving)
        server.add("lib-a", movie(moving, "Moving Film"))
        sync()

        assertEquals("lib-a", filmRow(moving)?.categoryId)
        assertEquals("lib-a", filmRow(both)?.categoryId)
    }

    @Test
    fun `items with no row after a changes-only sync are fetched by id`() {
        server.add(FILMS, movie(id(0x60000001), "First Film"))
        sync()

        // A new library of old items: their dates are before the watermark.
        server.libraries = server.libraries + library("lib-new", "New Films", "movies")
        server.add("lib-new", movie(id(0x60000002), "Old Film"))
        server.calls.clear()
        val delta = sync()

        assertEquals("lib-new", filmRow(id(0x60000002))?.categoryId)
        assertTrue(server.calls.any { it.ids == id(0x60000002) })
        assertEquals(SyncDelta(inserted = 1), delta)
    }

    @Test
    fun `the next sync is a full one after a login change or a week`() {
        server.add(FILMS, movie(id(0x70000001), "Some Film"))
        sync()

        server.calls.clear()
        sync(loginKey = "login-2")
        assertTrue(server.calls.all { it.minDateLastSaved == null })

        server.calls.clear()
        sync(loginKey = "login-2")
        assertTrue(server.calls.any { it.minDateLastSaved != null })

        server.calls.clear()
        clockMs += JellyfinCatalogueSync.FULL_SYNC_INTERVAL_MS
        sync(loginKey = "login-2")
        assertTrue(server.calls.all { it.minDateLastSaved == null })
    }

    @Test
    fun `a sync that fails keeps no watermark`() {
        server.add(FILMS, movie(id(0x71000001), "Some Film"))
        server.failOn = "Episode"

        assertThrows(java.io.IOException::class.java) { sync() }

        assertEquals(0L, prefs.getLong(JellyfinCatalogueSync.KEY_WATERMARK, 0L))
    }

    @Test
    fun `the search index finds the Jellyfin rows`() {
        server.add(FILMS, movie(id(0x72000001), "Lantern Festival"))
        server.add(SHOWS, show(id(0x72000002), "Lantern Keepers"))

        sync()

        assertEquals(
            listOf("Lantern Festival"),
            db.streamDao().searchByFts(P, XtreamStreamEntity.TYPE_VOD, "lantern*", true).map { it.name },
        )
        assertEquals(listOf("Lantern Keepers"), db.seriesDao().searchByFts(P, "lantern*", true).map { it.name })
    }

    private companion object {
        const val P = 9L
        const val FILMS = "lib-films"
        const val SHOWS = "lib-shows"
    }
}
