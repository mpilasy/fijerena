package org.njarasoa.fijerena.core.network.sports

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndex
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xmltv.GuideScope
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity

/**
 * The live channels a game is matched to: the channels of the profile in use, of every source that
 * can have channels, hidden as the guide search hides them (an excluded channel, or one in a hidden
 * live category). [source] answers the matcher's lookups from the channel index (see the channel
 * index plan): nothing is built from, or kept of, every channel. The channels are read without
 * their logos, which only the few channels of a game need ([withIcons]).
 */
object SportsChannels {
    /**
     * The profile's channels for [GameChannelMatcher]: lookups on the channel index. While a source's
     * keys are first built (after this update, or for a new source), every channel read at once
     * instead, the old way, for this call only.
     */
    suspend fun source(context: Context): LiveChannelSource =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val repository = ProviderRepository(app)
            val providers = GuideScope.searchedProviders(repository.profileSourcesList())
            ChannelIndex.prune(app, repository.getAllProvidersList().map { it.id })
            val usable = ChannelIndex.usable(app, providers)
            val db = XtreamDatabase.getInstance(app)
            val hidden = hiddenCategories(db, providers)
            if (usable.size == providers.size) {
                DbChannelSource(ChannelIndex.database(app), db.streamDao(), providers.map { it.id }, hidden)
            } else {
                ListChannelSource.of(read(db, providers.map { it.id }, hidden))
            }
        }

    /**
     * Every live channel of the profile, read at once (the old way, kept for the parity check of
     * the channel index plan): what [source] gives must match what this list gives.
     */
    suspend fun readAll(context: Context): List<LiveChannel> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val providers = GuideScope.searchedProviders(ProviderRepository(app).profileSourcesList())
            val db = XtreamDatabase.getInstance(app)
            read(db, providers.map { it.id }, hiddenCategories(db, providers))
        }

    private fun hiddenCategories(
        db: XtreamDatabase,
        providers: List<ProviderEntity>,
    ): Map<Long, Set<String>> =
        providers.associate { provider ->
            provider.id to
                db
                    .categoryDao()
                    .getAllCategoriesIncludingExcluded(provider.id, XtreamCategoryEntity.TYPE_LIVE)
                    .filter { it.excluded }
                    .mapTo(HashSet()) { it.categoryId }
        }

    /** [channels] with the logos of their streams, read for these channels only. */
    suspend fun withIcons(
        context: Context,
        channels: List<GameChannel>,
    ): List<GameChannel> {
        if (channels.isEmpty()) return channels
        val dao = XtreamDatabase.getInstance(context.applicationContext).streamDao()
        val icons =
            withContext(Dispatchers.IO) {
                channels.groupBy { it.stream.providerId }.mapValues { (providerId, list) ->
                    dao.getIconsByIds(providerId, XtreamStreamEntity.TYPE_LIVE, list.map { it.stream.streamId }.distinct())
                }
            }
        return channels.map { channel ->
            icons[channel.stream.providerId]?.get(channel.stream.streamId)?.let { channel.copy(stream = channel.stream.copy(iconUrl = it)) }
                ?: channel
        }
    }

    /**
     * Drops what an in-memory channel list built ([ListChannelSource], the parity check only).
     * Called when the app goes to the background and when a film starts.
     */
    fun drop() {
        GameChannelMatcher.drop()
    }

    private fun read(
        db: XtreamDatabase,
        providerIds: List<Long>,
        hidden: Map<Long, Set<String>>,
    ): List<LiveChannel> =
        providerIds.flatMap { providerId ->
            val hiddenCategories = hidden[providerId].orEmpty()
            db.streamDao().getLiveChannelRows(providerId).map {
                LiveChannel.of(it, hidden = it.excluded || it.categoryId in hiddenCategories)
            }
        }
}
