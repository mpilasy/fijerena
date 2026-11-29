package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer

@Entity(
    tableName = "epg_channel_staging",
    primaryKeys = ["xmltv_id", "source_id"],
    indices = [
        // Backs EpgIndexDao's per-source staging queries (clearStagingChannelsForSources,
        // transferChannelsFromStaging): source_id is the second column of the primary key.
        Index(value = ["source_id"], name = "idx_channel_staging_source"),
    ],
)
data class EpgChannelStagingEntity(
    @ColumnInfo(name = "xmltv_id")
    val xmltvId: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "icon_url")
    val iconUrl: String? = null,
    @ColumnInfo(name = "source_id")
    val sourceId: Long = 0,
    // The match keys of EpgChannelEntity; the swap copies them to epg_channel.
    @ColumnInfo(name = "xmltv_id_lower", defaultValue = "")
    val xmltvIdLower: String = xmltvId.lowercase(),
    @ColumnInfo(name = "name_normalized", defaultValue = "")
    val nameNormalized: String = ChannelNameNormalizer.normalize(displayName),
)

fun EpgChannelStagingEntity.toPrimary() =
    EpgChannelEntity(
        xmltvId = xmltvId,
        displayName = displayName,
        iconUrl = iconUrl,
        sourceId = sourceId,
        xmltvIdLower = xmltvIdLower,
        nameNormalized = nameNormalized,
    )

fun EpgChannelEntity.toStaging() =
    EpgChannelStagingEntity(
        xmltvId = xmltvId,
        displayName = displayName,
        iconUrl = iconUrl,
        sourceId = sourceId,
        xmltvIdLower = xmltvIdLower,
        nameNormalized = nameNormalized,
    )
