package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.player.api.XtreamStreamUrl
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import org.njarasoa.fijerena.core.player.domain.CatchupWindow
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.ItemLanguages
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.StartTracks
import org.njarasoa.fijerena.core.player.domain.TrackLanguagePreference
import org.njarasoa.fijerena.core.player.domain.flattenedEpisodes
import org.njarasoa.fijerena.core.player.domain.isResumableAt
import org.njarasoa.fijerena.core.player.domain.normalisedLanguage
import org.njarasoa.fijerena.core.player.domain.preferredAudioLanguages
import org.njarasoa.fijerena.core.player.domain.skipSegmentsFromChapters
import org.njarasoa.fijerena.core.player.domain.sortedSeasons
import org.njarasoa.fijerena.core.player.domain.startTracks
import org.njarasoa.fijerena.core.player.domain.titleNamesSubtitles
import org.njarasoa.fijerena.core.player.model.EngineStream
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.ServerSubtitle
import org.njarasoa.fijerena.core.player.model.SidecarSubtitle
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.utils.DateText
import org.njarasoa.fijerena.core.ui.utils.launchGuarded
import java.net.SocketTimeoutException
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs

@OptIn(UnstableApi::class)
class StreamLoaderViewModel(
    private val context: Context,
    private val initialStreamId: String,
    private val initialStreamName: String,
    private val categoryId: String,
    private val contentType: String,
    private val episodeId: String? = null,
    private val episodeExtension: String? = null,
    private val seriesId: String? = null,
    private val seriesName: String? = null,
    private val startFromBeginning: Boolean = false,
    // Catch-up: plays this archive window of live channel [initialStreamId] instead of the channel,
    // like a film (seek, pause, no Recent, no zapping); [programTitle] is the programme.
    private val catchup: CatchupWindow? = null,
    private val programTitle: String? = null,
    // The source the stream is on (the route's).
    private val providerId: Long = 0L,
    // Starts here rather than at the watch row (Send to TV); a film or an episode only.
    private val startPositionMs: Long? = null,
    // The engine's stream and state: a live channel goes into Recent only after it shows a picture.
    private val engine: StateFlow<EngineStream> = StreamingPlaybackService.engineStream,
    // How long a load may take, repository and URL together, before it ends in Error.
    private val loadTimeoutMs: Long = LOAD_TIMEOUT_MS,
) : ViewModel() {
    // Live TV as it airs; false for catch-up, which plays a live channel's archive like a film.
    private val isLiveTv = contentType == ContentType.LIVE_TV && catchup == null

    var currentEpisodeId: String? = episodeId
        private set
    var currentEpisodeExtension: String? = episodeExtension
        private set
    private val episode: EpisodeId?
        get() = currentEpisodeId?.let(::EpisodeId)
    private val series = seriesId?.let(::SeriesId)

    sealed class StreamState {
        data object Loading : StreamState()

        data class Success(
            val streamUrl: String,
            val streamHeaders: Map<String, String>,
            val streamName: String,
            val streamId: String,
            val resumePosition: Long,
            val isLive: Boolean,
            val description: String? = null,
            val categoryStreams: List<MediaItem> = emptyList(),
            val currentEpgProgram: EpgProgram? = null,
            val nextEpgProgram: EpgProgram? = null,
            val isFavorite: Boolean = false,
            // Where the audio and the subtitles start: the item's or the series' saved choice, the
            // profile's track languages, or the stream's default (the preferred track languages plan).
            val startTracks: StartTracks = StartTracks(),
            // The profile's track languages; blank for Live TV and catch-up, which do not use them.
            val trackLanguages: TrackLanguagePreference = TrackLanguagePreference(),
            // What the item tells about its languages; TMDB's original language lands with the detail.
            val itemLanguages: ItemLanguages = ItemLanguages(),
            // Set for episode playback only — the OSD uses it as the big title, demoting
            // [streamName] (the episode title) to a subtitle line.
            val seriesName: String? = null,
            // "S{season}:E{episode}", e.g. "S3:E1" — set once the episode's series detail
            // resolves; null for movies, Live TV, and until that lookup finishes.
            val episodeLabel: String? = null,
            // The logo art for the OSD title: TMDB's wordmark for a film or a series, the channel's
            // own icon for Live TV. Null until the lookup finishes, or when there is none.
            val logoUrl: String? = null,
            val nextEpisode: EpisodeItem? = null,
            // Whether the provider lets episodes roll on to [nextEpisode] (autoplay next episode):
            // Xtream and Jellyfin yes. Set with [nextEpisode].
            val supportsAutoplayNext: Boolean = false,
            // Catch-up: "Channel · Yesterday 17:15" under the programme title ([streamName]).
            val catchupLabel: String? = null,
            // Live TV: how many days the channel keeps an archive (0 none) — Start over on the
            // programme on air when it can be replayed. Set with the guide lookup.
            val archiveDays: Int = 0,
            // The source this stream plays from, for live sync's "now playing".
            val sourceName: String? = null,
            // The source stays on this device (Local): live sync's "now playing" must not publish it.
            val deviceOnly: Boolean = false,
            // The item's subtitle tracks as its server lists them (Jellyfin), and the place of the one the
            // stream was asked for (-1: none); the Subtitles list shows them when the stream holds none.
            val subtitleOptions: List<ServerSubtitle> = emptyList(),
            val chosenSubtitle: Int = -1,
            // External sidecar subtitle files matched beside a Local or SMB video file.
            val sidecarSubtitles: List<SidecarSubtitle> = emptyList(),
            // The item's chapter markers and the parts a Skip control jumps over.
            val chapters: List<ChapterMark> = emptyList(),
            val skipSegments: List<SkipSegment> = emptyList(),
        ) : StreamState() {
            /** The audio languages Media3 prefers when the stream starts; empty: English. */
            val preferredAudioLanguages: List<String>
                get() = preferredAudioLanguages(trackLanguages, itemLanguages)
        }

        data class Error(
            val message: String,
            // The stream the failed load was for; null when no load was running (the repository).
            val streamId: String? = null,
        ) : StreamState()
    }

    private val _state = MutableStateFlow<StreamState>(StreamState.Loading)
    val state: StateFlow<StreamState> = _state.asStateFlow()

    // The shared Recent list, so the channel flyout matches the browse row and the preview panel.
    // Live TV only: no VOD player shows it, and collecting it there costs a fetch nobody reads.
    private val _recentItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val recentItems: StateFlow<List<MediaItem>> = _recentItems.asStateFlow()

    // Set once by the init job on IO. A load waits for it ([awaitRepository]) rather than returning
    // without it: a preview re-pointed before it is ready must still play the channel it names.
    private val repository = MutableStateFlow<MediaRepository?>(null)
    private val mediaRepository: MediaRepository? get() = repository.value
    private var sourceName: String? = null
    private var deviceOnly = false
    private val appSettings = AppSettings(context)

    // Live TV channel list and the position in it, as one snapshot: written from IO coroutines,
    // read by the D-pad handlers on Main. See the next level rock solid resilience plan → R-13.
    private val channels = MutableStateFlow(ChannelCursor())
    private var currentCategoryId: String = categoryId

    // Avoid re-fetching EPG too often
    private var lastEpgFetchTime = 0L

    // Retain last request for error retry
    private var lastLoadRequest: MediaItem? = null
    private var lastLoadZapped = false

    /**
     * Stream this loader was last asked to resolve, finished or not. Callers that re-point the loader
     * read it to skip a second load of the channel it is already on (the split preview builds the
     * loader with its target).
     */
    var requestedStreamId: String? = initialStreamId
        private set

    private val recentWrite = RecentWrite(viewModelScope, Dispatchers.IO)

    // The load in flight (resolve the URL, publish Success). A new load cancels the previous one.
    private var loadJob: Job? = null

    // EPG / plot enrichment of the stream that is playing; its own job so starting it never
    // cancels the load that launched it.
    private var enrichJob: Job? = null

    // Live TV category channel list refresh after a channel pick from another category.
    private var categoryListJob: Job? = null

    // Builds the repository; not a load, so a new load never cancels it.
    private var setupJob: Job? = null

    private class SubtitleReload(
        val streamId: String,
        val subtitleIndex: Int,
        val positionMs: Long,
    )

    @Volatile
    private var subtitleReload: SubtitleReload? = null

    init {
        currentCategoryId = categoryId
        initializeAndLoad()
    }

    private fun initializeAndLoad() {
        cancelLoads()
        // The first stream is a load like the others: a later load (a preview re-pointed) cancels it.
        val initialLoad =
            viewModelScope.launchGuarded("StreamLoaderViewModel.initialLoad", Dispatchers.IO) {
                withLoadDeadline(initialStreamId) {
                    loadStreamInternal(
                        streamId = initialStreamId,
                        streamName = initialStreamName,
                        currentStreams = emptyList(),
                    )
                }
            }
        loadJob = initialLoad
        if (mediaRepository != null || setupJob?.isActive == true) return
        setupJob =
            viewModelScope.launchGuarded(
                "StreamLoaderViewModel.init",
                Dispatchers.IO,
                onError = { _state.value = StreamState.Error(friendlyErrorMessage(it, context, appSettings.isNerdMode)) },
            ) {
                val container =
                    org.njarasoa.fijerena.core.ui.di.AppContainer
                        .getInstance(context)
                val repo = container.getMediaRepository(providerId)
                val provider = container.providerRepository.getProviderById(repo.getProviderId())
                sourceName = provider?.name
                deviceOnly = provider != null && MediaProviderFactory.isDeviceOnly(provider.type)
                repository.value = repo

                if (isLiveTv) {
                    launch { repo.recentItems(contentType).collect { _recentItems.value = it.orEmpty() } }
                    repo.refreshRecentItems(contentType)
                }

                // The initial stream first (fast path); the category channel list follows in the background.
                initialLoad.join()

                if (isLiveTv) {
                    launch {
                        val result = repo.getItems(currentCategoryId, contentType)
                        result.fold(
                            onSuccess = { items ->
                                channels.value = ChannelCursor.at(items, initialStreamId)
                                updateCategoryStreams(items)
                            },
                            onFailure = { Log.e("StreamLoader", "Failed to load category streams", it) },
                        )
                    }
                }
            }
    }

    private suspend fun awaitRepository(): MediaRepository = repository.filterNotNull().first()

    /**
     * Runs the load [block] of [streamId] within [loadTimeoutMs]: a load that has not published by
     * then (a repository that never comes, a source that never answers) ends in Error, so no screen
     * waits for ever. A Success already published for [streamId] stays.
     */
    private suspend fun withLoadDeadline(
        streamId: String,
        block: suspend () -> Unit,
    ) {
        val finished = withTimeoutOrNull(loadTimeoutMs) { block() } != null
        if (!finished) {
            Log.w("StreamLoader", "Load of $streamId did not finish in $loadTimeoutMs ms")
            val error =
                StreamState.Error(
                    friendlyErrorMessage(SocketTimeoutException("No stream after $loadTimeoutMs ms"), context, appSettings.isNerdMode),
                    streamId,
                )
            _state.update { if (it is StreamState.Success && it.streamId == streamId) it else error }
        }
    }

    private suspend fun loadStreamInternal(
        streamId: String,
        streamName: String,
        currentStreams: List<MediaItem>,
        // Whether to tell the provider a playback session started. Off for embedded previews: the
        // server counts each one as a session, and a preview re-points on every focus change. Watch
        // history does not depend on this (see the history job below).
        notifyProviderStarted: Boolean = true,
        // Reached by zapping (Up/Down, a swipe) rather than chosen: Recent waits longer for it.
        zapped: Boolean = false,
    ) {
        val repo = awaitRepository()

        try {
            val window = catchup
            // Read first: a server that picks the subtitle for the stream (Jellyfin) is told this choice.
            val saved = repo.getPlaybackPositionSuspend(streamId, contentType)
            // A subtitle just picked from the server's list ([reloadWithSubtitle]) wins over the saved one,
            // which may not be written yet.
            val reload = subtitleReload?.takeIf { it.streamId == streamId }
            // An episode with no saved track choice of its own takes the series' most recent one. If
            // the episode has either track set, its own choice wins (startTracks).
            val seriesTracks =
                if (contentType == ContentType.TV_SHOWS &&
                    series != null &&
                    saved?.audioTrackIndex == null &&
                    saved?.subtitleTrackIndex == null
                ) {
                    repo.getSeriesTrackPrefs(series, contentType)
                } else {
                    null
                }
            val result =
                if (window != null) {
                    repo.resolveCatchupStream(streamId, window.startEpochSec, window.durationSec)
                } else {
                    repo.resolvePlayableStream(
                        itemId = streamId,
                        contentType = contentType,
                        episodeId = currentEpisodeId,
                        extension = currentEpisodeExtension,
                        subtitleTrackIndex = reload?.subtitleIndex ?: saved?.subtitleTrackIndex ?: seriesTracks?.second,
                    )
                }

            result.fold(
                onSuccess = { playable ->
                    var resumePos = 0L
                    var savedAudioIndex: Int? = null
                    var savedSubtitleIndex: Int? = null

                    if (saved != null) {
                        savedAudioIndex = saved.audioTrackIndex
                        savedSubtitleIndex = saved.subtitleTrackIndex

                        if (!startFromBeginning && contentType != ContentType.LIVE_TV) {
                            if (isResumableAt(saved.playbackPosition, saved.duration) && !saved.isCompleted) {
                                resumePos = saved.playbackPosition
                            }
                        }
                    }

                    // Send to TV: the phone's position wins over this device's watch row.
                    startPositionMs?.takeIf { contentType != ContentType.LIVE_TV }?.let { resumePos = it }

                    // A subtitle picked from the server's list: the new stream starts where the old one was.
                    if (reload != null) {
                        resumePos = reload.positionMs
                        savedSubtitleIndex = reload.subtitleIndex
                        subtitleReload = null
                    }

                    // Catch-up opens on the programme, past the window's lead-in.
                    if (window != null) resumePos = window.programOffsetSec * MILLIS_PER_SECOND

                    // Films and episodes only: Live TV and catch-up keep the stream's tracks.
                    val usesTrackLanguages = contentType == ContentType.MOVIES || contentType == ContentType.TV_SHOWS
                    val trackLanguages = if (usesTrackLanguages) appSettings.trackLanguages else TrackLanguagePreference()

                    val isFav = repo.isFavoriteSuspend(streamId, contentType)
                    val activeStreams = if (currentStreams.isNotEmpty()) currentStreams else channels.value.items

                    // A superseded load must not publish over the load that replaced it.
                    currentCoroutineContext().ensureActive()

                    // Emit Success immediately so player begins network buffering & decoding right away
                    _state.value =
                        StreamState.Success(
                            streamUrl = playable.uri,
                            streamHeaders = playable.headers,
                            streamName = programTitle?.takeIf { window != null } ?: streamName,
                            streamId = streamId,
                            resumePosition = resumePos,
                            isLive = isLiveTv,
                            description = null,
                            categoryStreams = activeStreams,
                            currentEpgProgram = null,
                            nextEpgProgram = null,
                            isFavorite = isFav,
                            startTracks =
                                startTracks(
                                    savedAudioIndex,
                                    savedSubtitleIndex,
                                    seriesTracks,
                                    trackLanguages.takeIf { usesTrackLanguages },
                                ),
                            trackLanguages = trackLanguages,
                            itemLanguages = itemLanguages(streamName, seriesName, activeStreams.find { it.id == streamId }),
                            seriesName = if (contentType == ContentType.TV_SHOWS) seriesName else null,
                            logoUrl = if (isLiveTv) channelLogo(streamId, activeStreams) else null,
                            catchupLabel = window?.let { catchupLabel(context, streamName, it.startEpochSec + it.programOffsetSec) },
                            sourceName = sourceName,
                            deviceOnly = deviceOnly,
                            subtitleOptions = playable.subtitleOptions,
                            chosenSubtitle = playable.chosenSubtitle,
                            sidecarSubtitles = playable.sidecarSubtitles,
                            chapters = playable.chapters,
                            // Server segments win; chapter names fill in only when the server gave none.
                            skipSegments = playable.skipSegments.ifEmpty { skipSegmentsFromChapters(playable.chapters, null) },
                        )

                    // Notify provider that playback started (e.g. for Jellyfin session tracking)
                    if (notifyProviderStarted) {
                        viewModelScope.launchGuarded("StreamLoaderViewModel.onPlaybackStarted", Dispatchers.IO) {
                            repo.onPlaybackStarted(streamId)
                        }
                    }

                    // Schedule history update (Recent) after the configured delay — LIVE TV ONLY. The
                    // delay counts only time with picture: a channel that never plays never goes in
                    // (UX audit fixes plan, UX-D3).
                    recentWrite.cancel()
                    if (isLiveTv) {
                        // Reads the category when it writes: a load into another category sets it
                        // only after this one returns.
                        val record: suspend () -> Unit = {
                            repo.saveLastPlayedItem(
                                categoryId = currentCategoryId,
                                itemId = streamId,
                                itemName = streamName,
                                contentType = contentType,
                                episodeId = episode,
                                episodeExtension = currentEpisodeExtension,
                                seriesId = series,
                                seriesName = seriesName,
                            )

                            repo.refreshRecentItems(contentType)
                        }
                        recentWrite.schedule(
                            record,
                            recentRecordDelayMs(AppSettings(context).watchDelaySeconds, zapped),
                            currentCoroutineContext()[Job],
                            gate = { watchMs -> awaitPicture(engine, playable.uri, watchMs, ::monotonicMs) },
                        )
                    }

                    // Enrich metadata (EPG & Plot description) asynchronously in background
                    enrichJob?.cancel()
                    enrichJob =
                        viewModelScope.launchGuarded("StreamLoaderViewModel.enrich", Dispatchers.IO) {
                            enrichStreamMetadata(streamId, streamName, activeStreams)
                            if (isLiveTv) followProgrammes(streamId, streamName, activeStreams)
                        }
                },
                onFailure = { error ->
                    // A superseded load must not publish over the load that replaced it.
                    currentCoroutineContext().ensureActive()
                    _state.value = StreamState.Error(friendlyErrorMessage(error, context, appSettings.isNerdMode), streamId)
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("StreamLoader", "Failed to load stream $streamId", e)
            _state.value = StreamState.Error(friendlyErrorMessage(e, context, appSettings.isNerdMode), streamId)
        }
    }

    private suspend fun enrichStreamMetadata(
        streamId: String,
        streamName: String,
        currentStreams: List<MediaItem>,
    ) {
        val repo = mediaRepository ?: return
        var currentProgram: EpgProgram? = null
        var nextProgram: EpgProgram? = null
        var archiveDays = 0

        if (contentType == ContentType.LIVE_TV) {
            val currentItem =
                currentStreams.find { it.id == streamId }
                    ?: MediaItem(
                        streamId,
                        streamName,
                        org.njarasoa.fijerena.core.player.domain.MediaType.LIVE_CHANNEL,
                        currentCategoryId,
                    )

            if (isLiveTv) archiveDays = repo.getCatchupDays(listOf(streamId))[streamId] ?: 0
            val epgData = repo.getEpgBulkForItems(listOf(currentItem)).getOrNull()
            // Catch-up: the programme being replayed, not the one on air.
            val at = catchup?.let { it.startEpochSec + it.programOffsetSec } ?: (System.currentTimeMillis() / 1000)
            val indexed = epgData?.get(streamId)?.listings ?: emptyList()
            // A channel with an archive (or a catch-up) that the index does not cover at [at]: the index
            // holds only its guide file's past and goes stale. Start over and the replayed title need the
            // programme, so read the source's own guide.
            val listings =
                if (indexed.none { at in it.startTime until it.endTime } && (archiveDays > 0 || catchup != null)) {
                    repo
                        .getEpg(streamId)
                        ?.getOrNull()
                        ?.listings
                        ?.takeIf { it.isNotEmpty() } ?: indexed
                } else {
                    indexed
                }
            // Catch-up: the programme picked, by its title near its start. The XMLTV and the source's own
            // guide can place a programme half an hour apart.
            currentProgram =
                listings.firstOrNull { catchup != null && it.title == programTitle && abs(it.startTime - at) <= CATCHUP_MATCH_SLACK_SEC }
                    ?: listings.firstOrNull { at in it.startTime until it.endTime }
            nextProgram =
                if (currentProgram != null) {
                    listings.firstOrNull { it.startTime >= currentProgram.endTime }
                } else {
                    null
                }
        }

        var description: String? = null
        var episodeLabel: String? = null
        var logoUrl: String? = null
        var nextEpisode: EpisodeItem? = null
        var plotlessEpisode: EpisodeItem? = null
        var originalLanguage: String? = null
        if (contentType != ContentType.LIVE_TV) {
            val currentItem = currentStreams.find { it.id == streamId }
            description = currentItem?.metadata?.plot

            val curEpisodeId = currentEpisodeId
            if (curEpisodeId != null && contentType == ContentType.TV_SHOWS && seriesId != null) {
                val seriesDetailResult = repo.getSeriesDetail(SeriesId(seriesId))
                seriesDetailResult.getOrNull()?.let { detail ->
                    val curEp =
                        detail.episodes.values.firstNotNullOfOrNull { seasonEpisodes ->
                            seasonEpisodes.find { it.id == curEpisodeId }
                        }
                    // Never the series' synopsis: it would read as this episode's.
                    description = episodeDescription(curEp)
                    plotlessEpisode = curEp?.takeIf { description == null }
                    curEp?.seasonNumber?.let { season ->
                        episodeLabel = "S$season:E${curEp.episodeNumber}"
                    }
                    logoUrl = repo.getTmdbLogoUrl(detail.metadata.tmdbId, contentType)
                    originalLanguage = detail.metadata.facts.originalLanguage

                    val sorted = detail.sortedSeasons { num -> context.getString(R.string.series_season_name_format, num) }
                    val flat = detail.flattenedEpisodes(sorted)
                    val curIdx = flat.indexOfFirst { it.id == curEpisodeId }
                    if (curIdx >= 0 && curIdx + 1 < flat.size) {
                        nextEpisode = flat[curIdx + 1]
                    }
                }
            } else if (contentType == ContentType.MOVIES) {
                val movieDetailResult = repo.getMovieDetail(streamId)
                movieDetailResult.getOrNull()?.let { detail ->
                    description = detail.metadata.plot
                    logoUrl = repo.getTmdbLogoUrl(detail.metadata.tmdbId, contentType)
                    originalLanguage = detail.metadata.facts.originalLanguage
                }
            }
        } else {
            description = currentProgram?.description
            if (isLiveTv) logoUrl = channelLogo(streamId, currentStreams)
        }

        _state.update { currentState ->
            if (currentState is StreamState.Success && currentState.streamId == streamId) {
                currentState.copy(
                    currentEpgProgram = currentProgram,
                    nextEpgProgram = nextProgram,
                    logoUrl = logoUrl,
                    description = description,
                    episodeLabel = episodeLabel,
                    nextEpisode = nextEpisode,
                    supportsAutoplayNext = repo.supportsAutoplayNextEpisode,
                    archiveDays = archiveDays,
                    itemLanguages =
                        normalisedLanguage(originalLanguage)?.let { currentState.itemLanguages.copy(original = it) }
                            ?: currentState.itemLanguages,
                )
            } else {
                currentState
            }
        }

        // The episode's synopsis hasn't been fetched yet: ask for it now and patch it in on arrival.
        val missing = plotlessEpisode
        val seriesRaw = seriesId
        if (missing != null && seriesRaw != null) {
            val plot = repo.fetchEpisodePlot(SeriesId(seriesRaw), missing)
            if (plot != null) {
                _state.update { latest ->
                    if (latest is StreamState.Success &&
                        latest.streamId == streamId
                    ) {
                        latest.copy(description = plot)
                    } else {
                        latest
                    }
                }
            }
        }
    }

    /**
     * Live TV: looks the guide up again once the programme on air ends, so the OSD — and, through
     * the player's metadata, live sync's "now playing" — roll over with it. Runs inside [enrichJob],
     * so a channel change or leaving the player ends it.
     */
    private suspend fun followProgrammes(
        streamId: String,
        streamName: String,
        currentStreams: List<MediaItem>,
    ) {
        while (true) {
            val endsAtSec =
                ((_state.value as? StreamState.Success)?.takeIf { it.streamId == streamId }?.currentEpgProgram?.endTime) ?: break
            delay((endsAtSec * 1000 - System.currentTimeMillis()).coerceAtLeast(0L) + PROGRAMME_ROLLOVER_MARGIN_MS)
            enrichStreamMetadata(streamId, streamName, currentStreams)
        }
    }

    private fun updateCategoryStreams(items: List<MediaItem>) {
        _state.update { currentState ->
            if (currentState is StreamState.Success) {
                // The first channel can start before the list is in: its icon comes with the list.
                val logoUrl = currentState.logoUrl ?: channelLogo(currentState.streamId, items).takeIf { currentState.isLive }
                currentState.copy(categoryStreams = items, logoUrl = logoUrl)
            } else {
                currentState
            }
        }
    }

    /** The icon of the channel [streamId] from [items] or the loaded channel list; null when it has none. */
    private fun channelLogo(
        streamId: String,
        items: List<MediaItem>,
    ): String? =
        (items.find { it.id == streamId } ?: channels.value.items.find { it.id == streamId })
            ?.thumbnailUrl
            ?.takeIf { it.isNotBlank() }

    /** Cancels the load in flight and its enrichment; the category list refresh is kept. */
    private fun cancelLoads() {
        loadJob?.cancel()
        enrichJob?.cancel()
        recentWrite.loadStarted()
    }

    /**
     * The live channel opens full screen from a preview: it goes into Recent now, not after the
     * watch delay — once it shows a picture. When its load is not ready yet, that load writes Recent
     * as soon as it is and the channel plays.
     */
    fun addToRecentNow() = recentWrite.now()

    /**
     * Archive days of the channels among [items] that keep one, for the player's channel lists'
     * catch-up badge ([MediaRepository.getCatchupDaysForRows]). Empty off Live TV or before the
     * repository is ready.
     */
    suspend fun catchupDays(items: List<MediaItem>): Map<String, Int> =
        mediaRepository?.takeIf { contentType == ContentType.LIVE_TV }?.getCatchupDaysForRows(items).orEmpty()

    /**
     * Plays [item]. [zapped] is true for a channel reached by stepping through the list (Up/Down
     * in full screen, a swipe on the phone) rather than chosen: it goes into Recent only once it
     * has settled (see [recentRecordDelayMs]).
     */
    fun loadStream(
        item: MediaItem,
        zapped: Boolean = false,
    ) {
        lastLoadRequest = item
        lastLoadZapped = zapped
        requestedStreamId = item.id
        cancelLoads()
        loadJob =
            viewModelScope.launch(Dispatchers.IO) {
                var repo: MediaRepository? = null
                withLoadDeadline(item.id) {
                    val ready = awaitRepository()
                    repo = ready

                    val previousState = _state.value
                    _state.value = StreamState.Loading

                    val currentStreams = if (previousState is StreamState.Success) previousState.categoryStreams else channels.value.items

                    // Fast path: start loading stream immediately
                    loadStreamInternal(item.id, item.name, currentStreams, zapped = zapped)
                }
                // Superseded while resolving: leave the category state to the load that replaced us.
                ensureActive()
                val loadedRepo = repo ?: return@launch

                // If category changed, refresh category stream list asynchronously in background
                if (item.categoryId != currentCategoryId && isLiveTv) {
                    currentCategoryId = item.categoryId
                    categoryListJob?.cancel()
                    categoryListJob =
                        viewModelScope.launch(Dispatchers.IO) {
                            val result = loadedRepo.getItems(currentCategoryId, contentType)
                            result.fold(
                                onSuccess = { items ->
                                    channels.value = ChannelCursor.at(items, item.id)
                                    updateCategoryStreams(items)
                                },
                                onFailure = { Log.e("StreamLoader", "Failed to refresh category streams", it) },
                            )
                        }
                } else {
                    channels.update { it.pointingAt(item.id) }
                }
            }
    }

    fun playNextEpisode(nextEpisode: EpisodeItem) {
        currentEpisodeId = nextEpisode.id
        currentEpisodeExtension = nextEpisode.extension
        requestedStreamId = nextEpisode.id
        cancelLoads()
        loadJob =
            viewModelScope.launch(Dispatchers.IO) {
                withLoadDeadline(nextEpisode.id) {
                    awaitRepository()
                    _state.value = StreamState.Loading
                    loadStreamInternal(
                        streamId = nextEpisode.id,
                        streamName = nextEpisode.title,
                        currentStreams = emptyList(),
                    )
                }
            }
    }

    /**
     * Lean resolution for embedded previews (the Live TV split preview): resolves the stream URL and
     * EPG only, without the category list refresh of [loadStream]. That refresh can fetch a full
     * category; on every focus change it saturated the CPU and caused ANRs. Watch history is still
     * recorded after the usual delay.
     */
    fun loadStreamLight(item: MediaItem) {
        lastLoadRequest = item
        lastLoadZapped = false
        requestedStreamId = item.id
        cancelLoads()
        loadJob =
            viewModelScope.launch(Dispatchers.IO) {
                withLoadDeadline(item.id) {
                    awaitRepository()
                    _state.value = StreamState.Loading
                    loadStreamInternal(
                        item.id,
                        item.name,
                        currentStreams = emptyList(),
                        notifyProviderStarted = false,
                    )
                }
            }
    }

    /**
     * Another loader takes over (the next channel is on another source, multi-source plan Phase 5),
     * or the screen gave up on the channel (no picture in time, UX-D2): nothing pending here may
     * still land — the load, its guide lookup, the delayed Recent write.
     */
    fun abandon() {
        cancelLoads()
        recentWrite.cancel()
        // Its load may be cancelled before it resolved: a later return to this loader must load the
        // channel again, not skip it as already asked (the preview showed its name over another).
        requestedStreamId = null
    }

    /**
     * The viewer picked the subtitle at [subtitleIndex] (-1: off) from the server's own list, because the
     * stream holds no subtitle track of its own (the server burned one in, or sent none). Saves the
     * choice, then asks the server for the stream again with it, at the position playing now.
     */
    fun reloadWithSubtitle(subtitleIndex: Int) {
        // The first stream of this screen is loaded without a request (like Retry, which reloads it
        // through [initializeAndLoad]): its id is the initial stream's.
        val streamId = lastLoadRequest?.id ?: initialStreamId
        val player = StreamingPlaybackService.getInstance()?.getPlayer()
        val position = player?.currentPosition?.takeIf { it > 0L } ?: 0L
        val duration = player?.duration?.takeIf { it > 0L } ?: 0L
        recordHistory(position, duration, player?.isPlaying != true, null, subtitleIndex)
        subtitleReload = SubtitleReload(streamId, subtitleIndex, position)
        retryLastLoad()
    }

    fun retryLastLoad() {
        val request = lastLoadRequest
        // Failed on the very first load before a stream was selected, or before the repository
        // was built: build it again (a load waits for it).
        if (request == null || mediaRepository == null) initializeAndLoad()
        if (request != null) loadStream(request, lastLoadZapped)
    }

    fun nextChannel() {
        channels.updateAndGet { it.next() }.current?.let { loadStream(it, zapped = true) }
    }

    fun prevChannel() {
        channels.updateAndGet { it.previous() }.current?.let { loadStream(it, zapped = true) }
    }

    fun toggleFavorite() {
        viewModelScope.launchGuarded("StreamLoaderViewModel.toggleFavorite", Dispatchers.IO) {
            val currentState = _state.value as? StreamState.Success ?: return@launchGuarded
            val repo = mediaRepository ?: return@launchGuarded

            val favorite = !currentState.isFavorite
            val done =
                if (favorite) {
                    repo.addFavoriteSuspend(currentState.streamId, currentState.streamName, currentCategoryId, contentType)
                } else {
                    repo.removeFavoriteSuspend(currentState.streamId, contentType)
                }
            // Written over the state as it is now (the guide lookup may have written it since), and
            // only while the same stream is on screen.
            if (done) {
                _state.update {
                    if (it is StreamState.Success &&
                        it.streamId == currentState.streamId
                    ) {
                        it.copy(isFavorite = favorite)
                    } else {
                        it
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Flush any pending watch history writes so position isn't lost
        mediaRepository?.flushWatchHistory()
    }

    fun recordHistory(
        position: Long,
        duration: Long,
        isPaused: Boolean = false,
        audioTrackIndex: Int? = null,
        subtitleTrackIndex: Int? = null,
    ) {
        viewModelScope.launchGuarded("StreamLoaderViewModel.recordHistory", Dispatchers.IO) {
            val currentState = _state.value as? StreamState.Success ?: return@launchGuarded
            val repo = mediaRepository ?: return@launchGuarded

            // Save playback position (Resume Point) - Only for VOD/Series
            if (contentType != ContentType.LIVE_TV) {
                val progressPercent = if (duration > 0) (position.toFloat() / duration.toFloat()) * 100f else 0f

                // VOD Rules: Only add to history once > 2% threshold is reached to avoid cluttering
                if (progressPercent >= 2.0f) {
                    repo.saveLastPlayedItem(
                        categoryId = currentCategoryId,
                        itemId = currentState.streamId,
                        itemName = currentState.streamName,
                        contentType = contentType,
                        episodeId = episode,
                        episodeExtension = currentEpisodeExtension,
                        seriesId = series,
                        seriesName = seriesName,
                    )
                }

                // Metadata goes with every position write, not only the ones past the threshold
                // above: this call creates the row for a session too short to reach it, and a row
                // without it is an episode that cannot say which show it belongs to.
                repo.savePlaybackPosition(
                    currentState.streamId,
                    currentState.streamName,
                    currentCategoryId,
                    contentType,
                    position,
                    duration,
                    audioTrackIndex = audioTrackIndex,
                    subtitleTrackIndex = subtitleTrackIndex,
                    episodeId = episode,
                    episodeExtension = currentEpisodeExtension,
                    seriesId = series,
                    seriesName = seriesName,
                )
            }

            // Always notify provider of progress (e.g. for session tracking/scrobbling)
            repo.onPlaybackProgress(currentState.streamId, position, duration, isPaused)
        }
    }

    /**
     * Ends the playback session: fire-and-forget on IO, not awaited (for example from a
     * `DisposableEffect.onDispose`). A caller that goes back to a screen that reads this write (the
     * episode-selection screen's resume anchor) must use [stopPlaybackAwaited] (the episode
     * selection fragility plan).
     */
    @kotlin.OptIn(DelicateCoroutinesApi::class) // CoroutineStart.ATOMIC
    fun stopPlayback(
        position: Long,
        duration: Long,
        audioTrackIndex: Int? = null,
        subtitleTrackIndex: Int? = null,
    ) {
        // ATOMIC: NonCancellable below protects the write only once it starts. From onDispose,
        // viewModelScope can be cancelled before IO runs this launch; with a DEFAULT start the body never
        // runs and the final position is lost. See the rock solid stability resilience plan → F-29.
        viewModelScope.launchGuarded("StreamLoaderViewModel.stopPlayback", Dispatchers.IO, CoroutineStart.ATOMIC) {
            // NonCancellable: the screen popping back clears this ViewModel and cancels viewModelScope,
            // which could otherwise cut the watch-history/position write in half.
            withContext(NonCancellable) {
                doStopPlayback(position, duration, audioTrackIndex, subtitleTrackIndex)
            }
        }
    }

    /**
     * Same write as [stopPlayback], but suspends until it is committed. Use it before going back to a
     * screen that reads the result at once (the episode-selection screen's resume anchor); otherwise
     * that read can win the race and land on the wrong season or episode (the episode selection
     * fragility plan).
     */
    suspend fun stopPlaybackAwaited(
        position: Long,
        duration: Long,
        audioTrackIndex: Int? = null,
        subtitleTrackIndex: Int? = null,
    ) {
        withContext(Dispatchers.IO) {
            // Caught here, not by the caller: it navigates back once this returns, and a failed
            // write must neither crash the app nor strand the viewer on the player.
            try {
                doStopPlayback(position, duration, audioTrackIndex, subtitleTrackIndex)
                // The position write is queued, not done, when doStopPlayback returns.
                mediaRepository?.awaitPendingWrites()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StreamLoader", "Final playback write failed", e)
                CrashLog.record("StreamLoaderViewModel.stopPlaybackAwaited", e)
            }
        }
    }

    private suspend fun doStopPlayback(
        position: Long,
        duration: Long,
        audioTrackIndex: Int?,
        subtitleTrackIndex: Int?,
    ) {
        val currentState = _state.value as? StreamState.Success
        val repo = mediaRepository
        if (currentState != null && repo != null) {
            // The source hears of the stop even when the local write fails: a Jellyfin server keeps
            // its own resume point and "now playing" state. The failure still reaches the caller.
            var writeFailure: Exception? = null
            if (contentType != ContentType.LIVE_TV) {
                try {
                    val progressPercent = if (duration > 0) (position.toFloat() / duration.toFloat()) * 100f else 0f

                    if (progressPercent >= 2.0f) {
                        repo.saveLastPlayedItem(
                            categoryId = currentCategoryId,
                            itemId = currentState.streamId,
                            itemName = currentState.streamName,
                            contentType = contentType,
                            episodeId = episode,
                            episodeExtension = currentEpisodeExtension,
                            seriesId = series,
                            seriesName = seriesName,
                        )
                    }

                    // Metadata goes with every position write, not only the ones past the threshold
                    // above: this call creates the row for a session too short to reach it, and a row
                    // without it is an episode that cannot say which show it belongs to.
                    repo.savePlaybackPosition(
                        currentState.streamId,
                        currentState.streamName,
                        currentCategoryId,
                        contentType,
                        position,
                        duration,
                        audioTrackIndex = audioTrackIndex,
                        subtitleTrackIndex = subtitleTrackIndex,
                        episodeId = episode,
                        episodeExtension = currentEpisodeExtension,
                        seriesId = series,
                        seriesName = seriesName,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    writeFailure = e
                }
            }

            // Final notification to provider (e.g. reportPlaybackStopped to Jellyfin/Xtream). Not
            // without a position and a duration: that is a second save after the player was released
            // (Back saves, then leaving the screen saves again), and a Jellyfin server took its 0 as
            // the stop position and cleared the film's resume point on every device.
            if (position > 0L || duration > 0L) repo.onPlaybackStopped(currentState.streamId, position, duration)
            writeFailure?.let { throw it }

            // Flush to disk immediately to ensure history is committed
            repo.flushWatchHistory()
        }
    }
}

/** After a programme's end time, so the guide lookup lands on the next one. */
private const val PROGRAMME_ROLLOVER_MARGIN_MS = 5_000L

private const val MILLIS_PER_SECOND = 1_000L

/** How far apart two guides may place the start of the catch-up programme and still be the one picked. */
private const val CATCHUP_MATCH_SLACK_SEC = 60 * 60L

/** "Channel · Yesterday 17:15": the catch-up programme's channel, day and start time. */
internal fun catchupLabel(
    context: Context,
    channelName: String,
    programStartSec: Long,
): String {
    val dayLabel = DateText.shortDayLabel(context.resources, DateText.day(programStartSec))
    val time = DateText.time(context, programStartSec)
    return listOf(channelName, "$dayLabel $time").filter { it.isNotBlank() }.joinToString(" · ")
}

@OptIn(UnstableApi::class)
// No track choice: a pick is saved when it is made (StreamingPlaybackService.selectAudioTrack,
// selectSubtitleTrack, disableSubtitles). A snapshot of the tracks on screen at the exit saved what
// the viewer never chose, such as Off for a title left before its tracks loaded, and the next play
// restored it.
private class FinalizeSessionSnapshot(
    val position: Long,
    val duration: Long,
) {
    companion object {
        /**
         * PlaybackState holds a snapshot from the player's last event (state change, pause, seek,
         * rebuffer). Uninterrupted playback raises none, so the snapshot can be minutes behind and would
         * overwrite the newer position the periodic save stored. Ask the live player; use the snapshot
         * only when the player is gone (Ended tears it down, so its position reads 0).
         */
        fun capture(playbackState: PlaybackState): FinalizeSessionSnapshot {
            val service = StreamingPlaybackService.getInstance()
            val livePosition =
                service?.getPlayer()?.let { player ->
                    val position = player.currentPosition
                    val duration = player.duration
                    if (position > 0L && duration > 0L) position to duration else null
                }
            val pos =
                livePosition?.first
                    ?: when (playbackState) {
                        is PlaybackState.Playing -> playbackState.position

                        is PlaybackState.Paused -> playbackState.position

                        // Played to the end: report the full duration so the watched rule (isWatchedAt) marks it completed.
                        is PlaybackState.Ended -> playbackState.duration

                        else -> 0L
                    }
            val dur =
                livePosition?.second
                    ?: when (playbackState) {
                        is PlaybackState.Playing -> playbackState.duration
                        is PlaybackState.Paused -> playbackState.duration
                        is PlaybackState.Ended -> playbackState.duration
                        else -> 0L
                    }
            return FinalizeSessionSnapshot(pos, dur)
        }
    }
}

/**
 * Saves the session's final position, duration and audio/subtitle tracks, the same way from every
 * player exit (back, a new stream, leaving composition).
 *
 * Fire-and-forget (see [StreamLoaderViewModel.stopPlayback]); use [finalizeSessionAndAwait] when
 * the caller then goes back to a screen that reads this write at once.
 */
@OptIn(UnstableApi::class)
fun finalizeSession(
    playbackState: PlaybackState,
    loaderViewModel: StreamLoaderViewModel,
) {
    val snapshot = FinalizeSessionSnapshot.capture(playbackState)
    loaderViewModel.stopPlayback(snapshot.position, snapshot.duration)
}

/**
 * [finalizeSession], but suspends until the write commits, so the screen the caller goes back to
 * (episode selection) reads it. See [StreamLoaderViewModel.stopPlaybackAwaited] and the episode
 * selection fragility plan.
 */
@OptIn(UnstableApi::class)
suspend fun finalizeSessionAndAwait(
    playbackState: PlaybackState,
    loaderViewModel: StreamLoaderViewModel,
) {
    val snapshot = FinalizeSessionSnapshot.capture(playbackState)
    loaderViewModel.stopPlaybackAwaited(snapshot.position, snapshot.duration)
}

class StreamLoaderViewModelFactory(
    context: Context,
    private val initialStreamId: String,
    private val initialStreamName: String,
    private val categoryId: String,
    private val contentType: String,
    private val episodeId: String? = null,
    private val episodeExtension: String? = null,
    private val seriesId: String? = null,
    private val seriesName: String? = null,
    private val startFromBeginning: Boolean = false,
    private val catchup: CatchupWindow? = null,
    private val programTitle: String? = null,
    private val providerId: Long = 0L,
    private val startPositionMs: Long? = null,
) : ViewModelProvider.Factory {
    // Store only the application context, not the raw parameter — see CategoryViewModelFactory.
    private val appContext = context.applicationContext

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(StreamLoaderViewModel::class.java)) {
            return StreamLoaderViewModel(
                appContext,
                initialStreamId,
                initialStreamName,
                categoryId,
                contentType,
                episodeId,
                episodeExtension,
                seriesId,
                seriesName,
                startFromBeginning,
                catchup,
                programTitle,
                providerId,
                startPositionMs,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

/** How long a channel reached by zapping must play before it goes into Recent. */
internal const val ZAP_SETTLE_MS = 60_000L

/**
 * How long a load may take before it ends in Error: the repository (a source that connects, an M3U
 * playlist read again) and the stream's URL together. The Live TV screens give up on a channel with
 * no picture sooner (10 s, UX-D2); this is the floor under every load.
 */
internal const val LOAD_TIMEOUT_MS = 20_000L

private fun monotonicMs(): Long = System.nanoTime() / NANOS_PER_MILLI

private const val NANOS_PER_MILLI = 1_000_000L

/**
 * Suspends until the engine has shown the stream [url] with a picture for [watchMs] in all (0: its
 * first picture) and returns true; returns false when the engine moves on to another stream (or to
 * none) after it had [url]. Time without a picture (buffering, paused, an error, stopped) does not
 * count. While the engine still has the stream before [url], it waits. [now] is a monotonic clock in
 * milliseconds.
 *
 * The engine publishes the new URL a moment before the old stream's Playing ends: a Playing of [url]
 * counts only after [url] was seen not playing, unless the engine already had [url] when the wait
 * began (the channel already playing, loaded again).
 */
internal suspend fun awaitPicture(
    engine: Flow<EngineStream>,
    url: String,
    watchMs: Long,
    now: () -> Long,
): Boolean {
    var first = true
    var onEngine = false
    var trusted = false
    var playedMs = 0L
    var playingSince: Long? = null
    return engine
        .transformLatest { stream ->
            playingSince?.let { playedMs += now() - it }
            playingSince = null
            val ours = stream.streamUrl.isNotEmpty() && XtreamStreamUrl.sameStream(stream.streamUrl, url)
            val wasFirst = first
            first = false
            if (!ours) {
                if (onEngine) emit(false)
            } else {
                onEngine = true
                if (wasFirst || stream.state !is PlaybackState.Playing) trusted = true
                if (trusted && stream.state is PlaybackState.Playing) {
                    playingSince = now()
                    delay((watchMs - playedMs).coerceAtLeast(0L))
                    emit(true)
                }
            }
        }.first()
}

/**
 * How long a live channel plays before it goes into Recent: the watch delay for a channel chosen
 * on purpose; for one reached by zapping, [ZAP_SETTLE_MS] or the watch delay if that is longer,
 * so zapping through a category doesn't fill Recent.
 */
internal fun recentRecordDelayMs(
    watchDelaySeconds: Int,
    zapped: Boolean,
): Long {
    val watchDelayMs = watchDelaySeconds * 1000L
    return if (zapped) maxOf(watchDelayMs, ZAP_SETTLE_MS) else watchDelayMs
}

/** The synopsis to show for [episode]: its own plot, or null — never the series' plot. */
internal fun episodeDescription(episode: EpisodeItem?): String? = episode?.metadata?.plot?.takeIf { it.isNotBlank() }

/**
 * A channel list and the position in it, replaced as one value so a reader never pairs a new list
 * with an old index. Stepping clamps the index to the list it came with.
 */
internal data class ChannelCursor(
    val items: List<MediaItem> = emptyList(),
    val index: Int = -1,
) {
    /** The channel at [index], or null when the list is empty or nothing is selected. */
    val current: MediaItem?
        get() = items.getOrNull(index)

    /** One channel down the list, wrapping past the last. */
    fun next(): ChannelCursor = if (items.isEmpty()) this else copy(index = (clamped() + 1) % items.size)

    /** One channel up the list, wrapping past the first. */
    fun previous(): ChannelCursor = if (items.isEmpty()) this else copy(index = clamped().let { if (it <= 0) items.lastIndex else it - 1 })

    /** The same list, positioned on [id] (-1 when it isn't in it). */
    fun pointingAt(id: String): ChannelCursor = copy(index = items.indexOfFirst { it.id == id })

    private fun clamped(): Int = index.coerceIn(-1, items.lastIndex)

    companion object {
        /** [items] positioned on [id], or on the first channel when [id] isn't in it. */
        fun at(
            items: List<MediaItem>,
            id: String,
        ): ChannelCursor = ChannelCursor(items, items.indexOfFirst { it.id == id }.takeIf { it >= 0 || items.isEmpty() } ?: 0)
    }
}

/**
 * A live channel's Recent write, after the watch delay. [now] writes it at once; when the load it
 * is for has not scheduled it yet, that load's [schedule] writes at once.
 *
 * The loads call it on IO and the screen on Main: each method holds the lock, so a [cancel] can
 * never fall between [schedule]'s cancel of the old job and its start of the new one.
 */
internal class RecentWrite(
    private val scope: CoroutineScope,
    private val context: CoroutineContext,
) {
    private var job: Job? = null

    @Volatile
    private var pending: (suspend () -> Unit)? = null

    // What [pending] waits for, with its watch delay ([schedule]'s gate).
    private var pendingGate: suspend (Long) -> Boolean = ::plainDelay

    private var atOnce = false

    /** A new load starts: a [now] asked for the load before it no longer applies. */
    @Synchronized
    fun loadStarted() {
        atOnce = false
    }

    /**
     * Schedules [write]. Nothing when [caller], the load that asks, is already cancelled: a newer
     * load or an abandon came first, and its [cancel] must not be undone. [gate] waits out the delay
     * it is given and returns true to write, false to drop the write (the channel went before it
     * played long enough); by default a plain delay.
     */
    @Synchronized
    fun schedule(
        write: suspend () -> Unit,
        delayMs: Long,
        caller: Job? = null,
        gate: suspend (Long) -> Boolean = ::plainDelay,
    ) {
        if (caller?.isCancelled == true) return
        job?.cancel()
        pending = write
        pendingGate = gate
        val wait = if (atOnce) 0L else delayMs
        atOnce = false
        job =
            scope.launchGuarded("StreamLoaderViewModel.liveHistory", context) {
                val passed = gate(wait)
                clearPending(write)
                if (passed) write()
            }
    }

    @Synchronized
    fun now() {
        val write = pending
        if (write == null) {
            atOnce = true
        } else {
            schedule(write, 0L, gate = pendingGate)
        }
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        pending = null
    }

    // Only the write that finished: one scheduled since stays.
    @Synchronized
    private fun clearPending(write: suspend () -> Unit) {
        if (pending === write) pending = null
    }
}

private suspend fun plainDelay(ms: Long): Boolean {
    delay(ms)
    return true
}

/**
 * What a stream's names tell about its languages: the language of the title's code ("FR - …",
 * else the series'), whether its tags name subtitles, and TMDB's original language when the list
 * [item] already has it. The detail gives the original language later, if it is not known yet.
 */
internal fun itemLanguages(
    streamName: String,
    seriesName: String?,
    item: MediaItem?,
): ItemLanguages {
    val names = listOfNotNull(streamName, seriesName)
    return ItemLanguages(
        original = normalisedLanguage(item?.metadata?.facts?.originalLanguage),
        // A code in capitals is a tag ("NF", "MULTI"), not a language.
        title = names.firstNotNullOfOrNull { name -> providerCode(name)?.language?.takeIf { code -> code.all { it.isLowerCase() } } },
        titleNamesSubtitles = names.any(::titleNamesSubtitles),
    )
}
