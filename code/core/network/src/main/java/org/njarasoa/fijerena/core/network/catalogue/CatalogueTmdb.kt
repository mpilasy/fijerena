package org.njarasoa.fijerena.core.network.catalogue

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.njarasoa.fijerena.core.network.TtlCache
import org.njarasoa.fijerena.core.network.XtreamMapper.toDomain
import org.njarasoa.fijerena.core.network.asString
import org.njarasoa.fijerena.core.network.normalizeTmdbId
import org.njarasoa.fijerena.core.network.suspendRunCatching
import org.njarasoa.fijerena.core.network.tmdb.CastMember
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.network.tmdb.TitleMatcher
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.tmdb.TmdbEpisode
import org.njarasoa.fijerena.core.network.tmdb.TmdbImagesResponse
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.network.tmdb.episodeGuests
import org.njarasoa.fijerena.core.network.tmdb.listTitle
import org.njarasoa.fijerena.core.network.tmdb.titleCredits
import org.njarasoa.fijerena.core.network.wanted.TmdbOnlyItem
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.RelatedTitles
import org.njarasoa.fijerena.core.player.domain.trailerUrl
import org.njarasoa.fijerena.core.player.model.XtreamStream
import java.util.concurrent.ConcurrentHashMap

/**
 * The TMDB features of a source with a catalogue on the device, shared by every such source: they
 * need only the source's [catalogue] and the TMDB [tmdb] service. More Like This and the
 * collection row, the chart and actor page matches, the TMDB title, Cast tab, episode guests, logo,
 * backdrop and trailer. A provider keeps one instance and forwards its calls to it, so the caches
 * here live as long as the provider.
 */
class CatalogueTmdb(
    private val catalogue: LocalCatalogue,
    private val tmdb: TmdbApiService,
) : TmdbCatalogueFeatures {
    /**
     * (tmdbSeriesId, season) -> TMDB's episodes of that season (empty when the call failed), for
     * their plots and guest stars. A reopen asks TMDB nothing more this session. The provider's
     * episode plots read and fill it too.
     */
    val seasonCache = ConcurrentHashMap<Pair<Int, Int>, List<TmdbEpisode>>()

    // One `/images` response holds the logo and the backdrop: cached, so a caller that wants both
    // (the TV detail hero) makes one round trip.
    private val imagesCache = TtlCache<Pair<Int, String>, TmdbImagesResponse>(CACHE_TTL_MS)

    // getTmdbTitle, getTmdbTrailerUrl, getTmdbCredits and getTmdbKeywords all read one details
    // response with the credits, the videos and the keywords (getDetailsWithCredits). The mutex makes
    // the callers of a details page share one call.
    private val detailsCache = TtlCache<Pair<Int, String>, TmdbRecommendation>(CACHE_TTL_MS)
    private val detailsMutex = Mutex()

    /** Drops the in-memory caches (see `MediaProvider.trimMemory`). */
    fun trimMemory() {
        seasonCache.clear()
        imagesCache.clear()
        detailsCache.clear()
    }

    /** TMDB's episodes of each of [seasons], one call per season; empty for a season whose call failed. */
    suspend fun fetchTmdbSeasons(
        tmdbSeriesId: Int,
        seasons: Set<Int>,
    ): Map<Int, List<TmdbEpisode>> =
        coroutineScope {
            // A long-running show would otherwise fan out one request per season at once, which is
            // the shape most likely to get throttled at the other end.
            val inFlight = Semaphore(MAX_CONCURRENT_TMDB_REQUESTS)
            seasons
                .map { season ->
                    async {
                        season to
                            suspendRunCatching { inFlight.withPermit { tmdb.getSeason(tmdbSeriesId, season) } }
                                .onFailure { Log.w(TAG, "TMDB season $season fetch failed for series $tmdbSeriesId", it) }
                                .getOrNull()
                                ?.episodes
                                .orEmpty()
                    }
                }.associate { it.await() }
        }

    /**
     * See [TmdbCatalogueFeatures.getTmdbEpisodeGuests]: from the season call the plots use, kept
     * with them in [seasonCache], so a season asked for its plots costs nothing more.
     */
    override suspend fun getTmdbEpisodeGuests(
        tmdbId: String?,
        season: Int,
        episode: Int,
    ): List<CastMember>? {
        val id = tmdbId?.toIntOrNull()?.takeIf { tmdb.hasApiKey() }
        return id?.let {
            val episodes =
                seasonCache[id to season]
                    ?: fetchTmdbSeasons(id, setOf(season)).getValue(season).also { seasonCache[id to season] = it }
            episodeGuests(episodes.firstOrNull { (it.seasonNumber ?: season) == season && it.episodeNumber == episode })
        }
    }

    /** See `MediaProvider.getRelatedTitles`. */
    suspend fun getRelatedTitles(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): RelatedTitles {
        if (!tmdb.hasApiKey()) return RelatedTitles()
        val id = tmdbId?.toIntOrNull() ?: return RelatedTitles()
        if (contentType != ContentType.MOVIES && contentType != ContentType.TV_SHOWS) return RelatedTitles()

        // Recommendations and the collection (movies only) are independent: asked at once. Similar
        // titles only top up a thin recommendations list, so that call waits (see below).
        val (recommended, collectionFetch) =
            coroutineScope {
                val recommendedCall = async { fetchRelated(id, contentType, similar = false) }
                val collectionCall = async { if (contentType == ContentType.MOVIES) fetchCollection(id) else CollectionFetch() }
                Pair(recommendedCall.await(), collectionCall.await())
            }

        val mediaType = mediaTypeOf(contentType)
        val taken = mutableSetOf<String>()
        // First, so a title of this movie's collection is credited there even when TMDB also
        // recommends it; an explicit collection gets a row with one match. TMDB's collection holds
        // this movie, and matchToCatalogue's itemId check catches only this catalogue row, not the
        // provider's other streams of the film: dropped by TMDB id.
        val collectionParts = collectionFetch.parts.filter { it.id != id }
        val collectionMatches = matchToCatalogue(collectionParts, itemId, contentType, mediaType, taken, minCount = 1)

        // "More Like This" is recommendations first, similar titles only top up: a similar list
        // always fills a page, so it must never push a recommended title out of the cap.
        val recommendedMatches = matchToCatalogue(recommended, itemId, contentType, mediaType, taken, minCount = 0)
        val moreLikeThis =
            if (recommendedMatches.size >= RelatedTitles.MAX_MORE_LIKE_THIS) {
                recommendedMatches.take(RelatedTitles.MAX_MORE_LIKE_THIS)
            } else {
                val similar = fetchRelated(id, contentType, similar = true)
                // Shares [taken], so a title TMDB returns from both endpoints is only ever
                // credited once, under recommendations.
                val similarMatches = matchToCatalogue(similar, itemId, contentType, mediaType, taken, minCount = 0)
                (recommendedMatches + similarMatches).take(RelatedTitles.MAX_MORE_LIKE_THIS)
            }

        // TMDB's titles no source has (wishlist UX plan, Phase 4): after each row's own, each opening
        // its TMDB page, so the next part of a collection can go on the Wishlist. Shares [taken].
        fun notInSources(results: List<TmdbRecommendation>): List<MediaItem> =
            results
                .filter { result ->
                    val key = result.displayTitle?.let { TitleMatcher.normalize(it).text }
                    result.id != id && !key.isNullOrBlank() && key !in taken
                }.distinctBy { it.id }
                .take(RelatedTitles.MAX_NOT_IN_SOURCES)
                .onEach { result -> result.displayTitle?.let { taken += TitleMatcher.normalize(it).text } }
                .map { TmdbOnlyItem.of(it, mediaType) }
        val collection = collectionMatches + notInSources(collectionParts)
        val catalogueMoreLikeThis = if (moreLikeThis.size < MIN_RELATED_TITLES) emptyList() else moreLikeThis
        return RelatedTitles(
            collection = collection,
            collectionName = collectionFetch.name.takeIf { collection.isNotEmpty() },
            moreLikeThis = catalogueMoreLikeThis + notInSources(recommended),
        )
    }

    /** See `MediaProvider.getTmdbTitle`. */
    suspend fun getTmdbTitle(
        tmdbId: String?,
        contentType: String,
    ): String? = getTmdbDetails(tmdbId, contentType)?.originalDisplayTitle

    override suspend fun getTmdbCredits(
        tmdbId: String?,
        contentType: String,
    ): TitleCredits? = getTmdbDetails(tmdbId, contentType)?.let { titleCredits(it, movie = contentType == ContentType.MOVIES) }

    override suspend fun getTmdbKeywords(
        tmdbId: String?,
        contentType: String,
    ): List<String>? = getTmdbDetails(tmdbId, contentType)?.let { it.keywords?.names.orEmpty() }

    /** See `MediaProvider.getTmdbLogoUrl`. */
    suspend fun getTmdbLogoUrl(
        tmdbId: String?,
        contentType: String,
    ): String? {
        val images = getTmdbImages(tmdbId, contentType) ?: return null
        return TmdbApiService.bestLogoUrl(images.logos)
    }

    /** See `MediaProvider.getTmdbBackdropUrl`. */
    suspend fun getTmdbBackdropUrl(
        tmdbId: String?,
        contentType: String,
    ): String? {
        val images = getTmdbImages(tmdbId, contentType) ?: return null
        return TmdbApiService.bestBackdropUrl(images.backdrops)
    }

    /** See `MediaProvider.getTmdbTrailerUrl`. */
    suspend fun getTmdbTrailerUrl(
        tmdbId: String?,
        contentType: String,
    ): String? {
        val videos = getTmdbDetails(tmdbId, contentType)?.videos ?: return null
        return trailerUrl(
            TmdbApiService.bestTrailerKey(
                videos.results,
                java.util.Locale
                    .getDefault()
                    .language,
            ),
        )
    }

    /** Shared by [getTmdbTitle], [getTmdbTrailerUrl], [getTmdbCredits] and [getTmdbKeywords]: one details call, cached. */
    private suspend fun getTmdbDetails(
        tmdbId: String?,
        contentType: String,
    ): TmdbRecommendation? {
        if (!tmdb.hasApiKey()) return null
        val id = tmdbId?.toIntOrNull() ?: return null
        if (contentType != ContentType.MOVIES && contentType != ContentType.TV_SHOWS) return null

        val cacheKey = id to contentType
        return detailsMutex.withLock {
            detailsCache.get(cacheKey)?.let { return@withLock it }
            try {
                tmdb.getDetailsWithCredits(contentType == ContentType.MOVIES, id).also { detailsCache.put(cacheKey, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "TMDB details for $contentType $id: ${e.message}")
                null
            }
        }
    }

    /** Shared by [getTmdbLogoUrl] and [getTmdbBackdropUrl]: one `/images` call, cached. */
    private suspend fun getTmdbImages(
        tmdbId: String?,
        contentType: String,
    ): TmdbImagesResponse? {
        if (!tmdb.hasApiKey()) return null
        val id = tmdbId?.toIntOrNull() ?: return null
        if (contentType != ContentType.MOVIES && contentType != ContentType.TV_SHOWS) return null

        val cacheKey = id to contentType
        imagesCache.get(cacheKey)?.let { return it }

        return try {
            val images = if (contentType == ContentType.MOVIES) tmdb.getMovieImages(id) else tmdb.getTvImages(id)
            imagesCache.put(cacheKey, images)
            images
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "TMDB images for $contentType $id: ${e.message}")
            null
        }
    }

    private suspend fun fetchRelated(
        tmdbId: Int,
        contentType: String,
        similar: Boolean,
    ): List<TmdbRecommendation> =
        try {
            when {
                contentType == ContentType.MOVIES && similar -> tmdb.getMovieSimilar(tmdbId)
                contentType == ContentType.MOVIES -> tmdb.getMovieRecommendations(tmdbId)
                similar -> tmdb.getTvSimilar(tmdbId)
                else -> tmdb.getTvRecommendations(tmdbId)
            }.results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A title filed under the wrong type 404s here. The rows are a bonus, never an error,
            // and one endpoint failing must not cost the other its row.
            Log.w(TAG, "TMDB ${if (similar) "similar" else "recommendations"} for $contentType $tmdbId: ${e.message}")
            emptyList()
        }

    private data class CollectionFetch(
        val name: String? = null,
        val parts: List<TmdbRecommendation> = emptyList(),
    )

    /** The other movies in [movieId]'s TMDB collection, if it belongs to one. */
    private suspend fun fetchCollection(movieId: Int): CollectionFetch =
        try {
            val collectionId = tmdb.getMovieDetails(movieId).belongsToCollection?.id ?: return CollectionFetch()
            val collection = tmdb.getCollection(collectionId)
            CollectionFetch(name = collection.name, parts = collection.parts)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "TMDB collection for movie $movieId: ${e.message}")
            CollectionFetch()
        }

    /**
     * Keeps the TMDB titles this provider can actually play, in the order TMDB ranked them.
     * [taken] carries normalized titles already claimed — by an earlier row, or by an earlier
     * entry in this one — so nothing is listed twice.
     */
    private suspend fun matchToCatalogue(
        results: List<TmdbRecommendation>,
        itemId: String,
        contentType: String,
        mediaType: MediaType,
        taken: MutableSet<String>,
        minCount: Int = MIN_RELATED_TITLES,
    ): List<MediaItem> {
        val candidatesByIndex = lookUpCandidates(results, contentType)

        val matches = mutableListOf<MediaItem>()
        for ((index, result) in results.withIndex()) {
            val title = result.displayTitle ?: continue
            val key = TitleMatcher.normalize(title).text
            // Providers list the same film in several categories and qualities; one row each.
            if (key.isBlank() || key in taken) continue

            val hit = candidatesByIndex[index]?.firstOrNull { it.streamId.toString() != itemId } ?: continue
            taken += key
            // The screen it opens is titled with this name, so the provider's "NF - " / "4K-AMZ - "
            // tags come off here. The card shows the TMDB title ([MediaItem.listTitle]).
            matches +=
                hit.toDomain(mediaType).let { it.copy(name = TitleMatcher.stripProviderPrefix(it.name), listTitle = result.listTitle) }
        }
        return if (matches.size < minCount) emptyList() else matches
    }

    /**
     * The catalogue titles that may be each TMDB title, index-aligned with [results]; null where the
     * lookup failed.
     *
     * Each lookup is independent and read-only, so all run at once: ~40 TMDB titles cost one round
     * trip of wall-clock time. Only [matchToCatalogue]'s decision depends on `taken`, so a lookup
     * ahead of it can waste a query, never give a wrong result. By TMDB id first; by title only
     * among rows without one, so a row with another id (a remake with the same name) never matches.
     */
    private suspend fun lookUpCandidates(
        results: List<TmdbRecommendation>,
        contentType: String,
    ): List<List<XtreamStream>?> =
        coroutineScope {
            results
                .map { result ->
                    async {
                        try {
                            val byId = catalogue.rowsWithTmdbId(contentType, result.id.toString(), excludeId = -1)
                            if (byId.isNotEmpty()) return@async byId
                            val title = result.displayTitle ?: return@async null
                            val ftsQuery = buildFtsQuery(title) ?: return@async null
                            catalogue
                                .searchRows(contentType, ftsQuery, includeExcluded = false)
                                .filter { it.tmdb.asString().normalizeTmdbId() == null }
                                .filter { candidate ->
                                    TitleMatcher.matches(
                                        catalogueTitle = candidate.name,
                                        catalogueYear = candidate.releaseDate?.take(4)?.toIntOrNull(),
                                        tmdbTitle = title,
                                        tmdbYear = result.year,
                                    )
                                }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll()
        }

    override suspend fun findTmdbTitles(
        results: List<TmdbRecommendation>,
        contentType: String,
    ): List<MediaItem?> {
        if (contentType != ContentType.MOVIES && contentType != ContentType.TV_SHOWS) return results.map { null }
        val mediaType = mediaTypeOf(contentType)
        return lookUpCandidates(results, contentType).mapIndexed { index, candidates ->
            candidates?.firstOrNull()?.toDomain(mediaType)?.let {
                it.copy(name = TitleMatcher.stripProviderPrefix(it.name), listTitle = results[index].listTitle)
            }
        }
    }

    private companion object {
        const val TAG = "CatalogueTmdb"

        // TMDB's answers for a title rarely change: a long life avoids calls on each reopen.
        const val CACHE_TTL_MS = 7 * 24 * 3600 * 1000L
        const val MAX_CONCURRENT_TMDB_REQUESTS = 10

        // Below this a row reads as an accident rather than a suggestion, so it is not shown.
        const val MIN_RELATED_TITLES = 3
    }
}
