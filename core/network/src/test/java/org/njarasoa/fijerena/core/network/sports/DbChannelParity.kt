package org.njarasoa.fijerena.core.network.sports

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndex
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndexDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity

/**
 * Matches a game both ways: on the channel list in memory ([ListChannelSource]) and on the same
 * channels written to a catalogue database and read through the channel index ([DbChannelSource]).
 * The two must give the same channels, in the same order, found the same way (the channel index
 * plan, CI-Q2). Needs Robolectric for the databases.
 */
internal object DbChannelParity {
    suspend fun matchBothWays(
        guide: GuideLookup,
        game: SportsGame,
        channels: List<LiveChannel>,
    ): List<GameChannel> {
        val fromList = GameChannelMatcher(guide).match(game, channels)
        val fromIndex = withIndex(channels) { source -> GameChannelMatcher(guide).match(game, source) }
        assertEquals("The channel index matched differently from the list", fromList, fromIndex)
        return fromList
    }

    /** Runs [block] on a [DbChannelSource] over [channels]: each source's channels in their list order. */
    suspend fun <T> withIndex(
        channels: List<LiveChannel>,
        block: suspend (LiveChannelSource) -> T,
    ): T {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalogue = Room.inMemoryDatabaseBuilder(context, XtreamDatabase::class.java).allowMainThreadQueries().build()
        val index = ChannelIndexDatabase(context, name = null)
        try {
            val providerIds = channels.map { it.providerId }.distinct()
            catalogue.streamDao().insertAll(
                channels.withIndex().map { (i, c) ->
                    XtreamStreamEntity(
                        streamId = c.streamId,
                        providerId = c.providerId,
                        type = XtreamStreamEntity.TYPE_LIVE,
                        num = i,
                        name = c.name,
                        streamType = "live",
                        epgChannelId = c.epgChannelId,
                        categoryId = c.categoryId,
                        excluded = c.hidden,
                    )
                },
            )
            providerIds.forEach { ChannelIndex.build(index, catalogue, it, "test") }
            return block(DbChannelSource(index, catalogue.streamDao(), providerIds, emptyMap()))
        } finally {
            index.close()
            catalogue.close()
        }
    }
}
