package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.FavoriteTags
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.RecentRemoval
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.network.local.LocalMediaProvider
import org.njarasoa.fijerena.core.network.resumeProgress
import org.njarasoa.fijerena.core.network.suspendRunCatching
import org.njarasoa.fijerena.core.network.tmdb.TmdbChart
import org.njarasoa.fijerena.core.network.wanted.GoneFavorite
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaMetadata
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.categoryKey
import org.njarasoa.fijerena.core.player.domain.sourceKey
import org.njarasoa.fijerena.core.player.domain.sourceOr
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.history.MergedLists
import org.njarasoa.fijerena.core.ui.home.ChartRows
import org.njarasoa.fijerena.core.ui.model.FavoriteTagTarget
import org.njarasoa.fijerena.core.ui.model.FavoriteTagsDraft
import org.njarasoa.fijerena.core.ui.model.favoriteTagsDraft
import org.njarasoa.fijerena.core.ui.model.saveFavoriteTags
import org.njarasoa.fijerena.core.ui.utils.launchGuarded
import org.njarasoa.fijerena.core.ui.utils.showWatchedMarkFailure
import org.njarasoa.fijerena.core.ui.wanted.WantedCard
import org.njarasoa.fijerena.core.ui.wanted.cards
import org.njarasoa.fijerena.core.ui.wanted.gone
import org.njarasoa.fijerena.core.ui.wanted.statusLabel
import java.net.SocketTimeoutException

class CategoryViewModel(
    private val context: Context,
    private val contentType: String,
    private val initialCategoryId: String? = null,
    // The source the list was opened on (a category from Search, a guide or another source's
    // route); 0 = a section's list. Either way the list holds the categories of every source of the
    // profile that merges (multi-source plan, Phase 6; [MergedLists.merges]), [initialCategoryId] on
    // this one.
    val providerId: Long = 0L,
) : ViewModel() {
    private val appSettings = AppSettings(context.applicationContext)

    // A Live TV list merges only the sources with live TV: a Jellyfin source has none (JM-D2).
    private val liveList = contentType == ContentType.LIVE_TV

    companion object {
        const val RECENT_CATEGORY_ID = "recent"
        const val FAVORITES_CATEGORY_ID = "favorites"
        const val FAVORITE_CATEGORIES_ID = "favorite_categories"

        /** Whether a provider of [type] is a folder of files (SMB, Local): its list is browse-only. */
        internal fun isFileBrowseType(type: String): Boolean = type == "SMB" || type == "LOCAL"

        /** Id prefix of the Favorite Categories list's rows — each one stands for a category, not a stream. */
        private const val FAVORITE_CATEGORY_ROW_PREFIX = "fav_cat_"

        /** Id prefix of the Recent Categories list's rows, which stand for a category too. */
        private const val RECENT_CATEGORY_ROW_PREFIX = "recent_cat_"
        const val RECENTLY_VIEWED_CATEGORIES_ID = "recently_viewed_categories"

        /** The section's Wanted list (wanted titles plan, Phase 5): films under Movies, shows under TV Shows. */
        const val WANTED_CATEGORY_ID = "wanted"

        /** Id prefix of the Wanted list's rows, each a [WantedCard] by its key: no source item. */
        private const val WANTED_ROW_PREFIX = "wanted_row_"

        /**
         * Id prefix of a section's chart lists (tmdb charts plan, CH-D2): one list for each TMDB chart
         * of Movies or TV Shows (Trending, Popular, Top Rated), as a tab beside Recent and Favourites.
         */
        private const val CHART_CATEGORY_PREFIX = "charts_"

        fun chartCategoryId(chart: TmdbChart): String = CHART_CATEGORY_PREFIX + chart.name

        /** Whether [categoryId] is one of the chart lists: a merged list of titles from every source. */
        fun isChartCategory(categoryId: String?): Boolean = categoryId?.startsWith(CHART_CATEGORY_PREFIX) == true

        /** The chart of a chart list's [categoryId], or null when it is not one. */
        fun chartOf(categoryId: String?): TmdbChart? = TmdbChart.entries.firstOrNull { chartCategoryId(it) == categoryId }

        /** Whether [categoryId] is a virtual list: Recent, Favourites, the others and the chart lists. */
        fun isVirtualId(categoryId: String?): Boolean = categoryId in VIRTUAL_CATEGORY_IDS || isChartCategory(categoryId)

        private const val TAG = "CategoryViewModel"

        // How long one source may take to list its categories before the list goes on without it.
        private const val SOURCE_LOAD_TIMEOUT_MS = 15_000L

        // How long a list waits for a server's progress marks (Jellyfin) before it shows none.
        private const val SERVER_MARKS_TIMEOUT_MS = 8_000L

        val VIRTUAL_CATEGORY_IDS =
            setOf(
                FAVORITES_CATEGORY_ID,
                FAVORITE_CATEGORIES_ID,
                RECENT_CATEGORY_ID,
                RECENTLY_VIEWED_CATEGORIES_ID,
                WANTED_CATEGORY_ID,
            )

        /**
         * Maps the ids of the two rows Recent replaced onto it. Nothing persists a virtual
         * category id today, but a restored saved state or a hand-written deep link carrying
         * one would otherwise resolve to a category that no longer exists.
         */
        fun canonicalCategoryId(categoryId: String?): String? =
            when (categoryId) {
                "continue_watching", "last_watched" -> RECENT_CATEGORY_ID
                else -> categoryId
            }

        /**
         * The rows of Recent or Favourites for [contentType], every source's of [lists] merged, or
         * null when [categoryId] is a real category the source knows. Shared with the TV Guide,
         * which otherwise sends the virtual id to the source and gets the catalogue's first page back.
         */
        suspend fun virtualCategoryItems(
            lists: MergedLists,
            categoryId: String,
            contentType: String,
        ): List<MediaItem>? =
            when (categoryId) {
                RECENT_CATEGORY_ID -> lists.refreshRecentItems(contentType)
                FAVORITES_CATEGORY_ID -> lists.favorites(contentType)
                else -> null
            }

        /** Whether [categoryId] is Recent or Favourites: a list merged across the profile's sources. */
        fun isMergedList(categoryId: String?): Boolean = categoryId == RECENT_CATEGORY_ID || categoryId == FAVORITES_CATEGORY_ID

        /**
         * Whether [categoryId]'s rows come from every source of the profile, so each carries its
         * source's badge: Recent, Favourites, Favourite Categories, Recent Categories and Charts.
         */
        fun mixesSources(categoryId: String?): Boolean =
            isMergedList(categoryId) || categoryId == FAVORITE_CATEGORIES_ID || categoryId == RECENTLY_VIEWED_CATEGORIES_ID ||
                isChartCategory(categoryId)

        /**
         * The lists a TV Guide of [categoryId] reads around [repo], the route's source: for Recent
         * or Favourites every source of the profile's with live TV, as the lists show them; a
         * category stays on [repo]'s own source.
         */
        suspend fun guideLists(
            container: AppContainer,
            repo: MediaRepository,
            categoryId: String,
        ): MergedLists =
            if (isMergedList(categoryId)) {
                MergedLists.withOthers(container, repo, live = true)
            } else {
                MergedLists(listOf(MergedLists.Source(repo.getProviderId(), "", repo)))
            }
    }

    sealed class UiState {
        data object Loading : UiState()

        data class Success(
            val categories: List<MediaCategory>,
            val selectedCategoryId: String?,
            val streams: List<MediaItem>?,
            val streamsLoading: Boolean,
            val categoriesRefreshing: Boolean = false,
            val lastPlayedItemId: String? = null,
            // [lastPlayedItemId]'s source: the item played last across the list's sources (Phase 6).
            val lastPlayedSource: Long = 0L,
            val categoriesPayloadSize: String? = null,
            val streamsPayloadSize: String? = null,
            // The selected category's source; 0 for a virtual one (Recent, Favourites…).
            val selectedCategorySource: Long = 0L,
        ) : UiState() {
            /** The selection as a [MediaCategory.key]: what the category lists compare and focus by. */
            val selectedCategoryKey: String? get() = selectedCategoryId?.let { categoryKey(it, selectedCategorySource) }

            /** The item played last as a row key ([sourceKey]): what the lists mark as current. */
            val lastPlayedKey: String? get() = lastPlayedItemId?.let { sourceKey(lastPlayedSource, it) }

            /** The selected category itself; null with none, or one no longer listed. */
            val selectedCategory: MediaCategory? get() = selectedCategoryKey?.let { key -> categories.firstOrNull { it.key == key } }
        }

        data class Error(
            val message: String,
        ) : UiState()
    }

    fun getPayloadSize(categoryId: String): String? {
        val repo = categoryRepoOrNull(categoryId) ?: return null
        val key =
            when {
                categoryId.startsWith("vod_") -> "category_$categoryId"
                categoryId.startsWith("series_") -> "category_$categoryId"
                contentType == ContentType.MOVIES -> "category_vod_$categoryId"
                contentType == ContentType.TV_SHOWS -> "category_series_$categoryId"
                else -> "category_$categoryId"
            }
        return repo.getPayloadSize(key)
    }

    // [categoryId]'s source's repository when it is the selected category, else this list's own.
    private fun categoryRepoOrNull(categoryId: String): MediaRepository? =
        if (categoryId == currentCategoryId && currentCategorySource != 0L) {
            mergedSnapshot?.repoFor(currentCategorySource)
        } else {
            repositoryOrNull
        }

    fun getCategoriesPayloadSize(): String? {
        val repo = repositoryOrNull ?: return null
        return when (contentType) {
            ContentType.LIVE_TV -> repo.getPayloadSize("live_categories")
            ContentType.MOVIES -> repo.getPayloadSize("vod_categories")
            ContentType.TV_SHOWS -> repo.getPayloadSize("series_categories")
            else -> null
        }
    }

    fun getFetchTime(categoryId: String): String? {
        val repo = categoryRepoOrNull(categoryId) ?: return null
        val key =
            when {
                categoryId.startsWith("vod_") -> "category_$categoryId"
                categoryId.startsWith("series_") -> "category_$categoryId"
                contentType == ContentType.MOVIES -> "category_vod_$categoryId"
                contentType == ContentType.TV_SHOWS -> "category_series_$categoryId"
                else -> "category_$categoryId"
            }
        return repo.getFetchTimeFormatted(key)
    }

    fun getCategoriesFetchTime(): String? {
        val repo = repositoryOrNull ?: return null
        return when (contentType) {
            ContentType.LIVE_TV -> repo.getFetchTimeFormatted("live_categories")
            ContentType.MOVIES -> repo.getFetchTimeFormatted("vod_categories")
            ContentType.TV_SHOWS -> repo.getFetchTimeFormatted("series_categories")
            else -> null
        }
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _nowPlaying = MutableStateFlow<Map<String, EpgProgram>>(emptyMap())
    val nowPlaying: StateFlow<Map<String, EpgProgram>> = _nowPlaying.asStateFlow()

    // True while a Local source of the list shows only part of its folders or files: some are no
    // longer readable (LocalMediaProvider.unavailableCount). The screen shows one notice.
    private val _hasUnavailableFiles = MutableStateFlow(false)
    val hasUnavailableFiles: StateFlow<Boolean> = _hasUnavailableFiles.asStateFlow()

    private val _supportsNativeEpg = MutableStateFlow(false)
    val supportsNativeEpg: StateFlow<Boolean> = _supportsNativeEpg.asStateFlow()

    // Mirrors the shared Recent list — every source of the profile's, merged (multi-source plan,
    // Phase 4) — so the Live TV preview panels can render it without owning a fetch of their own.
    // null until the first load lands.
    private val _recentItems = MutableStateFlow<List<MediaItem>?>(null)
    val recentItems: StateFlow<List<MediaItem>?> = _recentItems.asStateFlow()

    // The Recent rows whose source no longer lists their channel or title, by [sourceKey]: marked
    // Gone from source as a gone favourite is, and OK on one says so instead of loading it.
    private val goneRecent = MutableStateFlow<Set<String>>(emptySet())

    val supportsRemoveFromRecent: Boolean
        get() = repositoryOrNull?.supportsRemoveFromRecent ?: true

    /**
     * Whether a Recent row of [rowSource] (0: this list's source) offers Remove from Recent: not a row
     * of a source that keeps its history on its server (Jellyfin), also in a list built around
     * another source.
     */
    fun canRemoveFromRecent(rowSource: Long): Boolean =
        (mergedSnapshot?.repoFor(rowSource) ?: repositoryOrNull)?.supportsRemoveFromRecent ?: true

    // Each source's name by id while the Recent and Favourites lists mix several (their rows show
    // it, SourceBadge); empty with one.
    private val _sourceNames = MutableStateFlow<Map<Long, String>>(emptyMap())
    val sourceNames: StateFlow<Map<Long, String>> = _sourceNames.asStateFlow()

    /** Each listed category's name by its key ([MediaCategory.key]): the second line of a Recent or Favourites row names it. */
    val categoryNames: StateFlow<Map<String, String>> =
        uiState
            .map { state -> (state as? UiState.Success)?.categories.orEmpty() }
            // Rebuilt only when the category list itself changes, and off the main thread: a profile's
            // sources can hold thousands.
            .distinctUntilChanged { old, new -> old === new }
            .map { categories -> categories.associate { it.key to it.name } }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // True only when browsing one file source (Local, SMB); merged sections (providerId == 0L) and
    // other sources opened by id (Xtream, Jellyfin, Remote M3U) keep Wishlist, Charts, and Recent.
    @Volatile
    private var isBrowseOnlySource: Boolean = false

    // The section's Wanted list and TMDB charts: every section except a file source (Local, SMB).
    private val wanted = WantedTitles.getInstance(context)
    private val wantedKind: String?
        get() = contentType.takeIf { !isBrowseOnlySource && (it == ContentType.MOVIES || it == ContentType.TV_SHOWS) }

    // The section's chart rows (tmdb charts plan, CH-D2), Movies and TV Shows only: empty until
    // read, when charts are off ([ChartRows.enabled]) or when no chart has a title.
    @Volatile
    private var chartTabs: List<TmdbChart> = emptyList()

    /**
     * A short state per row (by [sourceKey]), shown first on its second line: Available or Not
     * available on a Wanted row, Gone from source on a favourite its source no longer lists.
     */
    val rowStatus: StateFlow<Map<String, String>> =
        combine(uiState, wanted.state, goneRecent) { state, wantedState, gone -> rowStatusOf(state, wantedState, gone) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private fun rowStatusOf(
        state: UiState,
        wantedState: WantedTitles.State,
        goneRecentKeys: Set<String>,
    ): Map<String, String> {
        val success = state as? UiState.Success
        return when {
            success == null -> {
                emptyMap()
            }

            success.selectedCategoryId == WANTED_CATEGORY_ID -> {
                val cards = wantedState.cards(wantedKind).associateBy { WANTED_ROW_PREFIX + it.key }
                success.streams
                    .orEmpty()
                    .mapNotNull { row ->
                        cards[row.id]?.let { row.sourceKey to it.statusLabel(context.resources) }
                    }.toMap()
            }

            wantedState.goneFavorites.isEmpty() && goneRecentKeys.isEmpty() -> {
                emptyMap()
            }

            else -> {
                val gone = context.getString(R.string.favorite_gone_from_source)
                success.streams
                    .orEmpty()
                    .filter { it.sourceKey in goneRecentKeys || wantedState.gone(it.providerId, it.id, contentType) != null }
                    .associate { it.sourceKey to gone }
            }
        }
    }

    /** The Wanted card a row of the Wanted list stands for; null for any other row. */
    fun wantedCardOf(item: MediaItem): WantedCard? =
        if (item.id.startsWith(WANTED_ROW_PREFIX)) {
            wanted.state.value
                .cards(wantedKind)
                .firstOrNull { WANTED_ROW_PREFIX + it.key == item.id }
        } else {
            null
        }

    /** [card] is opening: an available title's "new" badge goes. */
    fun openingWanted(card: WantedCard) {
        if (card.isNew) viewModelScope.launchGuarded("CategoryViewModel.wantedSeen") { wanted.markSeen(card.wantedKey) }
    }

    /** Removes [card] from the Wanted list; returns its Undo, which adds it back as it was. */
    fun removeWanted(card: WantedCard): () -> Unit {
        val removing = viewModelScope.launchGuarded("CategoryViewModel.removeWanted") { wanted.remove(card.wantedKey) }
        return {
            viewModelScope.launchGuarded("CategoryViewModel.undoRemoveWanted") {
                removing.join()
                wanted.add(card.entity)
            }
        }
    }

    /**
     * [item]'s favourite when its source no longer lists it (wanted titles plan → Favourites gone
     * from their source), or the same for a Recent row (no copy to move to).
     */
    fun goneOf(item: MediaItem): GoneFavorite? {
        val source = item.sourceOr(sourceId)
        return wanted.state.value.gone(source, item.id, contentType)
            ?: GoneFavorite(source, item.id, contentType, copy = null).takeIf { sourceKey(source, item.id) in goneRecent.value }
    }

    /** The [sourceKey]s of the rows of [items] (a Recent list) that their source no longer lists. */
    private suspend fun goneRecentOf(
        merged: MergedLists,
        items: List<MediaItem>,
    ): Set<String> =
        items
            .groupBy { it.sourceOr(sourceId) }
            .flatMap { (source, rows) ->
                val gone = merged.repoFor(source).goneFromSource(rows, contentType)
                rows.filter { it.id in gone }.map { sourceKey(source, it.id) }
            }.toSet()

    /**
     * The user's move of a gone favourite to [gone]'s other copy: the copy becomes the favourite,
     * then the old one goes (both sync). Never done by the app itself (CONTRIBUTING.md rule 12).
     */
    fun moveToCopy(
        item: MediaItem,
        gone: GoneFavorite,
    ) {
        val copy = gone.copy ?: return
        viewModelScope.launchGuarded("CategoryViewModel.moveToCopy") {
            val merged = awaitMerged()
            merged.repoFor(copy.providerId).addFavoriteSuspend(copy.itemId, copy.name, copy.categoryId, contentType)
            merged.repoFor(gone.providerId).removeFavoriteSuspend(item.id, contentType)
            wanted.refresh()
            currentCategoryId?.let { loadStreams(it, currentCategorySource) }
        }
    }

    private fun wantedRows(): List<MediaItem> =
        wanted.state.value.cards(wantedKind).map { card ->
            MediaItem(
                id = WANTED_ROW_PREFIX + card.key,
                name = card.entity.title,
                mediaType = if (card.entity.contentType == ContentType.TV_SHOWS) MediaType.SERIES else MediaType.MOVIE,
                categoryId = WANTED_CATEGORY_ID,
                thumbnailUrl = card.posterUrl,
                // A title not out yet already shows its date ("Coming 17 Feb 2028"): no year after it.
                metadata = MediaMetadata(year = card.entity.year.takeIf { card.isAvailable || card.release().date == null }),
                listTitle = card.listTitle,
            )
        }

    /** This list's own source (a section's: the profile's first merged source) once the repository is built. */
    val sourceId: Long
        get() = repositorySnapshot?.getProviderId() ?: providerId

    /**
     * Whether a row of [rowSource] is on a source this list doesn't hold (its route opens there).
     * The list holds every merged source of the profile (Phase 6), so a Recent Categories row of
     * any of them opens in place.
     */
    fun isOtherSource(rowSource: Long): Boolean =
        rowSource != 0L && (mergedSnapshot?.inProfileOrder?.none { it.providerId == rowSource } ?: (rowSource != sourceId))

    // Pre-computed per-item data — avoids calling ViewModel methods inline per visible item. Keyed
    // by the row's sourceKey, a category by its key (and [nowPlaying] too): the same id on two
    // sources is two rows, each with its own star, progress and now line (Phase 6).
    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteIds: StateFlow<Set<String>> = _favoriteIds.asStateFlow()

    // Bumped on every favourite change made here, so a list held outside [uiState] (the Live TV
    // panel's Favourites tab) re-reads it: a removed row goes, an Undo puts it back.
    private val _favoritesVersion = MutableStateFlow(0)
    val favoritesVersion: StateFlow<Int> = _favoritesVersion.asStateFlow()

    private val _favoriteCategoryIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteCategoryIds: StateFlow<Set<String>> = _favoriteCategoryIds.asStateFlow()

    // The favourite tags plan, FT3: the tags of this section's favourites on every source, and the
    // one the Favourites list shows (null: all). The choice lasts while this screen does (FT-D10).
    private val _favoriteTags = MutableStateFlow<List<String>>(emptyList())
    val favoriteTags: StateFlow<List<String>> = _favoriteTags.asStateFlow()

    private val _selectedFavoriteTag = MutableStateFlow<String?>(null)
    val selectedFavoriteTag: StateFlow<String?> = _selectedFavoriteTag.asStateFlow()

    private val _watchProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val watchProgress: StateFlow<Map<String, Float>> = _watchProgress.asStateFlow()

    // Finished items, drawn with a watched check instead of a progress bar. Disjoint from
    // [watchProgress] by construction: resumeProgress() returns null once isCompleted is set.
    private val _watchedIds = MutableStateFlow<Set<String>>(emptySet())
    val watchedIds: StateFlow<Set<String>> = _watchedIds.asStateFlow()

    // The two halves of [watchProgress] and [watchedIds], by row key: the marks this device keeps,
    // and those of the sources that keep watch state on their server (Jellyfin). The server's stay
    // between loads, so a list read again keeps its marks until the server answers again.
    private var localProgress: Map<String, Float> = emptyMap()
    private var localWatched: Set<String> = emptySet()
    private var serverProgress: Map<String, Float> = emptyMap()
    private var serverWatched: Set<String> = emptySet()
    private var serverMarksJob: Job? = null
    private val marksLock = Any()

    // Resolved in the init coroutine so the UI thread does not block. Suspend call sites await it,
    // so an early call waits instead of being dropped (see [removeFromRecent]). Synchronous reads
    // during composition use [repositoryOrNull] and fall back to defaults. Replaced, already
    // completed, when [followProfileSources] builds the list again.
    @Volatile
    private var repositoryDeferred = CompletableDeferred<MediaRepository>()

    // Mirrors repositoryDeferred's result. CompletableDeferred.getCompleted() does the same but
    // needs @ExperimentalCoroutinesApi.
    @Volatile
    private var repositorySnapshot: MediaRepository? = null

    private suspend fun awaitRepository(): MediaRepository = repositoryDeferred.await()

    private val repositoryOrNull: MediaRepository?
        get() = repositorySnapshot

    // The Recent, Favourites and Recent Categories lists of every source of the profile (Phase 4),
    // built with the repository; this list's own source is its primary.
    @Volatile
    private var mergedDeferred = CompletableDeferred<MergedLists>()

    // The profile's merged sources the list was last built on (null before the first build): a
    // change to them builds it again ([followProfileSources]).
    private val builtOn = MutableStateFlow<List<Long>?>(null)

    @Volatile
    private var mergedSnapshot: MergedLists? = null

    private suspend fun awaitMerged(): MergedLists = mergedDeferred.await()

    /** [rowSource]'s repository (a merged list's row), this list's own for 0. */
    private suspend fun repoFor(rowSource: Long): MediaRepository = awaitMerged().repoFor(rowSource)

    private var categories: List<MediaCategory> = emptyList()

    // The item played last across the list's sources, (source, id): the rows' current marker
    // (Phase 6). Read with each load ([readLastPlayed]); the synchronous rebuilds reuse it.
    @Volatile
    private var lastPlayed: Pair<Long, String>? = null
    private var currentStreams: List<MediaItem> = emptyList()
    private var currentCategoryId: String? = null

    // The selected category's source (0 for a virtual list): its rows, guide and Refresh are its.
    private var currentCategorySource: Long = 0L

    private var isInitialLoad = true
    private var initialLoadRetried = false
    private var categoriesRetried = false

    // Guards against category-switch races (rapid D-pad/tap navigation launching overlapping
    // queries): each new load cancels whatever's still in flight for the previous category.
    private var loadStreamsJob: Job? = null
    private var nowPlayingJob: Job? = null

    // The init coroutine. If building the repository fails (Keystore, credential store,
    // providers.db) the screen shows the error, and Retry ([loadCategories]) runs it again —
    // repositoryDeferred stays pending until it succeeds, so nothing awaiting it sees a failure.
    private var repositoryJob: Job? = null

    /** Whether the list's screen was resumed once already: see [onScreenResumed]. */
    private var resumedBefore = false

    init {
        repositoryJob = startRepository()
        viewModelScope.launchGuarded("CategoryViewModel.followProfileSources") { followProfileSources() }
        // The Wanted entry and the Favourites entry's gone count follow the Wanted state, and an
        // open Wanted list follows it too.
        viewModelScope.launchGuarded("CategoryViewModel.followWanted") {
            wanted.state.drop(1).collect { refreshCategoriesLocal() }
        }
        // Refresh pre-computed per-item data only when the actual stream list changes
        viewModelScope.launchGuarded("CategoryViewModel.perItemData") {
            var lastStreams: List<MediaItem>? = null
            _uiState.collect { state ->
                if (state is UiState.Success) {
                    val streams = state.streams
                    if (streams !== lastStreams) {
                        lastStreams = streams
                        refreshPerItemData()
                    }
                }
            }
        }
    }

    private fun startRepository(): Job =
        viewModelScope.launchGuarded("CategoryViewModel.init", onError = ::showError) {
            val container = AppContainer.getInstance(context)
            builtOn.value = MergedLists.sourceIds(container, liveList)
            // A section's list is built around the profile's first merged source (for Live TV, the
            // first with live TV); with none there is nothing to list (the sections aren't offered then).
            val ownId = MergedLists.browsingProviderId(container, providerId, liveList)
            if (ownId == null) {
                _uiState.value = UiState.Error(context.getString(R.string.home_no_sources))
                return@launchGuarded
            }
            val sourceEntity = if (providerId != 0L) container.providerRepository.getProviderById(providerId) else null
            isBrowseOnlySource = sourceEntity != null && isFileBrowseType(sourceEntity.type)
            // A section waits for no source's session: each connects when its categories are read,
            // so an offline first source doesn't hold the others up.
            val repo = if (providerId == 0L) container.getStoredDataRepository(ownId) else container.getMediaRepository(ownId)
            repositorySnapshot = repo
            repositoryDeferred = repositoryDeferred.completedWith(repo)
            val merged = MergedLists.withOthers(container, repo, liveList)
            mergedSnapshot = merged
            mergedDeferred = mergedDeferred.completedWith(merged)
            _sourceNames.value = merged.sourceNames
            val ownSource = repo.getProviderId()
            launch { merged.recentItems(contentType).collect { _recentItems.value = it?.onSources(ownSource) } }
            launch { _recentItems.filterNotNull().collectLatest { goneRecent.value = goneRecentOf(merged, it) } }
            loadCategoriesInternal()
            wantedKind?.let { loadCharts(it) }
            // The Live TV preview panel shows Recent even when the list opens on a real category (EPG,
            // search, a saved selection); without this warm-up it spins forever.
            merged.loadRecentItems(contentType)
        }

    /**
     * Adds a tab for each chart of the section when charts are on. No TMDB call: a tab's titles are
     * read when it is opened ([chartTabItems]), so a user who never opens one costs no call.
     */
    private fun loadCharts(kind: String) {
        val charts = ChartRows.charts(context, kind)
        if (charts.isEmpty() && chartTabs.isEmpty()) return
        chartTabs = charts
        // Not shown yet (an error, a reload): the next build of the categories adds it.
        val state = _uiState.value as? UiState.Success ?: return
        val repo = repositoryOrNull ?: return
        categories = rebuildVirtualCategories(repo, categories.filter { !it.isVirtual })
        _uiState.value = state.copy(categories = categories)
    }

    /** A chart tab's titles, the first 100 of the chart, read when the tab is opened and kept by [ChartRows]. */
    private suspend fun chartTabItems(chart: TmdbChart): List<MediaItem> =
        suspendRunCatching { ChartRows.row(context, awaitMerged(), chart, forTabs = true) }.getOrDefault(emptyList())

    /**
     * The profile's sources as they change (one turned on or off in its Sources, added or deleted):
     * the list is built again on them — categories, Recent, Favourites, their badges — keeping the
     * open list while it is still there. Nothing happens while they stay the same.
     */
    private suspend fun followProfileSources() {
        val container = AppContainer.getInstance(context)
        MergedLists.sourceIdChanges(container, appSettings.activeProfileId, liveList).collect { ids ->
            if (ids != builtOn.filterNotNull().first()) {
                repositoryJob?.cancel()
                repositoryJob = startRepository()
            }
        }
    }

    // [this] completed with [value], or a new deferred completed with it when [this] already was
    // (the list built again).
    private fun <T> CompletableDeferred<T>.completedWith(value: T): CompletableDeferred<T> =
        if (complete(value)) this else CompletableDeferred(value)

    private fun showError(e: Throwable) {
        _uiState.value = UiState.Error(friendlyErrorMessage(e, context, appSettings.isNerdMode))
    }

    fun loadCategories() {
        if (repositoryDeferred.isCompleted || repositoryJob?.isActive == true) {
            viewModelScope.launchGuarded("CategoryViewModel.loadCategories", onError = ::showError) {
                loadCategoriesInternal()
            }
        } else {
            repositoryJob = startRepository()
        }
    }

    private suspend fun loadCategoriesInternal() {
        val repo = awaitRepository()
        // Keep what is on screen and mark it refreshing. Only an empty screen (first load, a previous
        // failure) shows Loading.
        val current = _uiState.value
        _uiState.value =
            if (current is UiState.Success && current.categories.isNotEmpty()) {
                current.copy(categoriesRefreshing = true)
            } else {
                UiState.Loading
            }

        val merged = awaitMerged()
        val result = mergedCategories(repo)
        // Every merged source of the list, or the one Browse source: any with its own guide.
        _supportsNativeEpg.value = merged.inProfileOrder.any { it.repo.getCapabilities()?.supportsEpg == true }
        readLastPlayed()

        result.fold(
            onSuccess = { fetchedCategories ->
                // Retry once if provider returned no categories (server session may not be ready)
                if (fetchedCategories.isEmpty() && !categoriesRetried) {
                    categoriesRetried = true
                    delay(1500)
                    val retryResult = mergedCategories(repo)
                    retryResult.fold(
                        onSuccess = { buildAndShowCategories(repo, it) },
                        onFailure = { buildAndShowCategories(repo, emptyList()) },
                    )
                } else {
                    buildAndShowCategories(repo, fetchedCategories)
                }
            },
            onFailure = { error ->
                // Never raw exception text (a Room/HTTP internal, "executor rejected"):
                // friendlyErrorMessage maps it, with the raw text appended only for a Nerd.
                _uiState.value = UiState.Error(sectionErrorMessage(error))
            },
        )
    }

    /**
     * Every source's categories (each its own filters and hidden categories), one list: by source in
     * the profile's order, then each source's own order, each tagged with its source (Phase 6). A
     * source that can't connect or read its categories is left out; the list fails only when none
     * of its sources loads ([loadedCategories]).
     */
    private suspend fun mergedCategories(repo: MediaRepository): kotlin.Result<List<MediaCategory>> {
        val reads =
            coroutineScope {
                awaitMerged()
                    .inProfileOrder
                    .map { source ->
                        async {
                            val read = suspendRunCatching { sourceCategories(source.repo) }
                            read.onFailure { android.util.Log.w(TAG, "Source ${source.providerId} left out of the categories", it) }
                            SourceRead(source.providerId, source.name, read)
                        }
                    }.awaitAll()
                    .ifEmpty { listOf(SourceRead(repo.getProviderId(), "", suspendRunCatching { sourceCategories(repo) })) }
            }
        _hasUnavailableFiles.value =
            awaitMerged().inProfileOrder.any { ((it.repo.getProvider() as? LocalMediaProvider)?.unavailableCount ?: 0) > 0 }
        return withContext(Dispatchers.Default) { loadedCategories(reads) }
    }

    /**
     * [repo]'s categories of this list's type. Before login, its saved ones, with the login running
     * behind them, so a server that does not answer does not hold the list up; with none saved,
     * after login. A source slower than [SOURCE_LOAD_TIMEOUT_MS] fails.
     */
    private suspend fun sourceCategories(repo: MediaRepository): List<MediaCategory> =
        withTimeoutOrNull(SOURCE_LOAD_TIMEOUT_MS) {
            if (!repo.isConnected()) {
                val saved = repo.getFilteredCategories(contentType).getOrNull()
                if (!saved.isNullOrEmpty()) {
                    viewModelScope.launchGuarded("CategoryViewModel.connectBehind") { repo.connect() }
                    return@withTimeoutOrNull saved
                }
                repo.connect().exceptionOrNull()?.let { throw SourceConnectException(it) }
            }
            repo.getFilteredCategories(contentType).getOrThrow()
        } ?: throw SourceConnectException(SocketTimeoutException("No answer in ${SOURCE_LOAD_TIMEOUT_MS / 1000} s"))

    /**
     * The message when no source of the list loads: the first failure's, friendly (a connection
     * failure says so). For a Nerd with several sources, each source's own, raw detail included
     * (the raw error pattern), one per line.
     */
    private fun sectionErrorMessage(error: Throwable): String {
        val nerd = appSettings.isNerdMode

        fun messageOf(e: Throwable): String =
            if (e is SourceConnectException) {
                context.getString(R.string.category_error_connection_failed_format, friendlyErrorMessage(e.cause ?: e, context, nerd))
            } else {
                friendlyErrorMessage(e, context, nerd)
            }
        val failures = (error as? SectionLoadException)?.failures.orEmpty()
        return when {
            failures.isEmpty() -> messageOf(error)
            nerd && failures.size > 1 -> failures.joinToString("\n") { (name, e) -> "$name: ${messageOf(e)}" }
            else -> messageOf(failures.first().second)
        }
    }

    private fun buildAndShowCategories(
        repo: MediaRepository,
        fetchedCategories: List<MediaCategory>,
    ) {
        categories = rebuildVirtualCategories(repo, fetchedCategories)

        val last = lastPlayed
        _uiState.value =
            UiState.Success(
                categories = categories,
                selectedCategoryId = null,
                streams = null,
                streamsLoading = false,
                categoriesRefreshing = false,
                lastPlayedItemId = last?.second,
                lastPlayedSource = last?.first ?: 0L,
                categoriesPayloadSize = getCategoriesPayloadSize(),
                streamsPayloadSize = null,
            )

        if (categories.isNotEmpty()) {
            // The open list when the list is built again (its sources changed) and it is still
            // there; else the requested category on the source the list was opened on (route),
            // else on any.
            val requested =
                currentCategoryId?.let { findCategory(it, currentCategorySource) }
                    ?: canonicalCategoryId(initialCategoryId)?.let { findCategory(it, repo.getProviderId()) }
            // File sources (Local, SMB) open directly on their first regular category so the user
            // sees their files instead of an empty Recent tab. Every other list lands on Recent as before.
            val defaultCategory = if (isBrowseOnlySource) categories.firstOrNull { !it.isVirtual } else null
            val initial = requested ?: defaultCategory
            loadStreams(initial?.id ?: RECENT_CATEGORY_ID, initial?.providerId ?: 0L)
        }
    }

    /**
     * The category [categoryId] of [source] in the list; with no source (0), this list's own
     * source's, else the first one listed. Virtual categories have no source.
     */
    private fun findCategory(
        categoryId: String,
        source: Long,
    ): MediaCategory? {
        val matches = categories.filter { it.id == categoryId }
        return when {
            source != 0L -> matches.firstOrNull { it.isVirtual || it.providerId == source }
            else -> matches.firstOrNull { it.isVirtual || it.providerId == sourceId } ?: matches.firstOrNull()
        }
    }

    /** Opens [categoryId] of [source] (0: this list's own, or a virtual list). */
    fun loadStreams(
        categoryId: String,
        source: Long = 0L,
    ) {
        loadStreamsJob?.cancel()
        nowPlayingJob?.cancel()
        loadStreamsJob =
            viewModelScope.launchGuarded("CategoryViewModel.loadStreams") {
                loadStreamsInternal(categoryId, source, isRetryEnabled = true)
            }
    }

    /**
     * Loads [categoryId]'s streams, for the first load and for a refresh.
     * @param isRetryEnabled when true, retries once on empty/failed initial load (loadStreams path)
     */
    private suspend fun loadStreamsInternal(
        categoryId: String,
        requestedSource: Long,
        isRetryEnabled: Boolean,
    ) {
        val ownRepo = awaitRepository()
        // Read before this load claims the selection below: a load started meanwhile must find it set.
        val last = readLastPlayed()
        val ownSource = ownRepo.getProviderId()
        // A real category plays, lists and records on its own source; a virtual list has none.
        val category = findCategory(categoryId, requestedSource)
        val categorySource =
            when {
                category?.isVirtual == true -> 0L
                category != null -> category.providerId.takeIf { it != 0L } ?: ownSource
                isVirtualId(categoryId) -> 0L
                else -> requestedSource.takeIf { it != 0L } ?: ownSource
            }
        val repo = if (categorySource == 0L) ownRepo else repoFor(categorySource)
        currentCategoryId = categoryId
        currentCategorySource = categorySource

        _uiState.value =
            UiState.Success(
                categories = categories,
                selectedCategoryId = categoryId,
                streams = null,
                streamsLoading = true,
                categoriesRefreshing = false,
                lastPlayedItemId = last?.second,
                lastPlayedSource = last?.first ?: 0L,
                categoriesPayloadSize = getCategoriesPayloadSize(),
                streamsPayloadSize = null,
                selectedCategorySource = categorySource,
            )

        fun emitStreams(
            streams: List<MediaItem>,
            payloadSize: String? = null,
        ) {
            // A slower query for a category the user has since navigated away from must not
            // clobber the state of whatever is now selected.
            if (categoryId == currentCategoryId && categorySource == currentCategorySource) {
                // Every row on its source, so its key and per-row state agree (Phase 6).
                currentStreams = streams.onSources(categorySource.takeIf { it != 0L } ?: ownSource)
                _uiState.value =
                    UiState.Success(
                        categories = categories,
                        selectedCategoryId = categoryId,
                        streams = currentStreams,
                        streamsLoading = false,
                        categoriesRefreshing = false,
                        lastPlayedItemId = last?.second,
                        lastPlayedSource = last?.first ?: 0L,
                        categoriesPayloadSize = getCategoriesPayloadSize(),
                        streamsPayloadSize = payloadSize,
                        selectedCategorySource = categorySource,
                    )
            }
        }

        val handledVirtual =
            when (categoryId) {
                // Every source of the profile's (Phase 4).
                RECENT_CATEGORY_ID -> {
                    emitStreams(awaitMerged().refreshRecentItems(contentType))
                    loadNowPlaying(currentStreams)
                    true
                }

                FAVORITES_CATEGORY_ID -> {
                    val merged = awaitMerged()
                    emitStreams(merged.favorites(contentType, updateFavoriteTags(merged)))
                    loadNowPlaying(currentStreams)
                    true
                }

                WANTED_CATEGORY_ID -> {
                    emitStreams(wantedRows())
                    true
                }

                FAVORITE_CATEGORIES_ID -> {
                    emitStreams(favoriteCategoryRows(awaitMerged()))
                    true
                }

                RECENTLY_VIEWED_CATEGORIES_ID -> {
                    // Every source's, newest first; each row opens its category on its source. The
                    // id carries the source too, so the same category id on two sources is two rows.
                    val recentCategories = awaitMerged().recentCategories(contentType)
                    emitStreams(
                        recentCategories.map { (source, recent) ->
                            MediaItem(
                                id = RECENT_CATEGORY_ROW_PREFIX + categoryKey(recent.categoryId, source),
                                name = recent.categoryName,
                                mediaType = org.njarasoa.fijerena.core.player.domain.MediaType.VIDEO_FILE,
                                categoryId = RECENTLY_VIEWED_CATEGORIES_ID,
                                target = BrowseTarget.CategoryRef(recent.categoryId),
                                providerId = source,
                            )
                        },
                    )
                    true
                }

                else -> {
                    chartOf(categoryId)?.also { emitStreams(chartTabItems(it)) } != null
                }
            }

        if (!handledVirtual) {
            val categoryName = category?.name
            if (categoryName != null) {
                repo.addToCategoryHistory(categoryId, categoryName, contentType)
            }

            val result = repo.getItems(categoryId, contentType)

            result.fold(
                onSuccess = { fetched ->
                    val items = withContext(Dispatchers.Default) { fetched.onSources(categorySource) }
                    emitStreams(items, getPayloadSize(categoryId))
                    loadNowPlaying(items)
                    // Retry once if initial load returned empty for a non-virtual category
                    if (isRetryEnabled && isInitialLoad && items.isEmpty() && !initialLoadRetried) {
                        initialLoadRetried = true
                        delay(1500)
                        loadStreamsInternal(categoryId, categorySource, isRetryEnabled = true)
                    }
                    isInitialLoad = false
                },
                onFailure = {
                    emitStreams(emptyList(), getPayloadSize(categoryId))
                    // Retry once on initial load failure after a short delay
                    if (isRetryEnabled && isInitialLoad && !initialLoadRetried) {
                        initialLoadRetried = true
                        delay(2000)
                        loadStreamsInternal(categoryId, categorySource, isRetryEnabled = true)
                    }
                },
            )
        }
    }

    /**
     * The Now lines of [items]' channels. When the first of the programmes found ends, they load
     * again, so the list does not show old programmes (browse polish plan, Phase 1). A new load
     * cancels the wait; with no programme found, there is no wait.
     */
    private fun loadNowPlaying(items: List<MediaItem>) {
        if (contentType != ContentType.LIVE_TV) return
        nowPlayingJob?.cancel()
        nowPlayingJob =
            viewModelScope.launchGuarded("CategoryViewModel.loadNowPlaying") {
                val ownSource = awaitRepository().getProviderId()
                // A merged list's rows each from their own source's guide (Phase 4).
                val bySource = items.take(50).groupBy { it.sourceOr(ownSource) }
                while (true) {
                    val found = loadNowPlayingOnce(bySource)
                    val wait = nowPlayingReloadDelayMs(found, System.currentTimeMillis() / 1000) ?: break
                    delay(wait)
                    // An ended programme is not "Now": a channel the next load does not find shows no Now line.
                    val now = System.currentTimeMillis() / 1000
                    _nowPlaying.value = _nowPlaying.value.filterValues { it.endTime > now }
                }
            }
    }

    /** One load of [loadNowPlaying]: sets [nowPlaying] and returns the programmes it found. */
    private suspend fun loadNowPlayingOnce(bySource: Map<Long, List<MediaItem>>): Collection<EpgProgram> {
        // Phase 1: Fast SQLite query for indexed channels. Keyed by the row's sourceKey.
        val indexResult = HashMap<String, EpgProgram>()
        for ((source, rows) in bySource) {
            for ((id, program) in repoFor(source).getNowPlayingFromIndex(rows)) indexResult[sourceKey(source, id)] = program
        }
        if (indexResult.isNotEmpty()) {
            _nowPlaying.value = indexResult
        }

        // Phase 2: Xtream API fallback for unmatched items. Collect across chunks and emit once:
        // each emit recomposes the whole channel list.
        val collected = mutableMapOf<String, EpgProgram>()
        val now = System.currentTimeMillis() / 1000
        for ((source, rows) in bySource) {
            val repo = repoFor(source)
            if (repo.getCapabilities()?.supportsEpg != true) continue
            for (chunk in rows.filter { sourceKey(source, it.id) !in indexResult }.chunked(10)) {
                val streamIds = chunk.map { it.id }
                val epgResult = repo.getEpgBulk(streamIds)?.getOrNull() ?: continue
                for ((itemId, resp) in epgResult) {
                    val airing = resp.listings.firstOrNull { now in it.startTime..it.endTime }
                    if (airing != null) collected[sourceKey(source, itemId)] = airing
                }
            }
        }
        if (collected.isNotEmpty()) {
            _nowPlaying.value = _nowPlaying.value + collected
        }

        // No catalogue-wide EPG ingest here: that is EpgSyncWorker's job. In this process it
        // competes with video decode, which stutters playback and can cause an ANR.
        return indexResult.values + collected.values
    }

    /**
     * Archive days of the channels among [items] that keep one, for the list's catch-up badge
     * ([MediaRepository.getCatchupDaysForRows]). Asked by the list itself, so every list of
     * channels (a category, Recent, Favourites, the Live TV panel's tabs) gets it. Empty off Live TV.
     * Keyed by the row's sourceKey.
     */
    suspend fun catchupDays(items: List<MediaItem>): Map<String, Int> {
        val days = HashMap<String, Int>()
        if (contentType == ContentType.LIVE_TV) {
            val ownSource = awaitRepository().getProviderId()
            // A merged list's rows each from their own source (Phase 4).
            for ((source, rows) in items.groupBy { it.sourceOr(ownSource) }) {
                for ((id, archive) in repoFor(source).getCatchupDaysForRows(rows)) days[sourceKey(source, id)] = archive
            }
        }
        return days
    }

    /** Whether [itemId] is a favourite on [rowSource] (a merged list's row; 0: this list's source). */
    fun isFavorite(
        itemId: String,
        contentType: String,
        rowSource: Long = 0L,
    ): Boolean = (mergedSnapshot?.repoFor(rowSource) ?: repositoryOrNull)?.isFavorite(itemId, contentType) ?: false

    /** Whether category [categoryId] of [source] is a favourite (0: this list's source). */
    fun isFavoriteCategory(
        categoryId: String,
        contentType: String,
        source: Long = 0L,
    ): Boolean = (mergedSnapshot?.repoFor(source) ?: repositoryOrNull)?.isFavoriteCategory(categoryId, contentType) ?: false

    /**
     * Refresh pre-computed per-item data (favorites, watch progress) for current streams.
     * Called after streams change or favorites are toggled.
     */
    private suspend fun refreshPerItemData() {
        val ownRepo = awaitRepository()
        val merged = awaitMerged()
        val ownSource = ownRepo.getProviderId()
        val streams = currentStreams
        val ct = contentType
        val cats = categories

        val (progressMap, watched) =
            withContext(Dispatchers.Default) {
                localMarks(streams, merged, ownSource, ct, cats)
            }
        publishMarks {
            localProgress = progressMap
            localWatched = watched
        }
        loadServerMarks(streams, merged, ownSource, ct)
    }

    /**
     * Favourites, and the progress and watched marks that this device keeps (`watch_state`), of
     * [streams]. Publishes the favourites; gives the marks, by row key.
     */
    private suspend fun localMarks(
        streams: List<MediaItem>,
        merged: MergedLists,
        ownSource: Long,
        ct: String,
        cats: List<MediaCategory>,
    ): Pair<Map<String, Float>, Set<String>> {
        val favoriteIds = HashSet<String>()
        val progressMap = HashMap<String, Float>()
        val watched = HashSet<String>()
        // A merged list's rows (Recent, Favourites) each read their own source (Phase 4).
        for ((source, rows) in streams.groupBy { it.sourceOr(ownSource) }) {
            val repo = merged.repoFor(source)
            // Build favorite IDs set using single-lock batch lookups. A Favorite Categories row
            // is starred by its category, not by its own id. A source that keeps favourites on
            // its server (Jellyfin) reads them once first.
            repo.loadServerFavorites(ct)
            val favItemIds = repo.getFavoriteItemIds(ct)
            val favCatIds = repo.getFavoriteCategoryIds(ct)
            rows
                .filter { it.id in favItemIds || (it.target as? BrowseTarget.CategoryRef)?.categoryId in favCatIds }
                .mapTo(favoriteIds) { sourceKey(source, it.id) }

            val positions = repo.getPlaybackPositions(rows.map { it.id }, ct)
            for ((id, item) in positions) {
                // Resumable band only, so a card's bar means the same thing everywhere:
                // barely-started and finished items get no bar rather than a sliver or a full one.
                item.resumeProgress()?.let { progressMap[sourceKey(source, id)] = it }
                if (item.isCompleted) watched.add(sourceKey(source, id))
            }
            // Series rows track episodes completed, not minutes: watch history is keyed by
            // episode, so a series id never resolves through the lookup above. A fully watched
            // series drops out of the bar map and gets the check instead, matching movies.
            if (ct == ContentType.TV_SHOWS) {
                val seriesProgress = repo.getSeriesWatchProgress()
                for (item in rows) {
                    val fraction = seriesProgress[item.id]
                    if (fraction != null) {
                        if (fraction >= 1f) {
                            watched.add(sourceKey(source, item.id))
                        } else {
                            progressMap[sourceKey(source, item.id)] = fraction
                        }
                    }
                }
            }
            // TMDB dedup (Phase 5): a different catalogue entry for the same title — a second
            // language track, a 4K re-rip — completed under its own id. Movies only for now; a
            // sibling only ever adds a check, never a resume bar, so it can't undo a progress
            // entry this item already has above.
            if (ct == ContentType.MOVIES) {
                repo.getSiblingCompletedMovieIds().mapTo(watched) { sourceKey(source, it) }
            }
        }
        _favoriteIds.value = favoriteIds

        // Each category starred by its own source's favourites, by key.
        val favCatIds = merged.inProfileOrder.associate { it.providerId to it.repo.getFavoriteCategoryIds(ct) }
        _favoriteCategoryIds.value =
            cats
                .filter { !it.isVirtual && it.id in favCatIds[it.providerId.takeIf { source -> source != 0L } ?: ownSource].orEmpty() }
                .mapTo(HashSet()) { it.key }

        return progressMap to watched
    }

    /**
     * Runs [update] on the marks, then gives the marks of both kinds ([localProgress],
     * [serverProgress]) to the list. Under one lock, so the last publish has the newest of both.
     */
    private fun publishMarks(update: () -> Unit) =
        synchronized(marksLock) {
            update()
            _watchProgress.value = localProgress + serverProgress
            _watchedIds.value = localWatched + serverWatched
        }

    /**
     * Reads the marks of [streams]' rows on sources that keep watch state on their server
     * (Jellyfin) from that server, after the rows show: one batched read per source
     * ([MediaRepository.getServerListMarks]), each in at most [SERVER_MARKS_TIMEOUT_MS]. A source
     * that fails or is late has no marks. A newer read cancels this one.
     */
    private fun loadServerMarks(
        streams: List<MediaItem>,
        merged: MergedLists,
        ownSource: Long,
        ct: String,
    ) {
        serverMarksJob?.cancel()
        if (ct == ContentType.LIVE_TV) return
        val bySource =
            streams
                .filter { it.target !is BrowseTarget.CategoryRef }
                .groupBy { it.sourceOr(ownSource) }
                .filterKeys { merged.repoFor(it).keepsWatchStateOnServer }
        if (bySource.isEmpty()) return
        serverMarksJob =
            viewModelScope.launchGuarded("CategoryViewModel.serverMarks") {
                val answers =
                    coroutineScope {
                        bySource
                            .map { (source, rows) ->
                                async {
                                    withTimeoutOrNull(SERVER_MARKS_TIMEOUT_MS) {
                                        merged.repoFor(source).getServerListMarks(rows.map { it.id }.distinct(), ct)
                                    }?.let { source to it }
                                }
                            }.awaitAll()
                            .filterNotNull()
                    }
                val progress = HashMap<String, Float>()
                val watched = HashSet<String>()
                for ((source, marks) in answers) {
                    for ((id, fraction) in marks.progress) progress[sourceKey(source, id)] = fraction
                    marks.watched.mapTo(watched) { sourceKey(source, it) }
                }
                // A read that a newer one cancelled after its answer came gives way to it.
                val read = currentCoroutineContext()[Job]
                publishMarks {
                    if (read?.isActive != false) {
                        serverProgress = progress
                        serverWatched = watched
                    }
                }
            }
    }

    /** Favourite category or not, on [source] (the category's; 0: this list's source). */
    fun toggleFavoriteCategory(
        categoryId: String,
        categoryName: String,
        contentType: String,
        source: Long = 0L,
    ) {
        val repo = mergedSnapshot?.repoFor(source) ?: repositoryOrNull
        if (repo != null) {
            if (repo.isFavoriteCategory(categoryId, contentType)) {
                repo.removeFavoriteCategory(categoryId, contentType)
            } else {
                repo.addFavoriteCategory(categoryId, categoryName, contentType)
            }
            viewModelScope.launchGuarded("CategoryViewModel.refreshPerItemData") { refreshPerItemData() }
            // Local rebuild only — no network fetch needed for a local favorite change
            refreshCategoriesLocal()
        }
    }

    /** Favourite or not, on [rowSource] (a merged list's row; 0: this list's source). */
    fun toggleFavoriteStream(
        itemId: String,
        itemName: String,
        categoryId: String,
        contentType: String,
        rowSource: Long = 0L,
    ) {
        val repo = mergedSnapshot?.repoFor(rowSource) ?: repositoryOrNull
        val categoryRef = categoryRefRow(itemId, rowSource)
        if (categoryRef != null) {
            // A Favorite or Recent Categories row: its star is its category's, on the row's source,
            // never a stream favourite.
            toggleFavoriteCategory(categoryRef.categoryId, itemName, contentType, rowSource)
        } else if (repo != null && repo.keepsFavoritesOnServer) {
            // Jellyfin keeps favourites on its server: the change goes there, then the list follows.
            viewModelScope.launchGuarded("CategoryViewModel.toggleServerFavorite") {
                val removing = repo.isFavorite(itemId, contentType)
                val changed =
                    if (removing) {
                        repo.removeFavoriteSuspend(itemId, contentType)
                    } else {
                        repo.addFavoriteSuspend(itemId, itemName, categoryId, contentType)
                    }
                if (changed && removing && currentCategoryId == FAVORITES_CATEGORY_ID) {
                    val source = repo.getProviderId()
                    currentStreams = currentStreams.filterNot { it.id == itemId && it.sourceOr(sourceId) == source }
                }
                _favoritesVersion.value++
                refreshPerItemData()
            }
        } else if (repo != null) {
            if (repo.isFavorite(itemId, contentType)) {
                repo.removeFavorite(itemId, contentType)
                // The Favourites list loses the row at once, the rest staying where they are.
                if (currentCategoryId == FAVORITES_CATEGORY_ID) {
                    val source = repo.getProviderId()
                    currentStreams = currentStreams.filterNot { it.id == itemId && it.sourceOr(sourceId) == source }
                }
            } else {
                repo.addFavorite(itemId, itemName, categoryId, contentType)
            }
            _favoritesVersion.value++
            viewModelScope.launchGuarded("CategoryViewModel.refreshPerItemData") {
                refreshPerItemData()
                refreshFavoriteTagsLocal()
            }
            // Local rebuild only — no network fetch needed for a local favorite change
            refreshCategoriesLocal()
        }
    }

    /**
     * Removes [item] from the favourites (a stream, or the category of a Favorite Categories row),
     * its row leaving the Favourites list in place, and returns the Undo: the favourite back as it
     * was, and its row back where it was on that list (the tv recents favorites plan → A).
     */
    fun removeFavorite(
        item: MediaItem,
        contentType: String,
    ): () -> Unit {
        val index = currentStreams.indexOfFirst { it.id == item.id && it.providerId == item.providerId }
        val listId = currentCategoryId
        // A category row's favourite is its category's, on its source; read from the row itself,
        // which its Undo no longer finds on the list.
        val categoryRef = item.target as? BrowseTarget.CategoryRef
        val toggle = {
            if (categoryRef != null) {
                toggleFavoriteCategory(categoryRef.categoryId, item.name, contentType, item.providerId)
            } else {
                toggleFavoriteStream(item.id, item.name, item.categoryId, contentType, item.providerId)
            }
        }
        if (isFavoriteRow(item, contentType)) toggle()
        return {
            if (!isFavoriteRow(item, contentType)) {
                if (listId == FAVORITES_CATEGORY_ID && currentCategoryId == listId && index >= 0 &&
                    currentStreams.none { it.id == item.id && it.providerId == item.providerId }
                ) {
                    currentStreams = currentStreams.toMutableList().apply { add(index.coerceAtMost(size), item) }
                }
                toggle()
            }
        }
    }

    private fun isFavoriteRow(
        item: MediaItem,
        contentType: String,
    ): Boolean {
        val categoryRef = item.target as? BrowseTarget.CategoryRef
        return if (categoryRef != null) {
            isFavoriteCategory(categoryRef.categoryId, contentType, item.providerId)
        } else {
            isFavorite(item.id, contentType, item.providerId)
        }
    }

    /**
     * The category a Favorite or Recent Categories row [itemId] of [rowSource] stands for; null
     * for any other row. Read from the row itself (the list on screen), not parsed from its id.
     */
    private fun categoryRefRow(
        itemId: String,
        rowSource: Long,
    ): BrowseTarget.CategoryRef? {
        val source = rowSource.takeIf { it != 0L } ?: sourceId
        val isCategoryRow = itemId.startsWith(FAVORITE_CATEGORY_ROW_PREFIX) || itemId.startsWith(RECENT_CATEGORY_ROW_PREFIX)
        val row = if (isCategoryRow) currentStreams.firstOrNull { it.id == itemId && it.sourceOr(sourceId) == source } else null
        return row?.target as? BrowseTarget.CategoryRef
    }

    /**
     * Manual watched/unwatched mark (the watch state durable storage plan, Phase 6). Same refresh as
     * [toggleFavoriteStream]: setWatched, then [refreshPerItemData] republishes [watchedIds]. Watch
     * state is read apart from the catalogue, so there is no catalogue re-query.
     */
    fun toggleWatchedStream(
        itemId: String,
        contentType: String,
        rowSource: Long = 0L,
    ) {
        val nowWatched = sourceKey(rowSource.takeIf { it != 0L } ?: sourceId, itemId) !in _watchedIds.value
        viewModelScope.launchGuarded("CategoryViewModel.toggleWatchedStream") {
            val repo = repoFor(rowSource)
            // A refused mark (a server that keeps it, Jellyfin) changes nothing, also not the marks shown.
            repo
                .setWatched(itemId, contentType, nowWatched)
                .onSuccess { refreshPerItemData() }
                .onFailure { showWatchedMarkFailure(context, it) }
        }
    }

    /**
     * Whether rows offer "Mark watched / unwatched" (and a show row "Mark show watched / unwatched").
     * On Jellyfin the mark goes to its server.
     */
    val supportsWatchedMark: Boolean
        get() = repositoryOrNull?.supportsMarkWatched ?: false

    /**
     * Whether every episode of [seriesId] is watched — the wording of the show row's mark; null
     * when not known here (or the read failed: the menu then offers "watched").
     */
    suspend fun showWatchState(
        seriesId: String,
        rowSource: Long = 0L,
    ): Boolean? = suspendRunCatching { repoFor(rowSource).episodesWatchState(seriesId, null) }.getOrNull()

    /**
     * Marks every episode of [seriesId] watched or unwatched
     * (the season show watched plan Phase 3), then republishes the rows'
     * watched checks and progress as [toggleWatchedStream] does. A failure (a show never opened
     * here, offline) reaches [onError] as a plain-words message.
     */
    fun setShowWatched(
        seriesId: String,
        watched: Boolean,
        rowSource: Long = 0L,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launchGuarded("CategoryViewModel.setShowWatched") {
            repoFor(rowSource)
                .setEpisodesWatched(seriesId, null, watched)
                .onSuccess { refreshPerItemData() }
                .onFailure { e ->
                    onError(
                        context.getString(R.string.watched_mark_many_failed) + "\n" +
                            friendlyErrorMessage(e, context, appSettings.isNerdMode),
                    )
                }
        }
    }

    /**
     * Removes an item (or all episodes of a series) from Recent and returns the Undo, which puts
     * back what was removed (the tv recents favorites plan → A).
     */
    fun removeFromRecent(
        itemId: String,
        contentType: String,
        seriesId: String? = null,
        // The row's source (a merged list's row, Phase 4); 0: this list's.
        rowSource: Long = 0L,
    ): () -> Unit {
        var removal: RecentRemoval? = null
        val removing =
            viewModelScope.launchGuarded("CategoryViewModel.removeFromRecent") {
                // Recent can show before loadCategories() has run (the Live TV preview panel), so this can
                // race the repository. awaitMerged() waits instead of dropping the removal.
                val merged = awaitMerged()
                removal = merged.removeFromRecent(rowSource, itemId, contentType, seriesId)
                showRecentChange(merged)
            }
        return {
            viewModelScope.launchGuarded("CategoryViewModel.undoRemoveFromRecent") {
                removing.join()
                val merged = awaitMerged()
                removal?.let { merged.restoreRecent(it) }
                showRecentChange(merged)
            }
        }
    }

    /**
     * Clear Recent (edit mode): this section's whole Recent list — on every source of the profile —
     * after the screen's one confirmation. Progress and watched marks stay.
     */
    fun clearRecent() {
        viewModelScope.launchGuarded("CategoryViewModel.clearRecent") {
            val merged = awaitMerged()
            merged.clearRecent(contentType)
            showRecentChange(merged)
        }
    }

    /** Recent on screen after a removal, an Undo or a clear: the sources' lists, newest first. */
    private fun showRecentChange(merged: MergedLists) {
        val currentState = _uiState.value
        if (currentState is UiState.Success && currentState.selectedCategoryId == RECENT_CATEGORY_ID) {
            val updatedStreams = merged.publishedRecent(contentType).onSources(sourceId)
            currentStreams = updatedStreams
            _uiState.value =
                currentState.copy(
                    streams = updatedStreams,
                    streamsLoading = false,
                )
        }
    }

    /**
     * The Live TV section entered again (from another section, Home, the TV Guide or Search):
     * Recent reloads, last watched first. The rows change in place with no loading state, because
     * the screen's focus hand-back has already run on the list it found. (Closing the preview
     * layer reloads Recent through [loadStreams].)
     */
    fun reloadRecentOnEntry() {
        val state = _uiState.value
        val onRecent = state is UiState.Success && state.selectedCategoryId == RECENT_CATEGORY_ID && !state.streamsLoading
        if (contentType == ContentType.LIVE_TV && onRecent) {
            viewModelScope.launchGuarded("CategoryViewModel.reloadRecentOnEntry") {
                val merged = awaitMerged()
                merged.refreshRecentItems(contentType)
                showRecentChange(merged)
            }
        }
    }

    fun retry() {
        allowConnectRetries()
        loadCategories()
    }

    /** A Retry or Refresh the user asks for tries every source again at once, whatever its wait. */
    private fun allowConnectRetries() {
        repositoryOrNull?.allowConnectRetry()
        mergedSnapshot?.sources?.forEach { it.repo.allowConnectRetry() }
    }

    /**
     * Refreshes the lastPlayedItemId in the current UI state.
     * Called when returning from the player screen to update focus target.
     */
    fun refreshLastPlayedItem() {
        if (!mergedDeferred.isCompleted) return
        viewModelScope.launchGuarded("CategoryViewModel.refreshLastPlayedItem") {
            val last = readLastPlayed()
            val current = _uiState.value
            if (current is UiState.Success) {
                _uiState.value = current.copy(lastPlayedItemId = last?.second, lastPlayedSource = last?.first ?: 0L)
            }
        }
    }

    /** The item played last across the list's sources, read again ([lastPlayed]). */
    private suspend fun readLastPlayed(): Pair<Long, String>? = awaitMerged().lastPlayed(contentType).also { lastPlayed = it }

    /**
     * Call on every RESUMED of the list's screen. The first is its first composition, which just
     * loaded everything; a later one is a return from another screen (details, the player, search),
     * which re-reads the last played row and the rows' marks. Kept here, not in the screen: the
     * screen's content leaves composition while another screen is on top, so a flag held there
     * starts again on the way back and every return looked like the first.
     */
    fun onScreenResumed() {
        if (!resumedBefore) {
            resumedBefore = true
            return
        }
        refreshLastPlayedItem()
        refreshWatchStateOnResume()
    }

    /**
     * Re-reads favourites, watch progress and watched checks for the rows on screen. Call on resume
     * with [refreshLastPlayedItem]: a mark made on another screen (details, episodes, search) goes
     * straight to the repository, so [watchedIds], [favoriteIds] and [watchProgress] stay stale
     * without this re-read. On the Favourites list, a film unfavourited there (its details page)
     * also leaves the list, in place, as a removal made here does.
     */
    fun refreshWatchStateOnResume() {
        // refreshPerItemData no-ops on its own until repository is initialized.
        viewModelScope.launchGuarded("CategoryViewModel.refreshPerItemData") {
            refreshPerItemData()
            refreshFavoriteTagsLocal()
        }
    }

    /** The sources the list holds, in the profile's order; this list's own alone before they are known. */
    private fun browsingSources(): List<MergedLists.Source> =
        mergedSnapshot?.inProfileOrder
            ?: repositoryOrNull?.let { listOf(MergedLists.Source(it.getProviderId(), "", it)) }.orEmpty()

    /**
     * The Favorite Categories list's rows: one browse-only row per favourited category, every
     * source's (each in its own order), on its source. The id carries the source too.
     */
    private fun favoriteCategoryRows(sources: List<MergedLists.Source>): List<MediaItem> =
        sources.flatMap { source ->
            source.repo.getFavoriteCategoriesForContentType(contentType).map { cat ->
                MediaItem(
                    id = FAVORITE_CATEGORY_ROW_PREFIX + categoryKey(cat.id, source.providerId),
                    name = cat.name,
                    mediaType = org.njarasoa.fijerena.core.player.domain.MediaType.VIDEO_FILE,
                    categoryId = FAVORITE_CATEGORIES_ID,
                    target = BrowseTarget.CategoryRef(cat.id),
                    providerId = source.providerId,
                )
            }
        }

    private fun favoriteCategoryRows(merged: MergedLists): List<MediaItem> = favoriteCategoryRows(merged.inProfileOrder)

    private fun rebuildVirtualCategories(
        repo: MediaRepository,
        regularCategories: List<MediaCategory>,
    ): List<MediaCategory> {
        val virtualCats = mutableListOf<MediaCategory>()
        virtualCats.add(
            MediaCategory(
                id = RECENT_CATEGORY_ID,
                name = context.getString(R.string.category_recent_label),
                isVirtual = true,
            ),
        )
        // With the count of favourites their source no longer lists, when there are some (sections that are not a file source).
        val goneCount =
            if (!isBrowseOnlySource) {
                wanted.state.value.goneFavorites
                    .count { it.contentType == contentType }
            } else {
                0
            }
        val favoritesName = context.getString(R.string.settings_import_favorites_label)
        virtualCats.add(
            MediaCategory(
                id = FAVORITES_CATEGORY_ID,
                name =
                    if (goneCount >
                        0
                    ) {
                        context.resources.getQuantityString(R.plurals.favorite_gone_count_format, goneCount, favoritesName, goneCount)
                    } else {
                        favoritesName
                    },
                isVirtual = true,
            ),
        )
        // Never empty (wanted titles plan, W-D21); kept while it is the open list, as Favorite Categories.
        val wantedCards = wanted.state.value.cards(wantedKind)
        if (wantedKind != null && (wantedCards.isNotEmpty() || currentCategoryId == WANTED_CATEGORY_ID)) {
            val newCount = wantedCards.count { it.isNew }
            val title = context.getString(R.string.wanted_title)
            virtualCats.add(
                MediaCategory(
                    id = WANTED_CATEGORY_ID,
                    name =
                        if (newCount > 0) {
                            context.resources.getQuantityString(R.plurals.wanted_title_new_format, newCount, title, newCount)
                        } else {
                            title
                        },
                    isVirtual = true,
                ),
            )
        }
        val hasFavoriteCategories = browsingSources().any { it.repo.getFavoriteCategoriesForContentType(contentType).isNotEmpty() }
        // Kept while it's the open list even once empty: dropping it left that list selected
        // but unnamed in the header ("Select a category") and its pane showing the old rows.
        if (hasFavoriteCategories || currentCategoryId == FAVORITE_CATEGORIES_ID) {
            virtualCats.add(
                MediaCategory(
                    id = FAVORITE_CATEGORIES_ID,
                    name = context.getString(R.string.category_favorite_categories_label),
                    isVirtual = true,
                ),
            )
        }
        val recentCategories = mergedSnapshot?.recentCategories(contentType) ?: repo.getRecentlyViewedCategories(contentType)
        if (recentCategories.isNotEmpty()) {
            virtualCats.add(
                MediaCategory(
                    id = RECENTLY_VIEWED_CATEGORIES_ID,
                    name = context.getString(R.string.category_recent_categories_label),
                    isVirtual = true,
                ),
            )
        }
        // Last, so their late arrival (TMDB calls) moves no other tab; one is kept while it is the open list.
        if (wantedKind != null) {
            val charts = chartTabs.toMutableList()
            if (isChartCategory(currentCategoryId)) {
                charts.addAll(TmdbChart.entries.filter { chartCategoryId(it) == currentCategoryId && it !in charts })
            }
            charts.forEach { chart ->
                virtualCats.add(
                    MediaCategory(
                        id = chartCategoryId(chart),
                        name = context.getString(ChartRows.titleRes(chart)),
                        isVirtual = true,
                    ),
                )
            }
        }
        return virtualCats + regularCategories
    }

    /** Rebuild virtual categories from local data only — no network I/O. */
    private fun refreshCategoriesLocal() {
        val repo = repositoryOrNull ?: return
        val regularCategories = categories.filter { !it.isVirtual }
        categories = rebuildVirtualCategories(repo, regularCategories)
        // The Favorite Categories list is built from exactly what a category (un)favorite just
        // changed, so its rows have to follow along here — nothing else reloads them.
        if (currentCategoryId == FAVORITE_CATEGORIES_ID) {
            currentStreams = favoriteCategoryRows(browsingSources())
        }
        if (currentCategoryId == WANTED_CATEGORY_ID) currentStreams = wantedRows()
        val last = lastPlayed
        _uiState.value =
            UiState.Success(
                categories = categories,
                selectedCategoryId = currentCategoryId,
                streams = currentStreams,
                streamsLoading = false,
                categoriesRefreshing = false,
                lastPlayedItemId = last?.second,
                lastPlayedSource = last?.first ?: 0L,
                categoriesPayloadSize = getCategoriesPayloadSize(),
                streamsPayloadSize = getPayloadSize(currentCategoryId ?: ""),
                selectedCategorySource = currentCategorySource,
            )
    }

    fun refreshCategories() {
        allowConnectRetries()
        // Immediately rebuild virtual categories from local data so UI updates instantly
        refreshCategoriesLocal()

        // Also refresh from network in the background
        viewModelScope.launchGuarded("CategoryViewModel.refreshCategories") {
            val repo = awaitRepository()
            // A remote M3U loads its playlist once; without this Refresh re-served that copy.
            repo.refreshCatalog()
            val result = mergedCategories(repo)
            result.onSuccess { fetchedCategories ->
                categories = rebuildVirtualCategories(repo, fetchedCategories)
                val last = readLastPlayed()
                _uiState.value =
                    UiState.Success(
                        categories = categories,
                        selectedCategoryId = currentCategoryId,
                        streams = currentStreams,
                        streamsLoading = false,
                        categoriesRefreshing = false,
                        lastPlayedItemId = last?.second,
                        lastPlayedSource = last?.first ?: 0L,
                        categoriesPayloadSize = getCategoriesPayloadSize(),
                        streamsPayloadSize = getPayloadSize(currentCategoryId ?: ""),
                        selectedCategorySource = currentCategorySource,
                    )
            }
        }
    }

    /** Reloads [categoryId]: the selected category's source when it is the selected one. */
    fun refreshStreams(categoryId: String) {
        val source = if (categoryId == currentCategoryId) currentCategorySource else 0L
        loadStreamsJob?.cancel()
        nowPlayingJob?.cancel()
        loadStreamsJob =
            viewModelScope.launchGuarded("CategoryViewModel.refreshStreams") {
                (if (source == 0L) awaitRepository() else repoFor(source)).refreshCatalog()
                loadStreamsInternal(categoryId, source, isRetryEnabled = false)
            }
    }

    /**
     * Reloads the shared Recent list for a caller that shows it apart from the selected category
     * (the Live TV preview panel), without changing the selection. The result arrives via [recentItems].
     */
    suspend fun refreshRecentItems() {
        awaitMerged().refreshRecentItems(contentType)
    }

    /**
     * Favorites fetch, bypassing [uiState] the same way — for the same Live TV preview panel,
     * toggling between the two without disturbing the selected/browsed category. Every source's,
     * each row on its source.
     */
    suspend fun getFavoritesSnapshot(): List<MediaItem> = awaitMerged().favorites(contentType).onSources(awaitRepository().getProviderId())

    // --- Favourite tags (the favourite tags plan) ---

    /** Whether a favourite of [rowSource] can have tags (0: this list's source); see FT-D13. */
    fun supportsFavoriteTags(rowSource: Long): Boolean =
        mergedSnapshot?.supportsFavoriteTags(rowSource) ?: (repositoryOrNull?.supportsFavoriteTags ?: false)

    /** The tag dialog's start: the profile's tags, [target]'s checked. */
    suspend fun favoriteTagsDraft(target: FavoriteTagTarget): FavoriteTagsDraft = awaitMerged().favoriteTagsDraft(target)

    /** Saves [target]'s tags, then brings the tag row and a filtered Favourites list up to date. */
    fun saveFavoriteTags(
        target: FavoriteTagTarget,
        tags: List<String>,
    ) {
        viewModelScope.launchGuarded("CategoryViewModel.saveFavoriteTags") {
            awaitMerged().saveFavoriteTags(target, tags)
            refreshFavoriteTagsLocal()
        }
    }

    /** Shows only the favourites with [tag] (null: all of them) on the Favourites list. */
    fun selectFavoriteTag(tag: String?) {
        if (_selectedFavoriteTag.value == tag) return
        _selectedFavoriteTag.value = tag
        if (currentCategoryId == FAVORITES_CATEGORY_ID) loadStreams(FAVORITES_CATEGORY_ID)
    }

    /** Renames the profile's tag [from] to [to] on every source (FT-D11). */
    fun renameFavoriteTag(
        from: String,
        to: String,
    ) {
        viewModelScope.launchGuarded("CategoryViewModel.renameFavoriteTag") {
            awaitMerged().renameFavoriteTag(from, to)
            if (_selectedFavoriteTag.value.equals(from, ignoreCase = true)) _selectedFavoriteTag.value = FavoriteTags.clean(to)
            if (currentCategoryId == FAVORITES_CATEGORY_ID) loadStreams(FAVORITES_CATEGORY_ID) else refreshFavoriteTagsLocal()
        }
    }

    /** Removes the profile's tag [name] from every favourite on every source (FT-D11). */
    fun deleteFavoriteTag(name: String) {
        viewModelScope.launchGuarded("CategoryViewModel.deleteFavoriteTag") {
            awaitMerged().deleteFavoriteTag(name)
            if (_selectedFavoriteTag.value.equals(name, ignoreCase = true)) _selectedFavoriteTag.value = null
            if (currentCategoryId == FAVORITES_CATEGORY_ID) loadStreams(FAVORITES_CATEGORY_ID) else refreshFavoriteTagsLocal()
        }
    }

    /** The profile's tags, for the Manage Tags dialog. */
    suspend fun profileFavoriteTags(): List<String> = awaitMerged().profileFavoriteTags()

    /**
     * Publishes the tags of this section's favourites and returns the tag to filter by: the chosen
     * one while a favourite still has it, else null (All, FT-D10).
     */
    private fun updateFavoriteTags(merged: MergedLists): String? {
        val tags = merged.favoriteTagsInUse(contentType)
        _favoriteTags.value = tags
        val selected = _selectedFavoriteTag.value?.let { chosen -> tags.firstOrNull { it.equals(chosen, ignoreCase = true) } }
        _selectedFavoriteTag.value = selected
        return selected
    }

    /**
     * After a tag or favourite change made here: the tag row again and, on a filtered Favourites
     * list, the rows that lost the tag leave in place (no reload, so focus stays on the list).
     */
    private suspend fun refreshFavoriteTagsLocal() {
        val merged = awaitMerged()
        val selected = updateFavoriteTags(merged)
        val state = _uiState.value as? UiState.Success ?: return
        if (currentCategoryId != FAVORITES_CATEGORY_ID || state.selectedCategoryId != FAVORITES_CATEGORY_ID) return
        val keep = merged.favorites(contentType, selected).mapTo(HashSet()) { it.providerId to it.id }
        val kept = currentStreams.filter { (it.sourceOr(sourceId) to it.id) in keep }
        if (kept.size != currentStreams.size) {
            currentStreams = kept
            _uiState.value = state.copy(streams = kept)
        }
    }

    /**
     * Live TV's last channel watched: each of the profile's sources has its own, the newest of
     * them, on its source (multi-source plan, Phase 5). Null off Live TV or with none.
     */
    suspend fun lastWatchedChannel(): MediaItem? = if (contentType == ContentType.LIVE_TV) awaitMerged().lastWatchedChannel() else null
}

/** Splits into (virtual, regular) categories — single pass instead of two filters. */
fun List<MediaCategory>.partitionVirtual(): Pair<List<MediaCategory>, List<MediaCategory>> =
    partition { CategoryViewModel.isVirtualId(it.id) }

/**
 * Each source's categories, tagged with it, one list in the order given (the profile's): Live TV,
 * Movies and TV Shows list every source's categories (multi-source plan, Phase 6).
 */
internal fun mergeCategories(lists: List<Pair<Long, List<MediaCategory>>>): List<MediaCategory> =
    lists.flatMap { (source, categories) -> categories.map { it.copy(providerId = source) } }

/**
 * [this] with every row on its source: a row that leaves it 0 is on [listSource]. A list's keys
 * (`sourceKey`) and its per-row state then agree whichever source a row came from.
 */
internal fun List<MediaItem>.onSources(listSource: Long): List<MediaItem> =
    if (none { it.providerId == 0L }) this else map { if (it.providerId == 0L) it.copy(providerId = listSource) else it }

/** A source of a list that couldn't connect: its message says so ([CategoryViewModel]). */
internal class SourceConnectException(
    cause: Throwable,
) : Exception(cause.message, cause)

/** No source of a list loaded: each one's name and failure. */
internal class SectionLoadException(
    val failures: List<Pair<String, Throwable>>,
) : Exception(failures.firstOrNull()?.second?.message, failures.firstOrNull()?.second)

/** One source's categories read for a merged list ([loadedCategories]). */
internal class SourceRead(
    val providerId: Long,
    val name: String,
    val categories: kotlin.Result<List<MediaCategory>>,
)

/**
 * The list a section shows (multi-source plan, Phase 6): the categories of every source that
 * loaded, merged ([mergeCategories]); a source that didn't is left out. A failure only when none
 * loaded, carrying each one's ([SectionLoadException]).
 */
internal fun loadedCategories(reads: List<SourceRead>): kotlin.Result<List<MediaCategory>> {
    val loaded = reads.filter { it.categories.isSuccess }
    return if (loaded.isEmpty() && reads.isNotEmpty()) {
        kotlin.Result.failure(SectionLoadException(reads.map { it.name to it.categories.exceptionOrNull()!! }))
    } else {
        kotlin.Result.success(mergeCategories(loaded.map { it.providerId to it.categories.getOrThrow() }))
    }
}

/**
 * Milliseconds until the first of [programs] that is on air at [nowEpochSec] ends, plus a short
 * margin, so the next load finds the next programme. Null when none is on air: no reload then.
 */
internal fun nowPlayingReloadDelayMs(
    programs: Collection<EpgProgram>,
    nowEpochSec: Long,
): Long? =
    programs
        .asSequence()
        .map { it.endTime }
        .filter { it > nowEpochSec }
        .minOrNull()
        ?.let { end -> (end - nowEpochSec) * MILLIS_PER_SECOND + NOW_PLAYING_RELOAD_MARGIN_MS }

private const val MILLIS_PER_SECOND = 1_000L

/** The wait after a programme's end before the Now lines load again: the guide's query then finds the next one. */
private const val NOW_PLAYING_RELOAD_MARGIN_MS = 1_000L
