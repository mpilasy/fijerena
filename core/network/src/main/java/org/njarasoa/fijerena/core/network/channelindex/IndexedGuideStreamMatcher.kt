package org.njarasoa.fijerena.core.network.channelindex

import android.content.Context
import org.njarasoa.fijerena.core.network.sports.guideChannel
import org.njarasoa.fijerena.core.network.xmltv.EpgBrowserMatchedStream
import org.njarasoa.fijerena.core.network.xmltv.GuideStreamMatcher
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao
import java.util.concurrent.ConcurrentHashMap

/**
 * A [GuideStreamMatcher] on the channel index: [guideChannel] finds the stream, and only that
 * stream is read from the catalogue. Nothing is built from all of the source's channels. Each
 * guide channel is looked up once. The keys must be fresh (ChannelIndex.ensureFresh).
 */
class IndexedGuideStreamMatcher internal constructor(
    private val index: ChannelIndexDatabase,
    private val streams: XtreamStreamDao,
    private val providerId: Long,
) : GuideStreamMatcher {
    /** A looked-up result, null included (ConcurrentHashMap keeps no null value). */
    private class Found(
        val stream: EpgBrowserMatchedStream?,
    )

    private val memo = ConcurrentHashMap<Pair<String, String>, Found>()

    override fun match(
        channelId: String,
        channelName: String,
    ): EpgBrowserMatchedStream? =
        memo
            .getOrPut(channelId to channelName) {
                val found = guideChannel(index, providerId, channelId, channelName)
                Found(
                    found?.let { streams.getLiveChannelRowsByIds(providerId, listOf(it.streamId)).firstOrNull() }?.let { row ->
                        EpgBrowserMatchedStream(
                            streamId = row.streamId,
                            streamName = row.name,
                            categoryId = row.categoryId,
                            excluded = row.excluded,
                            providerId = row.providerId,
                        )
                    },
                )
            }.stream

    companion object {
        /** The matcher of [providerId]'s channels; see [ChannelIndex.ensureFresh] first. */
        fun of(
            context: Context,
            providerId: Long,
        ): IndexedGuideStreamMatcher =
            IndexedGuideStreamMatcher(
                ChannelIndex.database(context.applicationContext),
                XtreamDatabase.getInstance(context.applicationContext).streamDao(),
                providerId,
            )
    }
}
