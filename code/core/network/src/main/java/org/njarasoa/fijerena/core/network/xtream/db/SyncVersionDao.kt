package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import org.njarasoa.fijerena.core.network.sync.SyncKind

/**
 * Reads of [SyncVersionEntity]; local changes are written by [XtreamSyncTriggers], and by [queue] for a
 * value kept outside this database.
 */
@Dao
interface SyncVersionDao {
    /** How many versions wait to be pushed: the total a push shows (the sync progress plan). */
    @Query("SELECT COUNT(*) FROM sync_version WHERE pending = 1")
    suspend fun countPending(): Int

    /** Local changes not yet sent, oldest first — the order the sync client sends them in. */
    @Query("SELECT * FROM sync_version WHERE pending = 1 ORDER BY hlc ASC LIMIT :limit")
    suspend fun getPending(limit: Int): List<SyncVersionEntity>

    @Query(
        "SELECT * FROM sync_version WHERE providerId = :providerId AND profileId = :profileId " +
            "AND kind = :kind AND itemId = :itemId AND contentType = :contentType",
    )
    suspend fun get(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
    ): SyncVersionEntity?

    @Query("SELECT hlc FROM sync_clock WHERE id = ${SyncClockEntity.SINGLE_ROW}")
    suspend fun clock(): Long

    // --- Applying records received from another device (live sync phase 5) ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(version: SyncVersionEntity)

    /** A received clock value: this device's next change must come after it. */
    @Query("UPDATE sync_clock SET hlc = MAX(hlc, :remote) WHERE id = ${SyncClockEntity.SINGLE_ROW}")
    suspend fun receive(remote: Long)

    /** While set, [XtreamSyncTriggers] queue nothing — see [SyncClockEntity.applying]. */
    @Query("UPDATE sync_clock SET applying = :applying WHERE id = ${SyncClockEntity.SINGLE_ROW}")
    suspend fun setApplying(applying: Boolean)

    /** A received "clear watch history": drops the watch rows whose own version is older than [before]. */
    @Query(
        "DELETE FROM watch_state WHERE providerId = :providerId AND profileId = :profileId AND NOT EXISTS (" +
            "SELECT 1 FROM sync_version v WHERE v.providerId = watch_state.providerId AND v.profileId = watch_state.profileId " +
            "AND v.kind = 'watch' AND v.itemId = watch_state.itemId AND v.contentType = watch_state.contentType " +
            "AND v.hlc >= :before)",
    )
    suspend fun deleteWatchOlderThan(
        providerId: Long,
        profileId: String,
        before: Long,
    )

    @Query("DELETE FROM sync_version WHERE providerId = :providerId AND profileId = :profileId AND kind = 'watch' AND hlc < :before")
    suspend fun deleteWatchVersionsOlderThan(
        providerId: Long,
        profileId: String,
        before: Long,
    )

    /** Sent: no longer pending — unless it changed again meanwhile ([hlc] no longer matches). */
    @Query(
        "UPDATE sync_version SET pending = 0 WHERE providerId = :providerId AND profileId = :profileId " +
            "AND kind = :kind AND itemId = :itemId AND contentType = :contentType AND hlc = :hlc",
    )
    suspend fun markSent(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
        hlc: Long,
    )

    @Query(
        "DELETE FROM sync_version WHERE providerId = :providerId AND profileId = :profileId " +
            "AND kind = :kind AND itemId = :itemId AND contentType = :contentType",
    )
    suspend fun deleteVersion(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
    )

    @Query("SELECT EXISTS(SELECT 1 FROM sync_version WHERE pending = 1)")
    suspend fun hasPending(): Boolean

    /** Pending changes other than watch progress, which is pushed at most once a minute while playing. */
    @Query("SELECT EXISTS(SELECT 1 FROM sync_version WHERE pending = 1 AND kind != 'watch')")
    suspend fun hasPendingBeyondWatch(): Boolean

    /** Linking to a server: it has seen nothing from here yet. */
    @Query("UPDATE sync_version SET pending = 1")
    suspend fun markAllPending()

    // --- Seeding: on linking, everything that already exists is queued once, at its own time. ---

    @Query(
        "INSERT OR IGNORE INTO sync_version SELECT providerId, profileId, 'watch', itemId, contentType, " +
            "MAX(updatedAt, COALESCE(lastPlayedAt, 0)), 1 FROM watch_state",
    )
    suspend fun seedWatch()

    @Query(
        "INSERT OR IGNORE INTO sync_version SELECT providerId, profileId, " +
            "CASE kind WHEN 'CATEGORY' THEN 'favorite_category' ELSE 'favorite_stream' END, itemId, contentType, createdAt, 1 " +
            "FROM favorite_state",
    )
    suspend fun seedFavorites()

    @Query(
        "INSERT OR IGNORE INTO sync_version SELECT ${SyncKind.WANTED_PROVIDER_ID}, profileId, " +
            "'${SyncKind.WANTED}', tmdbId, contentType, " +
            "MAX(addedAt, COALESCE(notifiedAt, 0), COALESCE(seenAt, 0)), 1 FROM wanted_title",
    )
    suspend fun seedWanted()

    @Query(
        "INSERT OR IGNORE INTO sync_version SELECT ${SyncKind.FOLLOWED_SPORT_PROVIDER_ID}, profileId, " +
            "'${SyncKind.FOLLOWED_SPORT}', itemId, kind || ':' || source, createdAt, 1 FROM followed_sport",
    )
    suspend fun seedFollowedSports()

    @Query(
        "INSERT OR IGNORE INTO sync_version SELECT providerId, profileId, kind, itemId, contentType, deletedAt, 1 FROM sync_tombstone",
    )
    suspend fun seedTombstones()

    // --- Values kept outside this database: a Jellyfin track choice (SyncKind.TRACK_CHOICE) ---

    @Query(
        "UPDATE sync_clock SET hlc = MAX(CAST(ROUND((julianday('now') - 2440587.5) * 86400000) AS INTEGER), hlc + 1) " +
            "WHERE id = ${SyncClockEntity.SINGLE_ROW}",
    )
    suspend fun tick()

    @Query(
        "INSERT OR REPLACE INTO sync_version (providerId, profileId, kind, itemId, contentType, hlc, pending) " +
            "VALUES (:providerId, :profileId, :kind, :itemId, :contentType, " +
            "(SELECT hlc FROM sync_clock WHERE id = ${SyncClockEntity.SINGLE_ROW}), 1)",
    )
    suspend fun insertAtClock(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
    )

    /** Queues one key, whose value no trigger sees, at the next tick of the sync clock. */
    @Transaction
    suspend fun queue(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
    ) {
        tick()
        insertAtClock(providerId, profileId, kind, itemId, contentType)
    }

    /** Linking: queues a value kept outside this database at its own change time, unless it has a version. */
    @Query(
        "INSERT OR IGNORE INTO sync_version (providerId, profileId, kind, itemId, contentType, hlc, pending) " +
            "VALUES (:providerId, :profileId, :kind, :itemId, :contentType, :hlc, 1)",
    )
    suspend fun seed(
        providerId: Long,
        profileId: String,
        kind: String,
        itemId: String,
        contentType: String,
        hlc: Long,
    )

    /** Versions of a provider being deleted: its own tombstone covers them. */
    @Query("DELETE FROM sync_version WHERE providerId = :providerId")
    suspend fun deleteForProvider(providerId: Long)

    /** Versions of a profile being deleted: its own tombstone covers them. */
    @Query("DELETE FROM sync_version WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}
