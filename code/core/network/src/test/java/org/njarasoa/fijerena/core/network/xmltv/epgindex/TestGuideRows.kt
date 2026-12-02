package org.njarasoa.fijerena.core.network.xmltv.epgindex

/** A guide channel for [writeGuide]. */
internal data class TestChannel(
    val xmltvId: String,
    val displayName: String,
    val sourceId: Long,
)

/** An airing for [writeGuide], on the channel [channelId] of [sourceId]. */
internal data class TestAiring(
    val channelId: String,
    val title: String,
    val startEpoch: Long,
    val endEpoch: Long,
    val sourceId: Long,
    val description: String? = null,
    val category: String? = null,
)

/**
 * Writes guide rows straight into the live tables for a test, as a direct import does: each
 * channel gets the next number of its source, each airing the id of its text ([GuideTexts], one
 * text per distinct text and source), then the search index is built again.
 */
internal fun EpgIndexDatabase.writeGuide(
    channels: List<TestChannel>,
    airings: List<TestAiring>,
) {
    val sdb = openHelper.writableDatabase
    val refs = HashMap<Pair<Long, String>, Int>()
    sdb.beginTransaction()
    try {
        for (channel in channels) {
            val ref = refs.count { it.key.first == channel.sourceId } + 1
            refs[channel.sourceId to channel.xmltvId] = ref
            val row = EpgChannelEntity(channel.xmltvId, channel.displayName, sourceId = channel.sourceId, channelRef = ref)
            sdb.execSQL(
                "INSERT INTO epg_channel (xmltv_id, display_name, source_id, channel_ref, xmltv_id_lower, name_normalized) " +
                    "VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(row.xmltvId, row.displayName, row.sourceId, ref, row.xmltvIdLower, row.nameNormalized),
            )
        }
        for (airing in airings) {
            val ref = refs.getValue(airing.sourceId to airing.channelId)
            val textId =
                GuideTexts(
                    sdb,
                    airing.sourceId,
                    staging = false,
                ).use { it.idOf(airing.title, airing.description, airing.category) }
            sdb.execSQL(
                "INSERT INTO epg_programme (source_id, channel_ref, text_id, start_epoch, end_epoch) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any>(airing.sourceId, ref, textId, airing.startEpoch, airing.endEpoch),
            )
        }
        sdb.setTransactionSuccessful()
    } finally {
        sdb.endTransaction()
    }
    sdb.execSQL("INSERT INTO epg_text_fts(epg_text_fts) VALUES('rebuild')")
}
