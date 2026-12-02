package org.njarasoa.fijerena.core.network.catalogue

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LocalCatalogue] reads one source's stored catalogue into models: categories, titles, search,
 * other copies and counts, with the profile filter. Against a real in-memory `xtream_v2.db` under
 * Robolectric, with made-up titles. See the Jellyfin merge plan, Phase 2 step 6.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalCatalogueTest {
    private lateinit var db: XtreamDatabase
    private lateinit var catalogue: LocalCatalogue

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        db.categoryDao().insertAll(
            listOf(
                XtreamCategoryEntity("c-drama", P, "Drama", type = XtreamCategoryEntity.TYPE_VOD),
                XtreamCategoryEntity("c-hidden", P, "Hidden Films", type = XtreamCategoryEntity.TYPE_VOD, excluded = true),
                XtreamCategoryEntity("c-empty", P, "Arthouse", type = XtreamCategoryEntity.TYPE_VOD),
                XtreamCategoryEntity("s-crime", P, "Crime", type = XtreamCategoryEntity.TYPE_SERIES),
                XtreamCategoryEntity("l-news", P, "News", type = XtreamCategoryEntity.TYPE_LIVE),
                // Another source's row with the same ids: never read.
                XtreamCategoryEntity("c-drama", OTHER, "Drama", type = XtreamCategoryEntity.TYPE_VOD),
            ),
        )
        db.streamDao().insertAll(
            listOf(
                movie(1, "c-drama", "EN - Harbour Lights (2001)", tmdbId = "111", posterPath = "/p1.jpg"),
                movie(2, "c-drama", "FR - Harbour Lights (2001)", tmdbId = "111"),
                movie(3, "c-hidden", "Harbour Secrets", tmdbId = "222"),
                movie(4, "c-drama", "Shark Lagoon"),
                movie(1, "c-drama", "Harbour Elsewhere", tmdbId = "111", providerId = OTHER),
                XtreamStreamEntity(
                    streamId = 100,
                    providerId = P,
                    type = XtreamStreamEntity.TYPE_LIVE,
                    num = 1,
                    name = "News 24",
                    streamType = "live",
                    epgChannelId = "news24.example",
                    categoryId = "l-news",
                ),
            ),
        )
        db.seriesDao().insertAll(
            listOf(
                XtreamSeriesEntity(
                    10,
                    P,
                    num = 1,
                    name = "Night Desk",
                    cover = "https://img.example.invalid/10.jpg",
                    categoryId = "s-crime",
                    tmdbId = "333",
                ),
                XtreamSeriesEntity(11, P, num = 2, name = "Night Desk (US)", categoryId = "s-crime", tmdbId = "333"),
            ),
        )
        db.episodeDao().insertAll(
            listOf(
                XtreamEpisodeEntity("1001", 10, P, season = 1, episodeNum = 1, title = "Pilot", containerExtension = "mkv"),
                XtreamEpisodeEntity("1002", 10, P, season = 1, episodeNum = 2, title = "Second Shift", containerExtension = "mkv"),
            ),
        )
        catalogue = LocalCatalogue(P, db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun categoriesAreTheShownOnesOfThisSource() =
        runTest {
            assertEquals(listOf("Arthouse", "Drama"), catalogue.getCategories(ContentType.MOVIES).map { it.name })
            assertEquals(listOf("s-crime"), catalogue.getCategories(ContentType.TV_SHOWS).map { it.id })
            assertEquals(listOf("l-news"), catalogue.getCategories(ContentType.LIVE_TV).map { it.id })
            // The count for "X of Y" includes the hidden category.
            assertEquals(3, catalogue.categoryCount(XtreamCategoryEntity.TYPE_VOD))
        }

    @Test
    fun aCategoryListsItsFilmsWithTheTmdbPosterFirst() =
        runTest {
            val items = catalogue.getItems("c-drama", ContentType.MOVIES)

            assertEquals(listOf("1", "2", "4"), items.map { it.id })
            assertEquals(MediaType.MOVIE, items.first().mediaType)
            assertEquals(TmdbApiService.posterUrl("/p1.jpg"), items.first().thumbnailUrl)
            assertEquals(P, catalogue.providerId)
        }

    @Test
    fun aShowCategoryListsSeriesItems() =
        runTest {
            val items = catalogue.getItems("s-crime", ContentType.TV_SHOWS)

            assertEquals(listOf("10", "11"), items.map { it.id })
            assertEquals(MediaType.SERIES, items.first().mediaType)
            assertEquals("https://img.example.invalid/10.jpg", items.first().thumbnailUrl)
        }

    @Test
    fun aLiveChannelKeepsItsGuideId() =
        runTest {
            val channel = catalogue.getItems("l-news", ContentType.LIVE_TV).single()

            assertEquals(MediaType.LIVE_CHANNEL, channel.mediaType)
            assertEquals("news24.example", channel.providerData["epgChannelId"])
        }

    @Test
    fun allItemsLeaveOutTheHiddenCategories() =
        runTest {
            assertEquals(listOf("1", "2", "4"), catalogue.getAllItems(ContentType.MOVIES).map { it.id })
            assertEquals(listOf("10", "11"), catalogue.getAllItems(ContentType.TV_SHOWS).map { it.id })
        }

    @Test
    fun aCategoryWithNoStoredTitlesIsNotCached() {
        assertNull(catalogue.getItemsIfCached("c-empty", ContentType.MOVIES))
        assertNotNull(catalogue.getItemsIfCached("c-drama", ContentType.MOVIES))
    }

    @Test
    fun searchMatchesWordPrefixesOutsideTheHiddenCategories() =
        runTest {
            assertEquals(
                setOf("1", "2"),
                catalogue
                    .search("harb", ContentType.MOVIES, false)!!
                    .getOrThrow()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                setOf("1", "2", "3"),
                catalogue
                    .search("harb", ContentType.MOVIES, true)!!
                    .getOrThrow()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(1, catalogue.countExcludedSearchMatches("harb", ContentType.MOVIES))
            assertNull(catalogue.search("\"\"", ContentType.MOVIES, false))
        }

    @Test
    fun aNumberFindsTheTitlesWithThatTmdbId() =
        runTest {
            assertEquals(listOf("1", "2"), catalogue.search("111", ContentType.MOVIES, false)!!.getOrThrow().map { it.id })
        }

    @Test
    fun otherCopiesLeaveTheItemItselfOut() =
        runTest {
            assertEquals(listOf("2"), catalogue.getAlternateStreams("1", "111", ContentType.MOVIES).map { it.id })
            // Blank: the copies of another source's title, so none is left out.
            assertEquals(listOf("1", "2"), catalogue.getAlternateStreams("", "111", ContentType.MOVIES).map { it.id })
            assertEquals(listOf("11"), catalogue.getAlternateStreams("10", "333", ContentType.TV_SHOWS).map { it.id })
            assertEquals(emptyList<String>(), catalogue.getAlternateStreams("100", "111", ContentType.LIVE_TV).map { it.id })
            assertEquals(emptyList<String>(), catalogue.getAlternateStreams("1", null, ContentType.MOVIES).map { it.id })
        }

    @Test
    fun theCatalogueTmdbIdComesFromTheStoredRow() =
        runTest {
            assertEquals("333", catalogue.getCatalogueTmdbId("10", ContentType.TV_SHOWS))
            assertEquals("111", catalogue.getCatalogueTmdbId("1", ContentType.MOVIES))
            assertNull(catalogue.getCatalogueTmdbId("4", ContentType.MOVIES))
            assertNull(catalogue.getCatalogueTmdbId("not-a-number", ContentType.MOVIES))
        }

    @Test
    fun episodeCountsAreBySeriesId() =
        runTest {
            assertEquals(mapOf("10" to 2), catalogue.getEpisodeCountsBySeries())
        }

    @Test
    fun aChildProfileDoesNotSeeAHiddenTitle() =
        runTest {
            val forChild = LocalCatalogue(P, db) { ParentalRules(hiddenTitles = listOf("shark")) }

            assertEquals(listOf("1", "2"), forChild.getItems("c-drama", ContentType.MOVIES).map { it.id })
            assertEquals(emptyList<String>(), forChild.search("shark", ContentType.MOVIES, false)!!.getOrThrow().map { it.id })
            // Another profile sees it.
            assertEquals(listOf("4"), catalogue.search("shark", ContentType.MOVIES, false)!!.getOrThrow().map { it.id })
        }

    private fun movie(
        id: Int,
        categoryId: String,
        name: String,
        tmdbId: String? = null,
        posterPath: String? = null,
        providerId: Long = P,
    ) = XtreamStreamEntity(
        streamId = id,
        providerId = providerId,
        type = XtreamStreamEntity.TYPE_VOD,
        num = id,
        name = name,
        streamType = "movie",
        streamIcon = "https://img.example.invalid/$id.jpg",
        categoryId = categoryId,
        tmdbId = tmdbId,
        posterPath = posterPath,
    )

    private companion object {
        const val P = 7L
        const val OTHER = 8L
    }
}
