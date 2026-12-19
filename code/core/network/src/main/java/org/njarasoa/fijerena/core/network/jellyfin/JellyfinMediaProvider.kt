package org.njarasoa.fijerena.core.network.jellyfin

import android.content.Context
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.network.TtlCache
import org.njarasoa.fijerena.core.network.catalogue.CatalogueTmdb
import org.njarasoa.fijerena.core.network.catalogue.LocalCatalogue
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinItemIds.Kind
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.RefusedLogins
import org.njarasoa.fijerena.core.network.tmdb.CastMember
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.network.xtream.SyncDelta
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.domain.AudioTechInfo
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaMetadata
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.MovieDetail
import org.njarasoa.fijerena.core.player.domain.PlayableStream
import org.njarasoa.fijerena.core.player.domain.PlaybackStatus
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.RelatedTitles
import org.njarasoa.fijerena.core.player.domain.SeasonInfo
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SubtitleTechInfo
import org.njarasoa.fijerena.core.player.domain.TitleFacts
import org.njarasoa.fijerena.core.player.domain.VideoTechInfo
import org.njarasoa.fijerena.core.player.domain.trailerUrl
import org.njarasoa.fijerena.core.player.model.ServerSubtitle
import org.njarasoa.fijerena.core.player.model.StreamBitrateLimits
import java.util.concurrent.ConcurrentHashMap

/**
 * A Jellyfin server's films and shows. Once the first catalogue sync is done ([syncCatalogue]), the
 * lists, search, other copies and the TMDB features read the local catalogue, as for an Xtream
 * source; before it, they read the server. Details, playback, favourites and watch state always go
 * to the server, with the id translation of [JellyfinItemIds] at this edge: the app keys titles by
 * their local ids, the server by its own ids (the Jellyfin merge plan, Phase 2).
 */
class JellyfinMediaProvider(
    override val providerId: Long,
    private val serverUrl: String,
    private val username: String,
    private val password: String,
    private val deviceId: String,
    savedToken: String? = null,
    savedUserId: String? = null,
    private val onSessionSaved: ((token: String, userId: String) -> Unit)? = null,
    private val onSessionCleared: (() -> Unit)? = null,
    // The password as stored now, read at each sign-in; null: [password].
    private val latestPassword: (() -> String?)? = null,
    injectedApi: JellyfinApiService? = null,
    private val now: () -> Long = System::currentTimeMillis,
    // The catalogue database; null: no local catalogue, every list comes from the server.
    database: XtreamDatabase? = null,
    // The parental rules of the profile in use when it is a child's (see LocalCatalogue).
    childRules: () -> ParentalRules? = { null },
    // For the TMDB features over the local catalogue; null: none.
    tmdb: TmdbApiService? = null,
    // The device id of the device that signed in, for a session that live sync sent; null: this
    // device's own session.
    savedDeviceId: String? = null,
) : MediaProvider,
    TmdbCatalogueFeatures {
    private val api =
        injectedApi ?: JellyfinApiService(serverUrl, deviceId).also {
            if (savedToken != null && savedUserId != null) {
                it.restoreSession(savedToken, savedUserId, savedDeviceId)
            }
        }

    // The token of a session that live sync sent (a Quick Connect sign-in on another device), or null.
    private val sharedToken = savedToken.takeIf { savedUserId != null && savedDeviceId != null }

    private val SUPPORTED_CONTAINERS = arrayOf("mp4", "mkv", "avi", "mov", "webm", "ts", "m3u8", "mpd")

    // PlaySessionId per item, for transcoding session reports. ConcurrentHashMap: written at
    // playback setup, read by progress reports and removed on stop, on different coroutines.
    private val playSessionIds = ConcurrentHashMap<String, String>()
    private val mediaSourceIds = ConcurrentHashMap<String, String>()
    private val playMethods = ConcurrentHashMap<String, String>()

    // What the line carries: Jellyfin transcodes a file above it, so a slow line starts fast.
    private val bitrateEstimator = JellyfinBitrateEstimator(api::bitrateTest)

    // Movie and series detail rarely changes: the assembled result is cached, so a reopen does
    // not ask the server again.
    private val movieDetailCache = TtlCache<String, MovieDetail>(DETAIL_CACHE_TTL_MS)
    private val seriesDetailCache = TtlCache<String, SeriesDetail>(DETAIL_CACHE_TTL_MS)

    private val catalogue: LocalCatalogue? = database?.let { LocalCatalogue(providerId, it, childRules) }
    private val ids = JellyfinItemIds(providerId, database?.jellyfinCatalogueDao())
    private val catalogueTmdb: CatalogueTmdb? = catalogue?.let { local -> tmdb?.let { CatalogueTmdb(local, it) } }

    override val capabilities =
        ProviderCapabilities(
            supportedContentTypes = setOf(ContentType.MOVIES, ContentType.TV_SHOWS),
            supportsEpg = false,
            supportsSearch = true,
            supportsAuthentication = true,
            supportsProgressSync = true,
            supportsServerUserData = true,
            supportsAutoplayNextEpisode = true,
            // From the local catalogue; before the first sync, search asks the server and signs in itself.
            searchesLocally = true,
        )

    // One sign-in at a time: every request that finds the session gone calls connect(), and a
    // screen starts several at once (five refused logins in half a second on a phone), which also
    // count toward the server's failed-login lockout.
    private val connectMutex = Mutex()

    // A refused login is the answer for [REJECTED_LOGIN_RETRY_MS]: the requests waiting behind it,
    // and any that come right after, fail at once instead of sending the same username and
    // password again. A new password is tried straight away.
    private var rejectedAtMs: Long? = null
    private var rejection: Throwable? = null
    private var rejectedPassword: String? = null

    override suspend fun connect(): Result<Unit> =
        connectMutex.withLock {
            if (isConnected()) return@withLock Result.success(Unit)
            val signInPassword = latestPassword?.invoke() ?: password
            val rejectedAt = rejectedAtMs
            val lastRejection = rejection
            if (rejectedAt != null &&
                lastRejection != null &&
                rejectedPassword == signInPassword &&
                now() - rejectedAt < REJECTED_LOGIN_RETRY_MS
            ) {
                return@withLock Result.failure(lastRejection)
            }
            api
                .authenticate(username, signInPassword)
                .also { result ->
                    result.onSuccess {
                        rejectedAtMs = null
                        rejection = null
                        val token = api.getAccessToken()
                        val uid = api.getUserId()
                        if (token != null && uid != null) onSessionSaved?.invoke(token, uid)
                        RefusedLogins.forget(providerId)
                    }
                    result.onFailure { e ->
                        if (e is JellyfinLoginRejectedException) {
                            rejectedAtMs = now()
                            rejection = e
                            rejectedPassword = signInPassword
                            // 401: the password. A 403 (account disabled) is not fixed by a new one.
                            if ((e.cause as? ClientRequestException)?.response?.status == HttpStatusCode.Unauthorized) {
                                RefusedLogins.report(providerId)
                            }
                        }
                    }
                }.map { }
        }

    override suspend fun disconnect() {
        api.disconnect()
    }

    override fun isConnected(): Boolean = api.isAuthenticated()

    /**
     * The local catalogue once it has titles: the lists read it then. Null before the first sync
     * (or after the catalogue was cleared): the lists read the server.
     */
    private suspend fun syncedCatalogue(): LocalCatalogue? {
        val local = catalogue ?: return null
        return local.takeUnless { withContext(Dispatchers.IO) { it.hasNoTitles() } }
    }

    override suspend fun getCategories(contentType: String): Result<List<MediaCategory>> {
        // Live TV and any other type: the app does not use Jellyfin's (JM-D2).
        if (!isTitleType(contentType)) return Result.success(emptyList())
        syncedCatalogue()?.let { return Result.success(it.getCategories(contentType)) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))

        val jellyfinType = contentTypeToJellyfinType(contentType)
        return withAutoReconnect {
            api.getLibraries().map { libraries ->
                libraries
                    .filter { library ->
                        when (jellyfinType) {
                            "Movie" -> library.collectionType == "movies"
                            else -> library.collectionType == "tvshows"
                        }
                    }.map { library ->
                        MediaCategory(
                            id = library.id,
                            name = library.name,
                        )
                    }
            }
        }
    }

    override suspend fun getItems(
        categoryId: String,
        contentType: String,
    ): Result<List<MediaItem>> {
        if (!isTitleType(contentType)) return Result.success(emptyList())
        syncedCatalogue()?.let { return Result.success(it.getItems(categoryId, contentType)) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))

        val includeTypes = contentTypeToJellyfinType(contentType)

        return withAutoReconnect {
            api.getItems(parentId = categoryId, includeItemTypes = includeTypes).map { items ->
                items.map { item -> item.toDomainItem(categoryId, contentType) }
            }
        }
    }

    override suspend fun getAllItems(contentType: String): Result<List<MediaItem>> {
        if (!isTitleType(contentType)) return Result.success(emptyList())
        syncedCatalogue()?.let { return Result.success(it.getAllItems(contentType)) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))

        // Fetch categories (Libraries) to know the valid roots
        val categoriesResult = getCategories(contentType)
        if (categoriesResult.isFailure) return Result.failure(categoriesResult.exceptionOrNull()!!)
        val categories = categoriesResult.getOrThrow()
        val categoryIds = categories.map { it.id }.toSet()

        // Fetch all items recursively from root, including Folders/BoxSets for tree traversal
        val baseType = contentTypeToJellyfinType(contentType)
        val includeTypes = baseType?.let { "$it,Folder,BoxSet" }

        return withAutoReconnect {
            api.getItems(parentId = null, includeItemTypes = includeTypes).map { items ->
                val parentMap = items.associate { it.id to it.parentId }

                val targetType = contentTypeToJellyfinType(contentType) ?: ""
                val contentItems = items.filter { it.type == targetType }

                // Map items to their Library ID
                val resultItems = mutableListOf<MediaItem>()

                for (item in contentItems) {
                    var currentParentId = item.parentId
                    var libraryId: String? = null

                    // Traverse up until we find a category ID or hit root (null)
                    var depth = 0
                    while (currentParentId != null && depth < 10) {
                        if (categoryIds.contains(currentParentId)) {
                            libraryId = currentParentId
                            break
                        }
                        currentParentId = parentMap[currentParentId]
                        depth++
                    }

                    if (libraryId != null) {
                        resultItems.add(item.toDomainItem(categoryId = libraryId, contentType = contentType))
                    }
                }
                resultItems
            }
        }
    }

    override fun getItemsIfCached(
        categoryId: String,
        contentType: String,
    ): List<MediaItem>? = if (isTitleType(contentType)) catalogue?.getItemsIfCached(categoryId, contentType) else null

    override suspend fun search(
        query: String,
        contentType: String,
        includeExcluded: Boolean,
    ): Result<List<MediaItem>>? {
        if (!isTitleType(contentType)) return Result.success(emptyList())
        syncedCatalogue()?.let { return it.search(query, contentType, includeExcluded) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))

        val includeTypes = contentTypeToJellyfinType(contentType)

        return withAutoReconnect {
            api.searchItems(query = query, includeItemTypes = includeTypes).map { items ->
                items.map { item -> item.toDomainItem(categoryId = "", contentType = contentType) }
            }
        }
    }

    override suspend fun countExcludedSearchMatches(
        query: String,
        contentType: String,
    ): Int = catalogue?.countExcludedSearchMatches(query, contentType) ?: 0

    override suspend fun getEpisodeCountsBySeries(): Map<String, Int>? = syncedCatalogue()?.getEpisodeCountsBySeries()

    override suspend fun getCatalogueTmdbId(
        itemId: String,
        contentType: String,
    ): String? = catalogue?.getCatalogueTmdbId(localId(itemId, kindOf(contentType)), contentType)

    override suspend fun getAlternateStreams(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): List<MediaItem> = catalogue?.getAlternateStreams(localId(itemId, kindOf(contentType)), tmdbId, contentType).orEmpty()

    // The TMDB features over the local catalogue (TmdbCatalogueFeatures, CatalogueTmdb). No TMDB
    // title: Jellyfin's own names are clean.

    override suspend fun findTmdbTitles(
        results: List<TmdbRecommendation>,
        contentType: String,
    ): List<MediaItem?> = catalogueTmdb?.findTmdbTitles(results, contentType) ?: results.map { null }

    override suspend fun getTmdbCredits(
        tmdbId: String?,
        contentType: String,
    ): TitleCredits? = catalogueTmdb?.getTmdbCredits(tmdbId, contentType)

    override suspend fun getTmdbKeywords(
        tmdbId: String?,
        contentType: String,
    ): List<String>? = catalogueTmdb?.getTmdbKeywords(tmdbId, contentType)

    override suspend fun getTmdbEpisodeGuests(
        tmdbId: String?,
        season: Int,
        episode: Int,
    ): List<CastMember>? = catalogueTmdb?.getTmdbEpisodeGuests(tmdbId, season, episode)

    override suspend fun getRelatedTitles(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): RelatedTitles = catalogueTmdb?.getRelatedTitles(localId(itemId, kindOf(contentType)), tmdbId, contentType) ?: RelatedTitles()

    override suspend fun getTmdbLogoUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = catalogueTmdb?.getTmdbLogoUrl(tmdbId, contentType)

    override suspend fun getTmdbBackdropUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = catalogueTmdb?.getTmdbBackdropUrl(tmdbId, contentType)

    override suspend fun getTmdbTrailerUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = catalogueTmdb?.getTmdbTrailerUrl(tmdbId, contentType)

    override fun trimMemory() {
        catalogueTmdb?.trimMemory()
        ids.trimMemory()
    }

    override suspend fun getSeriesDetail(seriesId: SeriesId): Result<SeriesDetail> {
        // Jellyfin's own ids are opaque strings; unwrap once here and keep the rest raw.
        val id = seriesId.raw
        seriesDetailCache.get(id)?.let { return Result.success(it) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        val serverId = ids.serverId(id, Kind.SHOW) ?: return Result.failure(unknownItem(id))

        val detail = withAutoReconnect { fetchSeriesDetail(serverId) }.getOrElse { return Result.failure(it) }.withLocalIds()
        seriesDetailCache.put(id, detail)
        return Result.success(detail)
    }

    /** The show and its episodes under their local ids, where the catalogue has them. */
    private suspend fun SeriesDetail.withLocalIds(): SeriesDetail {
        val episodeIds = ids.localIds(episodes.values.flatMap { list -> list.map { it.id } }, Kind.EPISODE)
        return copy(
            id = localId(id, Kind.SHOW),
            episodes = episodes.mapValues { (_, list) -> list.map { ep -> episodeIds[ep.id]?.let { ep.copy(id = it.id) } ?: ep } },
        )
    }

    private suspend fun fetchSeriesDetail(seriesId: String): Result<SeriesDetail> {
        // The three API calls are independent: run in parallel, one network latency instead of
        // three.
        return coroutineScope {
            val seriesDeferred = async { api.getItemById(seriesId) }
            val seasonsDeferred = async { api.getSeasons(seriesId) }
            val episodesDeferred =
                async {
                    api.getItems(parentId = seriesId, includeItemTypes = "Episode")
                }

            val seriesResult = seriesDeferred.await()
            if (seriesResult.isFailure) return@coroutineScope Result.failure(seriesResult.exceptionOrNull()!!)
            val seriesItem = seriesResult.getOrThrow()

            val seasonsResult = seasonsDeferred.await()
            if (seasonsResult.isFailure) return@coroutineScope Result.failure(seasonsResult.exceptionOrNull()!!)
            val seasons = seasonsResult.getOrThrow()

            val episodesMap = mutableMapOf<String, List<EpisodeItem>>()
            val allEpisodesResult = episodesDeferred.await()

            if (allEpisodesResult.isSuccess) {
                val allEpisodes = allEpisodesResult.getOrThrow()
                val grouped = allEpisodes.groupBy { it.parentIndexNumber ?: 0 }

                grouped.forEach { (seasonNum, episodes) ->
                    val mappedEpisodes =
                        episodes
                            .map { ep ->
                                EpisodeItem(
                                    id = ep.id,
                                    episodeNumber = ep.indexNumber ?: 0,
                                    title = ep.name,
                                    seasonNumber = ep.parentIndexNumber,
                                    metadata =
                                        MediaMetadata(
                                            plot = ep.overview,
                                            duration = ep.runTimeTicks?.let { formatTicks(it) },
                                        ),
                                    thumbnailUrl =
                                        if (ep.imageTags.containsKey("Primary")) {
                                            api.buildImageUrl(ep.id, "Primary")
                                        } else {
                                            null
                                        },
                                )
                            }.sortedBy { it.episodeNumber }

                    episodesMap[seasonNum.toString()] = mappedEpisodes
                }
            }

            Result.success(
                SeriesDetail(
                    id = seriesId,
                    name = seriesItem.name,
                    metadata =
                        MediaMetadata(
                            plot = seriesItem.overview,
                            year = seriesItem.productionYear,
                            genre = seriesItem.genres.joinToString(", ").ifEmpty { null },
                            rating = seriesItem.communityRating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                            contentRating = seriesItem.officialRating,
                            tmdbId = seriesItem.tmdbId(),
                            trailerUrl = seriesItem.firstTrailerUrl(),
                            facts = seriesItem.facts(),
                        ),
                    coverUrl =
                        if (seriesItem.imageTags.containsKey("Primary")) {
                            api.buildImageUrl(seriesId, "Primary")
                        } else {
                            null
                        },
                    backdropUrl =
                        if (seriesItem.backdropImageTags.isNotEmpty()) {
                            api.buildImageUrl(seriesId, "Backdrop")
                        } else {
                            null
                        },
                    seasons =
                        seasons.map { season ->
                            SeasonInfo(
                                seasonNumber = season.indexNumber ?: 0,
                                name = season.name,
                                coverUrl =
                                    if (season.imageTags.containsKey("Primary")) {
                                        api.buildImageUrl(season.id, "Primary")
                                    } else {
                                        null
                                    },
                            )
                        },
                    episodes = episodesMap,
                ),
            )
        }
    }

    override suspend fun getMovieDetail(movieId: String): Result<MovieDetail> {
        movieDetailCache.get(movieId)?.let { return Result.success(it) }
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        val serverId = ids.serverId(movieId, Kind.FILM) ?: return Result.failure(unknownItem(movieId))

        val detail =
            withAutoReconnect {
                api.getItemById(serverId).map { item -> itemToMovieDetail(item) }
            }.getOrElse { return Result.failure(it) }
        val mapped = detail.copy(id = localId(detail.id, Kind.FILM))
        movieDetailCache.put(movieId, mapped)
        return Result.success(mapped)
    }

    /**
     * PlaybackInfo with [subtitleIndex]. Jellyfin applies a posted subtitle (or audio) index only when the
     * request names the media source it is for (`SetDeviceSpecificData`: without a MediaSourceId the
     * index is dropped and the server picks a subtitle itself, and burns it in). A film's own source has
     * the item's id without dashes; when the answer shows another first source, the request is sent
     * again with that one.
     */
    private suspend fun playbackInfoWithSubtitle(
        itemId: String,
        userId: String,
        subtitleIndex: Int,
        maxBitrate: Long,
    ): Result<JellyfinPlaybackInfoResponse> {
        val first =
            api.getPlaybackInfo(
                itemId,
                userId,
                subtitleStreamIndex = subtitleIndex,
                mediaSourceId = mediaSourceIdOf(itemId),
                maxBitrate = maxBitrate,
            )
        val answered =
            first
                .getOrNull()
                ?.mediaSources
                ?.firstOrNull()
                ?.id ?: return first
        if (mediaSourceIdOf(answered) == mediaSourceIdOf(itemId)) return first
        return api.getPlaybackInfo(itemId, userId, subtitleStreamIndex = subtitleIndex, mediaSourceId = answered, maxBitrate = maxBitrate)
    }

    override suspend fun resolvePlayableStream(
        itemId: String,
        contentType: String,
        episodeId: String?,
        extension: String?,
    ): Result<PlayableStream> = resolvePlayableStream(itemId, contentType, episodeId, extension, null)

    override suspend fun resolvePlayableStream(
        itemId: String,
        contentType: String,
        episodeId: String?,
        extension: String?,
        subtitleTrackIndex: Int?,
    ): Result<PlayableStream> =
        coroutineScope {
            if (!ensureConnected()) return@coroutineScope Result.failure(Exception("Not connected"))

            // The server id: the playback reports find the session under it.
            val requestedId = episodeId ?: itemId
            val kind =
                when {
                    episodeId != null -> Kind.EPISODE
                    contentType == ContentType.MOVIES -> Kind.FILM
                    else -> null
                }
            val streamItemId =
                ids.serverId(requestedId, kind) ?: return@coroutineScope Result.failure(unknownItem(requestedId))
            val userId = api.getUserId() ?: return@coroutineScope Result.failure(Exception("Not authenticated"))
            val token = api.getAccessToken()
            val headers = if (token != null) mapOf("X-Emby-Token" to token) else emptyMap()

            // Fetched as a unit so a 401 on either call triggers a single reconnect+retry of
            // both, instead of each call independently reconnecting (which would race).
            // The subtitle index the request carried: the picker marks this one, not another value.
            var sentSubtitleIndex = NO_SUBTITLE
            var sentMaxBitrate = JELLYFIN_MAX_BITRATE
            // The skip segments load beside the other calls, outside the reconnect retry. Films and
            // episodes only. Any failure or a slow answer gives an empty list, never an error.
            val segmentsDeferred = if (kind != null) async { fetchSkipSegments(streamItemId) } else null
            val fetched =
                withAutoReconnect {
                    coroutineScope {
                        val itemDeferred = async { api.getItemById(streamItemId, withChapters = true) }
                        // Always asks for one subtitle, or none (-1), so the server never picks one and burns
                        // it in. A saved choice is a place in the item's subtitle list: the item says which
                        // stream that is, so it is read first. With none saved, both calls run together.
                        val subtitleIndex =
                            if (subtitleTrackIndex != null && subtitleTrackIndex >= 0) {
                                jellyfinSubtitleStreamIndex(itemDeferred.await().getOrNull()?.firstSubtitleStreams(), subtitleTrackIndex)
                            } else {
                                NO_SUBTITLE
                            }
                        sentSubtitleIndex = subtitleIndex
                        // Measured while the item loads: about a second, once in 10 minutes.
                        val maxBitrate = bitrateEstimator.limit()
                        sentMaxBitrate = maxBitrate
                        val playbackInfoResult = playbackInfoWithSubtitle(streamItemId, userId, subtitleIndex, maxBitrate)
                        val itemResult = itemDeferred.await()
                        val unauthorized =
                            listOf(playbackInfoResult, itemResult).firstNotNullOfOrNull { result ->
                                (result.exceptionOrNull() as? ClientRequestException)
                                    ?.takeIf { it.response.status == HttpStatusCode.Unauthorized }
                            }
                        if (unauthorized != null) {
                            Result.failure(unauthorized)
                        } else {
                            Result.success(playbackInfoResult to itemResult)
                        }
                    }
                }
            if (fetched.isFailure) {
                segmentsDeferred?.cancel()
                return@coroutineScope Result.failure(fetched.exceptionOrNull() ?: Exception("Authentication failed"))
            }

            // Ask Jellyfin whether to direct-play or transcode based on our DeviceProfile
            val (playbackInfo, itemResult) = fetched.getOrThrow()
            val item = itemResult.getOrNull()
            val itemTitle = item?.name ?: ""
            val subtitleStreams = item?.firstSubtitleStreams().orEmpty()
            val subtitleOptions = subtitleStreams.mapIndexed { place, stream -> stream.toServerSubtitle(place) }
            val chosenSubtitle = subtitleStreams.indexOfFirst { it.index == sentSubtitleIndex }
            val chapters = if (kind != null) item?.chapters.orEmpty().toChapterMarks() else emptyList()
            // The call runs beside the other two: once they are done, it gets only a short grace time, so a slow
            // answer never holds the stream start.
            val skipSegments =
                segmentsDeferred
                    ?.let { call -> withTimeoutOrNull(SEGMENTS_GRACE_MS) { call.await() } ?: call.cancel().let { null } }
                    .orEmpty()

            if (playbackInfo.isSuccess) {
                val info = playbackInfo.getOrThrow()
                val source = info.mediaSources.firstOrNull()

                // Store session IDs for accurate progress reporting
                info.playSessionId?.let { playSessionIds[streamItemId] = it }
                source?.id?.let { mediaSourceIds[streamItemId] = it }

                val playMethod =
                    when {
                        source == null -> "DirectPlay"
                        source.supportsDirectPlay -> "DirectPlay"
                        source.transcodingUrl != null -> "Transcode"
                        source.supportsDirectStream -> "DirectStream"
                        else -> "DirectPlay"
                    }
                playMethods[streamItemId] = playMethod

                val streamUrl =
                    when {
                        source == null -> {
                            // No source in response — fall back to static direct play
                            api.buildStreamUrl(streamItemId)
                        }

                        source.supportsDirectPlay -> {
                            // Jellyfin confirms the device can decode this file natively
                            val container =
                                source.container
                                    ?.split(",")
                                    ?.firstOrNull()
                                    ?.trim()
                            api.buildStreamUrl(streamItemId, container, source.id)
                        }

                        source.transcodingUrl != null -> {
                            // Jellyfin will transcode to HLS; the URL includes all params + api_key
                            "$serverUrl${source.transcodingUrl}"
                        }

                        source.supportsDirectStream -> {
                            // Server streams the file without re-encoding (seeking handled by server)
                            val container =
                                source.container
                                    ?.split(",")
                                    ?.firstOrNull()
                                    ?.trim()
                            api.buildStreamUrl(streamItemId, container, source.id)
                        }

                        else -> {
                            api.buildStreamUrl(streamItemId)
                        }
                    }

                StreamBitrateLimits.record(streamUrl, sentMaxBitrate)
                return@coroutineScope Result.success(
                    PlayableStream(
                        uri = streamUrl,
                        headers = headers,
                        isLive = false,
                        title = itemTitle,
                        subtitleOptions = subtitleOptions,
                        chosenSubtitle = chosenSubtitle,
                        chapters = chapters,
                        skipSegments = skipSegments,
                    ),
                )
            }

            // PlaybackInfo failed — fall back to legacy static direct play
            playMethods[streamItemId] = "DirectPlay"
            val rawContainer = extension ?: item?.let { it.container ?: it.mediaSources.firstOrNull()?.container }
            val container =
                rawContainer
                    ?.split(",")
                    ?.firstOrNull { ext ->
                        val trimmed = ext.trim()
                        // Extension match with no allocation (no lowercase string, no set).
                        SUPPORTED_CONTAINERS.any {
                            it.length == trimmed.length &&
                                trimmed.regionMatches(0, it, 0, trimmed.length, ignoreCase = true)
                        }
                    }?.trim() ?: rawContainer?.split(",")?.firstOrNull()?.trim()

            return@coroutineScope Result.success(
                PlayableStream(
                    uri = api.buildStreamUrl(streamItemId, container),
                    headers = headers,
                    isLive = false,
                    title = itemTitle,
                    subtitleOptions = subtitleOptions,
                    chosenSubtitle = chosenSubtitle,
                    chapters = chapters,
                    skipSegments = skipSegments,
                ),
            )
        }

    /**
     * The item's skip segments, or an empty list on any failure: an old server (404), a plugin-less
     * one, an error or no answer in [SEGMENTS_TIMEOUT_MS]. It never throws, so it cannot fail or
     * delay the stream start.
     */
    private suspend fun fetchSkipSegments(serverItemId: String): List<SkipSegment> =
        try {
            withTimeoutOrNull(SEGMENTS_TIMEOUT_MS) {
                api.getMediaSegments(serverItemId).getOrNull()?.toSkipSegments()
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    override suspend fun onPlaybackProgress(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        isPaused: Boolean,
    ) {
        if (!isConnected()) return
        val serverId = ids.serverId(itemId, null) ?: return
        api.reportPlaybackProgress(
            itemId = serverId,
            positionTicks = positionMs * 10_000,
            isPaused = isPaused,
            playSessionId = playSessionIds[serverId],
            mediaSourceId = mediaSourceIds[serverId],
            playMethod = playMethods[serverId],
        )
    }

    override suspend fun setFavorite(
        itemId: String,
        isFavorite: Boolean,
    ): Result<Unit> {
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        val serverId = ids.serverId(itemId, null) ?: return Result.failure(unknownItem(itemId))
        return if (isFavorite) api.addFavorite(serverId) else api.removeFavorite(serverId)
    }

    override suspend fun isFavorite(itemId: String): Boolean {
        if (!ensureConnected()) return false
        val serverId = ids.serverId(itemId, null) ?: return false
        val item = api.getItemById(serverId).getOrNull() ?: return false
        return item.userData?.isFavorite == true
    }

    override suspend fun getFavoriteItems(contentType: String): Result<List<MediaItem>> {
        // No item type for Live TV would ask for every item: Jellyfin has no Live TV here (JM-D2).
        if (!isTitleType(contentType)) return Result.success(emptyList())
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        val jellyfinType = contentTypeToJellyfinType(contentType)
        return api.getFavoriteItems(includeItemTypes = jellyfinType).mapLocal(contentType)
    }

    override suspend fun getResumeItems(contentType: String): Result<List<MediaItem>> {
        // No item type for Live TV would ask for every item: Jellyfin has no Live TV here (JM-D2).
        if (!isTitleType(contentType)) return Result.success(emptyList())
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        return api.getResumableItems(includeItemTypes = historyType(contentType)).mapHistory(contentType)
    }

    override suspend fun getRecentlyPlayed(contentType: String): Result<List<MediaItem>> {
        // No item type for Live TV would ask for every item: Jellyfin has no Live TV here (JM-D2).
        if (!isTitleType(contentType)) return Result.success(emptyList())
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        return api.getRecentlyPlayed(includeItemTypes = historyType(contentType)).mapHistory(contentType)
    }

    override suspend fun setPlayed(
        itemId: String,
        played: Boolean,
    ): Result<Unit> {
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        val serverId = ids.serverId(itemId, null) ?: return Result.failure(unknownItem(itemId))
        return withAutoReconnect { if (played) api.markPlayed(serverId) else api.markUnplayed(serverId) }
    }

    /**
     * The server's resume lists as Continue Watching cards, newest first: films, and one card per
     * show from its newest episode in progress (as in TV Shows Recent), each with its position.
     */
    override suspend fun getContinueWatching(): Result<List<ContinueWatchingItem>> {
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        return coroutineScope {
            val filmsRead = async { withAutoReconnect { api.getResumableItems(includeItemTypes = "Movie") } }
            val episodesRead = async { withAutoReconnect { api.getResumableItems(includeItemTypes = "Episode") } }
            val films = filmsRead.await().getOrElse { return@coroutineScope Result.failure(it) }
            val episodes = episodesRead.await().getOrElse { return@coroutineScope Result.failure(it) }
            val newestPerShow = episodes.filter { it.seriesId != null }.distinctBy { JellyfinLocalIds.normalize(it.seriesId!!) }
            val cards =
                films.toLocalItems(ContentType.MOVIES).zip(films) { row, film -> film.toCard(row, ContentType.MOVIES) } +
                    newestPerShow.toShowRows().zip(newestPerShow) { row, episode -> episode.toCard(row, ContentType.TV_SHOWS) }
            Result.success(cards.sortedByDescending { it.lastPlayedAt })
        }
    }

    /** This item's position as a Continue Watching card for [row] (its film, or the show of an episode). */
    private fun JellyfinItem.toCard(
        row: MediaItem,
        contentType: String,
    ): ContinueWatchingItem {
        val positionMs = (userData?.playbackPositionTicks ?: 0L) / 10_000
        val durationMs = (runTimeTicks ?: 0L) / 10_000
        return ContinueWatchingItem(
            id = row.id,
            name = row.name,
            subtitle = if (contentType == ContentType.TV_SHOWS) name else null,
            contentType = contentType,
            categoryId = row.categoryId,
            // The device keeps the cards (Continue Watching): no token in them. Jellyfin serves images without a login.
            thumbnailUrl = row.thumbnailUrl?.let(::withoutToken),
            progress = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
            remainingMs = (durationMs - positionMs).coerceAtLeast(0L),
            target = row.target ?: BrowseTarget.Movie(row.id),
            providerId = providerId,
            lastPlayedAt = row.lastPlayedAt,
        )
    }

    override suspend fun getPlaybackPosition(itemId: String): PlaybackStatus? {
        if (!ensureConnected()) return null
        val serverId = ids.serverId(itemId, null) ?: return null
        val item = api.getItemById(serverId).getOrNull() ?: return null
        val ud = item.userData ?: return null
        val posMs = ud.playbackPositionTicks / 10_000
        val durMs = (item.runTimeTicks ?: 0L) / 10_000
        return PlaybackStatus(
            positionMs = posMs,
            durationMs = durMs,
            isCompleted = ud.isWatched(),
            itemName = item.name,
            categoryId = item.parentId,
        )
    }

    override suspend fun getPlaybackPositions(itemIds: List<String>): Result<Map<String, PlaybackStatus>> {
        if (!ensureConnected()) return Result.failure(Exception("Not connected"))
        if (itemIds.isEmpty()) return Result.success(emptyMap())
        // The answer is keyed by the ids as asked: server id (normalized) to the ids that asked for it.
        val serverIds = ids.serverIds(itemIds, null)
        if (serverIds.isEmpty()) return Result.success(emptyMap())
        val asked = serverIds.entries.groupBy({ JellyfinLocalIds.normalize(it.value) }, { it.key })

        // A list asks for all its rows at once: the server answers them in calls of at most
        // POSITIONS_PER_CALL ids, so the address stays short. One failed call fails the read. Text
        // that is no item id (a list's heading row) never goes to the server.
        val result = HashMap<String, PlaybackStatus>()
        val itemIds = serverIds.values.filter { JellyfinItemIds.isServerId(it) }.distinct()
        for (chunk in itemIds.chunked(POSITIONS_PER_CALL)) {
            val items = withAutoReconnect { api.getUserDataItems(chunk.joinToString(",")) }.getOrElse { return Result.failure(it) }
            for (item in items) {
                val ud = item.userData
                val status =
                    PlaybackStatus(
                        positionMs = (ud?.playbackPositionTicks ?: 0L) / 10_000,
                        durationMs = (item.runTimeTicks ?: 0L) / 10_000,
                        isCompleted = ud?.isWatched() ?: false,
                        itemName = item.name,
                        categoryId = item.parentId,
                        playedFraction = if (item.type == "Series") ud?.watchedShare() else null,
                    )
                asked[JellyfinLocalIds.normalize(item.id)].orEmpty().forEach { result[it] = status }
            }
        }
        return Result.success(result)
    }

    /** A show's share of watched episodes (0 to 1), from its UserData; null when the server sent none. */
    private fun JellyfinUserData.watchedShare(): Float? =
        when {
            played -> 1f
            else -> playedPercentage?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
        }

    override suspend fun onPlaybackStarted(itemId: String) {
        if (!isConnected()) return
        val serverId = ids.serverId(itemId, null) ?: return
        api.reportPlaybackStart(
            itemId = serverId,
            playSessionId = playSessionIds[serverId],
            mediaSourceId = mediaSourceIds[serverId],
            playMethod = playMethods[serverId],
        )
    }

    override suspend fun onPlaybackStopped(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (!isConnected()) return
        val serverId = ids.serverId(itemId, null) ?: return
        api.reportPlaybackStopped(
            itemId = serverId,
            positionTicks = positionMs * 10_000,
            playSessionId = playSessionIds[serverId],
            mediaSourceId = mediaSourceIds[serverId],
            playMethod = playMethods[serverId],
        )
        playSessionIds.remove(serverId)
        mediaSourceIds.remove(serverId)
        playMethods.remove(serverId)
    }

    /**
     * Copies this source's films, shows and episodes into the local catalogue ([JellyfinCatalogueSync]).
     * Throws what failed: a refused login, a network failure, an error answer.
     */
    suspend fun syncCatalogue(
        context: Context,
        entity: ProviderEntity,
    ): SyncDelta = JellyfinCatalogueSync.create(context, entity, catalogueSource()).run()

    /** The catalogue sync's calls, signed in, with one new sign-in on a 401; a failure throws its cause. */
    internal fun catalogueSource(): JellyfinCatalogueSource =
        object : JellyfinCatalogueSource {
            override suspend fun libraries(): List<JellyfinItem> = signedIn { api.getLibraries() }

            override suspend fun itemsPage(
                parentId: String?,
                type: String,
                startIndex: Int,
                limit: Int,
                fields: String?,
                minDateLastSaved: String?,
                ids: String?,
            ): JellyfinItemsPage = signedIn { api.getItemsPage(parentId, type, startIndex, limit, fields, minDateLastSaved, ids) }
        }

    private suspend fun <T> signedIn(block: suspend () -> Result<T>): T {
        if (!isConnected()) connect().getOrThrow()
        return withAutoReconnect(block).getOrThrow()
    }

    private suspend fun ensureConnected(): Boolean {
        if (isConnected()) return true
        return connect().isSuccess
    }

    private suspend fun <T> withAutoReconnect(block: suspend () -> Result<T>): Result<T> {
        val tokenUsed = api.getAccessToken()
        val result = block()
        if (result.isFailure) {
            val cause = result.exceptionOrNull()
            if (cause is ClientRequestException && cause.response.status == HttpStatusCode.Unauthorized) {
                if (tokenUsed != null && tokenUsed == sharedToken && (latestPassword?.invoke() ?: password).isEmpty()) {
                    // The server refused the shared session (its device was signed out in Jellyfin)
                    // and there is no password: an admin must sign in again. No sign-in is sent: on
                    // each device of the household it would count toward the server's lockout.
                    RefusedLogins.report(providerId)
                    return Result.failure(
                        Exception("Authentication failed", JellyfinLoginRejectedException("The server refused the shared session", cause)),
                    )
                }
                // Token is invalid — clear persisted session and re-authenticate. Only the first
                // request to find it so clears it: the others, refused with the same token, find a
                // fresh one (or none) by the time they get the lock, and keep it.
                connectMutex.withLock {
                    if (api.getAccessToken() == tokenUsed) {
                        onSessionCleared?.invoke()
                        api.disconnect()
                    }
                }
                val reconnect = connect()
                if (reconnect.isSuccess) {
                    return block()
                }
                // With the cause: a refused login is a permanent sync failure, a network failure a transient one.
                return Result.failure(Exception("Authentication failed", reconnect.exceptionOrNull()))
            }
        }
        return result
    }

    private fun isTitleType(contentType: String): Boolean = contentType == ContentType.MOVIES || contentType == ContentType.TV_SHOWS

    /** The table of the titles of [contentType]: films, shows, or null for any other type. */
    private fun kindOf(contentType: String): Kind? =
        when (contentType) {
            ContentType.MOVIES -> Kind.FILM
            ContentType.TV_SHOWS -> Kind.SHOW
            else -> null
        }

    /** The local id of [id] when it is a server id with a row of [kind]; else [id] as it is. */
    private suspend fun localId(
        id: String,
        kind: Kind?,
    ): String = if (kind == null) id else ids.localIds(listOf(id), kind)[id]?.id ?: id

    /**
     * Watched, with no resume point: Jellyfin keeps Played from an earlier watch when a rewatch
     * stops part-way and saves the new resume point beside it. Its own clients resume then too.
     */
    private fun JellyfinUserData.isWatched(): Boolean = played && playbackPositionTicks == 0L

    private fun unknownItem(id: String) = NoSuchElementException("No Jellyfin item for local id $id")

    /**
     * The server's items (Recent, Favourites) as [MediaItem]s under their local ids and with the
     * library of their row, so they match the merged lists (JM-D7). An item with no row yet keeps
     * its server id and no library.
     */
    private suspend fun Result<List<JellyfinItem>>.mapLocal(contentType: String): Result<List<MediaItem>> =
        fold(onSuccess = { Result.success(it.toLocalItems(contentType)) }, onFailure = { Result.failure(it) })

    private suspend fun List<JellyfinItem>.toLocalItems(contentType: String): List<MediaItem> {
        val items = map { it.toDomainItem(categoryId = "", contentType = contentType) }
        val local = HashMap<String, JellyfinItemIds.Local>()
        items.groupBy { it.mediaType }.forEach { (mediaType, group) ->
            val kind =
                when (mediaType) {
                    MediaType.SERIES -> Kind.SHOW
                    MediaType.EPISODE -> Kind.EPISODE
                    else -> Kind.FILM
                }
            local.putAll(ids.localIds(group.map { it.id }, kind))
        }
        return items.map { item -> local[item.id]?.let { item.copy(id = it.id, categoryId = it.categoryId ?: item.categoryId) } ?: item }
    }

    /**
     * The item type of the server's history lists (resume, played) for [contentType]: for TV Shows
     * the episodes, as the server keeps the play state there. A show is in its resume list never,
     * and in its played list only when every episode is watched.
     */
    private fun historyType(contentType: String): String? =
        if (contentType == ContentType.TV_SHOWS) "Episode" else contentTypeToJellyfinType(contentType)

    /** The server's history list as rows: for TV Shows, one row per show ([toShowRows]). */
    private suspend fun Result<List<JellyfinItem>>.mapHistory(contentType: String): Result<List<MediaItem>> =
        if (contentType == ContentType.TV_SHOWS) {
            fold(onSuccess = { Result.success(it.toShowRows()) }, onFailure = { Result.failure(it) })
        } else {
            mapLocal(contentType)
        }

    /**
     * Played episodes (the server's newest first) as one row per show, as in the other sources'
     * Recent: the show's local id, name, poster and library, the newest episode's play time, and
     * that episode to open the show on. A show with no catalogue row yet keeps its server id; an episode with no show is left
     * out, as it can open no show page.
     */
    private suspend fun List<JellyfinItem>.toShowRows(): List<MediaItem> {
        val newestPerShow = filter { it.seriesId != null }.distinctBy { JellyfinLocalIds.normalize(it.seriesId!!) }
        val shows = ids.localIds(newestPerShow.map { it.seriesId!! }, Kind.SHOW)
        val episodes = ids.localIds(newestPerShow.map { it.id }, Kind.EPISODE)
        return newestPerShow.map { episode ->
            val seriesId = episode.seriesId!!
            val show = shows[seriesId]
            val showId = show?.id ?: seriesId
            episode.toDomainItem(categoryId = show?.categoryId ?: "", contentType = ContentType.TV_SHOWS).copy(
                id = showId,
                name = episode.seriesName ?: episode.name,
                mediaType = MediaType.SERIES,
                thumbnailUrl = api.buildImageUrl(seriesId, "Primary"),
                // The episode's plot and length are not the show's.
                metadata = MediaMetadata(),
                target = BrowseTarget.Series(SeriesId(showId), EpisodeId(episodes[episode.id]?.id ?: episode.id)),
            )
        }
    }

    private fun contentTypeToJellyfinType(contentType: String): String? =
        when (contentType) {
            ContentType.MOVIES -> "Movie"
            ContentType.TV_SHOWS -> "Series"
            else -> null
        }

    private fun JellyfinItem.toDomainItem(
        categoryId: String,
        contentType: String,
    ): MediaItem {
        val mediaType =
            when (type) {
                "Movie" -> MediaType.MOVIE
                "Series" -> MediaType.SERIES
                "Episode" -> MediaType.EPISODE
                else -> if (contentType == ContentType.TV_SHOWS) MediaType.SERIES else MediaType.MOVIE
            }

        return MediaItem(
            id = id,
            name = name,
            mediaType = mediaType,
            categoryId = categoryId,
            thumbnailUrl =
                if (imageTags.containsKey("Primary")) {
                    api.buildImageUrl(id, "Primary")
                } else {
                    null
                },
            metadata =
                MediaMetadata(
                    plot = overview,
                    year = productionYear,
                    genre = genres.joinToString(", ").ifEmpty { null },
                    rating = communityRating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                    contentRating = officialRating,
                    duration = runTimeTicks?.let { formatTicks(it) },
                ),
            lastPlayedAt =
                userData?.lastPlayedDate?.let {
                    runCatching {
                        java.time.Instant
                            .parse(it)
                            .toEpochMilli()
                    }.getOrNull()
                } ?: 0L,
            // The server's lists (Recent, Favourites) merge with other sources' rows: each row
            // names its source, or the list takes it for its own source's.
            providerId = providerId,
        )
    }

    private fun JellyfinItem.facts(): TitleFacts =
        TitleFacts(
            countries = productionLocations.filter { it.isNotBlank() },
            originalTitle = originalTitle?.takeIf { it.isNotBlank() },
            studios = studios.map { it.name }.filter { it.isNotBlank() },
            tagline = taglines.firstOrNull { it.isNotBlank() },
            status = status?.takeIf { it.isNotBlank() },
        )

    private fun itemToMovieDetail(item: JellyfinItem): MovieDetail {
        val director = item.people.firstOrNull { it.type == "Director" }?.name
        val cast =
            item.people
                .filter { it.type == "Actor" }
                .joinToString(", ") { it.name }
                .ifEmpty { null }

        val mediaSource = item.mediaSources.firstOrNull()
        val videoStream = mediaSource?.mediaStreams?.firstOrNull { it.type == "Video" }
        val audioStreams = mediaSource?.mediaStreams?.filter { it.type == "Audio" } ?: emptyList()
        val subtitleStreams = mediaSource?.mediaStreams?.filter { it.type == "Subtitle" } ?: emptyList()

        return MovieDetail(
            id = item.id,
            name = item.name,
            metadata =
                MediaMetadata(
                    plot = item.overview,
                    year = item.productionYear,
                    genre = item.genres.joinToString(", ").ifEmpty { null },
                    rating = item.communityRating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                    contentRating = item.officialRating,
                    director = director,
                    cast = cast,
                    duration = item.runTimeTicks?.let { formatTicks(it) },
                    tmdbId = item.tmdbId(),
                    trailerUrl = item.firstTrailerUrl(),
                    facts = item.facts(),
                ),
            coverUrl =
                if (item.imageTags.containsKey("Primary")) {
                    api.buildImageUrl(item.id, "Primary")
                } else {
                    null
                },
            extension = item.container ?: mediaSource?.container,
            videoInfo =
                videoStream?.let { vs ->
                    VideoTechInfo(
                        width = vs.width,
                        height = vs.height,
                        codecName = vs.codec,
                        bitrate = vs.bitRate,
                        videoRange = vs.videoDoViTitle ?: vs.videoRange,
                        displayTitle = vs.displayTitle,
                    )
                },
            audioTracks =
                audioStreams.map { as_ ->
                    AudioTechInfo(
                        codecName = as_.codec,
                        language = as_.language,
                        channels = as_.channels,
                        sampleRate = as_.sampleRate,
                        displayTitle = as_.displayTitle,
                        isDefault = as_.isDefault,
                    )
                },
            subtitleTracks =
                subtitleStreams.map { ss ->
                    SubtitleTechInfo(
                        codecName = ss.codec,
                        language = ss.language,
                        displayTitle = ss.displayTitle,
                        isDefault = ss.isDefault,
                    )
                },
        )
    }

    /** Jellyfin keys its external ids case-inconsistently across versions; match either spelling. */
    private fun JellyfinItem.tmdbId(): String? =
        providerIds.entries
            .firstOrNull { it.key.equals("Tmdb", ignoreCase = true) }
            ?.value
            ?.ifBlank { null }

    private fun JellyfinItem.firstTrailerUrl(): String? = remoteTrailers.firstNotNullOfOrNull { trailerUrl(it.url) }

    private fun formatTicks(ticks: Long): String {
        val totalSeconds = ticks / 10_000_000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    companion object {
        // Detail data rarely changes for a title: a long TTL avoids a server call on each reopen.
        private const val DETAIL_CACHE_TTL_MS = 7 * 24 * 3600 * 1000L

        // Ids per server call of a list's positions: 100 ids keep the address under 4 KB.
        private const val POSITIONS_PER_CALL = 100

        // The longest wait for the skip segments; the stream starts with none after it.
        private const val SEGMENTS_TIMEOUT_MS = 2_000L

        /** How long the stream start waits for the segments after PlaybackInfo and the item have answered. */
        private const val SEGMENTS_GRACE_MS = 300L
    }
}

/** How long a refused login is the answer before connect() tries the server again. */
internal const val REJECTED_LOGIN_RETRY_MS = 30_000L

private val TOKEN_PARAM = Regex("""([?&])api_key=[^&#]*&?""")

/** [url] without its `api_key` parameter. */
internal fun withoutToken(url: String): String = url.replace(TOKEN_PARAM, "$1").trimEnd('&', '?')

/** The subtitle index that asks Jellyfin for no subtitle at all. */
internal const val NO_SUBTITLE = -1

/** The subtitle streams of the item's first media source, in Jellyfin's stream order. */
internal fun JellyfinItem.firstSubtitleStreams(): List<JellyfinMediaStream> =
    mediaSources
        .firstOrNull()
        ?.mediaStreams
        .orEmpty()
        .filter { it.type == "Subtitle" }
        .sortedBy { it.index }

/**
 * The Jellyfin stream index of the subtitle at [position] in [streams] (the saved choice), or
 * [NO_SUBTITLE] for nothing saved, off, or a place the item does not have.
 */
internal fun jellyfinSubtitleStreamIndex(
    streams: List<JellyfinMediaStream>?,
    position: Int?,
): Int = position?.let { streams?.getOrNull(it)?.index } ?: NO_SUBTITLE

/** The picker's entry for a subtitle stream; [place] numbers it when the file names nothing. */
internal fun JellyfinMediaStream.toServerSubtitle(place: Int): ServerSubtitle =
    ServerSubtitle(
        label =
            listOf(displayTitle, title, language)
                .firstOrNull { !it.isNullOrBlank() }
                ?: "${place + 1}",
        language = language,
        codec = codec,
    )

/** A media source id as Jellyfin writes it: lower case, no dashes. */
internal fun mediaSourceIdOf(id: String): String = id.replace("-", "").lowercase()
