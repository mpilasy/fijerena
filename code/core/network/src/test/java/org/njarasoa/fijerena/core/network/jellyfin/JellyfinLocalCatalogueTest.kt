package org.njarasoa.fijerena.core.network.jellyfin

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.CategoryMatcher
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.network.xtream.manager.XtreamCategoryExclusionSync
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SkipType
import org.njarasoa.fijerena.core.player.model.StreamBitrateLimits
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A Jellyfin source after its catalogue sync: the lists, search and the TMDB features read the
 * local catalogue, the server calls translate between local ids and server ids, and the server's
 * Recent and Favourites come back under local ids. Before the first sync, the lists read the server.
 * Against a real in-memory `xtream_v2.db` under Robolectric, with made-up titles and ids. See the
 * Jellyfin merge plan, Phase 2.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class JellyfinLocalCatalogueTest {
    private lateinit var db: XtreamDatabase
    private val api = mockk<JellyfinApiService>(relaxed = true)
    private val tmdb = mockk<TmdbApiService>(relaxed = true)
    private var childRules: ParentalRules? = null

    private val filmA = local(FILM_A)
    private val filmB = local(FILM_B)
    private val show = local(SHOW)
    private val episode = local(EPISODE)

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        every { api.isAuthenticated() } returns true
        every { api.getUserId() } returns "user"
    }

    @After
    fun tearDown() = db.close()

    private fun provider(database: XtreamDatabase? = db) =
        JellyfinMediaProvider(
            providerId = P,
            serverUrl = "http://jellyfin.invalid",
            username = "user",
            password = "pass",
            deviceId = "device",
            injectedApi = api,
            database = database,
            childRules = { childRules },
            tmdb = tmdb,
        )

    private fun synced() {
        db.categoryDao().insertAll(
            listOf(
                XtreamCategoryEntity(LIB_FILMS, P, "Films", type = XtreamCategoryEntity.TYPE_VOD),
                XtreamCategoryEntity(LIB_LATE, P, "Late Night", type = XtreamCategoryEntity.TYPE_VOD),
                XtreamCategoryEntity(LIB_SHOWS, P, "Shows", type = XtreamCategoryEntity.TYPE_SERIES),
            ),
        )
        db.streamDao().insertAll(
            listOf(
                film(filmA, FILM_A, "Harbour Lights", LIB_FILMS, tmdbId = "111"),
                film(filmB, FILM_B, "Shark Lagoon", LIB_LATE, tmdbId = "222"),
            ),
        )
        db.seriesDao().insertAll(
            listOf(XtreamSeriesEntity(show, P, name = "Night Desk", categoryId = LIB_SHOWS, tmdbId = "333", serverItemId = SHOW)),
        )
        db.episodeDao().insertAll(
            listOf(
                XtreamEpisodeEntity(
                    episode.toString(),
                    show,
                    P,
                    season = 1,
                    episodeNum = 1,
                    title = "Pilot",
                    containerExtension = "mkv",
                    serverItemId = EPISODE,
                ),
            ),
        )
    }

    // Lists

    @Test
    fun listsComeFromTheLocalCatalogueWithLocalIds() =
        runTest {
            synced()
            val provider = provider()

            assertEquals(listOf("Films", "Late Night"), provider.getCategories(ContentType.MOVIES).getOrThrow().map { it.name })
            assertEquals(listOf(filmA.toString()), provider.getItems(LIB_FILMS, ContentType.MOVIES).getOrThrow().map { it.id })
            assertEquals(
                setOf(filmA.toString(), filmB.toString()),
                provider.getAllItems(ContentType.MOVIES).getOrThrow().mapTo(HashSet()) { it.id },
            )
            assertEquals(listOf(show.toString()), provider.getAllItems(ContentType.TV_SHOWS).getOrThrow().map { it.id })
            assertEquals(mapOf(show.toString() to 1), provider.getEpisodeCountsBySeries())
            assertEquals("111", provider.getCatalogueTmdbId(filmA.toString(), ContentType.MOVIES))
            assertEquals(listOf(filmA.toString()), provider.getItemsIfCached(LIB_FILMS, ContentType.MOVIES)?.map { it.id })
            coVerify(exactly = 0) { api.getLibraries() }
            coVerify(exactly = 0) { api.getItems(any(), any(), any(), any(), any()) }
        }

    @Test
    fun searchUsesTheLocalFullTextIndex() =
        runTest {
            synced()
            val provider = provider()

            assertTrue(provider.capabilities.searchesLocally)
            assertEquals(listOf(filmA.toString()), provider.search("harb", ContentType.MOVIES)?.getOrThrow()?.map { it.id })
            assertEquals(listOf(show.toString()), provider.search("night", ContentType.TV_SHOWS)?.getOrThrow()?.map { it.id })
            coVerify(exactly = 0) { api.searchItems(any(), any(), any()) }
        }

    @Test
    fun beforeTheFirstSyncTheListsComeFromTheServer() =
        runTest {
            coEvery { api.getLibraries() } returns
                Result.success(listOf(JellyfinItem(id = LIB_FILMS, name = "Films", type = "CollectionFolder", collectionType = "movies")))
            coEvery {
                api.getItems(
                    parentId = LIB_FILMS,
                    includeItemTypes = "Movie",
                    sortBy = any(),
                    sortOrder = any(),
                    ids = any(),
                )
            } returns
                Result.success(listOf(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie")))
            coEvery { api.searchItems("harb", "Movie", any()) } returns
                Result.success(listOf(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie")))
            val provider = provider()

            assertEquals(listOf("Films"), provider.getCategories(ContentType.MOVIES).getOrThrow().map { it.name })
            assertEquals(listOf(FILM_A), provider.getItems(LIB_FILMS, ContentType.MOVIES).getOrThrow().map { it.id })
            assertEquals(listOf(FILM_A), provider.search("harb", ContentType.MOVIES)?.getOrThrow()?.map { it.id })
        }

    @Test
    fun liveTvIsAlwaysEmpty() =
        runTest {
            synced()
            val provider = provider()

            assertEquals(emptyList<Any>(), provider.getCategories(ContentType.LIVE_TV).getOrThrow())
            assertEquals(emptyList<Any>(), provider.getItems(LIB_FILMS, ContentType.LIVE_TV).getOrThrow())
            assertEquals(emptyList<Any>(), provider.getAllItems(ContentType.LIVE_TV).getOrThrow())
            assertEquals(emptyList<Any>(), provider.search("harb", ContentType.LIVE_TV)?.getOrThrow())
            assertEquals(emptyList<Any>(), provider.getRecentlyPlayed(ContentType.LIVE_TV)?.getOrThrow())
            assertEquals(emptyList<Any>(), provider.getResumeItems(ContentType.LIVE_TV)?.getOrThrow())
            assertEquals(emptyList<Any>(), provider.getFavoriteItems(ContentType.LIVE_TV)?.getOrThrow())
            coVerify(exactly = 0) { api.getRecentlyPlayed(any(), any()) }
            // Also before the first sync, with no server call.
            assertEquals(emptyList<Any>(), provider(database = null).getCategories(ContentType.LIVE_TV).getOrThrow())
            coVerify(exactly = 0) { api.getLibraries() }
        }

    @Test
    fun hiddenLibrariesAndChildRulesApplyToJellyfinLists() =
        runTest {
            synced()
            XtreamCategoryExclusionSync.recompute(
                db.categoryDao(),
                db.streamDao(),
                db.seriesDao(),
                P,
                CategoryFilters(rules = listOf(CategoryMatcher("Late Night"))),
            )
            val provider = provider()

            assertEquals(listOf("Films"), provider.getCategories(ContentType.MOVIES).getOrThrow().map { it.name })
            assertEquals(listOf(filmA.toString()), provider.getAllItems(ContentType.MOVIES).getOrThrow().map { it.id })
            assertEquals(emptyList<String>(), provider.search("shark", ContentType.MOVIES)?.getOrThrow()?.map { it.id })
            assertEquals(1, provider.countExcludedSearchMatches("shark", ContentType.MOVIES))

            childRules = ParentalRules(hiddenTitles = listOf("harbour"))
            assertEquals(emptyList<String>(), provider.getAllItems(ContentType.MOVIES).getOrThrow().map { it.id })
        }

    // Id translation

    @Test
    fun aLocalIdGoesToTheServerAsItsServerId() =
        runTest {
            synced()
            coEvery { api.getItemById(FILM_A) } returns Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))
            val provider = provider()

            val detail = provider.getMovieDetail(filmA.toString()).getOrThrow()

            assertEquals(filmA.toString(), detail.id)
            coVerify { api.getItemById(FILM_A) }
        }

    @Test
    fun aServerIdIsUsedAsItIsAndComesBackAsTheLocalId() =
        runTest {
            synced()
            val dashed = "1a2b3c4d-0000-0000-0000-000000000001"
            coEvery { api.getItemById(dashed) } returns Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))
            val provider = provider()

            assertEquals(filmA.toString(), provider.getMovieDetail(dashed).getOrThrow().id)
            coVerify { api.getItemById(dashed) }
        }

    @Test
    fun anUnknownLocalIdFailsWithNoServerCall() =
        runTest {
            synced()
            val provider = provider()

            assertTrue(provider.getMovieDetail("12345").isFailure)
            assertTrue(provider.setFavorite("12345", true)!!.isFailure)
            assertNull(provider.getPlaybackPosition("12345"))
            provider.onPlaybackStarted("12345")
            coVerify(exactly = 0) { api.getItemById(any()) }
            coVerify(exactly = 0) { api.addFavorite(any()) }
            coVerify(exactly = 0) { api.reportPlaybackStart(any(), any(), any(), any()) }
        }

    @Test
    fun seriesDetailTranslatesTheShowAndItsEpisodes() =
        runTest {
            synced()
            coEvery { api.getItemById(SHOW) } returns Result.success(JellyfinItem(id = SHOW, name = "Night Desk", type = "Series"))
            coEvery { api.getSeasons(SHOW) } returns
                Result.success(listOf(JellyfinItem(id = "season", name = "Season 1", type = "Season", indexNumber = 1)))
            coEvery { api.getItems(parentId = SHOW, includeItemTypes = "Episode", sortBy = any(), sortOrder = any(), ids = any()) } returns
                Result.success(
                    listOf(
                        JellyfinItem(id = EPISODE, name = "Pilot", type = "Episode", indexNumber = 1, parentIndexNumber = 1),
                        JellyfinItem(id = NEW_EPISODE, name = "Second", type = "Episode", indexNumber = 2, parentIndexNumber = 1),
                    ),
                )
            val provider = provider()

            val detail = provider.getSeriesDetail(SeriesId(show.toString())).getOrThrow()

            assertEquals(show.toString(), detail.id)
            // The episode not synced yet keeps its server id.
            assertEquals(listOf(episode.toString(), NEW_EPISODE), detail.episodes["1"]?.map { it.id })
        }

    @Test
    fun playbackReportsAndPositionsUseServerIdsAndAnswerInLocalIds() =
        runTest {
            synced()
            val provider = provider()

            provider.onPlaybackStarted(episode.toString())
            provider.onPlaybackStopped(episode.toString(), 1_000L, 2_000L)
            coVerify { api.reportPlaybackStart(EPISODE, any(), any(), any()) }
            coVerify { api.reportPlaybackStopped(EPISODE, any(), any(), any(), any()) }

            coEvery { api.getUserDataItems(any()) } returns
                Result.success(
                    listOf(
                        JellyfinItem(
                            id = FILM_A,
                            name = "Harbour Lights",
                            type = "Movie",
                            runTimeTicks = 60_000_000_000L,
                            userData = JellyfinUserData(playbackPositionTicks = 30_000_000_000L),
                        ),
                    ),
                )
            val positions = provider.getPlaybackPositions(listOf(filmA.toString(), "12345")).getOrThrow()
            assertEquals(setOf(filmA.toString()), positions.keys)
            assertEquals(3_000_000L, positions.getValue(filmA.toString()).positionMs)
        }

    @Test
    fun aFilmPlayedFromTheMergedListReportsItsSessionAndReadsItsResumePoint() =
        runTest {
            synced()
            coEvery { api.getPlaybackInfo(FILM_A, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = "source-a", container = "mkv", supportsDirectPlay = true)),
                        playSessionId = "session-a",
                    ),
                )
            val item =
                JellyfinItem(
                    id = FILM_A,
                    name = "Harbour Lights",
                    type = "Movie",
                    runTimeTicks = 60_000_000_000L,
                    userData = JellyfinUserData(playbackPositionTicks = 30_000_000_000L),
                )
            // The stream asks with chapters; the resume point read asks without.
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns Result.success(item)
            coEvery { api.getItemById(FILM_A) } returns Result.success(item)
            val provider = provider()
            val film = filmA.toString()

            // As the player calls it: the stream, then the reports, all under the local id.
            assertTrue(provider.resolvePlayableStream(film, ContentType.MOVIES, null, null).isSuccess)
            provider.onPlaybackStarted(film)
            provider.onPlaybackProgress(film, 120_000L, 6_000_000L, isPaused = false)
            provider.onPlaybackStopped(film, 130_000L, 6_000_000L)

            coVerify { api.reportPlaybackStart(FILM_A, "session-a", "source-a", "DirectPlay") }
            coVerify { api.reportPlaybackProgress(FILM_A, 1_200_000_000L, false, "session-a", "source-a", "DirectPlay") }
            coVerify { api.reportPlaybackStopped(FILM_A, 1_300_000_000L, "session-a", "source-a", "DirectPlay") }
            assertEquals(3_000_000L, provider.getPlaybackPosition(film)?.positionMs)
        }

    @Test
    fun aFilmIsAskedForTheSavedSubtitleOrNoneAndListsAllItsSubtitles() =
        runTest {
            synced()
            coEvery { api.getPlaybackInfo(FILM_A, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = "source-a", container = "mkv", supportsDirectPlay = true)),
                        playSessionId = "session-a",
                    ),
                )
            val subtitles =
                listOf(6, 2, 9).map { JellyfinMediaStream(index = it, type = "Subtitle", codec = "pgssub", displayTitle = "Track $it") }
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(
                    JellyfinItem(
                        id = FILM_A,
                        name = "Harbour Lights",
                        type = "Movie",
                        mediaSources = listOf(JellyfinMediaSource(id = "source-a", mediaStreams = subtitles)),
                    ),
                )
            val provider = provider()
            val film = filmA.toString()

            // Nothing saved: no subtitle, not the server's pick.
            val none = provider.resolvePlayableStream(film, ContentType.MOVIES, null, null, null).getOrThrow()
            // The request names the media source: without it Jellyfin drops the subtitle index. The answer's
            // first source is another one here, so the request goes again with that source.
            coVerify { api.getPlaybackInfo(FILM_A, "user", any(), -1, FILM_A, any()) }
            coVerify { api.getPlaybackInfo(FILM_A, "user", any(), -1, "source-a", any()) }
            assertEquals(listOf("Track 2", "Track 6", "Track 9"), none.subtitleOptions.map { it.label })
            assertEquals(-1, none.chosenSubtitle)

            // The second subtitle in the list is Jellyfin's stream 6.
            val second = provider.resolvePlayableStream(film, ContentType.MOVIES, null, null, 1).getOrThrow()
            coVerify { api.getPlaybackInfo(FILM_A, "user", any(), 6, "source-a", any()) }
            assertEquals(1, second.chosenSubtitle)
        }

    @Test
    fun aFilmWhoseFirstSourceIsItsOwnIsAskedOnce() =
        runTest {
            synced()
            coEvery { api.getPlaybackInfo(FILM_A, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = FILM_A, container = "mkv", supportsDirectPlay = true)),
                    ),
                )
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))

            assertTrue(provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).isSuccess)

            coVerify(exactly = 1) { api.getPlaybackInfo(FILM_A, "user", any(), -1, FILM_A, any()) }
        }

    @Test
    fun aFilmIsAskedWithTheLimitOfTheMeasuredLine() =
        runTest {
            synced()
            // 20 Mbps: the limit is 14 Mbps.
            coEvery { api.bitrateTest(any(), any()) } returns BitrateSample(bytes = 2_500_000, elapsedMs = 1_000)
            coEvery { api.getPlaybackInfo(FILM_A, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = FILM_A, container = "mkv", supportsDirectPlay = true)),
                    ),
                )
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))

            val stream = provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).getOrThrow()

            coVerify { api.getPlaybackInfo(FILM_A, "user", any(), -1, FILM_A, 14_000_000L) }
            assertEquals(14_000_000L, StreamBitrateLimits.of(stream.uri))
        }

    @Test
    fun aRewatchOfAPlayedFilmKeepsItsResumePoint() =
        runTest {
            synced()
            // Jellyfin keeps Played from an earlier watch and saves the new resume point beside it.
            val rewatch =
                JellyfinItem(
                    id = FILM_A,
                    name = "Harbour Lights",
                    type = "Movie",
                    runTimeTicks = 60_000_000_000L,
                    userData = JellyfinUserData(playbackPositionTicks = 30_000_000_000L, played = true),
                )
            val watched = rewatch.copy(userData = JellyfinUserData(playbackPositionTicks = 0L, played = true))
            coEvery { api.getItemById(FILM_A) } returns Result.success(rewatch)
            coEvery { api.getUserDataItems(any()) } returns Result.success(listOf(rewatch))
            val provider = provider()
            val film = filmA.toString()

            val position = provider.getPlaybackPosition(film)
            assertEquals(3_000_000L, position?.positionMs)
            assertEquals(false, position?.isCompleted)
            assertEquals(
                false,
                provider
                    .getPlaybackPositions(listOf(film))
                    .getOrThrow()
                    .getValue(film)
                    .isCompleted,
            )

            // Watched to the end: Jellyfin clears the resume point, and the film reads as watched.
            coEvery { api.getItemById(FILM_A) } returns Result.success(watched)
            assertEquals(true, provider.getPlaybackPosition(film)?.isCompleted)
        }

    @Test
    fun anEpisodePlayedFromTheMergedListReportsItsSession() =
        runTest {
            synced()
            coEvery { api.getPlaybackInfo(EPISODE, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = "source-e", container = "mkv", supportsDirectPlay = true)),
                        playSessionId = "session-e",
                    ),
                )
            coEvery { api.getItemById(EPISODE, withChapters = true) } returns
                Result.success(JellyfinItem(id = EPISODE, name = "Pilot", type = "Episode"))
            val provider = provider()
            val ep = episode.toString()

            // The player passes the episode as the stream id and as the episode id.
            assertTrue(provider.resolvePlayableStream(ep, ContentType.TV_SHOWS, ep, "mkv").isSuccess)
            provider.onPlaybackProgress(ep, 60_000L, 2_000_000L, isPaused = true)
            provider.onPlaybackStopped(ep, 70_000L, 2_000_000L)

            coVerify { api.reportPlaybackProgress(EPISODE, 600_000_000L, true, "session-e", "source-e", "DirectPlay") }
            coVerify { api.reportPlaybackStopped(EPISODE, 700_000_000L, "session-e", "source-e", "DirectPlay") }
        }

    private fun stubFilmStream() {
        coEvery { api.getPlaybackInfo(FILM_A, "user", any(), any(), any(), any()) } returns
            Result.success(
                JellyfinPlaybackInfoResponse(
                    mediaSources = listOf(JellyfinPlaybackMediaSource(id = FILM_A, container = "mkv", supportsDirectPlay = true)),
                ),
            )
    }

    @Test
    fun aFilmStreamCarriesItsChaptersAndSkipSegments() =
        runTest {
            synced()
            stubFilmStream()
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(
                    JellyfinItem(
                        id = FILM_A,
                        name = "Harbour Lights",
                        type = "Movie",
                        chapters = listOf(JellyfinChapter("Docks", 0), JellyfinChapter(null, 600_000_000L)),
                    ),
                )
            coEvery { api.getMediaSegments(FILM_A) } returns
                Result.success(listOf(JellyfinMediaSegment("Outro", 50_000_000_000L, 51_000_000_000L)))

            val stream = provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).getOrThrow()

            assertEquals(listOf(ChapterMark("Docks", 0), ChapterMark("", 60_000)), stream.chapters)
            assertEquals(listOf(SkipSegment(SkipType.OUTRO, 5_000_000, 5_100_000)), stream.skipSegments)
        }

    @Test
    fun aFilmStreamStartsWithNoSegmentsWhenTheSegmentsCallFails() =
        runTest {
            synced()
            stubFilmStream()
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))
            coEvery { api.getMediaSegments(FILM_A) } returns Result.failure(Exception("404"))

            val stream = provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).getOrThrow()

            assertTrue(stream.skipSegments.isEmpty())
            assertTrue(stream.chapters.isEmpty())
        }

    @Test
    fun aFilmStreamStartsWithNoSegmentsWhenTheSegmentsCallThrows() =
        runTest {
            synced()
            stubFilmStream()
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))
            coEvery { api.getMediaSegments(FILM_A) } throws IllegalStateException("broken")

            val stream = provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).getOrThrow()

            assertTrue(stream.skipSegments.isEmpty())
        }

    @Test
    fun aFilmStreamDoesNotWaitLongerThanTheTimeoutForSegments() =
        runTest {
            synced()
            stubFilmStream()
            coEvery { api.getItemById(FILM_A, withChapters = true) } returns
                Result.success(JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"))
            coEvery { api.getMediaSegments(FILM_A) } coAnswers {
                delay(60_000)
                Result.success(listOf(JellyfinMediaSegment("Intro", 0, 10_000_000L)))
            }

            val stream = provider().resolvePlayableStream(filmA.toString(), ContentType.MOVIES, null, null, null).getOrThrow()

            assertTrue(stream.skipSegments.isEmpty())
            // Virtual time: the call gave up after 2 s, not after 60 s.
            assertTrue(currentTime < 10_000)
        }

    @Test
    fun anEpisodeStreamAsksForItsSegmentsUnderTheServerId() =
        runTest {
            synced()
            coEvery { api.getPlaybackInfo(EPISODE, "user", any(), any(), any(), any()) } returns
                Result.success(
                    JellyfinPlaybackInfoResponse(
                        mediaSources = listOf(JellyfinPlaybackMediaSource(id = EPISODE, container = "mkv", supportsDirectPlay = true)),
                    ),
                )
            coEvery { api.getItemById(EPISODE, withChapters = true) } returns
                Result.success(JellyfinItem(id = EPISODE, name = "Pilot", type = "Episode"))
            coEvery { api.getMediaSegments(EPISODE) } returns
                Result.success(listOf(JellyfinMediaSegment("Intro", 0, 700_000_000L)))
            val ep = episode.toString()

            val stream = provider().resolvePlayableStream(ep, ContentType.TV_SHOWS, ep, "mkv").getOrThrow()

            assertEquals(listOf(SkipSegment(SkipType.INTRO, 0, 70_000)), stream.skipSegments)
        }

    @Test
    fun serverRecentAndFavouritesComeBackUnderLocalIds() =
        runTest {
            synced()
            coEvery { api.getFavoriteItems(includeItemTypes = "Movie", limit = any()) } returns
                Result.success(
                    listOf(
                        JellyfinItem(id = FILM_A, name = "Harbour Lights", type = "Movie"),
                        JellyfinItem(id = NEW_FILM, name = "Not Synced Yet", type = "Movie"),
                    ),
                )
            coEvery { api.getRecentlyPlayed(includeItemTypes = "Episode", limit = any()) } returns
                Result.success(
                    listOf(JellyfinItem(id = EPISODE, name = "Pilot", type = "Episode", seriesId = SHOW, seriesName = "Night Desk")),
                )
            coEvery { api.getResumableItems(includeItemTypes = "Movie", limit = any()) } returns
                Result.success(listOf(JellyfinItem(id = FILM_B, name = "Shark Lagoon", type = "Movie")))
            val provider = provider()

            // Each row names its source: the merged lists open it there, and its badge shows it.
            val resume = provider.getResumeItems(ContentType.MOVIES)!!.getOrThrow()
            assertEquals(listOf(filmB.toString() to P), resume.map { it.id to it.providerId })
            assertEquals(listOf(P, P), provider.getFavoriteItems(ContentType.MOVIES)!!.getOrThrow().map { it.providerId })

            val favourites = provider.getFavoriteItems(ContentType.MOVIES)!!.getOrThrow()
            assertEquals(listOf(filmA.toString(), NEW_FILM), favourites.map { it.id })
            assertEquals(listOf(LIB_FILMS, ""), favourites.map { it.categoryId })
            assertEquals(listOf(show.toString()), provider.getRecentlyPlayed(ContentType.TV_SHOWS)!!.getOrThrow().map { it.id })

            // A favourite set from the merged list's id goes to the server under its server id.
            provider.setFavorite(filmA.toString(), false)
            coVerify { api.removeFavorite(FILM_A) }
        }

    @Test
    fun listPositionsAskTheServerInChunksAndGiveAShowsWatchedShare() =
        runTest {
            synced()
            val asked = mutableListOf<List<String>>()
            coEvery { api.getUserDataItems(any()) } answers {
                val ids = firstArg<String>().split(",")
                asked += ids
                Result.success(
                    ids.mapNotNull { id ->
                        when (id) {
                            FILM_A -> {
                                JellyfinItem(
                                    id = FILM_A,
                                    name = "Harbour Lights",
                                    type = "Movie",
                                    runTimeTicks = 60_000_000_000L,
                                    userData = JellyfinUserData(playbackPositionTicks = 30_000_000_000L),
                                )
                            }

                            SHOW -> {
                                JellyfinItem(
                                    id = SHOW,
                                    name = "Night Desk",
                                    type = "Series",
                                    userData = JellyfinUserData(playedPercentage = 25.0),
                                )
                            }

                            else -> {
                                null
                            }
                        }
                    },
                )
            }
            val provider = provider()
            // 150 items: the server gets them in two calls of at most 100, so the address stays short.
            // A heading row's id is no item id: it never goes to the server.
            val others = (1..148).map { "%032x".format(it) } + "chart_header_1"

            val positions = provider.getPlaybackPositions(listOf(filmA.toString(), show.toString()) + others).getOrThrow()

            assertEquals(listOf(100, 50), asked.map { it.size })
            assertTrue(asked.flatten().none { it.startsWith("chart") })
            assertEquals(3_000_000L, positions.getValue(filmA.toString()).positionMs)
            assertNull(positions.getValue(filmA.toString()).playedFraction)
            assertEquals(0.25f, positions.getValue(show.toString()).playedFraction)
        }

    @Test
    fun aShowInProgressComesBackAsItsShowInTvShowsRecent() =
        runTest {
            synced()

            fun episodeOf(
                id: String,
                played: String,
            ) = JellyfinItem(
                id = id,
                name = "Episode $id",
                type = "Episode",
                seriesId = SHOW,
                seriesName = "Night Desk",
                userData = JellyfinUserData(lastPlayedDate = played),
            )
            coEvery { api.getResumableItems(includeItemTypes = "Episode", limit = any()) } returns
                Result.success(listOf(episodeOf(EPISODE, "2026-12-02T10:00:00Z")))
            coEvery { api.getRecentlyPlayed(includeItemTypes = "Episode", limit = any()) } returns
                Result.success(listOf(episodeOf(NEW_EPISODE, "2026-12-01T10:00:00Z"), episodeOf(EPISODE, "2026-11-30T10:00:00Z")))
            val provider = provider()

            // The resume list has the episode: the row is its show, under the show's local id, on
            // this source, in the show's library, and it opens the show on that episode.
            val resume = provider.getResumeItems(ContentType.TV_SHOWS)!!.getOrThrow()
            assertEquals(1, resume.size)
            val row = resume.single()
            assertEquals(show.toString(), row.id)
            assertEquals("Night Desk", row.name)
            assertEquals(P, row.providerId)
            assertEquals(LIB_SHOWS, row.categoryId)
            assertEquals(MediaType.SERIES, row.mediaType)
            assertEquals(BrowseTarget.Series(SeriesId(show.toString()), EpisodeId(episode.toString())), row.target)
            assertEquals(
                java.time.Instant
                    .parse("2026-12-02T10:00:00Z")
                    .toEpochMilli(),
                row.lastPlayedAt,
            )

            // Two episodes of one show: one row, the newest episode's.
            val played = provider.getRecentlyPlayed(ContentType.TV_SHOWS)!!.getOrThrow()
            assertEquals(listOf(show.toString()), played.map { it.id })
            assertEquals(BrowseTarget.Series(SeriesId(show.toString()), EpisodeId(NEW_EPISODE)), played.single().target)
        }

    // Phase 3 lite: watched marks and Continue Watching from the server

    @Test
    fun aWatchedMarkGoesToTheServerUnderItsServerId() =
        runTest {
            synced()
            coEvery { api.markPlayed(any()) } returns Result.success(Unit)
            coEvery { api.markUnplayed(any()) } returns Result.success(Unit)
            val provider = provider()

            assertTrue(provider.setPlayed(filmA.toString(), true)!!.isSuccess)
            assertTrue(provider.setPlayed(episode.toString(), false)!!.isSuccess)
            coVerify { api.markPlayed(FILM_A) }
            coVerify { api.markUnplayed(EPISODE) }

            // An unknown local id fails, with no server call.
            assertTrue(provider.setPlayed("12345", true)!!.isFailure)
            coVerify(exactly = 1) { api.markPlayed(any()) }
        }

    @Test
    fun aRefusedWatchedMarkIsAFailure() =
        runTest {
            synced()
            coEvery { api.markPlayed(any()) } returns Result.failure(java.io.IOException("down"))

            assertTrue(provider().setPlayed(filmA.toString(), true)!!.isFailure)
        }

    @Test
    fun continueWatchingHasTheResumeListsFilmsAndShowsNewestFirst() =
        runTest {
            synced()
            coEvery { api.getResumableItems(includeItemTypes = "Movie", limit = any()) } returns
                Result.success(
                    listOf(
                        JellyfinItem(
                            id = FILM_A,
                            name = "Harbour Lights",
                            type = "Movie",
                            runTimeTicks = 60 * MINUTE_TICKS,
                            userData = JellyfinUserData(playbackPositionTicks = 30 * MINUTE_TICKS, lastPlayedDate = "2026-12-01T10:00:00Z"),
                        ),
                    ),
                )
            coEvery { api.getResumableItems(includeItemTypes = "Episode", limit = any()) } returns
                Result.success(
                    listOf(
                        JellyfinItem(
                            id = EPISODE,
                            name = "Pilot",
                            type = "Episode",
                            seriesId = SHOW,
                            seriesName = "Night Desk",
                            runTimeTicks = 20 * MINUTE_TICKS,
                            userData = JellyfinUserData(playbackPositionTicks = 5 * MINUTE_TICKS, lastPlayedDate = "2026-12-02T10:00:00Z"),
                        ),
                        JellyfinItem(
                            id = NEW_EPISODE,
                            name = "Second",
                            type = "Episode",
                            seriesId = SHOW,
                            seriesName = "Night Desk",
                            runTimeTicks = 20 * MINUTE_TICKS,
                            userData = JellyfinUserData(playbackPositionTicks = 5 * MINUTE_TICKS, lastPlayedDate = "2026-11-30T10:00:00Z"),
                        ),
                    ),
                )

            val cards = provider().getContinueWatching()!!.getOrThrow()

            // One card per show, from its newest episode, then the film: newest first.
            assertEquals(listOf(show.toString(), filmA.toString()), cards.map { it.id })
            val showCard = cards[0]
            assertEquals("Night Desk", showCard.name)
            assertEquals("Pilot", showCard.subtitle)
            assertEquals(ContentType.TV_SHOWS, showCard.contentType)
            assertEquals(LIB_SHOWS, showCard.categoryId)
            assertEquals(0.25f, showCard.progress)
            assertEquals(15 * 60_000L, showCard.remainingMs)
            assertEquals(BrowseTarget.Series(SeriesId(show.toString()), EpisodeId(episode.toString())), showCard.target)
            assertEquals(P, showCard.providerId)
            val filmCard = cards[1]
            assertNull(filmCard.subtitle)
            assertEquals(ContentType.MOVIES, filmCard.contentType)
            assertEquals(0.5f, filmCard.progress)
            assertEquals(BrowseTarget.Movie(filmA.toString()), filmCard.target)
            assertEquals(
                java.time.Instant
                    .parse("2026-12-01T10:00:00Z")
                    .toEpochMilli(),
                filmCard.lastPlayedAt,
            )
        }

    @Test
    fun aServerThatIsDownGivesFailuresButTheListsStay() =
        runTest {
            synced()
            every { api.isAuthenticated() } returns false
            coEvery { api.authenticate(any(), any()) } returns Result.failure(java.io.IOException("down"))
            val provider = provider()

            assertTrue(provider.getFavoriteItems(ContentType.MOVIES)!!.isFailure)
            assertTrue(provider.getRecentlyPlayed(ContentType.MOVIES)!!.isFailure)
            // The saved lists need no sign-in.
            assertEquals(listOf("Films", "Late Night"), provider.getCategories(ContentType.MOVIES).getOrThrow().map { it.name })
            assertEquals(listOf(filmA.toString()), provider.search("harb", ContentType.MOVIES)?.getOrThrow()?.map { it.id })
        }

    // TMDB features

    @Test
    fun theTmdbFeaturesMatchTheJellyfinCatalogue() =
        runTest {
            synced()
            val provider: Any = provider()

            assertTrue(provider is TmdbCatalogueFeatures)
            val found =
                (provider as TmdbCatalogueFeatures).findTmdbTitles(
                    listOf(TmdbRecommendation(id = 111, title = "Harbour Lights"), TmdbRecommendation(id = 999, title = "Elsewhere")),
                    ContentType.MOVIES,
                )
            assertEquals(listOf(filmA.toString(), null), found.map { it?.id })
        }

    private fun film(
        localId: Int,
        serverId: String,
        name: String,
        library: String,
        tmdbId: String,
    ) = XtreamStreamEntity(
        streamId = localId,
        providerId = P,
        type = XtreamStreamEntity.TYPE_VOD,
        num = 0,
        name = name,
        streamType = "movie",
        categoryId = library,
        tmdbId = tmdbId,
        serverItemId = serverId,
    )

    private companion object {
        const val P = 7L
        const val LIB_FILMS = "f0000000000000000000000000000001"
        const val LIB_LATE = "f0000000000000000000000000000002"
        const val LIB_SHOWS = "f0000000000000000000000000000003"
        const val FILM_A = "1a2b3c4d000000000000000000000001"
        const val FILM_B = "2b3c4d5e000000000000000000000002"
        const val SHOW = "3c4d5e6f000000000000000000000003"
        const val EPISODE = "4d5e6f70000000000000000000000004"
        const val NEW_FILM = "5e6f7081000000000000000000000005"
        const val NEW_EPISODE = "6f708192000000000000000000000006"
        const val MINUTE_TICKS = 600_000_000L

        fun local(serverId: String) = JellyfinLocalIds.hash(serverId)
    }
}
