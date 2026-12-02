package org.njarasoa.fijerena.core.network.catalogue

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.XtreamMapper.toDomain
import org.njarasoa.fijerena.core.network.normalizeTmdbId
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.toJsonPrimitive
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.model.XtreamCategory
import org.njarasoa.fijerena.core.player.model.XtreamStream

/**
 * One source's catalogue as the device stores it in the shared catalogue tables of `xtream_v2.db`
 * (`xtream_categories`, `xtream_streams`, `xtream_series`, `xtream_episodes`), read into models.
 * There is no network call here: the source's own code fetches the catalogue, logs in and builds
 * stream URLs.
 *
 * Xtream uses it today. A Jellyfin source with a synced catalogue uses it too (the Jellyfin merge
 * plan, Phase 2), so that both read their lists, search and other copies in the same way.
 *
 * Three levels:
 * - rows by stored type (`TYPE_LIVE`, `TYPE_VOD`, `SERIES`), as models, with no profile filter.
 *   The Xtream content manager uses them before it falls back to the network.
 * - rows by content type ([ContentType]), with the profile filter ([forProfile]).
 * - [MediaItem]s and [MediaCategory]s, in the shape of the `MediaProvider` calls.
 *
 * [childRules] gives the parental rules of the profile in use when it is a child profile, and null
 * for every other profile. It is read again on each call, as the profile can change.
 */
class LocalCatalogue(
    val providerId: Long,
    database: XtreamDatabase,
    private val childRules: () -> ParentalRules? = { null },
) {
    private val categoryDao = database.categoryDao()
    private val streamDao = database.streamDao()
    private val seriesDao = database.seriesDao()
    private val episodeDao = database.episodeDao()

    // Rows by stored type, no profile filter. Blocking: call them off the main thread.

    /** The shown categories of [type] (`XtreamCategoryEntity.TYPE_*`), A to Z. */
    fun categories(type: String): List<XtreamCategory> =
        categoryDao.getCategories(providerId, type).map { XtreamCategory(it.categoryId, it.categoryName, it.parentId) }

    /** All categories of [type], also the hidden ones, for "X of Y" counts. */
    fun categoryCount(type: String): Int = categoryDao.countCategories(providerId, type)

    /**
     * True when the source has no film or show category and no film or show row stored (its first
     * sync is not done, or the catalogue was cleared). Index probes only.
     */
    fun hasNoTitles(): Boolean =
        !streamDao.hasStreams(providerId, XtreamStreamEntity.TYPE_VOD) &&
            !seriesDao.hasSeries(providerId) &&
            categoryCount(XtreamCategoryEntity.TYPE_VOD) == 0 &&
            categoryCount(XtreamCategoryEntity.TYPE_SERIES) == 0

    /** The shown streams of [type] (`XtreamStreamEntity.TYPE_LIVE` or `TYPE_VOD`). */
    fun streams(type: String): List<XtreamStream> = streamDao.getAllStreams(providerId, type).map { mapStreamEntityToModel(it) }

    fun streamsInCategory(
        type: String,
        categoryId: String,
    ): List<XtreamStream> = streamDao.getStreamsByCategory(providerId, type, categoryId).map { mapStreamEntityToModel(it) }

    fun seriesInCategory(categoryId: String): List<XtreamStream> =
        seriesDao.getSeriesByCategory(providerId, categoryId).map { mapSeriesEntityToStream(it) }

    /** The streams of [type] that match the FTS expression [ftsQuery]. */
    fun searchStreams(
        type: String,
        ftsQuery: String,
        includeExcluded: Boolean = false,
    ): List<XtreamStream> = streamDao.searchByFts(providerId, type, ftsQuery, includeExcluded).map { mapStreamEntityToModel(it) }

    /** As [searchStreams], for series. */
    fun searchSeries(
        ftsQuery: String,
        includeExcluded: Boolean = false,
    ): List<XtreamStream> = seriesDao.searchByFts(providerId, ftsQuery, includeExcluded).map { mapSeriesEntityToStream(it) }

    // Rows by content type, with the profile filter.

    /**
     * [rows] without the titles a child profile may not see ([ParentalRules.hidesTitle], also in a
     * kids' category), when the profile in use is one; as they are otherwise. Categories are hidden
     * by the filters; this catches the titles inside the others (the parental controls plan).
     */
    fun forProfile(rows: List<XtreamStream>): List<XtreamStream> {
        val rules = childRules() ?: return rows
        return rows.filterNot { rules.hidesTitle(it.name) }
    }

    /** The titles of [contentType] that match the FTS expression [ftsQuery] (see [buildFtsQuery]). */
    suspend fun searchRows(
        contentType: String,
        ftsQuery: String,
        includeExcluded: Boolean = false,
    ): List<XtreamStream> =
        forProfile(
            withContext(Dispatchers.IO) {
                when (contentType) {
                    ContentType.LIVE_TV -> searchStreams(XtreamStreamEntity.TYPE_LIVE, ftsQuery, includeExcluded)
                    ContentType.MOVIES -> searchStreams(XtreamStreamEntity.TYPE_VOD, ftsQuery, includeExcluded)
                    ContentType.TV_SHOWS -> searchSeries(ftsQuery, includeExcluded)
                    else -> emptyList()
                }
            },
        )

    /**
     * The films or shows that carry [tmdbId], without the one with id [excludeId]: other copies of
     * a title in this catalogue (see `XtreamStreamDao.getByTmdbId`). Empty for live channels.
     */
    suspend fun rowsWithTmdbId(
        contentType: String,
        tmdbId: String,
        excludeId: Int,
    ): List<XtreamStream> =
        forProfile(
            withContext(Dispatchers.IO) {
                when (contentType) {
                    ContentType.MOVIES -> {
                        streamDao.getByTmdbId(providerId, XtreamStreamEntity.TYPE_VOD, tmdbId, excludeId).map { mapStreamEntityToModel(it) }
                    }

                    ContentType.TV_SHOWS -> {
                        seriesDao.getByTmdbId(providerId, tmdbId, excludeId).map { mapSeriesEntityToStream(it) }
                    }

                    else -> {
                        emptyList()
                    }
                }
            },
        )

    /** How many matches for the FTS expression [ftsQuery] are hidden because their category is excluded. */
    suspend fun countExcludedRows(
        contentType: String,
        ftsQuery: String,
    ): Int =
        withContext(Dispatchers.IO) {
            when (contentType) {
                ContentType.LIVE_TV -> streamDao.countExcludedByFts(providerId, XtreamStreamEntity.TYPE_LIVE, ftsQuery)
                ContentType.MOVIES -> streamDao.countExcludedByFts(providerId, XtreamStreamEntity.TYPE_VOD, ftsQuery)
                ContentType.TV_SHOWS -> seriesDao.countExcludedByFts(providerId, ftsQuery)
                else -> 0
            }
        }

    /** The stored titles of a category, or null when it has none. Blocking: no network call. */
    fun cachedRows(
        categoryId: String,
        contentType: String,
    ): List<XtreamStream>? {
        val rows =
            when (contentType) {
                ContentType.MOVIES -> streamsInCategory(XtreamStreamEntity.TYPE_VOD, categoryId)
                ContentType.TV_SHOWS -> seriesInCategory(categoryId)
                else -> streamsInCategory(XtreamStreamEntity.TYPE_LIVE, categoryId)
            }
        return if (rows.isEmpty()) null else forProfile(rows)
    }

    // The MediaProvider calls.

    /** The shown categories of [contentType]. */
    suspend fun getCategories(contentType: String): List<MediaCategory> =
        withContext(Dispatchers.IO) { categories(categoryTypeOf(contentType)).map { it.toDomain() } }

    /** The titles of a category, for the profile in use. */
    suspend fun getItems(
        categoryId: String,
        contentType: String,
    ): List<MediaItem> =
        withContext(Dispatchers.IO) {
            cachedRows(categoryId, contentType).orEmpty().map { it.toDomain(mediaTypeOf(contentType)) }
        }

    /** Every shown title of [contentType], for the profile in use. */
    suspend fun getAllItems(contentType: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val rows =
                when (contentType) {
                    ContentType.MOVIES -> streams(XtreamStreamEntity.TYPE_VOD)
                    ContentType.TV_SHOWS -> seriesDao.getAllSeries(providerId).map { mapSeriesEntityToStream(it) }
                    else -> streams(XtreamStreamEntity.TYPE_LIVE)
                }
            forProfile(rows).map { it.toDomain(mediaTypeOf(contentType)) }
        }

    /** See `MediaProvider.getItemsIfCached`. */
    fun getItemsIfCached(
        categoryId: String,
        contentType: String,
    ): List<MediaItem>? = cachedRows(categoryId, contentType)?.map { it.toDomain(mediaTypeOf(contentType)) }

    /**
     * See `MediaProvider.search`: null when nothing searchable remains of [query]. A number is also
     * a TMDB id: its titles lead, then the name matches ("1917" stays findable).
     */
    suspend fun search(
        query: String,
        contentType: String,
        includeExcluded: Boolean,
    ): Result<List<MediaItem>>? {
        val ftsQuery = buildFtsQuery(query) ?: return null
        val mediaType = mediaTypeOf(contentType)
        return try {
            val tmdbId = query.trim().takeIf { it.all(Char::isDigit) }.normalizeTmdbId()
            val byTmdbId = tmdbId?.let { rowsWithTmdbId(contentType, it, excludeId = NO_ITEM_ID) }.orEmpty()
            val results = (byTmdbId + searchRows(contentType, ftsQuery, includeExcluded)).map { it.toDomain(mediaType) }
            Result.success(results.distinctBy { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** See `MediaProvider.getAlternateStreams`. */
    suspend fun getAlternateStreams(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): List<MediaItem> {
        if (tmdbId.isNullOrBlank()) return emptyList()
        if (contentType != ContentType.MOVIES && contentType != ContentType.TV_SHOWS) return emptyList()
        // Blank: another source's copies, where the same id is another entry, so none is left out.
        val excludeId = if (itemId.isBlank()) NO_ITEM_ID else itemId.toIntOrNull() ?: return emptyList()

        return try {
            rowsWithTmdbId(contentType, tmdbId, excludeId).map { it.toDomain(mediaTypeOf(contentType)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Alternate streams for $contentType tmdb $tmdbId: ${e.message}")
            emptyList()
        }
    }

    /** See `MediaProvider.countExcludedSearchMatches`. */
    suspend fun countExcludedSearchMatches(
        query: String,
        contentType: String,
    ): Int {
        val ftsQuery = buildFtsQuery(query) ?: return 0
        return try {
            countExcludedRows(contentType, ftsQuery)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            0
        }
    }

    /** See `MediaProvider.getCatalogueTmdbId`. */
    suspend fun getCatalogueTmdbId(
        itemId: String,
        contentType: String,
    ): String? {
        val id = itemId.toIntOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            when (contentType) {
                ContentType.TV_SHOWS -> seriesDao.getSeriesById(providerId, id)?.tmdbId
                ContentType.MOVIES -> streamDao.getStreamById(providerId, id)?.tmdbId
                else -> null
            }
        }?.takeIf { it.isNotBlank() }
    }

    /**
     * Episode count per series id, from the stored episode lists only (one grouped query). The
     * denominator of the series-row watch bar; a series never opened has no entry.
     */
    suspend fun getEpisodeCountsBySeries(): Map<String, Int> =
        withContext(Dispatchers.IO) {
            episodeDao
                .countEpisodesBySeries(providerId)
                .mapKeys { (seriesId, _) -> seriesId.toString() }
        }

    private companion object {
        const val TAG = "LocalCatalogue"

        // No stream or series has it: an exclusion that leaves every entry in.
        const val NO_ITEM_ID = -1
    }
}

/** The [MediaType] of the titles of [contentType]; a live channel for an unknown one. */
internal fun mediaTypeOf(contentType: String): MediaType =
    when (contentType) {
        ContentType.LIVE_TV -> MediaType.LIVE_CHANNEL
        ContentType.MOVIES -> MediaType.MOVIE
        ContentType.TV_SHOWS -> MediaType.SERIES
        else -> MediaType.LIVE_CHANNEL
    }

/** The stored category type of [contentType]; live for an unknown one. */
private fun categoryTypeOf(contentType: String): String =
    when (contentType) {
        ContentType.MOVIES -> XtreamCategoryEntity.TYPE_VOD
        ContentType.TV_SHOWS -> XtreamCategoryEntity.TYPE_SERIES
        else -> XtreamCategoryEntity.TYPE_LIVE
    }

/** A stored film or channel row as the model the lists use; the TMDB poster wins over the source's icon. */
internal fun mapStreamEntityToModel(it: XtreamStreamEntity): XtreamStream {
    val tmdbPoster = TmdbApiService.posterUrl(it.posterPath)
    return XtreamStream(
        num = it.num,
        name = it.name,
        streamType = it.streamType,
        streamId = it.streamId,
        streamIcon = tmdbPoster ?: it.streamIcon,
        epgChannelId = it.epgChannelId,
        added = it.added,
        categoryId = it.categoryId,
        customSid = it.customSid,
        tvArchive = it.tvArchive,
        directSource = it.directSource,
        tvArchiveDuration = it.tvArchiveDuration,
        description = it.description.toJsonPrimitive(),
        cast = it.cast,
        director = it.director,
        genre = it.genre,
        releaseDate = it.releaseDate,
        rating = it.rating.toJsonPrimitive(),
        duration = it.duration.toJsonPrimitive(),
        youtubeTrailer = it.youtubeTrailer,
        tmdb = it.tmdbId.toJsonPrimitive(),
    )
}

/** A stored series row as the model the lists use; the TMDB poster wins over the source's cover. */
internal fun mapSeriesEntityToStream(it: XtreamSeriesEntity): XtreamStream {
    val tmdbPoster = TmdbApiService.posterUrl(it.posterPath)
    return XtreamStream(
        num = it.num ?: 0,
        name = it.name,
        streamType = "series",
        streamId = it.seriesId,
        streamIcon = tmdbPoster ?: it.cover,
        epgChannelId = null,
        added = it.releaseDate,
        categoryId = it.categoryId,
        customSid = null,
        tvArchive = 0,
        directSource = null,
        tvArchiveDuration = 0,
        description = it.plot.toJsonPrimitive(),
        cast = it.cast,
        director = it.director,
        genre = it.genre,
        releaseDate = it.releaseDate,
        rating = it.rating.toJsonPrimitive(),
        duration = it.episodeRunTime.toJsonPrimitive(),
        youtubeTrailer = it.youtubeTrailer,
        tmdb = it.tmdbId.toJsonPrimitive(),
    )
}

/**
 * Builds the FTS MATCH expression for [query], or null when nothing searchable remains. A word
 * matches as a prefix ("har pot" finds Harry Potter); words in double or single quotes match whole
 * and in that order ("\"la\" land" or "'la' land" doesn't find TV LAND, which "la" would as a
 * prefix of "land"). A single quote inside a word is an apostrophe ("don't", "ocean's").
 */
internal fun buildFtsQuery(query: String): String? {
    // Sanitize input to prevent SQLite FTS syntax errors (like **) that trigger fallback hangs
    fun clean(word: String) = word.replace(FTS_SPECIAL, "")
    val terms =
        QUERY_TERM.findAll(query.trim()).mapNotNull { term ->
            val quoted = term.groups[1]?.value ?: term.groups[2]?.value
            if (quoted != null) {
                quoted
                    .split(WHITESPACE)
                    .map(::clean)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { null }
                    ?.let { "\"$it\"" }
            } else {
                term.value
                    .takeUnless { it.startsWith("-") }
                    ?.let(::clean)
                    ?.ifBlank { null }
                    ?.let { "$it*" }
            }
        }
    return terms.joinToString(" ").ifBlank { null }
}

/**
 * The older FTS expression of the Xtream content manager's `forSearch` path: every word as a
 * prefix, quotes dropped. Empty when nothing searchable remains.
 */
internal fun formatFtsQuery(query: String): String {
    val words =
        query
            .trim()
            .split(WHITESPACE)
            .filter { it.isNotBlank() && !it.startsWith("-") }
    // Sanitize input to prevent SQLite FTS syntax errors (like **) that trigger fallback hangs
    return words
        .map { it.replace(FTS_SPECIAL, "") }
        .filter { it.isNotBlank() }
        .joinToString(" ") { "$it*" }
}

// Built once: the FTS expressions are built on each search query.
// A group in double quotes ("la la"), one in single quotes that open and close at a word's edge
// ('la la', not the apostrophes of "don't"), or a word; an unclosed quote reads as words.
private val QUERY_TERM = Regex(""""([^"]*)"|(?<!\S)'([^']*)'(?!\S)|[^\s"]+""")
private val WHITESPACE = Regex("\\s+")
private val FTS_SPECIAL = Regex("""[*"'()^]""")
