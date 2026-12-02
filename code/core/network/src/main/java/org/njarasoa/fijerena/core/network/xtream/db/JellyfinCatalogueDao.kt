package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Dao
import androidx.room.Query

/** A catalogue row of a Jellyfin source in a local id slot: its server id and content hash. */
data class JellyfinSlotRow(
    val localId: Int,
    val serverItemId: String?,
    val contentHash: Int,
)

/** A catalogue row of a Jellyfin source as the removal pass and the id translation read it. */
data class JellyfinSweepRow(
    val localId: Int,
    val serverItemId: String?,
    val categoryId: String,
)

/** An episode row of a Jellyfin source as the removal pass reads it: [id] is the local id as text. */
data class JellyfinEpisodeSweepRow(
    val id: String,
    val serverItemId: String?,
)

/**
 * The queries of the Jellyfin catalogue sync (JellyfinCatalogueSync) on the shared catalogue
 * tables. Every read goes by primary key, as `serverItemId` has no index (the Jellyfin merge plan,
 * JM-D4): the local id slots of a page, or the next rows after a key for the removal pass.
 */
@Dao
interface JellyfinCatalogueDao {
    @Query(
        "SELECT streamId AS localId, serverItemId, contentHash FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)",
    )
    fun streamSlots(
        providerId: Long,
        type: String,
        ids: List<Int>,
    ): List<JellyfinSlotRow>

    @Query("SELECT seriesId AS localId, serverItemId, contentHash FROM xtream_series WHERE providerId = :providerId AND seriesId IN (:ids)")
    fun seriesSlots(
        providerId: Long,
        ids: List<Int>,
    ): List<JellyfinSlotRow>

    @Query("SELECT id, serverItemId, contentHash FROM xtream_episodes WHERE providerId = :providerId AND id IN (:ids)")
    fun episodeSlots(
        providerId: Long,
        ids: List<String>,
    ): List<JellyfinEpisodeSlotRow>

    /** The film rows in the local id slots [ids], with their server id and library: the id translation of JellyfinItemIds. */
    @Query(
        "SELECT streamId AS localId, serverItemId, categoryId FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)",
    )
    fun streamRows(
        providerId: Long,
        type: String,
        ids: List<Int>,
    ): List<JellyfinSweepRow>

    /** As [streamRows], for shows. */
    @Query("SELECT seriesId AS localId, serverItemId, categoryId FROM xtream_series WHERE providerId = :providerId AND seriesId IN (:ids)")
    fun seriesRows(
        providerId: Long,
        ids: List<Int>,
    ): List<JellyfinSweepRow>

    @Query(
        "SELECT streamId AS localId, serverItemId, categoryId FROM xtream_streams " +
            "WHERE providerId = :providerId AND type = :type AND streamId > :after ORDER BY streamId LIMIT :limit",
    )
    fun streamsAfter(
        providerId: Long,
        type: String,
        after: Int,
        limit: Int,
    ): List<JellyfinSweepRow>

    @Query(
        "SELECT seriesId AS localId, serverItemId, categoryId FROM xtream_series " +
            "WHERE providerId = :providerId AND seriesId > :after ORDER BY seriesId LIMIT :limit",
    )
    fun seriesAfter(
        providerId: Long,
        after: Int,
        limit: Int,
    ): List<JellyfinSweepRow>

    @Query("SELECT id, serverItemId FROM xtream_episodes WHERE providerId = :providerId AND id > :after ORDER BY id LIMIT :limit")
    fun episodesAfter(
        providerId: Long,
        after: String,
        limit: Int,
    ): List<JellyfinEpisodeSweepRow>

    @Query("UPDATE xtream_streams SET categoryId = :categoryId WHERE providerId = :providerId AND type = :type AND streamId IN (:ids)")
    fun moveStreams(
        providerId: Long,
        type: String,
        ids: List<Int>,
        categoryId: String,
    )

    @Query("UPDATE xtream_series SET categoryId = :categoryId WHERE providerId = :providerId AND seriesId IN (:ids)")
    fun moveSeries(
        providerId: Long,
        ids: List<Int>,
        categoryId: String,
    )

    @Query("DELETE FROM xtream_series WHERE providerId = :providerId AND seriesId IN (:ids)")
    fun deleteSeries(
        providerId: Long,
        ids: List<Int>,
    )

    @Query("DELETE FROM xtream_episodes WHERE providerId = :providerId AND id IN (:ids)")
    fun deleteEpisodes(
        providerId: Long,
        ids: List<String>,
    )

    @Query(
        "SELECT (SELECT COUNT(*) FROM xtream_streams WHERE providerId = :providerId) + " +
            "(SELECT COUNT(*) FROM xtream_series WHERE providerId = :providerId) + " +
            "(SELECT COUNT(*) FROM xtream_episodes WHERE providerId = :providerId)",
    )
    fun countRows(providerId: Long): Int
}

/** As [JellyfinSlotRow], for an episode: [id] is the local id as text. */
data class JellyfinEpisodeSlotRow(
    val id: String,
    val serverItemId: String?,
    val contentHash: Int,
)
