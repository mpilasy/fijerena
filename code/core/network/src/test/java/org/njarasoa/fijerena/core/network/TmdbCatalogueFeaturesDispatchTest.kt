package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.catalogue.LocalCatalogue
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.fixtures.FakeFavoriteStateDao
import org.njarasoa.fijerena.core.network.fixtures.FakeWatchStateDao
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.tmdb.CastMember
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.model.XtreamStream

/**
 * The chart and actor page matches, the Cast tab and the episode guests go to any source that has
 * [TmdbCatalogueFeatures], not to one provider type, and to nothing for a source without them.
 * See the Jellyfin merge plan, Phase 2 step 7.
 */
class TmdbCatalogueFeaturesDispatchTest {
    private lateinit var repository: MediaRepository
    private val titles = listOf(TmdbRecommendation(id = 111, title = "Harbour Lights"), TmdbRecommendation(id = 222, title = "Night Desk"))

    @Before
    fun setup() {
        mockkStatic(Looper::class)
        every { Looper.getMainLooper() } returns mockk(relaxed = true)
        val context = mockk<Context>(relaxed = true)
        every { context.getSharedPreferences(any(), any()) } returns mockk<SharedPreferences>(relaxed = true)
        repository =
            MediaRepository(
                context,
                1L,
                ProfileEntity.DEFAULT_ID,
                watchStateDao = FakeWatchStateDao(),
                favoriteStateDao = FakeFavoriteStateDao(),
                streamDao = mockk(relaxed = true),
                episodeDao = mockk(relaxed = true),
            )
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun aSourceWithTheFeaturesAnswers() =
        runTest {
            val provider = mockk<MediaProvider>(relaxed = true, moreInterfaces = arrayOf(TmdbCatalogueFeatures::class))
            val features = provider as TmdbCatalogueFeatures
            val match = MediaItem(id = "5", name = "Harbour Lights", mediaType = MediaType.MOVIE, categoryId = "1")
            val credits = TitleCredits(cast = listOf(CastMember("9", "A. Actor", "Keeper", null)), crew = emptyList())
            val guests = listOf(CastMember("10", "B. Guest", "Caller", null))
            coEvery { features.findTmdbTitles(titles, ContentType.MOVIES) } returns listOf(match, null)
            coEvery { features.getTmdbCredits("111", ContentType.MOVIES) } returns credits
            coEvery { features.getTmdbEpisodeGuests("222", 1, 2) } returns guests
            repository.setProvider(provider)

            assertEquals(listOf(match, null), repository.findTmdbTitles(titles, ContentType.MOVIES))
            assertEquals(credits, repository.getTmdbCredits("111", ContentType.MOVIES))
            assertEquals(guests, repository.getTmdbEpisodeGuests("222", season = 1, episode = 2))
        }

    @Test
    fun aSourceWithoutTheFeaturesHasNone() =
        runTest {
            repository.setProvider(mockk<MediaProvider>(relaxed = true))

            assertEquals(listOf(null, null), repository.findTmdbTitles(titles, ContentType.MOVIES))
            assertNull(repository.getTmdbCredits("111", ContentType.MOVIES))
            assertNull(repository.getTmdbEpisodeGuests("222", season = 1, episode = 2))
        }

    @Test
    fun xtreamMatchesThroughItsLocalCatalogue() =
        runTest {
            val catalogue = spyk(LocalCatalogue(9L, mockk(relaxed = true)))
            val row = XtreamStream(num = 5, name = "EN - Harbour Lights (2001)", streamType = "movie", streamId = 5, categoryId = "1")
            coEvery { catalogue.rowsWithTmdbId(ContentType.MOVIES, "111", -1) } returns listOf(row)
            coEvery { catalogue.rowsWithTmdbId(ContentType.MOVIES, "222", -1) } returns emptyList()
            coEvery { catalogue.searchRows(ContentType.MOVIES, any(), false) } returns emptyList()
            val provider = XtreamMediaProvider(9L, mockk(relaxed = true), mockk<TmdbApiService>(relaxed = true), catalogue)
            repository.setProvider(provider)

            val found = repository.findTmdbTitles(titles, ContentType.MOVIES)

            assertEquals(listOf("5", null), found.map { it?.id })
            coVerify { catalogue.rowsWithTmdbId(ContentType.MOVIES, "111", -1) }
        }
}
