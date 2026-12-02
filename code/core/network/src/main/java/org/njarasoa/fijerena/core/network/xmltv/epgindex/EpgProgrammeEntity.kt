package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One airing in the guide (v21, the guide database footprint plan). Its channel is the guide
 * channel with the same [sourceId] and [channelRef] (`epg_channel.channel_ref`), and its title and
 * description are the text [textId] (`epg_text`): an airing stores no text of its own.
 */
@Entity(
    tableName = "epg_programme",
    indices = [
        // Leads with the source, so it also serves the per-source reads and deletes.
        Index(value = ["source_id", "channel_ref", "start_epoch"], name = "idx_programme_dedup", unique = true),
        Index(value = ["end_epoch"], name = "idx_programme_end"),
        // From a text that the search index finds to its airings.
        Index(value = ["text_id"], name = "idx_programme_text"),
    ],
)
data class EpgProgrammeEntity(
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
