package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer

@Entity(
    tableName = "epg_channel",
    primaryKeys = ["xmltv_id", "source_id"],
    indices = [
        Index(value = ["source_id"], name = "idx_channel_source"),
        // The match keys of GuideChannelLookup (added v19). The name pair also finds a display
        // name: two equal names have equal normalised names.
        Index(value = ["xmltv_id_lower"], name = "idx_channel_id_lower"),
        Index(value = ["name_normalized", "display_name"], name = "idx_channel_name_norm"),
    ],
)
data class EpgChannelEntity(
    @ColumnInfo(name = "xmltv_id")
    val xmltvId: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "icon_url")
    val iconUrl: String? = null,
    @ColumnInfo(name = "source_id")
    val sourceId: Long = 0,
    // The match keys. They are written with the channel when the guide is indexed (and by
    // MIGRATION_18_19 and MIGRATION_19_20 for older rows), so a match does not normalise each guide
    // channel again.
    @ColumnInfo(name = "xmltv_id_lower", defaultValue = "")
    val xmltvIdLower: String = xmltvId.lowercase(),
    @ColumnInfo(name = "name_normalized", defaultValue = "")
    val nameNormalized: String = ChannelNameNormalizer.normalize(displayName),
)
