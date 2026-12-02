package org.njarasoa.fijerena.core.ui.history

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.njarasoa.fijerena.core.network.FavoriteTags
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.NewEpisodeFacts
import org.njarasoa.fijerena.core.network.RecentCategory
import org.njarasoa.fijerena.core.network.RecentRemoval
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.suspendRunCatching
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.isCategoryMarker
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * Recent, Continue Watching, favourites and Recent Categories of every source the profile has, as
 * one list each (the multi-source search history plan → Phase 4). Each source
 * keeps its own lists, its own Recent size (P4) included; only what is shown is merged, each row
 * carrying its source (`MediaItem.providerId`), and whatever acts on a row (a removal, its Undo)
 * goes to that row's source. Only sources with a local catalogue merge (Xtream and Jellyfin, the
 * Jellyfin merge plan, Phase 2): when the screen's source is of another kind, its lists are its
 * own. Channel lists (Live TV, the guide) take only the sources with live TV ([Source.hasLiveTv]).
 */
class MergedLists(
    /** The screen's source first, then the profile's other sources with a local catalogue. */
    val sources: List<Source>,
    /** [sources] in the profile's order: the merged category lists' order (Phase 6). */
    val inProfileOrder: List<Source> = sources,
) {
    /** One of the profile's sources and its repository. */
    class Source(
        val providerId: Long,
        val name: String,
        val repo: MediaRepository,
        /** The source has channels: its lists of Live TV merge. Jellyfin has none (JM-D2). */
        val hasLiveTv: Boolean = true,
    )

    /** The screen's own source. */
    val primary: MediaRepository get() = sources.first().repo

    /** Each source's name by id when the lists mix more than one (their rows show it), else empty. */
    val sourceNames: Map<Long, String> =
        if (sources.size > 1) sources.associate { it.providerId to it.name } else emptyMap()

    /** [providerId]'s repository; the screen's own for 0 or a source not among these. */
    fun repoFor(providerId: Long): MediaRepository = sources.firstOrNull { it.providerId == providerId }?.repo ?: primary

    // The sources whose lists of [contentType] merge: for Live TV only the sources with channels.
    private fun sourcesOf(contentType: String): List<Source> =
        if (contentType == ContentType.LIVE_TV) sources.filter { it.hasLiveTv } else sources

    /**
     * Recent of [contentType], merged as each source publishes its own (a play, a removal, a live
     * sync change on any of them shows). Null until every source's list has loaded.
     */
    fun recentItems(contentType: String): Flow<List<MediaItem>?> {
        val merged = sourcesOf(contentType)
        if (merged.isEmpty()) return flowOf(emptyList())
        return combine(merged.map { it.repo.recentItems(contentType) }) { lists ->
            if (lists.any { it == null }) null else mergeRecent(lists.map { it.orEmpty() })
        }
    }

    /** Recent of [contentType] as the sources last published it, merged; empty where one hasn't yet. */
    fun publishedRecent(contentType: String): List<MediaItem> =
        mergeRecent(
            sourcesOf(contentType).map {
                it.repo
                    .recentItems(contentType)
                    .value
                    .orEmpty()
            },
        )

    /** Loads the Recent of each source that hasn't published one yet ([recentItems] waits for all). */
    suspend fun loadRecentItems(contentType: String) {
        each(contentType) { repo -> if (repo.recentItems(contentType).value == null) repo.refreshRecentItems(contentType) }
    }

    /** Re-reads every source's Recent, publishing each, and returns them merged. */
    suspend fun refreshRecentItems(contentType: String): List<MediaItem> =
        mergeRecent(each(contentType) { it.refreshRecentItems(contentType) })

    /** Recent of [contentType] read once, without publishing it (Home's rows). */
    suspend fun recent(contentType: String): List<MediaItem> = mergeRecent(each(contentType) { it.getRecentItemsSuspend(contentType) })

    /** Favourites of [contentType], by name as each source sorts its own. */
    suspend fun favorites(contentType: String): List<MediaItem> =
        mergeFavorites(each(contentType) { it.getFavoritesForContentTypeSuspend(contentType) })

    /** Favourites of [contentType] that have [tag] (all of them for null); see the favourite tags plan. */
    suspend fun favorites(
        contentType: String,
        tag: String?,
    ): List<MediaItem> {
        val all = favorites(contentType)
        if (tag == null) return all
        val tagged = sourcesOf(contentType).associate { it.providerId to it.repo.getFavoriteItemIdsWithTag(contentType, tag) }
        return all.filter { item -> item.id in tagged[item.providerId].orEmpty() }
    }

    /** The tags used by the favourites of [contentType] on every source, sorted. */
    fun favoriteTagsInUse(contentType: String): List<String> =
        FavoriteTags.sorted(sourcesOf(contentType).flatMap { it.repo.getFavoriteTagsInUse(contentType) })

    /** The profile's tags, from its favourites of every kind on every source. */
    suspend fun profileFavoriteTags(): List<String> = primary.getProfileFavoriteTags()

    /** Whether [providerId]'s favourites can have tags (not where the source keeps them on its server). */
    fun supportsFavoriteTags(providerId: Long): Boolean = repoFor(providerId).supportsFavoriteTags

    /** The tags of [itemId] on [providerId]'s favourites. */
    fun favoriteTags(
        providerId: Long,
        itemId: String,
        contentType: String,
    ): List<String> = repoFor(providerId).getFavoriteTags(itemId, contentType)

    /** Sets the tags of [itemId] on [providerId]; a name in another case uses the profile's tag. */
    suspend fun setFavoriteTags(
        providerId: Long,
        itemId: String,
        contentType: String,
        tags: List<String>,
    ): Boolean = repoFor(providerId).setFavoriteTags(itemId, contentType, tags, existing = profileFavoriteTags())

    /** Renames the profile's tag [from] to [to] on every source. */
    suspend fun renameFavoriteTag(
        from: String,
        to: String,
    ) {
        primary.renameFavoriteTag(from, to)
        sources.forEach { it.repo.invalidateFavoriteSnapshot() }
    }

    /** Removes the profile's tag [name] from every favourite on every source. */
    suspend fun deleteFavoriteTag(name: String) {
        primary.deleteFavoriteTag(name)
        sources.forEach { it.repo.invalidateFavoriteSnapshot() }
    }

    /** Each source's new episode facts (the new episode alerts plan); a source with none is left out. */
    suspend fun newEpisodeFacts(now: Long): List<NewEpisodeFacts> = each { it.getNewEpisodeFacts(now) }.filterNotNull()

    /**
     * The Continue Watching shelf: every source's, newest first, at most [limit]. The first value
     * comes once each source has given its own at once ([MediaRepository.continueWatchingItems]: a
     * Jellyfin source its kept cards); a new one each time a source's server answers with other
     * cards, however late. As in [each], a source other than the screen's own that fails has no
     * cards.
     */
    fun continueWatching(limit: Int = CONTINUE_WATCHING_LIMIT): Flow<List<ContinueWatchingItem>> =
        combine(
            sources.map { source ->
                val own = source.repo.continueWatchingItems(limit)
                if (source.repo === primary) {
                    own
                } else {
                    own.catch { e ->
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Source ${source.providerId} left out of Continue Watching", e)
                        emit(emptyList())
                    }
                }
            },
        ) { lists -> mergeContinueWatching(lists.toList(), limit) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    /** Recent Categories of [contentType], newest first, each with its source. */
    fun recentCategories(contentType: String): List<SourcedRecentCategory> =
        mergeRecentCategories(sourcesOf(contentType).map { it.providerId to it.repo.getRecentlyViewedCategories(contentType) })

    /**
     * The last channel watched: the newest of each source's own; null when none is in its source's
     * Recent.
     */
    suspend fun lastWatchedChannel(): MediaItem? = lastPlayedItem(ContentType.LIVE_TV)

    /**
     * The item of [contentType] played last across the sources, as (source, id) — what a list
     * marks as current (Phase 6): each source's own last item, the newest of them. With one source
     * its last item alone, without reading its Recent; null when there is none.
     */
    suspend fun lastPlayed(contentType: String): Pair<Long, String>? {
        val merged = sourcesOf(contentType)
        return if (merged.size == 1) {
            merged.first().let { source -> source.repo.getLastItemId(contentType)?.let { source.providerId to it } }
        } else {
            lastPlayedItem(contentType)?.let { it.providerId to it.id }
        }
    }

    private suspend fun lastPlayedItem(contentType: String): MediaItem? =
        newestLastWatched(each(contentType) { repo -> repo.getLastItemId(contentType) to repo.getRecentItemsSuspend(contentType) })

    /** Takes a row out of Recent on its own source; null where that source keeps its own history. */
    suspend fun removeFromRecent(
        providerId: Long,
        itemId: String,
        contentType: String,
        seriesId: String? = null,
    ): RecentRemoval? = repoFor(providerId).removeFromRecent(itemId, contentType, seriesId)

    /** Undoes [removeFromRecent], on the source it was made on. */
    suspend fun restoreRecent(removal: RecentRemoval) {
        repoFor(removal.providerId).restoreRecent(removal)
    }

    /** Clear Recent: every source's list of [contentType]; true when any had one to clear. */
    suspend fun clearRecent(contentType: String): Boolean = each(contentType) { it.clearRecent(contentType) }.any { it }

    /**
     * The other copies of the screen's title [itemId] (same [tmdbId]) on every source, the
     * screen's own first, each with its source: only the item itself is left out — another
     * source's entry under the same id is another copy. A source whose read fails is left out.
     */
    suspend fun alternateStreams(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): List<MediaItem> =
        coroutineScope {
            sourcesOf(contentType)
                .map { source ->
                    async {
                        // The item itself is on the screen's own source only.
                        val ownId = if (source.repo === primary) itemId else ""
                        suspendRunCatching { source.repo.getAlternateStreams(ownId, tmdbId, contentType) }
                            .onFailure { Log.w(TAG, "Source ${source.providerId} left out of the other copies", it) }
                            .getOrDefault(emptyList())
                            .map { it.copy(providerId = source.providerId) }
                    }
                }.awaitAll()
                .flatten()
                // One row per copy: a source and a stream id name one copy.
                .distinctBy { it.providerId to it.id }
        }

    // Every source at once, in [sources] order ([contentType]'s sources only, when given). A source
    // whose read fails leaves its part out rather than the whole list: the screen's own one is the
    // only one allowed to fail it.
    private suspend fun <T> each(
        contentType: String? = null,
        read: suspend (MediaRepository) -> T,
    ): List<T> =
        coroutineScope {
            (contentType?.let { sourcesOf(it) } ?: sources)
                .map { source ->
                    async {
                        if (source.repo === primary) {
                            read(source.repo)
                        } else {
                            suspendRunCatching { read(source.repo) }
                                .onFailure { Log.w(TAG, "Source ${source.providerId} left out of the merged lists", it) }
                                .getOrNull()
                        }
                    }
                }.awaitAll()
                .filterNotNull()
        }

    companion object {
        private const val TAG = "MergedLists"
        const val CONTINUE_WATCHING_LIMIT = 10

        /**
         * Whether [entity]'s lists merge with the other sources' ([live]: its channel lists): a
         * source with a local catalogue (Xtream, Jellyfin), and for channels one with live TV too.
         */
        fun merges(
            entity: ProviderEntity,
            live: Boolean = false,
        ): Boolean = MediaProviderFactory.hasLocalCatalogue(entity) && (!live || MediaProviderFactory.hasLiveTv(entity))

        /**
         * The lists of the merged sections (Phase 6): the profile's sources with a local catalogue
         * ([live]: with live TV too), its first one first; null when it has none. Stored data only,
         * so no source's session is waited for — one that is offline holds nothing up.
         */
        suspend fun forSections(
            context: Context,
            live: Boolean = false,
        ): MergedLists? {
            val container = AppContainer.getInstance(context)
            return browsingProviderId(container, 0L, live)?.let { withOthers(container, container.getStoredDataRepository(it), live) }
        }

        /**
         * The lists of the profile in use around [primary], a repository the screen already holds:
         * it first, then the profile's other sources that [merges] (with [live]) when it is one. The
         * others' repositories don't wait for their session (only stored data is read here); one
         * that can't be opened is left out.
         */
        suspend fun withOthers(
            container: AppContainer,
            primary: MediaRepository,
            live: Boolean = false,
        ): MergedLists {
            val primaryId = primary.getProviderId()
            val profileSources =
                suspendRunCatching { container.providerRepository.profileSourcesList() }
                    .onFailure { Log.w(TAG, "Profile sources unreadable; lists stay on one source", it) }
                    .getOrNull()
                    .orEmpty()
            val primaryEntity = profileSources.firstOrNull { it.id == primaryId }
            val others =
                if (primaryEntity == null || !merges(primaryEntity, live)) {
                    emptyList()
                } else {
                    profileSources
                        .filter { it.id != primaryId && merges(it, live) }
                        .mapNotNull { entity ->
                            suspendRunCatching {
                                Source(
                                    entity.id,
                                    entity.name,
                                    container.getStoredDataRepository(entity.id),
                                    MediaProviderFactory.hasLiveTv(entity),
                                )
                            }.onFailure { Log.w(TAG, "Source ${entity.id} left out of the merged lists", it) }
                                .getOrNull()
                        }
                }
            val primarySource =
                Source(primaryId, primaryEntity?.name.orEmpty(), primary, primaryEntity?.let { MediaProviderFactory.hasLiveTv(it) } ?: true)
            val sources = listOf(primarySource) + others
            return MergedLists(
                sources,
                profileSources
                    .mapNotNull { entity ->
                        sources.firstOrNull { it.providerId == entity.id }
                    }.ifEmpty { sources },
            )
        }

        /**
         * The source a list opened on [providerId] is built around: that one when given; for a
         * section (0) the profile's first source that [merges] (with [live]), so Movies and TV Shows
         * list every catalogue source's categories and Live TV every live source's (Phase 6). Null
         * for a section when the profile has none (the sections aren't offered then).
         */
        suspend fun browsingProviderId(
            container: AppContainer,
            providerId: Long,
            live: Boolean = false,
        ): Long? = if (providerId != 0L) providerId else sourceIds(container, live).firstOrNull()

        /** The profile in use's sources that [merges] (with [live]), in its order: what the merged lists are built on. */
        suspend fun sourceIds(
            container: AppContainer,
            live: Boolean = false,
        ): List<Long> =
            container.providerRepository
                .profileSourcesList()
                .filter { merges(it, live) }
                .map { it.id }

        /**
         * [profileId]'s merged sources ([sourceIds]) now and each time they change — one turned on
         * or off, added or deleted — and only then: a list built on them is built again.
         */
        fun sourceIdChanges(
            container: AppContainer,
            profileId: String,
            live: Boolean = false,
        ): Flow<List<Long>> =
            container.providerRepository
                .profileSourceSet(profileId)
                .map { sources -> sources.filter { merges(it, live) }.map { it.id } }
                .distinctUntilChanged()

        /**
         * Recent across sources: each source's own list (its own size), all of them, newest first
         * — the rule one source's list follows. Ties keep the sources' order.
         */
        internal fun mergeRecent(lists: List<List<MediaItem>>): List<MediaItem> =
            if (lists.size == 1) {
                lists.first()
            } else {
                lists.flatten().sortedByDescending { it.lastPlayedAt }
            }

        /** Favourites across sources: by name, as one source's are. */
        internal fun mergeFavorites(lists: List<List<MediaItem>>): List<MediaItem> =
            if (lists.size == 1) {
                lists.first()
            } else {
                lists.flatten().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            }

        /** Continue Watching across sources: newest first, at most [limit]. */
        internal fun mergeContinueWatching(
            lists: List<List<ContinueWatchingItem>>,
            limit: Int,
        ): List<ContinueWatchingItem> =
            if (lists.size == 1) {
                lists.first()
            } else {
                lists.flatten().sortedByDescending { it.lastPlayedAt }.take(limit)
            }

        /** Recent Categories across sources: newest first. */
        internal fun mergeRecentCategories(lists: List<Pair<Long, List<RecentCategory>>>): List<SourcedRecentCategory> =
            lists
                .flatMap { (providerId, categories) -> categories.map { SourcedRecentCategory(providerId, it) } }
                .sortedByDescending { it.category.timestamp }

        /**
         * Of each source's last watched channel ([lastIds] paired with that source's Recent, where
         * it must be — a separator row never counts), the one played last.
         */
        internal fun newestLastWatched(lastIds: List<Pair<String?, List<MediaItem>>>): MediaItem? =
            lastIds
                .mapNotNull { (lastId, recent) -> recent.firstOrNull { it.id == lastId && !it.isCategoryMarker } }
                .maxByOrNull { it.lastPlayedAt }
    }
}

/** A Recent Categories entry and the source whose category it is. */
data class SourcedRecentCategory(
    val providerId: Long,
    val category: RecentCategory,
)
