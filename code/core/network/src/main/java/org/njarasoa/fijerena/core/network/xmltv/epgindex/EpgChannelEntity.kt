package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer

@Entity(
    tableName = "epg_channel",
    primaryKeys = ["xmltv_id", "source_id"],
    indices = [
        // An airing names its channel by (source_id, channel_ref) (added v21). It leads with the
        // source, so it also serves the per-source deletes (idx_channel_source before v21).
        Index(value = ["source_id", "channel_ref"], name = "idx_channel_ref", unique = true),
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
    // The channel's number in its guide source, which its airings keep in place of xmltv_id. The
    // import gives it (EpgIndexer's ChannelRefs); unique in the source.
    @ColumnInfo(name = "channel_ref")
    val channelRef: Int,
    // The match keys. They are written with the channel when the guide is indexed, so a match does
    // not normalise each guide channel again.
    @ColumnInfo(name = "xmltv_id_lower", defaultValue = "")
    val xmltvIdLower: String = xmltvId.lowercase(),
    @ColumnInfo(name = "name_normalized", defaultValue = "")
    val nameNormalized: String = ChannelNameNormalizer.normalize(displayName),
)
