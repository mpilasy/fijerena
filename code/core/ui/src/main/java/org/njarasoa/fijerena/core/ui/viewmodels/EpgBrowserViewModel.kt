package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndex
import org.njarasoa.fijerena.core.network.channelindex.IndexedGuideStreamMatcher
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.queue.RefreshQueue
import org.njarasoa.fijerena.core.network.xmltv.EpgBrowserAiring
import org.njarasoa.fijerena.core.network.xmltv.EpgBrowserDateGroup
import org.njarasoa.fijerena.core.network.xmltv.EpgBrowserMatchedStream
import org.njarasoa.fijerena.core.network.xmltv.EpgBrowserProgram
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.network.xmltv.EpgFileManager
import org.njarasoa.fijerena.core.network.xmltv.EpgIndexBusyException
import org.njarasoa.fijerena.core.network.xmltv.EpgRefreshSchedule
import org.njarasoa.fijerena.core.network.xmltv.EpgSearchPath
import org.njarasoa.fijerena.core.network.xmltv.GuideAiringMatcher
import org.njarasoa.fijerena.core.network.xmltv.GuideChannels
import org.njarasoa.fijerena.core.network.xmltv.GuideScope
import org.njarasoa.fijerena.core.network.xmltv.GuideStreamMatcher
import org.njarasoa.fijerena.core.network.xmltv.XmltvSearchService
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDatabase
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexState
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgSearchResultRow
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.utils.DateText
import org.njarasoa.fijerena.core.ui.utils.UiText
import org.njarasoa.fijerena.core.ui.utils.launchGuarded
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class EpgBrowserViewModel(
    private val context: Context,
    private val providerRepository: ProviderRepository,
    /**
     * Opened from a TV Guide (GD5): that guide's list — a category, or the virtual `recent` /
     * `favorites` — whose channels the screen offers as an "In <category> only" filter. Null: the
     * whole guide, no such filter.
     */
    private val categoryId: String? = null,
    /** The source of the TV Guide it was opened from; 0 when not opened from one. */
    private val contextProviderId: Long = 0L,
) : ViewModel() {
    /** Key for grouping programmes without allocating new lowercase strings. */
    private class ProgramGroupKey(
        title: String,
        description: String?,
    ) {
        private val trimmedTitle = title.trim()
        private val trimmedDescription = description?.trim() ?: ""
        private val hash: Int

        init {
            var h = 0
            for (i in trimmedTitle.indices) h = 31 * h + trimmedTitle[i].lowercaseChar().code

            // Incorporate a prime multiplier before description to reduce collisions
            h *= 31
            for (i in trimmedDescription.indices) h = 31 * h + trimmedDescription[i].lowercaseChar().code

            hash = h
        }

        override fun equals(other: Any?): Boolean {
            val isEqual =
                when {
                    this === other -> true
                    other !is ProgramGroupKey -> false
                    this.hash != other.hash -> false
                    !this.trimmedTitle.equals(other.trimmedTitle, ignoreCase = true) -> false
                    else -> this.trimmedDescription.equals(other.trimmedDescription, ignoreCase = true)
                }
            return isEqual
        }

        override fun hashCode(): Int = hash
    }

    sealed interface UiState {
        data object Idle : UiState

        data object NoEpgFile : UiState

        data object Searching : UiState

        /**
         * [query] couldn't run because the search index is being rebuilt. [refreshing] is true
         * while an EPG refresh is in progress, false when an interrupted rebuild is being redone.
         * The search reruns by itself once the index is ready.
         */
        data class IndexBusy(
            val query: String,
            val refreshing: Boolean,
        ) : UiState

        data class Results(
            val query: String,
            val dateGroups: List<EpgBrowserDateGroup>,
            val totalPrograms: Int,
            val totalAirings: Int,
            val truncated: Boolean,
            val searchTimeMs: Long,
            val searchedFromIndex: Boolean = false,
            val searchPath: EpgSearchPath = EpgSearchPath.NONE,
        ) : UiState

        // [query]: the search that failed, for Retry.
        data class Error(
            val message: String,
            val query: String = "",
        ) : UiState
    }

    companion object {
        private const val PAGE_SIZE = 50
        private const val PREFETCH_DISTANCE = 25
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /**
     * The profile's sources that can have guide sources (they have live channels), id to name, in
     * its order: the TV Guide button opens the first; the Guide sources button shows when there is
     * one and opens the one Guide Sources page.
     */
    private val _guideSourceOwners = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    val guideSourceOwners: StateFlow<List<Pair<Long, String>>> = _guideSourceOwners.asStateFlow()

    /** Indexer state exposed for UI (progress banner, settings display). */
    val indexState: StateFlow<EpgIndexState> = EpgIndexer.getInstance(context).state

    private var searchJob: Job? = null
    private val searchService = XmltvSearchService(context)

    // Each airing is matched on its own source's channels and hidden live categories, read again for
    // each search: an airing matched to a stream in a hidden category is dropped, so a filter (a Kid
    // profile's) cannot be bypassed through the guide. Kept out of EpgChannelMatcher, which is cached
    // across profiles (the guide watch wrong channel plan, fix 3).
    @Volatile private var airingMatcher: GuideAiringMatcher? = null

    // Cache AppSettings instance to avoid constructing a new object on every property read
    private val appSettings = AppSettings(context)

    private val _epgSearchHistory = MutableStateFlow<List<String>>(emptyList())
    val epgSearchHistory: StateFlow<List<String>> = _epgSearchHistory.asStateFlow()

    /**
     * The stream ids of [categoryId]'s channels, resolved the way the TV Guide resolves them
     * (virtual lists included), one entry per source; null without a [categoryId] or until they are loaded.
     */
    private val _contextChannels = MutableStateFlow<List<GuideChannels>?>(null)
    val contextChannels: StateFlow<List<GuideChannels>?> = _contextChannels.asStateFlow()

    private val epgFileManager = EpgFileManager.getInstance(context)

    /**
     * The sources whose guides this screen searches: every source of the profile in use
     * ([GuideScope]). Everything below reports on them alone.
     */
    private val searchedProviderIdsFlow: Flow<Set<Long>> =
        providerRepository
            .profileSources(appSettings.activeProfileId)
            .map { list -> GuideScope.searchedProviders(list).mapTo(HashSet()) { it.id } }
            .distinctUntilChanged()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    /**
     * Only the searched providers' refresh drives this screen's progress UI: one pipeline serves
     * every provider, and EpgFileManager.state shows them all.
     */
    val epgProcessingState: StateFlow<EpgFileManager.MultiSourceState> =
        searchedProviderIdsFlow
            .flatMapLatest { providerIds ->
                if (providerIds.isEmpty()) {
                    flowOf(EpgFileManager.MultiSourceState.Idle)
                } else {
                    epgFileManager.stateFor(providerIds)
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EpgFileManager.MultiSourceState.Idle)

    /**
     * The guide sources of the searched sources only, not of every provider: an unsearched provider
     * whose EPG never ran would make a fresh one read as "Never refreshed".
     */
    private val sourcesFlow: Flow<List<org.njarasoa.fijerena.core.network.provider.EpgSourceEntity>> =
        combine(
            searchedProviderIdsFlow,
            SettingsDatabase.getInstance(context).epgSourceDao().getAllSources(),
            SettingsDatabase.getInstance(context).epgSourceDao().getAllLinks(),
        ) { providerIds, sources, links ->
            val read = links.filter { it.providerId in providerIds }.mapTo(HashSet()) { it.sourceId }
            sources.filter { it.id in read }
        }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    /**
     * Oldest `lastIngestedAtMs` among enabled sources that have run: the data is as fresh as its
     * stalest source. A source that never ran is counted in [neverRunSourceCount] instead, so it does
     * not hide how current the others are.
     *
     * `null` when there are no enabled sources, `0L` when none of them has ever run.
     */
    val oldestEnabledIngestedAtMs: StateFlow<Long?> =
        sourcesFlow
            .map { list ->
                val enabled = list.filter { it.enabled }
                when {
                    enabled.isEmpty() -> null
                    else -> enabled.filter { it.lastIngestedAtMs > 0L }.minOfOrNull { it.lastIngestedAtMs } ?: 0L
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Enabled sources that ran, but longer ago than their own refresh interval allows. */
    val staleSourceCount: StateFlow<Int> =
        sourcesFlow
            .map { list ->
                val now = System.currentTimeMillis()
                val unsetHours = EpgRefreshSchedule.legacyIntervalHours(appSettings)
                list.count { it.enabled && it.lastIngestedAtMs > 0L && isOlderThanInterval(it, now, unsetHours) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private fun isOlderThanInterval(
        source: org.njarasoa.fijerena.core.network.provider.EpgSourceEntity,
        nowMs: Long,
        unsetHours: Int,
    ): Boolean = nowMs - source.lastIngestedAtMs > EpgRefreshSchedule.intervalMs(EpgRefreshSchedule.intervalHours(source, unsetHours))

    /** Whether any guide source is switched off — with none on, the header says the guide is off rather than missing. */
    val hasOffSources: StateFlow<Boolean> =
        sourcesFlow
            .map { list -> list.any { !it.enabled } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Enabled sources that have never run at all — counted, not aged. */
    val neverRunSourceCount: StateFlow<Int> =
        sourcesFlow
            .map { list -> list.count { it.enabled && it.lastIngestedAtMs == 0L } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _userMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 1)
    val userMessage: SharedFlow<UiText> = _userMessage.asSharedFlow()

    fun refreshStale() {
        viewModelScope.launch {
            // A refresh covers the searched sources' own guide sources, and the task id it queues
            // under is scoped to those providers too.
            val providerIds =
                withContext(Dispatchers.IO) { GuideScope.searchedProviders(providerRepository.profileSourcesList()).map { it.id } }
            if (providerIds.isEmpty()) {
                _userMessage.tryEmit(UiText.StringResource(R.string.epg_up_to_date))
                return@launch
            }
            val taskId = EpgFileManager.refreshStaleTaskId(providerIds)
            // Waiting in the queue or running already: the tap only says so.
            if (taskId in RefreshQueue.queuedTaskIds.value || taskId in RefreshQueue.activeTaskIds.value) {
                _userMessage.tryEmit(UiText.StringResource(R.string.epg_refresh_in_queue))
                return@launch
            }
            val now = System.currentTimeMillis()
            val unsetHours = EpgRefreshSchedule.legacyIntervalHours(appSettings)
            val sourceDao = SettingsDatabase.getInstance(context).epgSourceDao()
            // A guide source read by several sources counts one time.
            val stale =
                withContext(Dispatchers.IO) {
                    sourceDao.getEnabledSourcesForProviders(providerIds)
                }.filter { it.lastIngestedAtMs == 0L || isOlderThanInterval(it, now, unsetHours) }
            if (stale.isEmpty()) {
                _userMessage.tryEmit(UiText.StringResource(R.string.epg_up_to_date))
                return@launch
            }
            _userMessage.tryEmit(UiText.PluralResource(R.plurals.epg_refreshing_stale, stale.size, stale.size))
            epgFileManager.launchRefreshStale(providerIds)
        }
    }

    private val _pagedNowPlaying = MutableStateFlow<Flow<PagingData<EpgSearchResultRow>>>(emptyFlow())
    val pagedNowPlaying: StateFlow<Flow<PagingData<EpgSearchResultRow>>> = _pagedNowPlaying.asStateFlow()

    private val _pagedSearchResults = MutableStateFlow<Flow<PagingData<EpgSearchResultRow>>>(emptyFlow())
    val pagedSearchResults: StateFlow<Flow<PagingData<EpgSearchResultRow>>> = _pagedSearchResults.asStateFlow()

    init {
        val indexer = EpgIndexer.getInstance(context)
        when (indexer.state.value) {
            is EpgIndexState.Indexed -> {
                initPagedNowPlaying()
            }

            // Indexing/Optimizing/Failed still have a guide on disk — a refresh is no reason to
            // claim there isn't one.
            is EpgIndexState.NotIndexed -> {
                _uiState.value = UiState.NoEpgFile
            }

            else -> {}
        }
        viewModelScope.launchGuarded("EpgBrowserViewModel.indexState") {
            indexer.state.collect { state ->
                if (state !is EpgIndexState.Indexed) return@collect
                // A busy search, or a LIKE-fallback one that may be incomplete, gets the full
                // FTS answer once the index is ready.
                when (val current = _uiState.value) {
                    is UiState.IndexBusy -> {
                        performSearch(current.query)
                    }

                    is UiState.Results -> {
                        if (current.searchPath == EpgSearchPath.LIKE_FALLBACK) performSearch(current.query)
                    }

                    else -> {}
                }
            }
        }
        _epgSearchHistory.value = appSettings.getEpgSearchHistory()
        // The profile in use's history, read again when another profile is picked.
        viewModelScope.launchGuarded("EpgBrowserViewModel.followProfileHistory") {
            appSettings.observeActiveProfileId().collect { _epgSearchHistory.value = appSettings.getEpgSearchHistory() }
        }
        viewModelScope.launchGuarded("EpgBrowserViewModel.channelMatcher") { ensureChannelMatcherCurrent(loadScope()) }
        loadGuideSourceOwners()
        categoryId?.let { id ->
            viewModelScope.launchGuarded("EpgBrowserViewModel.contextStreams") { loadContextStreamIds(id) }
        }
        // The profile's sources changed while this screen is open (turned on or off, here or on
        // another device): what was loaded once above follows, and the results on screen are rerun.
        viewModelScope.launchGuarded("EpgBrowserViewModel.sources") {
            searchedProviderIdsFlow.drop(1).collect {
                loadGuideSourceOwners()
                ensureChannelMatcherCurrent(loadScope())
                categoryId?.let { id -> loadContextStreamIds(id) }
                (_uiState.value as? UiState.Results)?.let { performSearch(it.query) }
            }
        }
    }

    private suspend fun loadContextStreamIds(categoryId: String) {
        // "In <category> only" stays on the guide's own source; Recent and Favourites are every
        // source's, as the TV Guide lists them, each channel on its own source.
        val guideProviderId = contextProviderId.takeIf { it > 0L } ?: return
        val container = AppContainer.getInstance(context)
        val repository = container.getMediaRepository(guideProviderId)
        val lists = CategoryViewModel.guideLists(container, repository, categoryId)
        val items =
            (
                CategoryViewModel.virtualCategoryItems(lists, categoryId, ContentType.LIVE_TV)
                    ?: repository.getItems(categoryId, ContentType.LIVE_TV).getOrThrow()
            ).onSources(guideProviderId)
        _contextChannels.value =
            items.groupBy { it.providerId }.map { (source, sourceItems) ->
                val itemsById = sourceItems.associateBy { it.id }
                GuideChannels(
                    streamIds = sourceItems.mapTo(HashSet()) { it.id },
                    byEpgChannelId =
                        lists
                            .repoFor(source)
                            .matchGuideChannels(sourceItems)
                            .entries
                            .mapNotNull { (itemId, xmltvId) ->
                                val item = itemsById[itemId] ?: return@mapNotNull null
                                val streamId = item.id.toIntOrNull() ?: return@mapNotNull null
                                xmltvId.lowercase() to
                                    EpgBrowserMatchedStream(streamId, item.name, item.categoryId, providerId = source)
                            }.toMap(),
                    providerId = source,
                )
            }
    }

    private fun loadGuideSourceOwners() {
        viewModelScope.launchGuarded("EpgBrowserViewModel.guideSourceOwners") {
            _guideSourceOwners.value =
                withContext(Dispatchers.IO) {
                    providerRepository
                        .profileSourcesList()
                        .filter { MediaProviderFactory.hasLiveTv(it) }
                        .map { it.id to it.name }
                }
        }
    }

    /** The guide sources searched, of every source of the profile in use. */
    private suspend fun loadScope(): GuideScope = withContext(Dispatchers.IO) { GuideScope.load(context) }

    /**
     * Loads (or refreshes) [airingMatcher] for the sources of [scope]: one [IndexedGuideStreamMatcher]
     * per source (lookups on the channel index, see the channel index plan) and each source's hidden
     * live categories.
     */
    private suspend fun ensureChannelMatcherCurrent(scope: GuideScope) {
        withContext(Dispatchers.IO) {
            try {
                val xtreamDb = XtreamDatabase.getInstance(context)
                val hidden = HashMap<Long, Set<String>>()
                val matchers = HashMap<Long, GuideStreamMatcher>()
                // Each source's channels through the channel index: nothing built from all of them.
                // A source whose keys are first being built is matched the old way meanwhile.
                val usable = ChannelIndex.usable(context, scope.providers)
                for (provider in scope.providers) {
                    hidden[provider.id] =
                        xtreamDb
                            .categoryDao()
                            .getAllCategoriesIncludingExcluded(provider.id, XtreamCategoryEntity.TYPE_LIVE)
                            .filter { it.excluded }
                            .mapTo(HashSet()) { it.categoryId }
                    matchers[provider.id] =
                        if (provider.id in usable) {
                            IndexedGuideStreamMatcher.of(context, provider.id)
                        } else {
                            EpgChannelMatcher.getOrCreate(provider.id) {
                                xtreamDb.streamDao().getAllStreamsIncludingExcluded(provider.id, XtreamStreamEntity.TYPE_LIVE)
                            }
                        }
                }
                airingMatcher = GuideAiringMatcher(scope.providerIdsBySourceId, matchers, hidden)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("EpgBrowserViewModel", "Failed to ensure channel matcher", e)
            }
        }
    }

    private fun initPagedNowPlaying() {
        val indexer = EpgIndexer.getInstance(context)
        viewModelScope.launchGuarded("EpgBrowserViewModel.pagedNowPlaying") {
            indexer.state.collect { state ->
                if (state is EpgIndexState.Indexed) {
                    loadNowPlaying()
                }
            }
        }
    }

    private fun loadNowPlaying() {
        viewModelScope.launchGuarded("EpgBrowserViewModel.loadNowPlaying") {
            val db = EpgIndexDatabase.getInstance(context)
            val dao = db.epgIndexDao()

            // A channel of any searched source reads that source's guide sources.
            val sourceIds = loadScope().sourceIds

            val nowEpoch = System.currentTimeMillis() / 1000L
            _pagedNowPlaying.value =
                Pager(
                    config =
                        PagingConfig(
                            pageSize = PAGE_SIZE,
                            prefetchDistance = PREFETCH_DISTANCE,
                            enablePlaceholders = false,
                        ),
                ) {
                    dao.getPagedNowPlaying(nowEpoch, sourceIds)
                }.flow.cachedIn(viewModelScope)
        }
    }

    fun performSearch(query: String) {
        if (query.length < 2) return

        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                _uiState.value = UiState.Searching
                appSettings.addEpgSearchHistory(query)
                _epgSearchHistory.value = appSettings.getEpgSearchHistory()
                try {
                    val startTime = System.currentTimeMillis()
                    val scope = loadScope()
                    ensureChannelMatcherCurrent(scope)
                    val result = withContext(Dispatchers.IO) { searchService.search(query, scope.sourceIds) }
                    val elapsed = System.currentTimeMillis() - startTime

                    if (result == null) {
                        _uiState.value = UiState.NoEpgFile
                        return@launch
                    }

                    val sourceNames = scope.sourceNames
                    val matcher = airingMatcher
                    // One airing per source that has the channel: a guide source read by several
                    // sources is matched on each source's own channels. With no match, one airing
                    // on the guide source's first source. Off the main thread: a match reads the
                    // channel index.
                    val (allAirings, dateGroups) =
                        withContext(Dispatchers.Default) {
                            val airingsOfProgrammes =
                                result.programmes.flatMap { prog ->
                                    val channel = result.channels[prog.channelId]
                                    val channelName = channel?.displayName ?: prog.channelId
                                    val airing =
                                        EpgBrowserAiring(
                                            channelId = prog.channelId,
                                            channelName = channelName,
                                            channelIconUrl = channel?.iconUrl,
                                            startEpoch = prog.startEpoch,
                                            endEpoch = prog.endEpoch,
                                            sourceId = prog.sourceId,
                                        )
                                    val matches = matcher?.matchAll(prog.sourceId, prog.channelId, channelName).orEmpty()
                                    val airings =
                                        if (matches.isEmpty()) {
                                            val providerId = scope.providerIdsOf(prog.sourceId).firstOrNull() ?: 0L
                                            listOf(airing.copy(providerId = providerId, sourceName = sourceNames[providerId]))
                                        } else {
                                            matches.map {
                                                airing.copy(
                                                    matchedStream = it,
                                                    providerId = it.providerId,
                                                    sourceName = sourceNames[it.providerId],
                                                )
                                            }
                                        }
                                    airings.map { AiringWithProgramme(prog.title, prog.description, prog.category, it) }
                                }
                            airingsOfProgrammes to applyChannelMatching(groupByDate(airingsOfProgrammes))
                        }
                    val totalAirings = allAirings.size
                    val totalPrograms = dateGroups.sumOf { it.programs.size }

                    _uiState.value =
                        UiState.Results(
                            query = query,
                            dateGroups = dateGroups,
                            totalPrograms = totalPrograms,
                            totalAirings = totalAirings,
                            truncated = result.truncated,
                            searchTimeMs = elapsed,
                            searchedFromIndex = result.searchedFromIndex,
                            searchPath = result.searchPath,
                        )

                    // Also set up paged search results for large datasets
                    initPagedSearch(query)
                } catch (e: OutOfMemoryError) {
                    System.gc()
                    _uiState.value = UiState.Error(context.getString(R.string.epg_error_file_too_large), query)
                } catch (e: EpgIndexBusyException) {
                    // Index is being rebuilt — not "no results": say so, and rerun the query when
                    // the index state reaches Indexed (see init).
                    _uiState.value = UiState.IndexBusy(query, isRefreshInProgress())
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _uiState.value = UiState.Error(friendlyErrorMessage(e, context, appSettings.isNerdMode), query)
                }
            }
    }

    private fun isRefreshInProgress(): Boolean =
        when (epgFileManager.state.value) {
            is EpgFileManager.MultiSourceState.Pending,
            is EpgFileManager.MultiSourceState.Processing,
            is EpgFileManager.MultiSourceState.Finalizing,
            is EpgFileManager.MultiSourceState.Retrying,
            -> {
                true
            }

            else -> {
                EpgIndexer.getInstance(context).state.value.let {
                    it is EpgIndexState.Indexing || it is EpgIndexState.Optimizing
                }
            }
        }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.value = UiState.Idle
        _pagedSearchResults.value = emptyFlow()
    }

    fun removeEpgSearchHistoryEntry(query: String) {
        appSettings.removeEpgSearchHistory(query)
        _epgSearchHistory.value = appSettings.getEpgSearchHistory()
    }

    fun clearEpgSearchHistory() {
        appSettings.clearEpgSearchHistory()
        _epgSearchHistory.value = emptyList()
    }

    private fun initPagedSearch(query: String) {
        val indexer = EpgIndexer.getInstance(context)
        if (indexer.state.value is EpgIndexState.Indexed) {
            val now = System.currentTimeMillis() / 1000L
            val windowStart = now
            val windowEnd = Long.MAX_VALUE // no upper limit, as in XmltvSearchService.search

            val sanitized =
                query
                    .replace("\"", "")
                    .replace("*", "")
                    .replace("(", "")
                    .replace(")", "")
                    .replace(":", "")
                    .trim()
            if (sanitized.isBlank()) return

            viewModelScope.launch {
                val ftsQuery = "\"$sanitized\"*"
                val db = EpgIndexDatabase.getInstance(context)
                val dao = db.epgIndexDao()

                val sourceIds = loadScope().sourceIds

                val matcher = airingMatcher
                _pagedSearchResults.value =
                    Pager(
                        config =
                            PagingConfig(
                                pageSize = PAGE_SIZE,
                                prefetchDistance = PREFETCH_DISTANCE,
                                enablePlaceholders = false,
                            ),
                    ) {
                        dao.searchByTitleFtsPaged(ftsQuery, sourceIds, windowStart, windowEnd)
                    }.flow
                        .map { pagingData ->
                            pagingData.filter { row ->
                                // A match reads the channel index: off the main thread.
                                withContext(
                                    Dispatchers.IO,
                                ) { matcher?.isShown(row.sourceId, row.channelId, row.channelDisplayName) != false }
                            }
                        }.cachedIn(viewModelScope)
            }
        }
    }

    fun refreshNowPlaying() {
        initPagedNowPlaying()
    }

    private data class AiringWithProgramme(
        val title: String,
        val description: String?,
        val category: String?,
        val airing: EpgBrowserAiring,
    )

    private fun applyChannelMatching(dateGroups: List<EpgBrowserDateGroup>): List<EpgBrowserDateGroup> {
        val matcher = airingMatcher
        return if (matcher == null) {
            dateGroups
        } else {
            dateGroups
                .map { group ->
                    group.copy(
                        programs =
                            group.programs
                                .map { program ->
                                    // `program.airings` is already sorted by `startEpoch`. By accumulating
                                    // matches and non-matches separately and concatenating, we preserve
                                    // that order in O(N), with no re-sort.
                                    val matchedList = ArrayList<EpgBrowserAiring>()
                                    val unmatchedList = ArrayList<EpgBrowserAiring>()

                                    for (airing in program.airings) {
                                        // Matched per source in performSearch.
                                        val matched = airing.matchedStream
                                        when {
                                            // excluded channel, or one in a hidden category: drop from search results
                                            matched != null && matcher.isHidden(matched) -> Unit

                                            matched != null -> matchedList.add(airing.copy(matchedStream = matched))

                                            else -> unmatchedList.add(airing) // no corresponding stream at all — keep as before
                                        }
                                    }

                                    val sorted = ArrayList<EpgBrowserAiring>(matchedList.size + unmatchedList.size)
                                    sorted.addAll(matchedList)
                                    sorted.addAll(unmatchedList)

                                    program.copy(airings = sorted)
                                }.filter { it.airings.isNotEmpty() },
                    )
                }.filter { it.programs.isNotEmpty() }
        }
    }

    private fun groupByDate(airings: List<AiringWithProgramme>): List<EpgBrowserDateGroup> {
        val zoneId = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zoneId)

        val byDay =
            airings.groupBy {
                java.time.Instant
                    .ofEpochSecond(it.airing.startEpoch)
                    .atZone(zoneId)
                    .toLocalDate()
            }

        return byDay.entries
            .sortedBy { it.key }
            .map { (localDate, dayAirings) ->
                val label = DateText.dayLabel(context.resources, localDate, today)

                // Compute day start epoch (midnight local time) for sorting
                val dayStartEpoch = localDate.atStartOfDay(zoneId).toInstant().epochSecond

                val programs =
                    dayAirings
                        .groupBy {
                            ProgramGroupKey(it.title, it.description)
                        }.entries
                        .mapIndexed { progIndex, (key, group) ->
                            val rep = group.first()
                            val firstAiring = group.minBy { it.airing.startEpoch }.airing
                            val id = "${rep.title}::${rep.description}::${firstAiring.channelId}::${firstAiring.startEpoch}::$progIndex"
                            EpgBrowserProgram(
                                id = id,
                                title = rep.title,
                                description = rep.description ?: group.firstNotNullOfOrNull { it.description },
                                category = rep.category ?: group.firstNotNullOfOrNull { it.category },
                                airings = group.map { it.airing }.sortedBy { it.startEpoch },
                            )
                        }.sortedBy { it.airings.first().startEpoch }

                EpgBrowserDateGroup(
                    dateLabel = label,
                    dayStartEpoch = dayStartEpoch,
                    programs = programs,
                )
            }
    }
}

/**
 * "12 programmes (30 airings) — 1.2s [FTS phrase]": the results header's line for a Nerd, in the
 * app language. The search path tags stay in English: they name the code paths.
 */
@androidx.compose.runtime.Composable
fun EpgBrowserViewModel.UiState.Results.statsLine(): String {
    val timeStr = String.format(Locale.US, "%.1f", searchTimeMs / 1000.0)
    val truncatedLabel =
        androidx.compose.ui.res
            .stringResource(R.string.epg_browser_stats_truncated)
    val truncatedSuffix = if (truncated) " $truncatedLabel" else ""
    val sourceSuffix =
        when {
            !searchedFromIndex -> {
                " [XML scan]"
            }

            else -> {
                when (searchPath) {
                    EpgSearchPath.FTS_PHRASE -> " [FTS phrase]"
                    EpgSearchPath.FTS_AND -> " [FTS AND]"
                    EpgSearchPath.LIKE_FALLBACK -> " [LIKE fallback]"
                    EpgSearchPath.NONE -> " [indexed]"
                }
            }
        }
    val programmes =
        androidx.compose.ui.res
            .pluralStringResource(R.plurals.epg_browser_stats_programmes, totalPrograms, totalPrograms)
    val airings =
        androidx.compose.ui.res
            .pluralStringResource(R.plurals.epg_browser_stats_airings, totalAirings, totalAirings)
    return "$programmes ($airings) — ${timeStr}s$truncatedSuffix$sourceSuffix"
}

/** Why [EpgBrowserViewModel.UiState.IndexBusy.query] hasn't run yet. */
@androidx.compose.runtime.Composable
fun EpgBrowserViewModel.UiState.IndexBusy.message(): String =
    if (refreshing) {
        androidx.compose.ui.res
            .stringResource(R.string.epg_browser_busy_refreshing_format, query)
    } else {
        androidx.compose.ui.res
            .stringResource(R.string.epg_browser_busy_rebuilding_format, query)
    }

/**
 * Empty-state message when there are no (matched) results for the query — or none on the channels
 * of [contextName], when the results are limited to a TV Guide's list (GD5).
 */
@androidx.compose.runtime.Composable
fun EpgBrowserViewModel.UiState.Results.noResultsMessage(
    matchedOnly: Boolean,
    contextName: String? = null,
): String =
    if (contextName != null) {
        androidx.compose.ui.res
            .stringResource(R.string.epg_browser_no_results_in_category_format, query, contextName)
    } else {
        // The one wording of every search's "no results" (Search's Catalogue and Teams too).
        androidx.compose.ui.res
            .stringResource(R.string.search_no_results_query_format, query)
    }
