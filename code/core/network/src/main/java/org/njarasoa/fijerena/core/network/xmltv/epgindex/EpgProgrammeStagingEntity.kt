package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Mirrors [EpgProgrammeEntity] for a staged refresh. [textId] is a live text (`epg_text.id`) when
 * it is above 0, and the staging text `-textId` (`epg_text_staging.id`) when it is below 0: the
 * swap gives the staging texts their live ids.
 */
@Entity(
    tableName = "epg_programme_staging",
    indices = [
        // Leads with the source, so it also serves the per-source staging reads and deletes.
        Index(value = ["source_id", "channel_ref", "start_epoch"], name = "idx_programme_staging_dedup", unique = true),
    ],
)
data class EpgProgrammeStagingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "channel_ref")
    val channelRef: Int,
    @ColumnInfo(name = "text_id")
    val textId: Long,
    @ColumnInfo(name = "start_epoch")
    val startEpoch: Long,
    @ColumnInfo(name = "end_epoch")
    val endEpoch: Long,
)
