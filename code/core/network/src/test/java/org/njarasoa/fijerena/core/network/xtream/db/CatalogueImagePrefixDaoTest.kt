package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The catalogue rows store their image addresses without the source's common start (v34), and
 * every DAO read gives them back whole: before, during and after [CatalogueImageCompaction], and
 * across a change of the start. See [CatalogueImagePrefix].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogueImagePrefixDaoTest {
    private lateinit var db: XtreamDatabase
    private val streams get() = db.streamDao()
    private val series get() = db.seriesDao()

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `every stream query gives the whole address back`() {
        val films = (1..60).map { film(it, "${POSTER}poster$it.jpg") } + film(61, "http://panel.example.invalid/shots/61.jpg")
        streams.insertAll(films)

        assertEquals(CatalogueImagePrefixEntity(P, VOD, POSTER, pending = false), streams.imagePrefix(P, VOD))
        assertEquals("\u0001poster1.jpg", storedIcon(1))
        assertEquals("http://panel.example.invalid/shots/61.jpg", storedIcon(61))

        val icons = films.associate { it.streamId to it.streamIcon }
        assertEquals(icons, streams.getAllStreams(P, VOD).associate { it.streamId to it.streamIcon })
        assertEquals(icons, streams.getAllStreamsIncludingExcluded(P, VOD).associate { it.streamId to it.streamIcon })
        assertEquals(icons, streams.getStreamsByCategory(P, VOD, "c1").associate { it.streamId to it.streamIcon })
        assertEquals(icons[7], streams.getStreamById(P, 7)?.streamIcon)
        assertEquals(icons[61], streams.getStreamById(P, 61)?.streamIcon)
        assertEquals(listOf(icons[2]), streams.getByTmdbId(P, VOD, "tmdb2", excludeStreamId = 0).map { it.streamIcon })
        assertEquals(icons[3], streams.searchByFts(P, VOD, "\"film3\"", includeExcluded = false).single().streamIcon)
        assertEquals(mapOf(4 to icons[4], 61 to icons[61]), streams.getIconsByIds(P, VOD, listOf(4, 61)))
    }

    @Test
    fun `a stream read back equals the stream written, every column`() {
        val full =
            XtreamStreamEntity(
                streamId = 5,
                providerId = P,
                type = VOD,
                num = 9,
                name = "Film 5",
                streamType = "movie",
                streamIcon = "${POSTER}five.jpg",
                epgChannelId = "epg",
                added = "1700000000",
                categoryId = "c1",
                customSid = "sid",
                tvArchive = 1,
                directSource = "http://direct.example.invalid/5",
                tvArchiveDuration = 3,
                contentHash = 42,
                description = "plot",
                cast = "cast",
                director = "director",
                genre = "genre",
                releaseDate = "2020",
                rating = "7.5",
                duration = "01:30:00",
                youtubeTrailer = "yt",
                excluded = true,
                contentRating = "PG",
                tmdbId = "tmdb5",
                containerExtension = "mkv",
                detailFetchedAt = 123L,
                posterPath = "/p.jpg",
                facts = "{}",
                allowed = true,
                serverItemId = "abc",
            )
        streams.insertAll((1..60).filter { it != 5 }.map { film(it, "${POSTER}p$it.jpg") } + full)

        assertEquals("\u0001five.jpg", storedIcon(5))
        assertEquals(full, streams.getStreamById(P, 5))
        assertEquals(full, streams.getAllStreamsIncludingExcluded(P, VOD).single { it.streamId == 5 })
    }

    @Test
    fun `every series query gives whole covers and backdrop lists back`() {
        val shows = (1..60).map { show(it) } + show(61, cover = "http://panel.example.invalid/c.jpg", backdrop = null)
        series.insertAll(shows)

        assertEquals(COVER_START, series.imagePrefix(P, CatalogueImagePrefix.KIND_COVER)?.prefix)
        assertEquals(BACKDROP_START, series.imagePrefix(P, CatalogueImagePrefix.KIND_BACKDROP)?.prefix)
        assertEquals("\u00011a.jpg,\u00011b.jpg", stored("SELECT backdropPath FROM xtream_series WHERE seriesId = 1"))

        val whole = shows.associate { it.seriesId to (it.cover to it.backdropPath) }

        fun List<XtreamSeriesEntity>.pairs() = associate { it.seriesId to (it.cover to it.backdropPath) }
        assertEquals(whole, series.getAllSeries(P).pairs())
        assertEquals(whole, series.getSeriesByCategory(P, "c1").pairs())
        assertEquals(whole[8], series.getSeriesById(P, 8)?.let { it.cover to it.backdropPath })
        assertEquals(listOf(whole[2]), series.getByTmdbId(P, "tmdb2", excludeSeriesId = 0).map { it.cover to it.backdropPath })
        assertEquals(whole[3], series.searchByFts(P, "\"show3\"", includeExcluded = false).single().let { it.cover to it.backdropPath })
        assertEquals(mapOf(4 to whole[4]?.first, 61 to whole[61]?.first), series.getCoversByIds(P, listOf(4, 61)))
    }

    @Test
    fun `a series read back after a detail refresh keeps its whole addresses`() {
        series.insertAll((1..60).map { show(it) })
        val existing = series.getSeriesById(P, 9)!!
        // As XtreamContentManager.getSeriesInfo: a read row, changed and written again.
        series.insertAll(listOf(existing.copy(plot = "new plot", backdropPath = "${BACKDROP_START}new.jpg")))

        val again = series.getSeriesById(P, 9)!!
        assertEquals("new plot", again.plot)
        assertEquals(existing.cover, again.cover)
        assertEquals("${BACKDROP_START}new.jpg", again.backdropPath)
        assertEquals("\u0001new.jpg", stored("SELECT backdropPath FROM xtream_series WHERE seriesId = 9"))
    }

    @Test
    fun `rows written before a start exist are rewritten after the sync offers one`() =
        runBlocking {
            // As after the upgrade to v34: rows written whole, one with a marker a server sent.
            streams.insertStoredRows((1..5).map { film(it, "${POSTER}p$it.jpg") } + film(6, "$POSTER\u0001p6.jpg"))
            streams.insertAll(listOf(film(7, "${POSTER}p7.jpg")))
            assertNull("a small write chooses no start", streams.imagePrefix(P, VOD))
            assertEquals("${POSTER}p7.jpg", storedIcon(7))
            val rowidBefore = rowid(1)

            streams.offerImagePrefix(P, VOD, sampleOf((1..7).map { "${POSTER}p$it.jpg" }))
            assertEquals(CatalogueImagePrefixEntity(P, VOD, POSTER, pending = true), streams.imagePrefix(P, VOD))
            assertEquals("${POSTER}p1.jpg", streams.getStreamById(P, 1)?.streamIcon)

            CatalogueImageCompaction.compact(db, P)

            assertFalse(streams.imagePrefix(P, VOD)!!.pending)
            assertEquals("\u0001p1.jpg", storedIcon(1))
            assertEquals("\u0001p6.jpg", storedIcon(6))
            assertNotEquals("the row moved to the end of the table", rowidBefore, rowid(1))
            assertEquals((1..7).map { "${POSTER}p$it.jpg" }, streams.getAllStreams(P, VOD).map { it.streamIcon })
            assertEquals(listOf(4), streams.searchByFts(P, VOD, "\"film4\"", includeExcluded = false).map { it.streamId })
        }

    @Test
    fun `a change of the start keeps every row readable at each step`() =
        runBlocking {
            val old = "http://old.example.invalid/images/"
            streams.insertAll((1..60).map { film(it, "${old}o$it.jpg") })
            assertEquals(old, streams.imagePrefix(P, VOD)?.prefix)

            // The server moved most images: the next full sync offers the new start.
            val moved = (1..60).map { if (it <= 50) "${POSTER}n$it.jpg" else "${old}o$it.jpg" }
            streams.offerImagePrefix(P, VOD, sampleOf(moved))
            assertEquals(POSTER, streams.imagePrefix(P, VOD)?.nextPrefix)
            // The sync writes the changed rows: whole, while the change runs.
            streams.insertAll((1..50).map { film(it, moved[it - 1]) })
            assertEquals(moved[0], storedIcon(1))
            assertEquals("\u0001o55.jpg", storedIcon(55))
            assertEquals(moved, streams.getAllStreams(P, VOD).map { it.streamIcon })

            CatalogueImageCompaction.compact(db, P)

            assertEquals(CatalogueImagePrefixEntity(P, VOD, POSTER, pending = false), streams.imagePrefix(P, VOD))
            assertEquals("\u0001n1.jpg", storedIcon(1))
            assertEquals("${old}o55.jpg", storedIcon(55))
            assertEquals(moved, streams.getAllStreams(P, VOD).map { it.streamIcon })
            streams.insertAll(listOf(film(70, "${POSTER}n70.jpg")))
            assertEquals("\u0001n70.jpg", storedIcon(70))
        }

    @Test
    fun `a start that still saves 3 4 of the best one stays`() {
        streams.insertAll((1..60).map { film(it, "${POSTER}p$it.jpg") })
        val other = "http://y.example.invalid/a/b/c/d/e/f/g/h/i/j/k/"
        // The other start saves 50 × 46 bytes on this sample, the stored one 40 × 55.
        val sample = sampleOf((1..40).map { "${POSTER}p$it.jpg" } + (1..50).map { "$other$it.jpg" })
        assertEquals(other, sample.best())

        streams.offerImagePrefix(P, VOD, sample)

        assertEquals(CatalogueImagePrefixEntity(P, VOD, POSTER), streams.imagePrefix(P, VOD))
    }

    @Test
    fun `each source and kind keeps its own start`() {
        val logos = "http://logos.example.invalid/320/"
        streams.insertAll((1..60).map { film(it, "${POSTER}p$it.jpg") })
        streams.insertAll((1..60).map { film(it, "${logos}l$it.png").copy(type = LIVE) })
        streams.insertAll((1..60).map { film(it, "${logos}q$it.png").copy(providerId = OTHER) })

        assertEquals(POSTER, streams.imagePrefix(P, VOD)?.prefix)
        assertEquals(logos, streams.imagePrefix(P, LIVE)?.prefix)
        assertEquals(logos, streams.imagePrefix(OTHER, VOD)?.prefix)
        assertEquals("${POSTER}p3.jpg", icon(P, VOD, 3))
        assertEquals("${logos}l3.png", icon(P, LIVE, 3))
        assertEquals("${logos}q3.png", icon(OTHER, VOD, 3))
        // getStreamById has no type: each row gets its own type's start.
        streams.insertAll(listOf(film(100, "${logos}l100.png").copy(type = LIVE)))
        assertEquals("\u0001l100.png", stored("SELECT streamIcon FROM xtream_streams WHERE streamId = 100"))
        assertEquals("${logos}l100.png", streams.getStreamById(P, 100)?.streamIcon)
    }

    @Test
    fun `a Jellyfin source's posters and backdrops come back whole`() {
        val server = "https://jellyfin.example.invalid:8096/Items/"
        val films =
            (1..60).map {
                film(it, "$server${"%032x".format(it)}/Images/Primary?maxHeight=400&tag=t$it").copy(serverItemId = "%032x".format(it))
            }
        val shows =
            (1..60).map {
                val id = "%032x".format(it)
                show(
                    it,
                    cover = "$server$id/Images/Primary?maxHeight=400&tag=c",
                    backdrop = "$server$id/Images/Backdrop/0?maxWidth=1280&tag=b",
                ).copy(serverItemId = id)
            }
        streams.insertAll(films)
        series.insertAll(shows)

        assertEquals(server, streams.imagePrefix(P, VOD)?.prefix)
        assertEquals(films.map { it.streamIcon }, streams.getAllStreams(P, VOD).map { it.streamIcon })
        assertEquals(
            shows.associate { it.seriesId to (it.cover to it.backdropPath) },
            series.getAllSeries(P).associate { it.seriesId to (it.cover to it.backdropPath) },
        )
    }

    @Test
    fun `a series pass rewrites covers and backdrops in one move`() =
        runBlocking {
            series.insertStoredRows((1..5).map { show(it) })
            series.offerImagePrefix(P, CatalogueImagePrefix.KIND_COVER, sampleOf((1..5).map { "${COVER_START}$it.jpg" }))
            series.offerImagePrefix(P, CatalogueImagePrefix.KIND_BACKDROP, sampleOf((1..5).map { "${BACKDROP_START}${it}a.jpg" }))

            CatalogueImageCompaction.compact(db, P)

            assertEquals("\u00012.jpg", stored("SELECT cover FROM xtream_series WHERE seriesId = 2"))
            assertEquals("\u00012a.jpg,\u00012b.jpg", stored("SELECT backdropPath FROM xtream_series WHERE seriesId = 2"))
            assertEquals((1..5).map { show(it).cover to show(it).backdropPath }, series.getAllSeries(P).map { it.cover to it.backdropPath })
            assertTrue(db.catalogueImagePrefixDao().imagePrefixes(P).none { it.pending })
        }

    private fun icon(
        providerId: Long,
        type: String,
        id: Int,
    ) = streams.getAllStreamsIncludingExcluded(providerId, type).single { it.streamId == id }.streamIcon

    private fun sampleOf(values: List<String>) = CatalogueImagePrefix.Sample().apply { values.forEach(::add) }

    private fun storedIcon(id: Int) =
        stored("SELECT streamIcon FROM xtream_streams WHERE streamId = $id AND type = '$VOD' AND providerId = $P")

    private fun rowid(id: Int) = stored("SELECT rowid FROM xtream_streams WHERE streamId = $id AND type = '$VOD' AND providerId = $P")

    private fun stored(sql: String): String? =
        db.openHelper.readableDatabase.query(sql).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun film(
        id: Int,
        icon: String?,
    ) = XtreamStreamEntity(
        streamId = id,
        providerId = P,
        type = VOD,
        num = id,
        name = "Film$id",
        streamType = "movie",
        streamIcon = icon,
        categoryId = "c1",
        tmdbId = "tmdb$id",
    )

    private fun show(
        id: Int,
        cover: String? = "${COVER_START}$id.jpg",
        backdrop: String? = "${BACKDROP_START}${id}a.jpg,${BACKDROP_START}${id}b.jpg",
    ) = XtreamSeriesEntity(
        seriesId = id,
        providerId = P,
        num = id,
        name = "Show$id",
        cover = cover,
        backdropPath = backdrop,
        categoryId = "c1",
        tmdbId = "tmdb$id",
    )

    private companion object {
        const val P = 4L
        const val OTHER = 12L
        const val VOD = XtreamStreamEntity.TYPE_VOD
        const val LIVE = XtreamStreamEntity.TYPE_LIVE
        const val POSTER = "https://image.example.invalid/t/p/w600_and_h900_bestv2/"
        const val COVER_START = "https://image.example.invalid/t/p/w342/"
        const val BACKDROP_START = "https://image.example.invalid/t/p/w1280/"
    }
}
