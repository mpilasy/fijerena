package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

// The columns of an EpgSearchResultRow: airing p, its channel c and its text t.
private const val ROW_COLUMNS =
    "p.id AS id, c.xmltv_id AS channel_id, t.title AS title, t.title_lowercase AS title_lowercase, " +
        "t.description AS description, t.category AS category, p.start_epoch AS start_epoch, " +
        "p.end_epoch AS end_epoch, p.source_id AS source_id, c.display_name AS channelDisplayName, " +
        "c.icon_url AS channelIconUrl"

// An airing's channel: the guide channel of the same source with the same number.
private const val CHANNEL_OF_P = "c.source_id = p.source_id AND c.channel_ref = p.channel_ref"

/**
 * The guide queries. Since v21 an airing (`epg_programme`) keeps its channel's number
 * (`channel_ref`) and its text's id (`text_id`), so each read joins `epg_channel` and `epg_text`.
 * `CROSS JOIN` fixes the join order where SQLite could otherwise read every airing first: from the
 * search index or the asked channels to their airings, never the other way.
 */
@Dao
interface EpgIndexDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<EpgChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChannelsIgnore(channels: List<EpgChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChannelsStagingIgnore(channels: List<EpgChannelStagingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgrammes(programmes: List<EpgProgrammeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgrammesStaging(programmes: List<EpgProgrammeStagingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMetadata(metadata: EpgIndexMetadata)

    /** [sourceId]'s channels and their numbers: the import goes on with the numbers already given. */
    @Query("SELECT xmltv_id AS xmltvId, channel_ref AS channelRef FROM epg_channel WHERE source_id = :sourceId")
    suspend fun getChannelRefs(sourceId: Long): List<ChannelRefRow>

    /** [getChannelRefs] in the staging table. */
    @Query("SELECT xmltv_id AS xmltvId, channel_ref AS channelRef FROM epg_channel_staging WHERE source_id = :sourceId")
    suspend fun getStagingChannelRefs(sourceId: Long): List<ChannelRefRow>

    /** Deletes [sourceId]'s airings on the channels [channelRefs], which have no channel row; returns how many. */
    @Query("DELETE FROM epg_programme WHERE source_id = :sourceId AND channel_ref IN (:channelRefs)")
    suspend fun deleteProgrammesOnChannels(
        sourceId: Long,
        channelRefs: List<Int>,
    ): Int

    /** [deleteProgrammesOnChannels] in the staging table. */
    @Query("DELETE FROM epg_programme_staging WHERE source_id = :sourceId AND channel_ref IN (:channelRefs)")
    suspend fun deleteStagingProgrammesOnChannels(
        sourceId: Long,
        channelRefs: List<Int>,
    ): Int

    @Query("DELETE FROM epg_programme_staging")
    suspend fun clearStagingProgrammes()

    @Query("DELETE FROM epg_channel_staging")
    suspend fun clearStagingChannels()

    @Query("DELETE FROM epg_text_staging")
    suspend fun clearStagingTexts()

    @Transaction
    suspend fun clearStaging() {
        clearStagingProgrammes()
        clearStagingChannels()
        clearStagingTexts()
    }

    @Query("DELETE FROM epg_programme_staging WHERE source_id IN (:sourceIds)")
    suspend fun clearStagingProgrammesForSources(sourceIds: List<Long>)

    @Query("DELETE FROM epg_channel_staging WHERE source_id IN (:sourceIds)")
    suspend fun clearStagingChannelsForSources(sourceIds: List<Long>)

    @Query("DELETE FROM epg_text_staging WHERE source_id IN (:sourceIds)")
    suspend fun clearStagingTextsForSources(sourceIds: List<Long>)

    // clearStaging() for some sources only: a blanket DELETE would also wipe the staging rows of a
    // source in a parallel refresh or a pending retry.
    @Transaction
    suspend fun clearStagingForSources(sourceIds: List<Long>) {
        clearStagingProgrammesForSources(sourceIds)
        clearStagingChannelsForSources(sourceIds)
        clearStagingTextsForSources(sourceIds)
    }

    // Scoped to :sourceIds: staging can hold the partial rows of a source that failed in this sync,
    // which must not reach primary beside its good rows there.
    @Query(
        "INSERT INTO epg_channel (xmltv_id, display_name, icon_url, source_id, channel_ref, xmltv_id_lower, name_normalized) " +
            "SELECT xmltv_id, display_name, icon_url, source_id, channel_ref, xmltv_id_lower, name_normalized " +
            "FROM epg_channel_staging WHERE source_id IN (:sourceIds)",
    )
    suspend fun transferChannelsFromStaging(sourceIds: List<Long>)

    /** The staging texts of [sourceIds] become live texts, staging id k as live id [textBoundary] + k. */
    @Query(
        "INSERT INTO epg_text (id, source_id, hash, title, title_lowercase, description, category) " +
            "SELECT :textBoundary + id, source_id, hash, title, title_lowercase, description, category " +
            "FROM epg_text_staging WHERE source_id IN (:sourceIds)",
    )
    suspend fun transferTextsFromStaging(
        sourceIds: List<Long>,
        textBoundary: Long,
    )

    /** The staging airings of [sourceIds]; a staging text -k becomes live text [textBoundary] + k, as [transferTextsFromStaging] gives. */
    @Query(
        "INSERT INTO epg_programme (source_id, channel_ref, text_id, start_epoch, end_epoch) " +
            "SELECT source_id, channel_ref, CASE WHEN text_id < 0 THEN :textBoundary - text_id ELSE text_id END, start_epoch, end_epoch " +
            "FROM epg_programme_staging WHERE source_id IN (:sourceIds)",
    )
    suspend fun transferProgrammesFromStaging(
        sourceIds: List<Long>,
        textBoundary: Long,
    )

    /**
     * Performs the atomic swap:
     * 1. Deletes the live channels and airings of the specified sources. Their texts stay: the new
     *    airings use most of them again, and the clean-up after the refresh deletes the others.
     * 2. Moves the staging rows of those sources to the live tables. [textBoundary] is the highest
     *    text id given so far (`sqlite_sequence`), so the moved texts get new ids above it.
     * 3. Clears their staging rows.
     */
    @Transaction
    suspend fun executeSwap(
        sourceIds: List<Long>,
        textBoundary: Long,
    ) {
        deleteProgrammesBySourceIds(sourceIds)
        deleteChannelsBySourceIds(sourceIds)
        transferChannelsFromStaging(sourceIds)
        transferTextsFromStaging(sourceIds, textBoundary)
        transferProgrammesFromStaging(sourceIds, textBoundary)
        clearStagingForSources(sourceIds)
    }

    // --------------- Stale data cleanup (Clear and Load strategy) ---------------

    @Query("DELETE FROM epg_programme WHERE end_epoch < :cutoffEpoch")
    suspend fun deleteStaleProgrammes(cutoffEpoch: Long)

    @Query("SELECT COUNT(*) FROM epg_programme WHERE end_epoch < :cutoffEpoch")
    suspend fun countStaleProgrammes(cutoffEpoch: Long): Int

    /**
     * Deletes the texts that no airing uses, live or staged. The texts of a source with staging
     * airings stay: those airings can use a live text. Rows only: for a rebuild of the search
     * index that follows (see `IncrementalFts.cleanBatch` for the clean-up that keeps the index).
     */
    @Query(
        "DELETE FROM epg_text WHERE source_id NOT IN (SELECT source_id FROM epg_programme_staging) " +
            "AND NOT EXISTS (SELECT 1 FROM epg_programme p WHERE p.text_id = epg_text.id)",
    )
    suspend fun deleteUnusedTexts()

    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM (
            SELECT p2.*
            FROM epg_text_fts f
            CROSS JOIN epg_programme p2 ON p2.text_id = f.docid
            WHERE epg_text_fts MATCH :query
              AND p2.source_id IN (:sourceIds)
              AND p2.end_epoch > :windowStart AND p2.start_epoch <= :windowEnd
            ORDER BY p2.start_epoch ASC
            LIMIT :maxResults
        ) p
        CROSS JOIN epg_channel c ON $CHANNEL_OF_P
        CROSS JOIN epg_text t ON t.id = p.text_id
        ORDER BY p.start_epoch ASC
        """,
    )
    suspend fun searchByTitleFts(
        query: String,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
        maxResults: Int = 500,
    ): List<EpgSearchResultRow>

    /**
     * Title-only substring search that doesn't touch FTS, for when the FTS index is stale (a
     * low-storage refresh writing straight into the live tables, or an interrupted rebuild).
     * A scan of the sources' texts, each stored once, then their airings. [pattern] must already
     * be lowercased and have `\`, `%` and `_` escaped with `\`.
     */
    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM (
            SELECT p2.*
            FROM epg_text t2
            CROSS JOIN epg_programme p2 ON p2.text_id = t2.id
            WHERE t2.title_lowercase LIKE '%' || :pattern || '%' ESCAPE '\'
              AND t2.source_id IN (:sourceIds)
              AND p2.end_epoch > :windowStart AND p2.start_epoch <= :windowEnd
            ORDER BY p2.start_epoch ASC
            LIMIT :maxResults
        ) p
        CROSS JOIN epg_channel c ON $CHANNEL_OF_P
        CROSS JOIN epg_text t ON t.id = p.text_id
        ORDER BY p.start_epoch ASC
        """,
    )
    suspend fun searchByTitleLike(
        pattern: String,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
        maxResults: Int = 500,
    ): List<EpgSearchResultRow>

    /**
     * Title and description substring search that doesn't touch FTS, for guide sources whose index
     * entries are still being written after a refresh (the pausable guide indexing plan).
     * A scan of those sources' texts. [pattern] as in [searchByTitleLike].
     */
    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM (
            SELECT p2.*
            FROM epg_text t2
            CROSS JOIN epg_programme p2 ON p2.text_id = t2.id
            WHERE (t2.title_lowercase LIKE '%' || :pattern || '%' ESCAPE '\'
                   OR t2.description LIKE '%' || :pattern || '%' ESCAPE '\')
              AND t2.source_id IN (:sourceIds)
              AND p2.end_epoch > :windowStart AND p2.start_epoch <= :windowEnd
            ORDER BY p2.start_epoch ASC
            LIMIT :maxResults
        ) p
        CROSS JOIN epg_channel c ON $CHANNEL_OF_P
        CROSS JOIN epg_text t ON t.id = p.text_id
        ORDER BY p.start_epoch ASC
        """,
    )
    suspend fun searchByTextLike(
        pattern: String,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
        maxResults: Int = 500,
    ): List<EpgSearchResultRow>

    // --------------- Paged queries for large datasets (2M+ rows) ---------------

    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM epg_programme p
        INNER JOIN epg_channel c ON $CHANNEL_OF_P
        INNER JOIN epg_text t ON t.id = p.text_id
        WHERE p.source_id IN (:sourceIds) AND c.source_id IN (:sourceIds)
          AND p.start_epoch <= :nowEpoch AND p.end_epoch > :nowEpoch
        ORDER BY c.display_name ASC
        """,
    )
    fun getPagedNowPlaying(
        nowEpoch: Long,
        sourceIds: List<Long>,
    ): PagingSource<Int, EpgSearchResultRow>

    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM epg_text_fts f
        CROSS JOIN epg_programme p ON p.text_id = f.docid
        INNER JOIN epg_channel c ON $CHANNEL_OF_P
        INNER JOIN epg_text t ON t.id = p.text_id
        WHERE epg_text_fts MATCH :query
          AND p.source_id IN (:sourceIds)
          AND p.end_epoch > :windowStart AND p.start_epoch <= :windowEnd
        ORDER BY p.start_epoch ASC
        """,
    )
    fun searchByTitleFtsPaged(
        query: String,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
    ): PagingSource<Int, EpgSearchResultRow>

    // --------------- Guide channel match (GuideChannelLookup) ---------------
    // Rows come in the order (source_id, rowid): when several guide channels have the same key,
    // GuideChannelLookup picks one by this order.

    /** The guide ids among [ids] that [sourceIds] have, as written (level 1). */
    @Query("SELECT DISTINCT xmltv_id FROM epg_channel WHERE xmltv_id IN (:ids) AND source_id IN (:sourceIds)")
    suspend fun findGuideIds(
        ids: List<String>,
        sourceIds: List<Long>,
    ): List<String>

    /** The guide channels of [sourceIds] whose lower-case id is in [keys] (level 2). */
    @Query(
        "SELECT xmltv_id_lower AS matchKey, xmltv_id AS xmltvId FROM epg_channel " +
            "WHERE xmltv_id_lower IN (:keys) AND source_id IN (:sourceIds) ORDER BY source_id, rowid",
    )
    suspend fun findByIdLower(
        keys: List<String>,
        sourceIds: List<Long>,
    ): List<GuideChannelKeyRow>

    /**
     * The guide channels of [sourceIds] whose display name is in [names] (level 3). [normalized]
     * holds the normalised form of each name: with it, the query uses `idx_channel_name_norm`.
     */
    @Query(
        "SELECT display_name AS matchKey, xmltv_id AS xmltvId FROM epg_channel " +
            "WHERE name_normalized IN (:normalized) AND display_name IN (:names) AND source_id IN (:sourceIds) " +
            "ORDER BY source_id, rowid",
    )
    suspend fun findByDisplayName(
        names: List<String>,
        normalized: List<String>,
        sourceIds: List<Long>,
    ): List<GuideChannelKeyRow>

    /** The guide channels of [sourceIds] whose normalised name is in [keys] (levels 4 and 5). */
    @Query(
        "SELECT name_normalized AS matchKey, xmltv_id AS xmltvId FROM epg_channel " +
            "WHERE name_normalized IN (:keys) AND source_id IN (:sourceIds) ORDER BY source_id, rowid",
    )
    suspend fun findByNormalizedName(
        keys: List<String>,
        sourceIds: List<Long>,
    ): List<GuideChannelKeyRow>

    /**
     * The guide channels of [sourceIds] whose normalised name (4 characters or more) holds
     * [normalized] or is held in it, in the order of level 6; the caller keeps the first that
     * [org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer.holds] allows. A scan of the
     * name index, which is narrower than the table; the source is read only for the names that match.
     */
    @Query(
        "SELECT name_normalized AS matchKey, xmltv_id AS xmltvId FROM epg_channel INDEXED BY idx_channel_name_norm " +
            "WHERE length(name_normalized) >= 4 " +
            "AND (instr(:normalized, name_normalized) > 0 OR instr(name_normalized, :normalized) > 0) " +
            "AND source_id IN (:sourceIds) ORDER BY source_id, rowid",
    )
    suspend fun findContaining(
        normalized: String,
        sourceIds: List<Long>,
    ): List<GuideChannelKeyRow>

    /** Every normalised name of 4 characters or more of [sourceIds]: level 6 for many items at once. */
    @Query(
        "SELECT name_normalized AS matchKey, xmltv_id AS xmltvId FROM epg_channel " +
            "WHERE source_id IN (:sourceIds) AND length(name_normalized) >= 4 ORDER BY source_id, rowid",
    )
    suspend fun getContainsCandidates(sourceIds: List<Long>): List<GuideChannelKeyRow>

    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM epg_channel c
        CROSS JOIN epg_programme p ON $CHANNEL_OF_P
        INNER JOIN epg_text t ON t.id = p.text_id
        WHERE c.xmltv_id IN (:channelIds)
          AND c.source_id IN (:sourceIds)
          AND p.end_epoch > :windowStart AND p.start_epoch <= :windowEnd
        ORDER BY p.start_epoch ASC
        """,
    )
    suspend fun getProgrammesForChannels(
        channelIds: List<String>,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
    ): List<EpgSearchResultRow>

    /**
     * The TV Guide's page query (GD4): the programmes of [channelIds] that overlap
     * [windowStart]..[windowEnd) — a programme straddling either edge is in, one ending exactly at
     * the start or starting exactly at the end is out. Only the columns the grid draws. Plan: each
     * asked channel by its primary key, then `SEARCH p USING INDEX idx_programme_dedup (source_id=?
     * AND channel_ref=? AND start_epoch<?)`, then its text by id.
     */
    @Query(
        """
        SELECT c.xmltv_id AS channelId, t.title AS title, t.description AS description,
               p.start_epoch AS startEpoch, p.end_epoch AS endEpoch
        FROM epg_channel c
        CROSS JOIN epg_programme p ON $CHANNEL_OF_P
        INNER JOIN epg_text t ON t.id = p.text_id
        WHERE c.xmltv_id IN (:channelIds)
          AND c.source_id IN (:sourceIds)
          AND p.end_epoch > :windowStart AND p.start_epoch < :windowEnd
        ORDER BY c.xmltv_id, p.start_epoch
        """,
    )
    suspend fun getProgrammesInWindow(
        channelIds: List<String>,
        sourceIds: List<Long>,
        windowStart: Long,
        windowEnd: Long,
    ): List<EpgWindowRow>

    /** The last end time [channelIds] have in the index at all; null when they have no programme. */
    @Query(
        "SELECT MAX(p.end_epoch) FROM epg_channel c CROSS JOIN epg_programme p ON $CHANNEL_OF_P " +
            "WHERE c.xmltv_id IN (:channelIds) AND c.source_id IN (:sourceIds)",
    )
    suspend fun getLatestEndForChannels(
        channelIds: List<String>,
        sourceIds: List<Long>,
    ): Long?

    @Query(
        """
        SELECT $ROW_COLUMNS
        FROM epg_channel c
        CROSS JOIN epg_programme p ON $CHANNEL_OF_P
        INNER JOIN epg_text t ON t.id = p.text_id
        WHERE c.xmltv_id IN (:channelIds)
          AND c.source_id IN (:sourceIds)
          AND p.start_epoch <= :nowEpoch AND p.end_epoch > :nowEpoch
        """,
    )
    suspend fun getNowPlayingForChannels(
        channelIds: List<String>,
        sourceIds: List<Long>,
        nowEpoch: Long,
    ): List<EpgSearchResultRow>

    @Query("DELETE FROM epg_programme WHERE source_id = :sourceId")
    suspend fun deleteProgrammesBySourceId(sourceId: Long)

    @Query("DELETE FROM epg_programme WHERE source_id IN (:sourceIds)")
    suspend fun deleteProgrammesBySourceIds(sourceIds: List<Long>)

    @Query("SELECT COUNT(*) FROM epg_programme WHERE source_id = :sourceId")
    suspend fun countProgrammesOfSource(sourceId: Long): Int

    /** Deletes up to [limit] of [sourceId]'s programmes; returns how many. See `EpgIndexer.clearSource`. */
    @Query("DELETE FROM epg_programme WHERE id IN (SELECT id FROM epg_programme WHERE source_id = :sourceId LIMIT :limit)")
    suspend fun deleteProgrammesOfSourceBatch(
        sourceId: Long,
        limit: Int,
    ): Int

    /** Deletes up to [limit] of [sourceId]'s texts (with their search index entries); returns how many. See `EpgIndexer.clearSource`. */
    @Query("DELETE FROM epg_text WHERE id IN (SELECT id FROM epg_text WHERE source_id = :sourceId LIMIT :limit)")
    suspend fun deleteTextsOfSourceBatch(
        sourceId: Long,
        limit: Int,
    ): Int

    /**
     * [sourceId]'s programmes that run past the next start on their channel end there instead —
     * guides list a live event until a fixed cut-off on top of the normal schedule (panel-a: 27 h NFL
     * games). Programmes sharing a start both end at the next later one. Uses the dedup index.
     */
    @Query(
        """
        UPDATE epg_programme SET end_epoch = (
            SELECT MIN(n.start_epoch) FROM epg_programme n
            WHERE n.source_id = epg_programme.source_id AND n.channel_ref = epg_programme.channel_ref
              AND n.start_epoch > epg_programme.start_epoch
        )
        WHERE source_id = :sourceId AND end_epoch > (
            SELECT MIN(n.start_epoch) FROM epg_programme n
            WHERE n.source_id = epg_programme.source_id AND n.channel_ref = epg_programme.channel_ref
              AND n.start_epoch > epg_programme.start_epoch
        )
        """,
    )
    suspend fun clipOverlaps(sourceId: Long): Int

    /** [clipOverlaps] on the staging table, before the swap. */
    @Query(
        """
        UPDATE epg_programme_staging SET end_epoch = (
            SELECT MIN(n.start_epoch) FROM epg_programme_staging n
            WHERE n.source_id = epg_programme_staging.source_id AND n.channel_ref = epg_programme_staging.channel_ref
              AND n.start_epoch > epg_programme_staging.start_epoch
        )
        WHERE source_id = :sourceId AND end_epoch > (
            SELECT MIN(n.start_epoch) FROM epg_programme_staging n
            WHERE n.source_id = epg_programme_staging.source_id AND n.channel_ref = epg_programme_staging.channel_ref
              AND n.start_epoch > epg_programme_staging.start_epoch
        )
        """,
    )
    suspend fun clipOverlapsStaging(sourceId: Long): Int

    @Query("SELECT COALESCE(MAX(id), 0) FROM epg_programme")
    suspend fun getMaxProgrammeId(): Long

    /**
     * [sourceId]'s programmes with an id up to [maxId]: after a direct ingest that took
     * [getMaxProgrammeId] first, the ones the new guide did not write again (REPLACE gives every
     * rewritten row a new, higher id).
     */
    @Query("DELETE FROM epg_programme WHERE source_id = :sourceId AND id <= :maxId")
    suspend fun deleteProgrammesOfSourceUpTo(
        sourceId: Long,
        maxId: Long,
    ): Int

    @Query("DELETE FROM epg_channel WHERE source_id = :sourceId")
    suspend fun deleteChannelsBySourceId(sourceId: Long)

    @Query("DELETE FROM epg_channel WHERE source_id IN (:sourceIds)")
    suspend fun deleteChannelsBySourceIds(sourceIds: List<Long>)

    /** Deletes the texts of [sourceIds]; with the index triggers in place, their search index entries too. */
    @Query("DELETE FROM epg_text WHERE source_id IN (:sourceIds)")
    suspend fun deleteTextsBySourceIds(sourceIds: List<Long>)

    @Transaction
    suspend fun deleteBySourceId(sourceId: Long) {
        deleteBySourceIds(listOf(sourceId))
    }

    /**
     * Every guide source with channels, programmes or texts in the index. The sources of the
     * airings and texts come one index seek each (ps, ts), not from a read of every row: this
     * runs at each start.
     */
    @Query(
        """
        WITH RECURSIVE
            ps(id) AS (SELECT MIN(source_id) FROM epg_programme
                       UNION ALL SELECT (SELECT MIN(source_id) FROM epg_programme WHERE source_id > ps.id) FROM ps WHERE ps.id IS NOT NULL),
            ts(id) AS (SELECT MIN(source_id) FROM epg_text
                       UNION ALL SELECT (SELECT MIN(source_id) FROM epg_text WHERE source_id > ts.id) FROM ts WHERE ts.id IS NOT NULL)
        SELECT source_id FROM epg_channel
        UNION SELECT id FROM ps WHERE id IS NOT NULL
        UNION SELECT id FROM ts WHERE id IS NOT NULL
        """,
    )
    suspend fun getIndexedSourceIds(): List<Long>

    /** Deletes all the channels, airings and texts of [sourceIds]. */
    @Transaction
    suspend fun deleteBySourceIds(sourceIds: List<Long>) {
        deleteProgrammesBySourceIds(sourceIds)
        deleteChannelsBySourceIds(sourceIds)
        deleteTextsBySourceIds(sourceIds)
    }

    @Query("SELECT * FROM epg_index_metadata WHERE id = 1")
    suspend fun getMetadata(): EpgIndexMetadata?

    @Query("SELECT COUNT(*) FROM epg_programme")
    suspend fun getProgrammeCount(): Int

    @Query("SELECT COUNT(*) FROM epg_channel")
    suspend fun getChannelCount(): Int

    @Query("SELECT MAX(end_epoch) FROM epg_programme WHERE source_id = :sourceId")
    suspend fun getLatestProgrammeEndTimeForSource(sourceId: Long): Long?
}

/** A guide channel found by one match key: the key and the channel's guide id. */
data class GuideChannelKeyRow(
    val matchKey: String,
    val xmltvId: String,
)

/** A guide channel's id and its number in its source ([EpgChannelEntity.channelRef]). */
data class ChannelRefRow(
    val xmltvId: String,
    val channelRef: Int,
)

/** One programme of [EpgIndexDao.getProgrammesInWindow]: what a guide cell draws. */
data class EpgWindowRow(
    val channelId: String,
    val title: String,
    val description: String?,
    val startEpoch: Long,
    val endEpoch: Long,
)
