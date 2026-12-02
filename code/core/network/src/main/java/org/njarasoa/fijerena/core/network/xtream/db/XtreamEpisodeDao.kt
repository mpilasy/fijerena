package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapColumn
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.njarasoa.fijerena.core.player.domain.ContentType

@Dao
interface XtreamEpisodeDao {
    @Query("SELECT * FROM xtream_episodes WHERE providerId = :providerId AND seriesId = :seriesId ORDER BY season ASC, episodeNum ASC")
    fun getEpisodes(
        providerId: Long,
        seriesId: Int,
    ): List<XtreamEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(episodes: List<XtreamEpisodeEntity>)

    @Query("DELETE FROM xtream_episodes WHERE providerId = :providerId")
    fun deleteAll(providerId: Long)

    @Query("DELETE FROM xtream_episodes WHERE providerId = :providerId AND seriesId = :seriesId")
    fun deleteBySeriesId(
        providerId: Long,
        seriesId: Int,
    )

    @Query("SELECT id, contentHash FROM xtream_episodes WHERE providerId = :providerId AND seriesId = :seriesId")
    fun getEpisodeHashes(
        providerId: Long,
        seriesId: Int,
    ): Map<
        @MapColumn(columnName = "id")
        String,
        @MapColumn(columnName = "contentHash")
        Int,
    >

    @Query("SELECT COUNT(*) FROM xtream_episodes WHERE providerId = :providerId")
    fun countEpisodes(providerId: Long): Int

    @Query("SELECT * FROM xtream_episodes WHERE providerId = :providerId AND id = :episodeId LIMIT 1")
    suspend fun getEpisode(
        providerId: Long,
        episodeId: String,
    ): XtreamEpisodeEntity?

    /**
     * An episode's series, for a manual watched mark (Phase 6, the watch state durable storage plan)
     * on an episode with no `watch_state` row: without a `seriesId`, the `seriesId IS NOT NULL`
     * filter of `getSeriesCompletedCounts` drops the row from the series' progress.
     */
    @Query("SELECT seriesId FROM xtream_episodes WHERE providerId = :providerId AND id = :episodeId LIMIT 1")
    suspend fun getSeriesIdForEpisode(
        providerId: Long,
        episodeId: String,
    ): Int?

    // Denominator for the series-row watch bar: how many episodes each cached series has.
    // Only covers series whose detail has been opened at least once, which is exactly the set
    // that can have completed episodes in watch history.
    @Query("SELECT seriesId, COUNT(*) AS episodeCount FROM xtream_episodes WHERE providerId = :providerId GROUP BY seriesId")
    fun countEpisodesBySeries(
        providerId: Long,
    ): Map<
        @MapColumn(columnName = "seriesId")
        Int,
        @MapColumn(columnName = "episodeCount")
        Int,
    >

    /**
     * Phase 5 dedup (the watch state durable storage plan). Language variants of a show are
     * separate `xtream_series` rows, each with its own episode list, so the key is
     * `(season, episodeNum)` under a sibling series with *this* series' `tmdbId`, not
     * `XtreamEpisodeEntity.tmdbId` (panels leave it NULL or fill it with the series id).
     * `xtream_series` finds the siblings, then `xtream_episodes` their matching rows. The sibling
     * set includes [seriesId] itself, so a directly completed episode matches too. A series with no
     * `tmdbId` gives no dedup.
     *
     * The siblings are in every source of [sourceIds] (the profile's Xtream sources, the watched
     * on every copy change): an episode completed on one source shows watched in another's copy
     * of the show. Episode ids differ per source, so only the show's `tmdbId` and the numbers
     * match. A NULL season or an episode number of 0 (what a panel that sends none gives) never
     * matches. The rows returned are [providerId]'s only. Read-only.
     *
     * The `CROSS JOIN`s fix the loop order, as SQLite has no table statistics here: the sibling
     * series by the `(providerId, tmdbId)` index, their episodes by `(seriesId, providerId)`, each
     * episode's `watch_state` row by primary key, then [seriesId]'s episode with the same numbers.
     * The work grows with the show's copies, not with the profile's history or the catalogue.
     * `episodeNum <> 0`, not `> 0`: SQLite carries a range over to `e2.episodeNum` and then reads
     * every episode of the season in the source.
     */
    @Query(
        "SELECT DISTINCT e2.id AS itemId " +
            "FROM xtream_series s2 " +
            "CROSS JOIN xtream_episodes sib ON sib.seriesId = s2.seriesId AND sib.providerId = s2.providerId " +
            "CROSS JOIN watch_state w ON w.providerId = sib.providerId AND w.profileId = :profileId " +
            "AND w.itemId = sib.id AND w.contentType = '${ContentType.TV_SHOWS}' " +
            "CROSS JOIN xtream_episodes e2 ON e2.providerId = :providerId AND e2.seriesId = :seriesId " +
            "AND e2.season = sib.season AND e2.episodeNum = sib.episodeNum " +
            "WHERE s2.providerId IN (:sourceIds) " +
            "AND s2.tmdbId = (" +
            "SELECT s1.tmdbId FROM xtream_series s1 WHERE s1.providerId = :providerId AND s1.seriesId = :seriesId" +
            ") " +
            "AND w.isCompleted = 1 AND sib.episodeNum <> 0",
    )
    suspend fun getSiblingCompletedEpisodeIds(
        providerId: Long,
        sourceIds: List<Long>,
        profileId: String,
        seriesId: Int,
    ): List<String>

    /**
     * Numerator for the series-row watch bar with Phase 5 dedup: [getSiblingCompletedEpisodeIds]
     * for every cached series at once, so a show watched through another language variant, or on
     * another source of [sourceIds], does not read 0% on its row.
     *
     * A CTE, not the `EXISTS` form, as it covers every series: driving from `watch_state` (few
     * completed rows) keeps it index-only. On a 47,552-series catalogue the `EXISTS` shape took
     * 223 ms, this one 0.1 ms. The `CROSS JOIN`s keep that order: each done episode finds
     * [providerId]'s copies of its show by the `(providerId, tmdbId)` index, not by reading every
     * stored episode of [providerId].
     *
     * Counts `DISTINCT (season, episodeNum)`, so a series that lists an episode twice cannot exceed
     * its denominator from [countEpisodesBySeries], which counts rows (a guard; none seen).
     *
     * Series with a NULL `tmdbId` are absent and keep the caller's count without dedup. Episodes
     * with no numbers (a NULL season, episode 0) match nothing, as in [getSiblingCompletedEpisodeIds].
     */
    @Query(
        "WITH done AS (" +
            "SELECT s.tmdbId AS tmdbId, sib.season AS season, sib.episodeNum AS episodeNum " +
            "FROM watch_state w " +
            "JOIN xtream_episodes sib ON sib.providerId = w.providerId AND sib.id = w.itemId " +
            "JOIN xtream_series s ON s.providerId = sib.providerId AND s.seriesId = sib.seriesId " +
            "WHERE w.providerId IN (:sourceIds) AND w.profileId = :profileId " +
            "AND w.contentType = '${ContentType.TV_SHOWS}' " +
            "AND w.isCompleted = 1 AND s.tmdbId IS NOT NULL " +
            "AND sib.season IS NOT NULL AND sib.episodeNum <> 0 " +
            "GROUP BY s.tmdbId, sib.season, sib.episodeNum" +
            ") " +
            "SELECT e.seriesId AS seriesId, " +
            "COUNT(DISTINCT e.season || '/' || e.episodeNum) AS completed " +
            "FROM done d " +
            "CROSS JOIN xtream_series s2 ON s2.providerId = :providerId AND s2.tmdbId = d.tmdbId " +
            "CROSS JOIN xtream_episodes e ON e.providerId = s2.providerId AND e.seriesId = s2.seriesId " +
            "AND e.season = d.season AND e.episodeNum = d.episodeNum " +
            "GROUP BY e.seriesId",
    )
    suspend fun getSiblingCompletedCountsBySeries(
        providerId: Long,
        sourceIds: List<Long>,
        profileId: String,
    ): Map<
        @MapColumn(columnName = "seriesId")
        Int,
        @MapColumn(columnName = "completed")
        Int,
    >

    /**
     * Phase 6 unwatched, episode form of [org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao.clearGroupCompletion].
     * Same two-level join as [getSiblingCompletedEpisodeIds]: [itemId]'s `(season, episodeNum)` in
     * every sibling series with its series' `tmdbId`. The target is in its own sibling set, so its
     * own row is cleared too, as the direct `markUnwatched` call does.
     *
     * A title is one thing across its copies: the sibling series are in every source of
     * [sourceIds] (the profile's Xtream sources, as [getSiblingCompletedEpisodeIds] reads them).
     * The match is the read's: the show's `tmdbId`, season and episode number; an episode with a
     * NULL season or episode 0 clears no sibling. Only completed rows change, and only their flag:
     * a position stays, as for the pressed copy. The sync triggers queue each changed row.
     */
    @Query(
        "UPDATE watch_state SET isCompleted = 0, updatedAt = :now " +
            "WHERE providerId IN (:sourceIds) AND profileId = :profileId " +
            "AND contentType = '${ContentType.TV_SHOWS}' AND isCompleted = 1 " +
            "AND (providerId, itemId) IN (" +
            "SELECT sib.providerId, sib.id FROM xtream_episodes target " +
            "CROSS JOIN xtream_series s1 ON s1.providerId = target.providerId AND s1.seriesId = target.seriesId " +
            "CROSS JOIN xtream_series s2 ON s2.providerId IN (:sourceIds) AND s2.tmdbId = s1.tmdbId " +
            "CROSS JOIN xtream_episodes sib ON sib.seriesId = s2.seriesId AND sib.providerId = s2.providerId " +
            "AND sib.season = target.season AND sib.episodeNum = target.episodeNum " +
            "WHERE target.providerId = :providerId AND target.id = :itemId AND target.episodeNum <> 0" +
            ")",
    )
    suspend fun clearGroupCompletion(
        providerId: Long,
        sourceIds: List<Long>,
        profileId: String,
        itemId: String,
        now: Long,
    )

    // Fills a missing plot only (Xtream rarely sends episode synopses); never overwrites one.
    @Query(
        "UPDATE xtream_episodes SET plot = :plot, plotFetchedAt = :fetchedAt " +
            "WHERE id = :id AND providerId = :providerId AND (plot IS NULL OR plot = '')",
    )
    fun updateOverviewIfBlank(
        providerId: Long,
        id: String,
        plot: String,
        fetchedAt: Long,
    )
}
