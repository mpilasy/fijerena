package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapColumn
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix.STREAM_COLUMNS
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix.STREAM_COLUMNS_ANY_TYPE
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix.STREAM_ICON

/** Bound parameters per statement: SQLite before 3.32 (minSdk 30 ships 3.28) allows 999. */
internal const val SQLITE_MAX_VARIABLES = 900

/**
 * A stream is hidden by category filters when its category is: only `xtream_categories` carries
 * the `excluded` flag (see XtreamCategoryExclusionSync). Queries that hide them filter with
 * `categoryId NOT IN (… excluded categories …)`, looked up once per query — measured within ~10%
 * of the old per-row flag on a 180k-movie catalogue. `xtream_streams.excluded` is unused since
 * schema v24. See the fast profile switch plan.
 *
 * Since v25 a film with `allowed` = 1 shows also in an excluded category: a Parental controls
 * exception for a child profile (the parental controls plan). So the filter is
 * `(categoryId NOT IN (…) OR rowid IN (… allowed films …))`. The `rowid` form is load-bearing: the
 * (providerId, type, categoryId) index holds the rowid, so SQLite rejects a hidden film from the
 * index alone. With `allowed = 1` it reads every film row: all films of a 182k-film catalogue took
 * 41 ms in place of 21 ms on a desktop, against 24 ms with `rowid`.
 *
 * Since v34 a row stores its `streamIcon` without the source's common start (see
 * [CatalogueImagePrefix]): the queries that return it join the start back ([STREAM_COLUMNS]), and
 * [insertAll] takes it out. Callers only see whole addresses.
 */
@Dao
interface XtreamStreamDao : CatalogueImagePrefixQueries {
    @Query(
        "SELECT $STREAM_COLUMNS FROM xtream_streams s WHERE providerId = :providerId AND type = :type AND categoryId = :categoryId AND (categoryId NOT IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :type AND excluded = 1) OR rowid IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1)) ORDER BY num ASC",
    )
    fun getStreamsByCategory(
        providerId: Long,
        type: String,
        categoryId: String,
    ): List<XtreamStreamEntity>

    @Query(
        "SELECT $STREAM_COLUMNS FROM xtream_streams s WHERE providerId = :providerId AND type = :type AND (categoryId NOT IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :type AND excluded = 1) OR rowid IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1)) ORDER BY num ASC",
    )
    fun getAllStreams(
        providerId: Long,
        type: String,
    ): List<XtreamStreamEntity>

    @Query("SELECT $STREAM_COLUMNS FROM xtream_streams s WHERE providerId = :providerId AND type = :type ORDER BY num ASC")
    fun getAllStreamsIncludingExcluded(
        providerId: Long,
        type: String,
    ): List<XtreamStreamEntity>

    /**
     * Every live channel of [providerId] in list order, with only the columns the sports matcher
     * reads (see SportsChannels). `SELECT *` of 54k channels filled about 30 cursor windows of 2 MB
     * at the start of Home and made the TV stutter.
     */
    @Query(
        "SELECT providerId, streamId, name, epgChannelId, categoryId, excluded FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = 'LIVE' ORDER BY num ASC",
    )
    fun getLiveChannelRows(providerId: Long): List<LiveChannelRow>

    /**
     * One page of [providerId]'s live channels in list order, for the channel index (see
     * ChannelIndex): only the columns its keys are built from.
     */
    @Query(
        "SELECT streamId, name, epgChannelId FROM xtream_streams WHERE providerId = :providerId AND type = 'LIVE' " +
            "ORDER BY num ASC, streamId ASC LIMIT :limit OFFSET :offset",
    )
    fun getLiveChannelKeyRows(
        providerId: Long,
        limit: Int,
        offset: Int,
    ): List<LiveChannelKeyRow>

    /** The live channels [streamIds] of [providerId], as [getLiveChannelRows] gives them, in no order. */
    @Query(
        "SELECT providerId, streamId, name, epgChannelId, categoryId, excluded FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = 'LIVE' AND streamId IN (:streamIds)",
    )
    fun getLiveChannelRowsByIds(
        providerId: Long,
        streamIds: List<Int>,
    ): List<LiveChannelRow>

    /** How many live channels [providerId] has, excluded ones too: part of the channel index's signature. */
    @Query("SELECT COUNT(*) FROM xtream_streams WHERE providerId = :providerId AND type = 'LIVE'")
    fun liveChannelCount(providerId: Long): Int

    @Query("SELECT $STREAM_COLUMNS_ANY_TYPE FROM xtream_streams s WHERE providerId = :providerId AND streamId = :streamId LIMIT 1")
    fun getStreamById(
        providerId: Long,
        streamId: Int,
    ): XtreamStreamEntity?

    /**
     * Other VOD entries with [tmdbId], for the detail screen's picker of other copies. Finds only
     * rows whose tmdbId is cached (each row's own detail fetch sets it); with none, the picker does
     * not show.
     */
    @Query(
        "SELECT $STREAM_COLUMNS FROM xtream_streams s WHERE providerId = :providerId AND type = :type " +
            "AND tmdbId = :tmdbId AND streamId != :excludeStreamId AND (categoryId NOT IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :type AND excluded = 1) OR rowid IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1)) ORDER BY name ASC",
    )
    fun getByTmdbId(
        providerId: Long,
        type: String,
        tmdbId: String,
        excludeStreamId: Int,
    ): List<XtreamStreamEntity>

    /**
     * Phase 5 dedup (the watch state durable storage plan): item ids of this content type
     * completed through a TMDB sibling, another catalogue entry for the same title (a language
     * variant, a 4K copy) whose own `watch_state` row is completed. `watch_state` stores no
     * `tmdbId` ("No tmdbId column" in the plan), so this joins back to the catalogue.
     * `c.type = :streamType` stops a movie from matching a live channel: the panel's type string
     * and `w.contentType` (the app's constants) are passed and compared apart. `GROUP BY c.tmdbId`
     * collapses the sibling set before the outer join, so one watched variant cannot duplicate a
     * row. The caller unions the result into the `watched` set it builds from
     * [getPlaybackPositions][org.njarasoa.fijerena.core.network.MediaRepository.getPlaybackPositions].
     *
     * The completed rows come from every source in [sourceIds] (the profile's Xtream sources, the
     * watched on every copy change), so a film finished on one source shows watched on another's
     * copy. The rows returned are [providerId]'s only, in its visible categories. Read-only.
     *
     * Both `CROSS JOIN`s fix the loop order, as SQLite has no table statistics here: first the
     * profile's completed rows (few), each finding its film by primary key (`c.streamId =
     * CAST(w.itemId AS INTEGER)`; the text compare keeps the match exact), then each done
     * `tmdbId` finding [providerId]'s copies by the `(providerId, tmdbId)` index. Without them the
     * plan read every film with a `tmdbId` in each source, then every film of [providerId].
     */
    @Query(
        "SELECT CAST(s.streamId AS TEXT) AS itemId " +
            "FROM (" +
            "SELECT c.tmdbId AS tmdbId " +
            "FROM watch_state w " +
            "CROSS JOIN xtream_streams c " +
            "ON c.providerId = w.providerId AND c.type = :streamType " +
            "AND c.streamId = CAST(w.itemId AS INTEGER) AND CAST(c.streamId AS TEXT) = w.itemId " +
            "WHERE w.providerId IN (:sourceIds) AND w.profileId = :profileId AND w.contentType = :contentType " +
            "AND w.isCompleted = 1 " +
            "AND c.tmdbId IS NOT NULL " +
            "GROUP BY c.tmdbId" +
            ") done " +
            "CROSS JOIN xtream_streams s ON s.providerId = :providerId AND s.tmdbId = done.tmdbId " +
            "WHERE s.type = :streamType " +
            "AND (s.categoryId NOT IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :streamType AND excluded = 1) OR s.rowid IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1))",
    )
    suspend fun getSiblingCompletedStreamIds(
        providerId: Long,
        sourceIds: List<Long>,
        profileId: String,
        contentType: String,
        streamType: String,
    ): List<String>

    /**
     * Phase 6 unwatched: clears completion on every `watch_state` row with [itemId]'s `tmdbId` in
     * this content type, or a sibling's completion keeps the check on. `tmdbId IS NOT NULL` is
     * explicit on purpose: an item with no tmdbId must clear only itself.
     *
     * A title is one thing across its copies: the rows cleared are in every source of [sourceIds]
     * (the profile's Xtream sources, as [getSiblingCompletedStreamIds] reads them), matched by
     * [providerId]'s `tmdbId` for [itemId]. Only completed rows change, and only their flag: a
     * position stays, as for the pressed copy. The sync triggers queue each changed row.
     */
    @Query(
        "UPDATE watch_state SET isCompleted = 0, updatedAt = :now " +
            "WHERE providerId IN (:sourceIds) AND profileId = :profileId AND contentType = :contentType " +
            "AND isCompleted = 1 " +
            "AND (providerId, itemId) IN (" +
            "SELECT c.providerId, CAST(c.streamId AS TEXT) FROM xtream_streams c " +
            "WHERE c.providerId IN (:sourceIds) AND c.type = :streamType AND c.tmdbId IS NOT NULL " +
            "AND c.tmdbId = (" +
            "SELECT tmdbId FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = :streamType AND streamId = CAST(:itemId AS INTEGER)" +
            ")" +
            ")",
    )
    suspend fun clearGroupCompletion(
        providerId: Long,
        sourceIds: List<Long>,
        profileId: String,
        contentType: String,
        streamType: String,
        itemId: String,
        now: Long,
    )

    /** Rows as stored: only through [insertAll], which takes the common start out of `streamIcon`. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertStoredRows(streams: List<XtreamStreamEntity>)

    /** Writes [streams] (whole addresses), each `streamIcon` without its source's common start. */
    @Transaction
    fun insertAll(streams: List<XtreamStreamEntity>) {
        if (streams.isEmpty()) return
        val stored =
            streams.groupBy { it.providerId to it.type }.flatMap { (key, rows) ->
                val (providerId, type) = key
                val prefix = writeImagePrefix(providerId, type, { rows.mapNotNull { it.streamIcon } }) { hasStreams(providerId, type) }
                rows.map { row ->
                    val icon = CatalogueImagePrefix.encode(row.streamIcon, prefix)
                    if (icon === row.streamIcon) row else row.copy(streamIcon = icon)
                }
            }
        insertStoredRows(stored)
    }

    @Query("DELETE FROM xtream_streams WHERE providerId = :providerId AND type = :type")
    fun deleteAll(
        providerId: Long,
        type: String,
    )

    /** Whether the catalogue holds any stream of [type] for [providerId] — an index probe, no count. */
    @Query("SELECT EXISTS(SELECT 1 FROM xtream_streams WHERE providerId = :providerId AND type = :type)")
    fun hasStreams(
        providerId: Long,
        type: String,
    ): Boolean

    @Query("SELECT streamId FROM xtream_streams WHERE providerId = :providerId AND type = :type")
    fun getStreamIds(
        providerId: Long,
        type: String,
    ): List<Int>

    /** The ids of the streams of [type] stored in one of [categoryIds]: the delete scope after a read by category. */
    @Query("SELECT streamId FROM xtream_streams WHERE providerId = :providerId AND type = :type AND categoryId IN (:categoryIds)")
    fun getStreamIdsInCategories(
        providerId: Long,
        type: String,
        categoryIds: List<String>,
    ): List<Int>

    @Query("SELECT streamId, num, contentHash FROM xtream_streams WHERE providerId = :providerId AND type = :type")
    fun getStreamSyncState(
        providerId: Long,
        type: String,
    ): List<XtreamStreamSyncState>

    @Query("UPDATE xtream_streams SET num = :num WHERE streamId = :streamId AND providerId = :providerId AND type = :type")
    fun updateNum(
        providerId: Long,
        type: String,
        streamId: Int,
        num: Int,
    )

    /** New list positions (streamId to num) for rows whose content didn't change; see [XtreamStreamEntity.computeHash]. */
    @Transaction
    fun updateNums(
        providerId: Long,
        type: String,
        nums: Map<Int, Int>,
    ) {
        nums.forEach { (streamId, num) -> updateNum(providerId, type, streamId, num) }
    }

    @Query(
        "SELECT streamId, contentRating, tmdbId, containerExtension, detailFetchedAt, posterPath, facts FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)",
    )
    fun getDetailCaches(
        providerId: Long,
        type: String,
        ids: List<Int>,
    ): List<XtreamStreamDetailCache>

    /**
     * [insertAll] for a catalogue sync: rows that already exist keep their detail-screen columns
     * (TMDB rating, poster, container extension, fetch time) instead of being reset by REPLACE.
     */
    @Transaction
    fun insertKeepingDetailCache(
        providerId: Long,
        type: String,
        streams: List<XtreamStreamEntity>,
    ) {
        val caches =
            streams
                .map { it.streamId }
                .chunked(SQLITE_MAX_VARIABLES)
                .flatMap { getDetailCaches(providerId, type, it) }
                .associateBy { it.streamId }
        insertAll(streams.map { it.withDetailCache(caches[it.streamId]) })
    }

    @Query(
        "SELECT s.streamId, $STREAM_ICON AS streamIcon FROM xtream_streams s " +
            "WHERE providerId = :providerId AND type = :type AND streamId IN (:ids) AND streamIcon IS NOT NULL",
    )
    fun getIconsByIds(
        providerId: Long,
        type: String,
        ids: List<Int>,
    ): Map<
        @MapColumn(columnName = "streamId")
        Int,
        @MapColumn(columnName = "streamIcon")
        String,
    >

    /** The ratings of the streams among [ids] that have one: a favourite card's rating. */
    @Query(
        "SELECT streamId, rating FROM xtream_streams WHERE providerId = :providerId AND type = :type AND streamId IN (:ids) AND rating IS NOT NULL",
    )
    fun getRatingsByIds(
        providerId: Long,
        type: String,
        ids: List<Int>,
    ): Map<
        @MapColumn(columnName = "streamId")
        Int,
        @MapColumn(columnName = "rating")
        String,
    >

    /** Archive days of the channels among [ids] that have an archive (`tv_archive` = 1). */
    @Query(
        "SELECT streamId, tvArchiveDuration FROM xtream_streams WHERE providerId = :providerId AND type = 'LIVE' AND streamId IN (:ids) AND tvArchive = 1 AND tvArchiveDuration > 0",
    )
    fun getArchiveDaysByIds(
        providerId: Long,
        ids: List<Int>,
    ): Map<
        @MapColumn(columnName = "streamId")
        Int,
        @MapColumn(columnName = "tvArchiveDuration")
        Int,
    >

    @Query("DELETE FROM xtream_streams WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)")
    fun deleteByIds(
        providerId: Long,
        type: String,
        ids: List<Int>,
    )

    /**
     * Every item of [providerId] whose name matches [query], in any category and with no limit:
     * for Parental controls (match counts, exceptions), which check each name again exactly.
     */
    @Query(
        """
        SELECT s.streamId AS id, s.type AS type, s.categoryId AS categoryId, s.name AS name FROM xtream_streams s
        WHERE s.rowid IN (
            SELECT docid FROM xtream_streams_fts WHERE xtream_streams_fts MATCH :query
        )
        AND s.providerId = :providerId
    """,
    )
    fun matchNames(
        providerId: Long,
        query: String,
    ): List<NameMatch>

    /** Clears every Parental controls exception of [providerId] (see XtreamCategoryExclusionSync). */
    @Query("UPDATE xtream_streams SET allowed = 0 WHERE providerId = :providerId AND allowed = 1")
    fun clearAllowed(providerId: Long)

    /** Lets a child see these films of [type] although their category is hidden (see XtreamCategoryExclusionSync). */
    @Query("UPDATE xtream_streams SET allowed = 1 WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)")
    fun setAllowed(
        providerId: Long,
        type: String,
        ids: List<Int>,
    )

    @Query(
        """
        SELECT $STREAM_COLUMNS FROM xtream_streams s
        WHERE s.rowid IN (
            SELECT docid FROM xtream_streams_fts WHERE xtream_streams_fts MATCH :query
        )
        AND s.providerId = :providerId AND s.type = :type
        AND (:includeExcluded = 1 OR s.categoryId NOT IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :type AND excluded = 1) OR s.rowid IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1))
        LIMIT 200
    """,
    )
    fun searchByFts(
        providerId: Long,
        type: String,
        query: String,
        includeExcluded: Boolean,
    ): List<XtreamStreamEntity>

    /**
     * The unary `+` on `s.categoryId` is load-bearing: without it SQLite drives the count from
     * the (providerId, type, categoryId) index and probes every excluded category against every
     * FTS docid — excluded categories × matches index seeks. For a short prefix like "the*" on a
     * 250k-row catalogue that was ~5 s per type on a desktop and tens of seconds on a TV box,
     * all spent before the search results could show. An allowed item shows, so it is not counted.
     */
    @Query(
        """
        SELECT COUNT(*) FROM xtream_streams s
        WHERE s.rowid IN (
            SELECT docid FROM xtream_streams_fts WHERE xtream_streams_fts MATCH :query
        )
        AND s.providerId = :providerId AND s.type = :type
        AND +s.categoryId IN (SELECT categoryId FROM xtream_categories WHERE providerId = :providerId AND type = :type AND excluded = 1)
        AND s.rowid NOT IN (SELECT rowid FROM xtream_streams WHERE providerId = :providerId AND allowed = 1)
    """,
    )
    fun countExcludedByFts(
        providerId: Long,
        type: String,
        query: String,
    ): Int

    @Query("DELETE FROM xtream_streams WHERE providerId = :providerId AND type = :type AND categoryId = :categoryId")
    fun deleteByCategoryId(
        providerId: Long,
        type: String,
        categoryId: String,
    )

    @Query("SELECT COUNT(*) FROM xtream_streams WHERE providerId = :providerId AND type = :type")
    fun countStreams(
        providerId: Long,
        type: String,
    ): Int

    /** The streams of [type] and the excluded ones among them: the sports channel list is read again when either changes. */
    @Query("SELECT COUNT(*) || ':' || COALESCE(SUM(excluded), 0) FROM xtream_streams WHERE providerId = :providerId AND type = :type")
    fun streamAndExcludedCounts(
        providerId: Long,
        type: String,
    ): String

    @Query("UPDATE xtream_streams SET description = :description WHERE streamId = :streamId AND providerId = :providerId AND type = :type")
    fun updateDescription(
        providerId: Long,
        streamId: Int,
        type: String,
        description: String?,
    )

    @Query(
        """
        UPDATE xtream_streams 
        SET description = :description, 
            cast = :cast, 
            director = :director, 
            genre = :genre, 
            releaseDate = :releaseDate, 
            rating = :rating, 
            duration = :duration, 
            youtubeTrailer = :youtubeTrailer
        WHERE streamId = :streamId AND providerId = :providerId AND type = :type
    """,
    )
    fun updateVodMetadata(
        providerId: Long,
        streamId: Int,
        type: String,
        description: String?,
        cast: String?,
        director: String?,
        genre: String?,
        releaseDate: String?,
        rating: String?,
        duration: String?,
        youtubeTrailer: String?,
    )

    @Query(
        """
        UPDATE xtream_streams
        SET contentRating = :contentRating,
            tmdbId = :tmdbId,
            containerExtension = :containerExtension,
            detailFetchedAt = :detailFetchedAt,
            posterPath = COALESCE(:posterPath, posterPath),
            facts = :facts
        WHERE streamId = :streamId AND providerId = :providerId AND type = :type
    """,
    )
    fun updateDetailCache(
        providerId: Long,
        streamId: Int,
        type: String,
        contentRating: String?,
        tmdbId: String?,
        containerExtension: String?,
        detailFetchedAt: Long,
        posterPath: String? = null,
        facts: String? = null,
    )
}
