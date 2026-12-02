package org.njarasoa.fijerena.core.network.xtream.manager
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.Result
import org.njarasoa.fijerena.core.network.asString
import org.njarasoa.fijerena.core.network.normalizeTmdbId
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.queue.RefreshPriority
import org.njarasoa.fijerena.core.network.queue.RefreshQueue
import org.njarasoa.fijerena.core.network.queue.RefreshTask
import org.njarasoa.fijerena.core.network.resultOf
import org.njarasoa.fijerena.core.network.suspendResultOf
import org.njarasoa.fijerena.core.network.toJsonPrimitive
import org.njarasoa.fijerena.core.network.xtream.CatalogPart
import org.njarasoa.fijerena.core.network.xtream.CatalogSyncProgress
import org.njarasoa.fijerena.core.network.xtream.NEW_EPISODE_TTL_MS
import org.njarasoa.fijerena.core.network.xtream.NewEpisodeCheck
import org.njarasoa.fijerena.core.network.xtream.NewEpisodeCompare
import org.njarasoa.fijerena.core.network.xtream.ProgressThrottle
import org.njarasoa.fijerena.core.network.xtream.SyncDelta
import org.njarasoa.fijerena.core.network.xtream.db.*
import org.njarasoa.fijerena.core.network.xtream.followedShowIds
import org.njarasoa.fijerena.core.player.api.XtreamResponse
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.MediaMetadata
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.model.*

/**
 * A series' backdrops as the comma-separated column stores them. Some panels send `[null]`;
 * joined as they are, that stored the text "null" as a backdrop URL.
 */
internal fun List<String?>.backdropText(): String? = filterNot { it.isNullOrBlank() }.joinToString(",").ifEmpty { null }

/**
 * Data-hygiene guard: panels often copy the *series* `tmdb_id` into every episode's info block, and
 * a `tmdbId` that repeats across episodes of one series is a series value, not an episode identity.
 * Dedup does not read this column: it works across `xtream_series` rows (see
 * [org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeDao.getSiblingCompletedEpisodeIds]).
 * [episodes] must be one series' episodes, as at [XtreamContentManager.getSeriesInfo]'s call site.
 */
internal fun guardSeriesLevelEpisodeTmdbIds(episodes: List<XtreamEpisodeEntity>): List<XtreamEpisodeEntity> {
    val tmdbIdCounts = episodes.mapNotNull { it.tmdbId }.groupingBy { it }.eachCount()
    return episodes.map { ep ->
        if (ep.tmdbId != null && (tmdbIdCounts[ep.tmdbId] ?: 0) > 1) ep.copy(tmdbId = null) else ep
    }
}

class XtreamContentManager(
    private val sessionManager: XtreamSessionManager,
    private val database: XtreamDatabase,
    private val sharedPreferences: SharedPreferences,
    private val providerSettings: ProviderSettings,
    private val metricsManager: XtreamMetricsManager,
    private val providerId: Long,
    // Read afresh by every sync and load: filters are per profile and the profile can change
    // under a live instance. See the profile scoped settings plan.
    private val categoryFilters: () -> CategoryFilters = { providerSettings.categoryFilters },
) {
    private val categoryDao = database.categoryDao()
    private val streamDao = database.streamDao()
    private val seriesDao = database.seriesDao()
    private val episodeDao = database.episodeDao()
    private val newEpisodeDao = database.newEpisodeDao()

    // As MediaRepository's writeScope/commitAsync: commit() on a background thread leaves nothing
    // in QueuedWork, unlike apply(). These stamps are written on the same cold-entry path as
    // Media3's startForegroundService() dispatches.
    private val writeScope = AppScopes.create("XtreamContentManager.write", Dispatchers.IO.limitedParallelism(1))

    private fun commitAsync(action: SharedPreferences.Editor.() -> Unit) {
        writeScope.launch { sharedPreferences.edit(commit = true, action = action) }
    }

    // The row-level delta of each sync task, so syncAll() can report one total. Diagnostic only:
    // a sync outside syncAll() (a cache-miss refresh) adds to the same counter, so an overlapping
    // reading can include a few rows that are not syncAll()'s.
    private val pendingDelta =
        java.util.concurrent.atomic
            .AtomicReference(SyncDelta())

    private fun addDelta(delta: SyncDelta) {
        pendingDelta.updateAndGet { it + delta }
    }

    /** The combined delta from every sync task completed since the last call, then resets it. */
    fun consumeSyncDelta(): SyncDelta = pendingDelta.getAndSet(SyncDelta())

    companion object {
        private const val TAG = "XtreamContentManager"
        private const val KEY_CATEGORIES_TIMESTAMP = "categories_ts"
        private const val KEY_VOD_CATEGORIES_TIMESTAMP = "vod_categories_ts"
        private const val KEY_SERIES_CATEGORIES_TIMESTAMP = "series_categories_ts"
        private const val KEY_STREAMS_TIMESTAMP_PREFIX = "streams_ts_"

        // Matches the scheduled sync cadence in ProviderSyncManager, so a screen opened between
        // scheduled runs still tops the catalogue up rather than sitting on day-old data.
        private const val CACHE_EXPIRATION_MS = 4 * 3600 * 1000L

        // Episode synopses rarely change: a long life makes refetches rare, and a correction
        // upstream still lands in the end.
        private const val OVERVIEW_CACHE_TTL_MS = 30L * 24 * 3600 * 1000

        // SQLite caps bound variables per statement (999 on older Android): DELETE ... IN (...)
        // batches stay under it, so deletes on very large catalogues do not fail.
        private const val SQLITE_DELETE_BATCH_SIZE = 900

        // A partial sync (a dropped connection, a server hiccup) can return a few items instead
        // of none, which the seenIds.isEmpty() check misses. Below this floor a response is too
        // small to trust as a real shrink, and the delete phase stops.
        private const val MIN_EXISTING_COUNT_FOR_PURGE_GUARD = 50
        private const val MIN_SYNC_SURVIVAL_RATIO = 0.2

        private const val SECONDS_PER_MINUTE = 60L
    }

    /**
     * True when [seenCount] of [existingCount] known items is too few to trust for deletion: likely
     * a partial sync, not a real shrink.
     */
    private fun isSuspiciousPartialSync(
        seenCount: Int,
        existingCount: Int,
    ): Boolean =
        existingCount > MIN_EXISTING_COUNT_FOR_PURGE_GUARD &&
            seenCount < existingCount * MIN_SYNC_SURVIVAL_RATIO

    suspend fun getCategories(): Result<List<XtreamCategory>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                val dbEntities = categoryDao.getCategories(providerId, XtreamCategoryEntity.TYPE_LIVE)
                if (dbEntities.isNotEmpty()) {
                    if (!isCacheFresh(KEY_CATEGORIES_TIMESTAMP)) {
                        syncCategories(XtreamCategoryEntity.TYPE_LIVE)
                    }
                    return@suspendResultOf dbEntities.map { XtreamCategory(it.categoryId, it.categoryName, it.parentId) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val filters = categoryFilters()
                val categories = service.getCategories()
                categoryDao.insertAll(
                    categories.map {
                        XtreamCategoryEntity(
                            it.categoryId,
                            providerId,
                            it.categoryName,
                            it.parentId,
                            XtreamCategoryEntity.TYPE_LIVE,
                            excluded = !filters.shouldShowCategory(it.categoryName),
                        )
                    },
                )
                categories.filter { filters.shouldShowCategory(it.categoryName) }
            }
        }

    suspend fun getVodCategories(): Result<List<XtreamCategory>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                val dbEntities = categoryDao.getCategories(providerId, XtreamCategoryEntity.TYPE_VOD)
                if (dbEntities.isNotEmpty()) {
                    if (!isCacheFresh(KEY_VOD_CATEGORIES_TIMESTAMP)) {
                        syncCategories(XtreamCategoryEntity.TYPE_VOD)
                    }
                    return@suspendResultOf dbEntities.map { XtreamCategory(it.categoryId, it.categoryName, it.parentId) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val filters = categoryFilters()
                val categories = service.getVodCategories()
                categoryDao.insertAll(
                    categories.map {
                        XtreamCategoryEntity(
                            it.categoryId,
                            providerId,
                            it.categoryName,
                            it.parentId,
                            XtreamCategoryEntity.TYPE_VOD,
                            excluded = !filters.shouldShowCategory(it.categoryName, films = true),
                        )
                    },
                )
                // Read back: a hidden category with an item a Parental controls exception allows shows too.
                val shown = categoryDao.getCategories(providerId, XtreamCategoryEntity.TYPE_VOD).mapTo(HashSet()) { it.categoryId }
                categories.filter { it.categoryId in shown }
            }
        }

    suspend fun getSeriesCategories(): Result<List<XtreamCategory>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                val dbEntities = categoryDao.getCategories(providerId, XtreamCategoryEntity.TYPE_SERIES)
                if (dbEntities.isNotEmpty()) {
                    if (!isCacheFresh(KEY_SERIES_CATEGORIES_TIMESTAMP)) {
                        syncCategories(XtreamCategoryEntity.TYPE_SERIES)
                    }
                    return@suspendResultOf dbEntities.map { XtreamCategory(it.categoryId, it.categoryName, it.parentId) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val filters = categoryFilters()
                val categories = service.getSeriesCategories()
                categoryDao.insertAll(
                    categories.map {
                        XtreamCategoryEntity(
                            it.categoryId,
                            providerId,
                            it.categoryName,
                            it.parentId,
                            XtreamCategoryEntity.TYPE_SERIES,
                            excluded = !filters.shouldShowCategory(it.categoryName),
                        )
                    },
                )
                // Read back: a hidden category with an item a Parental controls exception allows shows too.
                val shown = categoryDao.getCategories(providerId, XtreamCategoryEntity.TYPE_SERIES).mapTo(HashSet()) { it.categoryId }
                categories.filter { it.categoryId in shown }
            }
        }

    suspend fun getAllStreams(type: String): Result<List<XtreamStream>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                val dbEntities = streamDao.getAllStreams(providerId, type)
                if (dbEntities.isNotEmpty()) {
                    val key = KEY_STREAMS_TIMESTAMP_PREFIX + type
                    if (!isCacheFresh(key)) {
                        syncStreams(type)
                    }
                    return@suspendResultOf dbEntities.map { mapStreamEntityToModel(it) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val streamsRaw =
                    when (type) {
                        XtreamStreamEntity.TYPE_LIVE -> service.getStreams()
                        XtreamStreamEntity.TYPE_VOD -> service.getVodStreams()
                        else -> emptyList()
                    }

                val filters = categoryFilters()
                val categories =
                    if (filters.filtersNothing) {
                        emptyList()
                    } else {
                        when (type) {
                            XtreamStreamEntity.TYPE_LIVE -> service.getCategories()
                            XtreamStreamEntity.TYPE_VOD -> service.getVodCategories()
                            else -> emptyList()
                        }
                    }
                val excludedCategoryIds: Set<String> =
                    categories
                        .filterNot {
                            filters.shouldShowCategory(it.categoryName, films = type == XtreamStreamEntity.TYPE_VOD)
                        }.map { it.categoryId }
                        .toSet()
                // A Parental controls exception shows a film of a hidden category, as the recompute does.
                val child = filters.child
                val exceptionCategoryIds: Set<String> =
                    if (child == null || type != XtreamStreamEntity.TYPE_VOD) {
                        emptySet()
                    } else {
                        categories
                            .filter { XtreamCategoryExclusionSync.exceptionsReach(filters, child, it.categoryName, films = true) }
                            .map { it.categoryId }
                            .toSet()
                    }
                val allowed = { stream: XtreamStream ->
                    stream.categoryId in exceptionCategoryIds && child?.allowsTitle(stream.name) == true
                }

                streamDao.insertAll(
                    streamsRaw.map {
                        XtreamStreamEntity(
                            streamId = it.streamId,
                            providerId = providerId,
                            type = type,
                            num = it.num,
                            name = it.name,
                            streamType = it.streamType,
                            streamIcon = it.streamIcon,
                            epgChannelId = it.epgChannelId,
                            added = it.added,
                            categoryId = it.categoryId,
                            customSid = it.customSid,
                            tvArchive = it.tvArchive,
                            directSource = it.directSource,
                            tvArchiveDuration = it.tvArchiveDuration,
                            description = it.description.asString(),
                            cast = it.cast,
                            director = it.director,
                            genre = it.genre,
                            releaseDate = it.releaseDate,
                            rating = it.rating.asString(),
                            duration = it.duration.asString(),
                            youtubeTrailer = it.youtubeTrailer,
                            allowed = allowed(it),
                        )
                    },
                )

                streamsRaw.filter { it.categoryId !in excludedCategoryIds || allowed(it) }
            }
        }

    suspend fun getStreams(
        categoryId: String,
        forSearch: Boolean = false,
    ): Result<List<XtreamStream>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                if (forSearch) {
                    val ftsQuery = formatFtsQuery(categoryId)
                    return@suspendResultOf if (ftsQuery.isEmpty()) {
                        emptyList()
                    } else {
                        streamDao
                            .searchByFts(providerId, XtreamStreamEntity.TYPE_LIVE, ftsQuery, false)
                            .map { mapStreamEntityToModel(it) }
                    }
                }

                val dbEntities = streamDao.getStreamsByCategory(providerId, XtreamStreamEntity.TYPE_LIVE, categoryId)

                if (dbEntities.isNotEmpty()) {
                    val key = KEY_STREAMS_TIMESTAMP_PREFIX + XtreamStreamEntity.TYPE_LIVE
                    if (!isCacheFresh(key)) {
                        syncStreams(XtreamStreamEntity.TYPE_LIVE)
                    }
                    return@suspendResultOf dbEntities.map { mapStreamEntityToModel(it) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val streams = service.getStreams(categoryId)

                streamDao.insertAll(
                    streams.map {
                        XtreamStreamEntity(
                            streamId = it.streamId,
                            providerId = providerId,
                            type = XtreamStreamEntity.TYPE_LIVE,
                            num = it.num,
                            name = it.name,
                            streamType = it.streamType,
                            streamIcon = it.streamIcon,
                            epgChannelId = it.epgChannelId,
                            added = it.added,
                            categoryId = it.categoryId,
                            customSid = it.customSid,
                            tvArchive = it.tvArchive,
                            directSource = it.directSource,
                            tvArchiveDuration = it.tvArchiveDuration,
                            description = it.description.asString(),
                            cast = it.cast,
                            director = it.director,
                            genre = it.genre,
                            releaseDate = it.releaseDate,
                            rating = it.rating.asString(),
                            duration = it.duration.asString(),
                            youtubeTrailer = it.youtubeTrailer,
                        )
                    },
                )

                streams
            }
        }

    suspend fun getVodStreams(
        categoryId: String,
        forSearch: Boolean = false,
    ): Result<List<XtreamStream>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                if (forSearch) {
                    val ftsQuery = formatFtsQuery(categoryId)
                    return@suspendResultOf if (ftsQuery.isEmpty()) {
                        emptyList()
                    } else {
                        streamDao
                            .searchByFts(providerId, XtreamStreamEntity.TYPE_VOD, ftsQuery, false)
                            .map { mapStreamEntityToModel(it) }
                    }
                }

                val dbEntities = streamDao.getStreamsByCategory(providerId, XtreamStreamEntity.TYPE_VOD, categoryId)

                if (dbEntities.isNotEmpty()) {
                    val key = KEY_STREAMS_TIMESTAMP_PREFIX + XtreamStreamEntity.TYPE_VOD
                    if (!isCacheFresh(key)) {
                        syncStreams(XtreamStreamEntity.TYPE_VOD)
                    }
                    return@suspendResultOf dbEntities.map { mapStreamEntityToModel(it) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val streams = service.getVodStreams(categoryId)

                streamDao.insertAll(
                    streams.map {
                        XtreamStreamEntity(
                            streamId = it.streamId,
                            providerId = providerId,
                            type = XtreamStreamEntity.TYPE_VOD,
                            num = it.num,
                            name = it.name,
                            streamType = it.streamType,
                            streamIcon = it.streamIcon,
                            epgChannelId = it.epgChannelId,
                            added = it.added,
                            categoryId = it.categoryId,
                            customSid = it.customSid,
                            tvArchive = it.tvArchive,
                            directSource = it.directSource,
                            tvArchiveDuration = it.tvArchiveDuration,
                            description = it.description.asString(),
                            cast = it.cast,
                            director = it.director,
                            genre = it.genre,
                            releaseDate = it.releaseDate,
                            rating = it.rating.asString(),
                            duration = it.duration.asString(),
                            youtubeTrailer = it.youtubeTrailer,
                            tmdbId = it.tmdb.asString().normalizeTmdbId(),
                        )
                    },
                )

                streams
            }
        }

    suspend fun getSeries(
        categoryId: String,
        forSearch: Boolean = false,
    ): Result<List<XtreamStream>> =
        withContext(Dispatchers.IO) {
            suspendResultOf {
                if (forSearch) {
                    val ftsQuery = formatFtsQuery(categoryId)
                    return@suspendResultOf if (ftsQuery.isEmpty()) {
                        emptyList()
                    } else {
                        seriesDao.searchByFts(providerId, ftsQuery, false).map { mapSeriesEntityToStream(it) }
                    }
                }

                val dbEntities = seriesDao.getSeriesByCategory(providerId, categoryId)

                if (dbEntities.isNotEmpty()) {
                    val key = KEY_STREAMS_TIMESTAMP_PREFIX + "SERIES"
                    if (!isCacheFresh(key)) {
                        syncSeries()
                    }
                    return@suspendResultOf dbEntities.map { mapSeriesEntityToStream(it) }
                }

                val service = sessionManager.apiService ?: throw Exception("Not authenticated. Please login first.")
                val seriesList = service.getSeries(categoryId)

                seriesDao.insertAll(
                    seriesList.map {
                        XtreamSeriesEntity(
                            seriesId = it.seriesId,
                            providerId = providerId,
                            num = it.num,
                            name = it.name,
                            cover = it.cover,
                            plot = it.plot.asString(),
                            cast = it.cast,
                            director = it.director,
                            genre = it.genre,
                            releaseDate = it.releaseDate,
                            lastModified = it.lastModified,
                            rating = it.rating.asString(),
                            rating5based = it.rating5based,
                            youtubeTrailer = it.youtubeTrailer,
                            episodeRunTime = it.episodeRunTime.asString(),
                            categoryId = it.categoryId,
                            tmdbId = it.tmdb.asString().normalizeTmdbId(),
                        )
                    },
                )

                seriesList.map { series ->
                    XtreamStream(
                        num = series.num ?: 0,
                        name = series.name,
                        streamType = "series",
                        streamId = series.seriesId,
                        streamIcon = series.cover,
                        epgChannelId = null,
                        added = series.releaseDate,
                        categoryId = series.categoryId,
                        customSid = null,
                        tvArchive = 0,
                        directSource = null,
                        tvArchiveDuration = 0,
                    )
                }
            }
        }

    suspend fun syncCategories(type: String): Deferred<Unit> {
        val task =
            object : RefreshTask {
                override val id = "xtream_categories_${providerId}_$type"
                override val priority = RefreshPriority.HIGH

                override suspend fun execute() {
                    val service = sessionManager.apiService ?: return
                    val filters = categoryFilters()
                    try {
                        val categories =
                            when (type) {
                                XtreamCategoryEntity.TYPE_LIVE -> service.getCategories()
                                XtreamCategoryEntity.TYPE_VOD -> service.getVodCategories()
                                XtreamCategoryEntity.TYPE_SERIES -> service.getSeriesCategories()
                                else -> emptyList()
                            }

                        val entities =
                            categories.map {
                                XtreamCategoryEntity(
                                    categoryId = it.categoryId,
                                    providerId = providerId,
                                    categoryName = it.categoryName,
                                    parentId = it.parentId,
                                    type = type,
                                    contentHash =
                                        XtreamCategoryEntity.computeHash(
                                            it.categoryId,
                                            providerId,
                                            it.categoryName,
                                            it.parentId,
                                            type,
                                        ),
                                    excluded = !filters.shouldShowCategory(it.categoryName, films = type == XtreamCategoryEntity.TYPE_VOD),
                                )
                            }

                        val currentHashes = categoryDao.getCategoryHashes(providerId, type)
                        val seenIds = entities.map { it.categoryId }.toSet()

                        if (seenIds.isEmpty() && currentHashes.isNotEmpty()) {
                            android.util.Log.w(
                                TAG,
                                "syncCategories($type): server returned 0 categories but ${currentHashes.size} exist locally — treating as a failed sync, not deleting",
                            )
                            return
                        }
                        if (isSuspiciousPartialSync(seenIds.size, currentHashes.size)) {
                            android.util.Log.w(
                                TAG,
                                "syncCategories($type): server returned only ${seenIds.size} of ${currentHashes.size} known categories — treating as a partial/glitched sync, not deleting",
                            )
                            return
                        }

                        val toDeleteIds = currentHashes.keys.filter { it !in seenIds }
                        var inserted = 0
                        var updated = 0
                        val toInsert =
                            entities.filter { newEntity ->
                                val oldHash = currentHashes[newEntity.categoryId]
                                val changed = oldHash == null || oldHash != newEntity.contentHash
                                if (changed) {
                                    if (oldHash == null) inserted++ else updated++
                                }
                                changed
                            }

                        if (toDeleteIds.isNotEmpty()) {
                            toDeleteIds.toList().chunked(SQLITE_DELETE_BATCH_SIZE).forEach { chunk ->
                                categoryDao.deleteByIds(providerId, type, chunk)
                            }
                        }
                        if (toInsert.isNotEmpty()) {
                            categoryDao.insertAll(toInsert)
                        }
                        addDelta(SyncDelta(inserted = inserted, updated = updated, deleted = toDeleteIds.size))

                        val key =
                            when (type) {
                                XtreamCategoryEntity.TYPE_LIVE -> KEY_CATEGORIES_TIMESTAMP
                                XtreamCategoryEntity.TYPE_VOD -> KEY_VOD_CATEGORIES_TIMESTAMP
                                XtreamCategoryEntity.TYPE_SERIES -> KEY_SERIES_CATEGORIES_TIMESTAMP
                                else -> ""
                            }
                        if (key.isNotEmpty()) {
                            commitAsync { putLong(key, System.currentTimeMillis()) }
                        }
                    } catch (e: CancellationException) {
                        // Not a sync failure: RefreshQueue must see the cancellation, not a task that
                        // looks successful.
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("XtreamContentManager", "Error syncing data", e)
                        // Fails this task's deferred, so syncAll() reports the run as failed and the
                        // freshness stamp above stays unwritten (R-08).
                        throw e
                    }
                }
            }
        return RefreshQueue.submit(task)
    }

    suspend fun syncStreams(type: String): Deferred<Unit> {
        val task =
            object : RefreshTask {
                override val id = "xtream_streams_${providerId}_$type"
                override val priority = if (type == XtreamStreamEntity.TYPE_LIVE) RefreshPriority.HIGH else RefreshPriority.LOW

                override suspend fun execute() {
                    val service = sessionManager.apiService ?: return
                    val part = if (type == XtreamStreamEntity.TYPE_LIVE) CatalogPart.CHANNELS else CatalogPart.FILMS
                    val progressThrottle = ProgressThrottle()
                    try {
                        coroutineScope {
                            val batch = mutableListOf<XtreamStreamEntity>()
                            val BATCH_SIZE = 2000

                            val currentState = streamDao.getStreamSyncState(providerId, type).associateBy { it.streamId }
                            val seenIds = mutableSetOf<Int>()
                            val movedNums = mutableMapOf<Int, Int>()
                            var inserted = 0
                            var updated = 0

                            val onStreamItem: suspend (XtreamStream) -> Unit = { it ->
                                val tmdbId = it.tmdb.asString().normalizeTmdbId()
                                val contentHash =
                                    XtreamStreamEntity.computeHash(
                                        streamId = it.streamId,
                                        providerId = providerId,
                                        type = type,
                                        name = it.name,
                                        streamType = it.streamType,
                                        streamIcon = it.streamIcon,
                                        epgChannelId = it.epgChannelId,
                                        added = it.added,
                                        categoryId = it.categoryId,
                                        customSid = it.customSid,
                                        tvArchive = it.tvArchive,
                                        directSource = it.directSource,
                                        tvArchiveDuration = it.tvArchiveDuration,
                                        description = it.description.asString(),
                                        cast = it.cast,
                                        director = it.director,
                                        genre = it.genre,
                                        releaseDate = it.releaseDate,
                                        rating = it.rating.asString(),
                                        duration = it.duration.asString(),
                                        youtubeTrailer = it.youtubeTrailer,
                                        tmdbId = tmdbId,
                                    )

                                seenIds.add(it.streamId)
                                if (progressThrottle.ready()) CatalogSyncProgress.report(providerId, part, seenIds.size)
                                val old = currentState[it.streamId]
                                val oldHash = old?.contentHash
                                if (old != null && oldHash == contentHash && old.num != it.num) {
                                    movedNums[it.streamId] = it.num
                                }
                                if (oldHash == null || oldHash != contentHash) {
                                    if (oldHash == null) inserted++ else updated++
                                    batch.add(
                                        XtreamStreamEntity(
                                            streamId = it.streamId,
                                            providerId = providerId,
                                            type = type,
                                            num = it.num,
                                            name = it.name,
                                            streamType = it.streamType,
                                            streamIcon = it.streamIcon,
                                            epgChannelId = it.epgChannelId,
                                            added = it.added,
                                            categoryId = it.categoryId,
                                            customSid = it.customSid,
                                            tvArchive = it.tvArchive,
                                            directSource = it.directSource,
                                            tvArchiveDuration = it.tvArchiveDuration,
                                            description = it.description.asString(),
                                            cast = it.cast,
                                            director = it.director,
                                            genre = it.genre,
                                            releaseDate = it.releaseDate,
                                            rating = it.rating.asString(),
                                            duration = it.duration.asString(),
                                            youtubeTrailer = it.youtubeTrailer,
                                            contentHash = contentHash,
                                            tmdbId = tmdbId,
                                        ),
                                    )
                                    if (batch.size >= BATCH_SIZE) {
                                        streamDao.insertKeepingDetailCache(providerId, type, batch)
                                        batch.clear()
                                    }
                                }
                            }

                            val live = type == XtreamStreamEntity.TYPE_LIVE
                            val read =
                                readListOrByCategory(
                                    action = if (live) "get_live_streams" else "get_vod_streams",
                                    readList = { categoryId, onItem ->
                                        if (live) {
                                            service.getStreamsStreaming(categoryId, onItem)
                                        } else {
                                            service.getVodStreamsStreaming(categoryId, onItem)
                                        }
                                    },
                                    categoryIds = {
                                        (if (live) service.getCategories() else service.getVodCategories()).map { it.categoryId }
                                    },
                                    isSeen = { it.streamId in seenIds },
                                    idOf = { it.streamId },
                                    categoryOf = { it.categoryId },
                                    onItem = onStreamItem,
                                )
                            if (read is ListRead.Partial) {
                                // Keep what was read, delete nothing, and fail as before the read by category.
                                if (batch.isNotEmpty()) streamDao.insertKeepingDetailCache(providerId, type, batch)
                                if (movedNums.isNotEmpty()) streamDao.updateNums(providerId, type, movedNums)
                                addDelta(SyncDelta(inserted = inserted, updated = updated))
                                throw read.failure
                            }

                            if (seenIds.isEmpty() && currentState.isNotEmpty()) {
                                android.util.Log.w(
                                    TAG,
                                    "syncStreams($type): server returned 0 streams but ${currentState.size} exist locally — treating as a failed sync, not deleting",
                                )
                                return@coroutineScope
                            }
                            if (isSuspiciousPartialSync(seenIds.size, currentState.size)) {
                                android.util.Log.w(
                                    TAG,
                                    "syncStreams($type): server returned only ${seenIds.size} of ${currentState.size} known streams — treating as a partial/glitched sync, not deleting",
                                )
                                return@coroutineScope
                            }

                            if (batch.isNotEmpty()) {
                                streamDao.insertKeepingDetailCache(providerId, type, batch)
                            }
                            if (movedNums.isNotEmpty()) {
                                streamDao.updateNums(providerId, type, movedNums)
                            }

                            // Cleanup deleted. After a read by category, only in the categories read: a
                            // category's list never has an item of no category (or of a category not listed).
                            val storedIds =
                                if (read is ListRead.ByCategory) {
                                    read.categoryIds.chunked(SQLITE_DELETE_BATCH_SIZE).flatMap {
                                        streamDao.getStreamIdsInCategories(providerId, type, it)
                                    }
                                } else {
                                    streamDao.getStreamIds(providerId, type)
                                }
                            val toDelete = storedIds.filter { it !in seenIds }
                            if (toDelete.isNotEmpty()) {
                                toDelete.chunked(SQLITE_DELETE_BATCH_SIZE).forEach { chunk ->
                                    streamDao.deleteByIds(providerId, type, chunk)
                                }
                            }
                            addDelta(SyncDelta(inserted = inserted, updated = updated, deleted = toDelete.size))

                            commitAsync { putLong(KEY_STREAMS_TIMESTAMP_PREFIX + type, System.currentTimeMillis()) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("XtreamContentManager", "Error syncing streams", e)
                        // See syncCategories: the failure must reach syncAll() (R-08).
                        throw e
                    } finally {
                        CatalogSyncProgress.done(providerId, part)
                    }
                }
            }
        return RefreshQueue.submit(task)
    }

    suspend fun syncSeries(): Deferred<Unit> {
        val task =
            object : RefreshTask {
                override val id = "xtream_series_$providerId"
                override val priority = RefreshPriority.LOW

                override suspend fun execute() {
                    val service = sessionManager.apiService ?: return
                    val progressThrottle = ProgressThrottle()
                    try {
                        coroutineScope {
                            val batch = mutableListOf<XtreamSeriesEntity>()
                            val BATCH_SIZE = 1000
                            val currentHashes = seriesDao.getSeriesHashes(providerId)
                            val seenIds = mutableSetOf<Int>()
                            var inserted = 0
                            var updated = 0

                            val onSeriesItem: suspend (XtreamSeries) -> Unit = { it ->
                                val tmdbId = it.tmdb.asString().normalizeTmdbId()
                                val contentHash =
                                    XtreamSeriesEntity.computeHash(
                                        seriesId = it.seriesId,
                                        providerId = providerId,
                                        name = it.name,
                                        cover = it.cover,
                                        plot = it.plot.asString(),
                                        cast = it.cast,
                                        director = it.director,
                                        genre = it.genre,
                                        releaseDate = it.releaseDate,
                                        lastModified = it.lastModified,
                                        rating = it.rating.asString(),
                                        rating5based = it.rating5based,
                                        youtubeTrailer = it.youtubeTrailer,
                                        episodeRunTime = it.episodeRunTime.asString(),
                                        categoryId = it.categoryId,
                                        backdropPath = it.backdropPath?.backdropText(),
                                        tmdbId = tmdbId,
                                    )
                                seenIds.add(it.seriesId)
                                if (progressThrottle.ready()) CatalogSyncProgress.report(providerId, CatalogPart.SHOWS, seenIds.size)
                                val oldHash = currentHashes[it.seriesId]
                                if (oldHash == null || oldHash != contentHash) {
                                    if (oldHash == null) inserted++ else updated++
                                    batch.add(
                                        XtreamSeriesEntity(
                                            seriesId = it.seriesId,
                                            providerId = providerId,
                                            num = it.num,
                                            name = it.name,
                                            cover = it.cover,
                                            plot = it.plot.asString(),
                                            cast = it.cast,
                                            director = it.director,
                                            genre = it.genre,
                                            releaseDate = it.releaseDate,
                                            lastModified = it.lastModified,
                                            rating = it.rating.asString(),
                                            rating5based = it.rating5based,
                                            youtubeTrailer = it.youtubeTrailer,
                                            episodeRunTime = it.episodeRunTime.asString(),
                                            categoryId = it.categoryId,
                                            backdropPath = it.backdropPath?.backdropText(),
                                            contentHash = contentHash,
                                            tmdbId = tmdbId,
                                        ),
                                    )
                                    if (batch.size >= BATCH_SIZE) {
                                        seriesDao.insertKeepingDetailCache(providerId, batch)
                                        batch.clear()
                                    }
                                }
                            }

                            val read =
                                readListOrByCategory(
                                    action = "get_series",
                                    readList = { categoryId, onItem -> service.getSeriesStreaming(categoryId, onItem) },
                                    categoryIds = { service.getSeriesCategories().map { it.categoryId } },
                                    isSeen = { it.seriesId in seenIds },
                                    idOf = { it.seriesId },
                                    categoryOf = { it.categoryId },
                                    onItem = onSeriesItem,
                                )
                            if (read is ListRead.Partial) {
                                // See syncStreams: keep what was read, delete nothing, fail as before.
                                if (batch.isNotEmpty()) seriesDao.insertKeepingDetailCache(providerId, batch)
                                addDelta(SyncDelta(inserted = inserted, updated = updated))
                                throw read.failure
                            }

                            if (seenIds.isEmpty() && currentHashes.isNotEmpty()) {
                                android.util.Log.w(
                                    TAG,
                                    "syncSeries(): server returned 0 series but ${currentHashes.size} exist locally — treating as a failed sync, not deleting",
                                )
                                return@coroutineScope
                            }
                            if (isSuspiciousPartialSync(seenIds.size, currentHashes.size)) {
                                android.util.Log.w(
                                    TAG,
                                    "syncSeries(): server returned only ${seenIds.size} of ${currentHashes.size} known series — treating as a partial/glitched sync, not deleting",
                                )
                                return@coroutineScope
                            }

                            if (batch.isNotEmpty()) {
                                seriesDao.insertKeepingDetailCache(providerId, batch)
                            }

                            // See syncStreams: after a read by category, only in the categories read.
                            val storedIds =
                                if (read is ListRead.ByCategory) {
                                    read.categoryIds.chunked(SQLITE_DELETE_BATCH_SIZE).flatMap {
                                        seriesDao.getSeriesIdsInCategories(providerId, it)
                                    }
                                } else {
                                    seriesDao.getSeriesIds(providerId)
                                }
                            val toDelete = storedIds.filter { it !in seenIds }
                            if (toDelete.isNotEmpty()) {
                                toDelete.chunked(SQLITE_DELETE_BATCH_SIZE).forEach { chunk ->
                                    seriesDao.deleteByIds(providerId, chunk)
                                }
                            }
                            addDelta(SyncDelta(inserted = inserted, updated = updated, deleted = toDelete.size))

                            commitAsync { putLong(KEY_STREAMS_TIMESTAMP_PREFIX + "SERIES", System.currentTimeMillis()) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("XtreamContentManager", "Error syncing series", e)
                        // See syncCategories: the failure must reach syncAll() (R-08).
                        throw e
                    } finally {
                        CatalogSyncProgress.done(providerId, CatalogPart.SHOWS)
                    }
                }
            }
        return RefreshQueue.submit(task)
    }

    /**
     * Fetches a series' episode list, persisting what came back. The classification of the answer
     * is the API layer's ([XtreamResponse]); this only adds the side effects, and only for a
     * response that actually carried something.
     */
    suspend fun getSeriesInfo(seriesId: Int): XtreamResponse<SeriesInfo> =
        withContext(Dispatchers.IO) {
            try {
                val service =
                    sessionManager.apiService
                        ?: return@withContext XtreamResponse.Failed(Exception("Not authenticated. Please login first."))

                val startTime = System.currentTimeMillis()
                val response = service.getSeriesInfo(seriesId)
                val fetchTime = System.currentTimeMillis() - startTime
                metricsManager.trackFetchTime("series_$seriesId", fetchTime)

                val seriesInfo = (response as? XtreamResponse.Ok)?.value ?: return@withContext response

                val info = seriesInfo.info
                if (info != null) {
                    seriesDao.getSeriesById(providerId, seriesId)?.let { existing ->
                        seriesDao.insertAll(
                            listOf(
                                existing.copy(
                                    plot = info.plot.asString(),
                                    cast = info.cast,
                                    director = info.director,
                                    genre = info.genre,
                                    releaseDate = info.releaseDate,
                                    rating = info.rating.asString(),
                                    rating5based = info.rating5based,
                                    youtubeTrailer = info.youtubeTrailer,
                                    episodeRunTime = info.episodeRunTime.asString(),
                                    backdropPath = info.backdropPath?.backdropText(),
                                ),
                            ),
                        )
                    }
                }

                val episodesToInsert = mutableListOf<XtreamEpisodeEntity>()
                seriesInfo.episodes.forEach { (seasonNum, episodes) ->
                    val sNum = seasonNum.toIntOrNull()
                    episodes.forEach { ep ->
                        episodesToInsert.add(
                            XtreamEpisodeEntity(
                                id = ep.id,
                                seriesId = seriesId,
                                providerId = providerId,
                                season = sNum ?: ep.season,
                                episodeNum = ep.episodeNum,
                                title = ep.title,
                                containerExtension = ep.containerExtension,
                                overview = ep.info?.overview.asString(),
                                plot = ep.info?.plot.asString(),
                                airDate = ep.info?.airDate,
                                duration = ep.info?.duration.asString(),
                                durationSecs = ep.info?.durationSecs,
                                bitrate = ep.info?.bitrate,
                                rating = ep.info?.rating.asString(),
                                movieImage = ep.info?.movieImage ?: ep.info?.coverBig,
                                tmdbId = ep.info?.tmdbId.normalizeTmdbId(),
                            ),
                        )
                    }
                }
                if (episodesToInsert.isNotEmpty()) {
                    storeEpisodes(seriesId, guardSeriesLevelEpisodeTmdbIds(episodesToInsert))
                    // Stamped only when episodes came back: an empty list already reads as no
                    // usable cache in buildCachedSeriesDetail.
                    seriesDao.updateEpisodesFetchedAt(providerId, seriesId, System.currentTimeMillis())
                }

                response
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XtreamResponse.Failed(e)
            }
        }

    /**
     * Stores a show's episode list. For a show that a profile follows, the compare step runs first
     * and in the same transaction: it needs the stored list from before this one replaces it (see
     * [NewEpisodeCompare]).
     */
    private fun storeEpisodes(
        seriesId: Int,
        episodes: List<XtreamEpisodeEntity>,
    ) {
        val now = System.currentTimeMillis()
        val followed = seriesId in followedShowIds(newEpisodeDao, providerId, now)
        database.runInTransaction(
            Runnable {
                val stored = episodeDao.getEpisodes(providerId, seriesId)
                if (followed) {
                    NewEpisodeCompare.record(newEpisodeDao, providerId, seriesId, stored, episodes, now)
                }
                episodeDao.insertAll(withStoredPlots(episodes, stored))
            },
        )
    }

    /**
     * The new episode check of this source, after a successful catalogue sync: prunes
     * `new_episode`, then fetches the lists of the followed shows that [NewEpisodeCheck.plan] picks.
     */
    suspend fun checkNewEpisodes() {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            newEpisodeDao.prune(providerId, now - NEW_EPISODE_TTL_MS)
            val states =
                followedShowIds(newEpisodeDao, providerId, now)
                    .toList()
                    .chunked(SQLITE_DELETE_BATCH_SIZE)
                    .flatMap { newEpisodeDao.getCheckStates(providerId, it) }
            NewEpisodeCheck.run(NewEpisodeCheck.plan(states, now), { getSeriesInfo(it) }) {
                seriesDao.updateEpisodesFetchedAt(providerId, it, System.currentTimeMillis())
            }
        }
    }

    /** Fetches a movie's details, persisting what came back. See [getSeriesInfo]. */
    suspend fun getVodInfo(vodId: Int): XtreamResponse<VodInfo> =
        withContext(Dispatchers.IO) {
            try {
                val service =
                    sessionManager.apiService
                        ?: return@withContext XtreamResponse.Failed(Exception("Not authenticated. Please login first."))
                val startTime = System.currentTimeMillis()
                val response = service.getVodInfo(vodId)
                val fetchTime = System.currentTimeMillis() - startTime
                metricsManager.trackFetchTime("vod_$vodId", fetchTime)

                val vodInfo = (response as? XtreamResponse.Ok)?.value ?: return@withContext response

                val info = vodInfo.info
                if (info != null) {
                    streamDao.updateVodMetadata(
                        providerId = providerId,
                        streamId = vodId,
                        type = XtreamStreamEntity.TYPE_VOD,
                        description = info.plot.asString(),
                        cast = info.cast,
                        director = info.director,
                        genre = info.genre,
                        releaseDate = info.releaseDate,
                        rating = info.rating.asString(),
                        duration = info.duration.asString(),
                        youtubeTrailer = info.youtubeTrailer,
                    )
                }

                response
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XtreamResponse.Failed(e)
            }
        }

    /** Cached movie row, including any persisted TMDB content rating — no network call. */
    suspend fun getCachedMovieDetail(vodId: Int): XtreamStreamEntity? =
        withContext(Dispatchers.IO) { streamDao.getStreamById(providerId, vodId) }

    /** Persists the TMDB/full-detail fields once a movie detail fetch has completed. */
    suspend fun saveMovieDetailCache(
        vodId: Int,
        contentRating: String?,
        tmdbId: String?,
        containerExtension: String?,
        fetchedAt: Long,
        posterPath: String? = null,
        facts: String? = null,
    ) = withContext(Dispatchers.IO) {
        streamDao.updateDetailCache(
            providerId,
            vodId,
            XtreamStreamEntity.TYPE_VOD,
            contentRating,
            tmdbId,
            containerExtension,
            fetchedAt,
            posterPath,
            facts,
        )
    }

    /**
     * Re-syncs the series catalogue and returns the id the provider currently uses for [name], or
     * null if it isn't there any more. Recovery path for a stored id the provider has stopped
     * recognising — ids change when a provider rebuilds its catalogue.
     */
    suspend fun resolveSeriesIdByName(name: String): Int? =
        withContext(Dispatchers.IO) {
            runCatching { syncSeries().await() }
            seriesDao
                .getAllSeries(providerId)
                .firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?.seriesId
        }

    /**
     * Cached series row, for a fresh stored TMDB content rating and the episode-list freshness (see
     * [XtreamMediaProvider.EPISODE_LIST_CACHE_TTL_MS]).
     */
    suspend fun getCachedSeriesEntity(seriesId: Int): XtreamSeriesEntity? =
        withContext(Dispatchers.IO) { seriesDao.getSeriesById(providerId, seriesId) }

    /**
     * Makes the next [getSeriesInfo] for [seriesId] ask Xtream, not the stored episode list, so a
     * manual refresh ([XtreamMediaProvider.invalidateCachedDetail]) goes back to the network.
     */
    suspend fun expireEpisodeListCache(seriesId: Int) =
        withContext(Dispatchers.IO) { seriesDao.updateEpisodesFetchedAt(providerId, seriesId, 0L) }

    /** Persists the TMDB content rating once a series detail fetch has completed. */
    suspend fun saveSeriesDetailCache(
        seriesId: Int,
        contentRating: String?,
        tmdbId: String?,
        fetchedAt: Long,
        posterPath: String? = null,
        facts: String? = null,
    ) = withContext(Dispatchers.IO) {
        seriesDao.updateDetailCache(providerId, seriesId, contentRating, tmdbId, fetchedAt, posterPath, facts)
    }

    /**
     * Episode plots already stored for [seriesId], keyed by Xtream episode id. These are the TMDB
     * overviews [persistEpisodeOverviews] backfilled on an earlier visit; reading them back is what
     * stops the season fetches repeating on every cold start.
     */
    suspend fun getPersistedEpisodePlots(seriesId: Int): Map<String, String> =
        withContext(Dispatchers.IO) {
            val oldest = System.currentTimeMillis() - OVERVIEW_CACHE_TTL_MS
            episodeDao
                .getEpisodes(providerId, seriesId)
                .mapNotNull { entity ->
                    val plot = entity.plot?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    // Plots that predate the timestamp column, or that have aged out, are treated as
                    // absent so the next visit refetches them.
                    val fetchedAt = entity.plotFetchedAt ?: return@mapNotNull null
                    if (fetchedAt >= oldest) entity.id to plot else null
                }.toMap()
        }

    /**
     * The series as it was last stored — series row plus every episode row — with no network call.
     *
     * [getSeriesInfo] writes both halves, so a show opened after a restart draws at once, without
     * waiting for a get_series_info of hundreds of episodes.
     *
     * See [buildCachedSeriesDetail] for what a stored row does and doesn't carry.
     */
    suspend fun getCachedSeriesDetail(seriesId: Int): SeriesDetail? =
        withContext(Dispatchers.IO) {
            val series = seriesDao.getSeriesById(providerId, seriesId) ?: return@withContext null
            buildCachedSeriesDetail(series, episodeDao.getEpisodes(providerId, seriesId))
        }

    /** Stores the episode plots TMDB filled in (Xtream rarely sends synopses); never overwrites a plot. */
    suspend fun persistEpisodeOverviews(episodes: Map<String, List<EpisodeItem>>) =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            // One transaction, not one commit per episode: a long series has hundreds.
            database.runInTransaction {
                episodes.values.flatten().forEach { ep ->
                    val plot = ep.metadata.plot
                    if (!plot.isNullOrBlank()) {
                        episodeDao.updateOverviewIfBlank(providerId, ep.id, plot, now)
                    }
                }
            }
        }

    fun buildStreamUrl(
        streamId: Int,
        contentType: String = "LIVE_TV",
        extension: String? = null,
    ): Result<String> =
        resultOf {
            val service =
                sessionManager.apiService
                    ?: throw Exception("Not authenticated. Please login first.")
            when (contentType) {
                "LIVE_TV" -> service.buildStreamUrl(streamId)
                "MOVIES" -> service.buildVodStreamUrl(streamId, extension ?: "mp4")
                "TV_SHOWS" -> service.buildSeriesStreamUrl(streamId, extension ?: "mp4")
                else -> throw Exception("Unknown content type: $contentType")
            }
        }

    fun buildEpisodeStreamUrl(
        episodeId: String,
        extension: String,
    ): Result<String> =
        resultOf {
            val service = sessionManager.apiService ?: throw Exception("Not authenticated")
            service.buildSeriesStreamUrl(episodeId.toInt(), extension)
        }

    /**
     * The catch-up URL for [durationSec] of live stream [streamId] from [startEpochSec], written in
     * the panel's clock (rounded down to the minute; the duration rounded up). See the catchup plan.
     */
    fun buildTimeshiftUrl(
        streamId: Int,
        startEpochSec: Long,
        durationSec: Long,
    ): Result<String> =
        resultOf {
            val service = sessionManager.apiService ?: throw Exception("Not authenticated")
            val minutes = ((durationSec + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).coerceAtLeast(1)
            service.buildTimeshiftUrl(streamId, sessionManager.panelClock.timeshiftStart(startEpochSec), minutes)
        }

    /** Archive days of the live channels among [streamIds] that have an archive. */
    suspend fun getArchiveDays(streamIds: Collection<Int>): Map<Int, Int> =
        withContext(Dispatchers.IO) {
            streamIds
                .distinct()
                .chunked(SQLITE_MAX_VARIABLES)
                .fold(HashMap<Int, Int>()) { all, chunk -> all.apply { putAll(streamDao.getArchiveDaysByIds(providerId, chunk)) } }
        }

    suspend fun getStreamName(
        streamId: Int,
        contentType: String,
    ): String? =
        withContext(Dispatchers.IO) {
            when (contentType) {
                "LIVE_TV" -> streamDao.getStreamById(providerId, streamId)?.name
                "MOVIES" -> streamDao.getStreamById(providerId, streamId)?.name
                "TV_SHOWS" -> seriesDao.getSeriesById(providerId, streamId)?.name
                else -> null
            }
        }

    fun getStreamsCached(categoryId: String): List<XtreamStream>? {
        val dbEntities = streamDao.getStreamsByCategory(providerId, XtreamStreamEntity.TYPE_LIVE, categoryId)
        return if (dbEntities.isEmpty()) null else dbEntities.map { mapStreamEntityToModel(it) }
    }

    fun getVodStreamsCached(categoryId: String): List<XtreamStream>? {
        val dbEntities = streamDao.getStreamsByCategory(providerId, XtreamStreamEntity.TYPE_VOD, categoryId)
        return if (dbEntities.isEmpty()) null else dbEntities.map { mapStreamEntityToModel(it) }
    }

    fun getSeriesCached(categoryId: String): List<XtreamStream>? {
        val dbEntities = seriesDao.getSeriesByCategory(providerId, categoryId)
        return if (dbEntities.isEmpty()) null else dbEntities.map { mapSeriesEntityToStream(it) }
    }

    /** Other VOD entries carrying the same TMDB id, local catalogue only — see [XtreamStreamDao.getByTmdbId]. */
    suspend fun getAlternateVodStreams(
        tmdbId: String,
        excludeStreamId: Int,
    ): List<XtreamStream> =
        withContext(Dispatchers.IO) {
            streamDao
                .getByTmdbId(providerId, XtreamStreamEntity.TYPE_VOD, tmdbId, excludeStreamId)
                .map { mapStreamEntityToModel(it) }
        }

    /** As [getAlternateVodStreams], for series. */
    suspend fun getAlternateSeries(
        tmdbId: String,
        excludeSeriesId: Int,
    ): List<XtreamStream> =
        withContext(Dispatchers.IO) {
            seriesDao.getByTmdbId(providerId, tmdbId, excludeSeriesId).map { mapSeriesEntityToStream(it) }
        }

    private fun isCacheFresh(key: String): Boolean {
        val ts = sharedPreferences.getLong(key, 0L)
        return (System.currentTimeMillis() - ts) < CACHE_EXPIRATION_MS
    }

    private fun mapStreamEntityToModel(it: XtreamStreamEntity): XtreamStream {
        val tmdbPoster =
            org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
                .posterUrl(it.posterPath)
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

    private fun mapSeriesEntityToStream(it: XtreamSeriesEntity): XtreamStream {
        val tmdbPoster =
            org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
                .posterUrl(it.posterPath)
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

    suspend fun searchStreams(
        type: String,
        query: String,
        includeExcluded: Boolean = false,
    ): List<XtreamStream> =
        withContext(Dispatchers.IO) {
            streamDao.searchByFts(providerId, type, query, includeExcluded).map { mapStreamEntityToModel(it) }
        }

    suspend fun searchSeries(
        query: String,
        includeExcluded: Boolean = false,
    ): List<XtreamStream> =
        withContext(Dispatchers.IO) {
            seriesDao.searchByFts(providerId, query, includeExcluded).map { mapSeriesEntityToStream(it) }
        }

    /** How many matches for [query] are hidden because their category is excluded. */
    suspend fun countExcludedStreams(
        type: String,
        query: String,
    ): Int =
        withContext(Dispatchers.IO) {
            streamDao.countExcludedByFts(providerId, type, query)
        }

    suspend fun countExcludedSeries(query: String): Int =
        withContext(Dispatchers.IO) {
            seriesDao.countExcludedByFts(providerId, query)
        }

    suspend fun recomputeExclusions() =
        withContext(Dispatchers.IO) {
            XtreamCategoryExclusionSync.recompute(categoryDao, streamDao, seriesDao, providerId, categoryFilters())
        }

    /** Total category count for [type], including excluded ones — for "X of Y" style UI counts. */
    suspend fun getCategoryTotalCount(type: String): Int =
        withContext(Dispatchers.IO) {
            categoryDao.countCategories(providerId, type)
        }

    private fun formatFtsQuery(query: String): String {
        val words =
            query
                .trim()
                .split(WHITESPACE)
                .filter { it.isNotBlank() && !it.startsWith("-") }
        // Sanitize input to prevent SQLite FTS syntax errors (like **) that trigger fallback hangs
        val ftsQuery =
            words
                .map { it.replace(FTS_SYNTAX_CHARS, "") }
                .filter { it.isNotBlank() }
                .joinToString(" ") { "$it*" }
        return ftsQuery
    }

    /**
     * Episode count per series id, from the local cache only (one grouped query). The denominator of
     * the series-row watch bar; a series never opened has no entry.
     */
    suspend fun getEpisodeCountsBySeries(): Map<String, Int> =
        withContext(Dispatchers.IO) {
            episodeDao
                .countEpisodesBySeries(providerId)
                .mapKeys { (seriesId, _) -> seriesId.toString() }
        }
}

// Built once: formatFtsQuery runs on each search query.
private val WHITESPACE = Regex("\\s+")
private val FTS_SYNTAX_CHARS = Regex("[*\"'()\\^]")

/**
 * [fresh], a show's episode list as Xtream sent it again, with the plots [stored] had (from TMDB)
 * where Xtream sent none. The list replaces the stored rows: without this, a fetch that does not
 * ask TMDB (the new episode check) removed the episode summaries, and the series screen, which
 * trusts a fresh list for 30 days, showed none.
 */
internal fun withStoredPlots(
    fresh: List<XtreamEpisodeEntity>,
    stored: List<XtreamEpisodeEntity>,
): List<XtreamEpisodeEntity> {
    val storedById = stored.filter { !it.plot.isNullOrBlank() }.associateBy { it.id }
    return fresh.map { ep ->
        val old = storedById[ep.id]
        if (ep.plot.isNullOrBlank() && old != null) ep.copy(plot = old.plot, plotFetchedAt = old.plotFetchedAt) else ep
    }
}
