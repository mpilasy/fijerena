package org.njarasoa.fijerena.feature.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.navigation.Screen
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.network.sports.GameChannel
import org.njarasoa.fijerena.core.network.wanted.GoneFavorite
import org.njarasoa.fijerena.core.network.wanted.TmdbOnlyItem
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.episodeTitleWithoutSeries
import org.njarasoa.fijerena.core.player.domain.parseDisplayTitle
import org.njarasoa.fijerena.core.player.domain.sourceKey
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.elapsedFraction
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaProgressBar
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaThumbnail
import org.njarasoa.fijerena.core.ui.components.MenuAction
import org.njarasoa.fijerena.core.ui.components.SectionPanel
import org.njarasoa.fijerena.core.ui.components.ShimmerPlaceholder
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.ThumbnailContentType
import org.njarasoa.fijerena.core.ui.components.liveTimeLeft
import org.njarasoa.fijerena.core.ui.components.rememberNowEpochSecondsState
import org.njarasoa.fijerena.core.ui.history.MergedLists
import org.njarasoa.fijerena.core.ui.home.ChartRows
import org.njarasoa.fijerena.core.ui.home.FirstFrameGate
import org.njarasoa.fijerena.core.ui.home.LiveRowEntry
import org.njarasoa.fijerena.core.ui.home.OpenAfterFirstFrame
import org.njarasoa.fijerena.core.ui.home.favoriteChannelsRow
import org.njarasoa.fijerena.core.ui.home.mergeLiveRow
import org.njarasoa.fijerena.core.ui.model.FavoriteTagTarget
import org.njarasoa.fijerena.core.ui.model.FavoriteTagsDraft
import org.njarasoa.fijerena.core.ui.model.favoriteTagsDraft
import org.njarasoa.fijerena.core.ui.model.saveFavoriteTags
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodeShow
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodes
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesBadge
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesStore
import org.njarasoa.fijerena.core.ui.newepisodes.statusLine
import org.njarasoa.fijerena.core.ui.sports.UpcomingGame
import org.njarasoa.fijerena.core.ui.sports.UpcomingGames
import org.njarasoa.fijerena.core.ui.sports.key
import org.njarasoa.fijerena.core.ui.sports.liveRoute
import org.njarasoa.fijerena.core.ui.sports.rememberGameBells
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.utils.formatDurationText
import org.njarasoa.fijerena.core.ui.utils.launchGuarded
import org.njarasoa.fijerena.core.ui.utils.showWatchedMarkFailure
import org.njarasoa.fijerena.core.ui.viewmodels.CategoryViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SendItem
import org.njarasoa.fijerena.core.ui.wanted.WantedCard
import org.njarasoa.fijerena.core.ui.wanted.cards
import org.njarasoa.fijerena.core.ui.wanted.gone
import org.njarasoa.fijerena.core.ui.wanted.route
import org.njarasoa.fijerena.core.ui.wanted.statusLabel
import org.njarasoa.fijerena.core.ui.wanted.toAnnounce
import org.njarasoa.fijerena.feature.sports.MobileGameBell
import org.njarasoa.fijerena.feature.sports.MobileGameSheet
import org.njarasoa.fijerena.feature.sports.MobileUpcomingGameCard
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.AmbientBackdrop
import org.njarasoa.fijerena.ui.components.CardLines
import org.njarasoa.fijerena.ui.components.FavoriteTagsEditor
import org.njarasoa.fijerena.ui.components.ItemActionsDialog
import org.njarasoa.fijerena.ui.components.LocalCinemaSnackbar
import org.njarasoa.fijerena.ui.components.MobileEmptyState
import org.njarasoa.fijerena.ui.components.PosterCard
import org.njarasoa.fijerena.ui.components.cards.CinemaCard
import org.njarasoa.fijerena.ui.components.homeCardClicks
import org.njarasoa.fijerena.ui.components.sendItem
import org.njarasoa.fijerena.ui.components.sendItemOf
import org.njarasoa.fijerena.ui.components.sendToTvMenuAction
import org.njarasoa.fijerena.ui.theme.MobileDimensions
import org.njarasoa.fijerena.ui.theme.Spacing
import kotlin.math.roundToInt

/** Home's rows, read together (the phone Home tab plan). */
private data class HomeRows(
    val continueWatching: List<ContinueWatchingItem>,
    val channels: List<LiveRowEntry>,
    val favoriteChannels: List<LiveRowEntry>,
    val favoriteMovies: List<MediaItem>,
    val favoriteShows: List<MediaItem>,
    /** Each source's name by id when the rows mix more than one, else empty. */
    val sourceNames: Map<Long, String>,
) {
    val isEmpty: Boolean
        get() =
            continueWatching.isEmpty() && channels.isEmpty() && favoriteChannels.isEmpty() &&
                favoriteMovies.isEmpty() && favoriteShows.isEmpty()
}

/**
 * The phone's Home tab: TV Home's rows for the profile's merged sources, phone-sized: Continue
 * watching, Channels, the Wanted list, each section's TMDB chart rows, then the favourites. Each
 * row hides when empty and is read again on every return. The chart rows load on their own. On the
 * first show, placeholder rows wait for all rows, at most [HOME_ROWS_WAIT_MS]. [supportedTypes]: the profile's merged sections; a row of a section they do
 * not have stays empty. [onChannel] gets the list it zaps through (Recent or Favourites).
 */
@Composable
fun MobileHomeScreen(
    supportedTypes: Set<String>,
    sourceTopBar: @Composable (onSearch: (() -> Unit)?) -> Unit,
    onSearch: () -> Unit,
    onContinueWatching: (ContinueWatchingItem) -> Unit,
    onChannel: (streamId: String, listId: String, providerId: Long) -> Unit,
    onFavorite: (item: MediaItem, contentType: String) -> Unit,
    // A Wanted card: its source copy's page when a source has it, else its TMDB page.
    onWanted: (Screen) -> Unit = {},
    // A New Episodes card: the show page on the season of its first new episode.
    onNewEpisodes: (NewEpisodeShow) -> Unit = {},
    // A channel of an Upcoming Games card's sheet: its mini-player, as a guide result opens it.
    onGameChannel: (Screen.CategoryList) -> Unit = {},
) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<HomeRows?>(null) }
    // The Wanted list (wanted titles plan, Phase 5): its own row, last; empty on a child's profile.
    val wantedTitles = remember { WantedTitles.getInstance(context.applicationContext) }
    val wantedState by wantedTitles.state.collectAsStateWithLifecycle()
    // Home is for what can be played: only the titles a source has; the others wait in the
    // sections' Wishlist lists.
    val wantedCards = remember(wantedState) { wantedState.cards().filter { it.isAvailable } }
    // What the banner announces: available titles no banner has told about yet, marked told (on
    // every device) once the banner was on screen: on a tap, or when Home is left after showing it.
    val announced = remember(wantedState) { wantedState.toAnnounce() }
    val currentAnnounced by rememberUpdatedState(announced)
    val homeLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow
        .collectAsStateWithLifecycle()
    var bannerSeen by remember { mutableStateOf(false) }
    LaunchedEffect(announced.isNotEmpty(), homeLifecycle) {
        if (announced.isNotEmpty() && homeLifecycle.isAtLeast(Lifecycle.State.RESUMED)) bannerSeen = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (bannerSeen) wantedTitles.markNotifiedLater(currentAnnounced.map { it.wantedKey })
        bannerSeen = false
    }
    val wantedScope = rememberCoroutineScope()

    // New episodes of the followed shows (the new episode alerts plan): the TV Shows group's first
    // row; the banner once per find, on this device, not on a child's Home.
    val newEpisodesStore = remember { NewEpisodesStore.getInstance(context.applicationContext) }
    val newEpisodesState by newEpisodesStore.state.collectAsStateWithLifecycle()
    val newEpisodeCards = remember(newEpisodesState) { newEpisodesState.shows.take(NewEpisodes.MAX_CARDS) }
    val newEpisodesChild = remember { AppSettings(context.applicationContext).let { it.isChildProfile(it.activeProfileId) } }
    val newEpisodesAnnounced = remember(newEpisodesState) { if (newEpisodesChild) emptyList() else newEpisodesState.announced }
    val currentNewEpisodesAnnounced by rememberUpdatedState(newEpisodesAnnounced)
    var newEpisodesBannerSeen by remember { mutableStateOf(false) }
    LaunchedEffect(newEpisodesAnnounced.isNotEmpty(), homeLifecycle) {
        if (newEpisodesAnnounced.isNotEmpty() && homeLifecycle.isAtLeast(Lifecycle.State.RESUMED)) newEpisodesBannerSeen = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (newEpisodesBannerSeen) newEpisodesStore.markToldLater(currentNewEpisodesAnnounced)
        newEpisodesBannerSeen = false
    }

    var nowPlaying by remember { mutableStateOf<Map<String, EpgProgram>>(emptyMap()) }
    // Bumped on each return (from playback, details, another tab): progress and favourites changed.
    var reloads by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reloads++ }
    var merged by remember { mutableStateOf<MergedLists?>(null) }

    // Favourites their source no longer lists (wanted titles plan → Favourites gone from their
    // source): marked on their cards; opened, a menu moves one to its other copy, else a message.
    var goneMenu by remember { mutableStateOf<Triple<MediaItem, String, GoneFavorite>?>(null) }
    goneMenu?.let { (item, type, gone) ->
        val copy = gone.copy
        ItemActionsDialog(
            title = stringResource(R.string.favorite_gone_message, parseDisplayTitle(item.name).title.ifBlank { item.name }),
            isFavorite = true,
            onToggleFavorite = null,
            onDismiss = { goneMenu = null },
            actions =
                listOf(
                    MenuAction(CinemaIcons.SwapHoriz, stringResource(R.string.favorite_move_to_copy)) {
                        val lists = merged
                        if (lists != null && copy != null) {
                            // The user's move: the copy becomes the favourite, then the old one goes.
                            wantedScope.launchGuarded("Home.moveToCopy") {
                                lists.repoFor(copy.providerId).addFavoriteSuspend(copy.itemId, copy.name, copy.categoryId, type)
                                lists.repoFor(gone.providerId).removeFavoriteSuspend(item.id, type)
                                wantedTitles.refresh()
                                reloads++
                            }
                        }
                    },
                ),
        )
    }
    val goneLabel = stringResource(R.string.favorite_gone_from_source)
    val resources = LocalResources.current
    val gone: (MediaItem, String) -> GoneFavorite? = { item, type -> wantedState.gone(item.providerId, item.id, type) }
    val openFavorite: (MediaItem, String, () -> Unit) -> Unit = { item, type, open ->
        val found = gone(item, type)
        when {
            found?.copy != null -> {
                goneMenu = Triple(item, type, found)
            }

            found != null -> {
                val name = parseDisplayTitle(item.name).title.ifBlank { item.name }
                AppNotices.show(resources.getString(R.string.favorite_gone_message, name))
            }

            else -> {
                open()
            }
        }
    }
    // No source to read: Home has no rows, so it does not wait for them.
    var noSources by remember { mutableStateOf(false) }
    LaunchedEffect(reloads, supportedTypes) {
        val lists = withContext(Dispatchers.IO) { MergedLists.forSections(context.applicationContext) }
        noSources = lists == null
        if (lists == null) return@LaunchedEffect
        merged = lists
        val settings = AppSettings(context.applicationContext)
        val child = settings.isChildProfile(settings.activeProfileId)
        // Continue Watching first gives a Jellyfin source's cards from its last answer, then its
        // server's new answer, however late: only that row changes then.
        var first = true
        lists.continueWatching().collect { cards ->
            rows = if (first) loadRows(lists, supportedTypes, child, cards) else rows?.copy(continueWatching = cards)
            first = false
        }
    }
    // The TMDB chart rows (the TMDB charts plan, Phase 4): read apart from the other rows, as they
    // can ask TMDB, and again when the Admin switch or the Trending rows' switch (follow-up F3:
    // titles no source has) changes. A child gets the kids' charts.
    // The switches start from their stored values: a false start would count the charts and the
    // games as read before they are.
    val homeSettings = remember { AppSettings(context.applicationContext) }
    val showCharts by remember { homeSettings.observeShowTmdbCharts() }
        .collectAsStateWithLifecycle(initialValue = homeSettings.showTmdbCharts)
    val chartsShowMissing by remember { homeSettings.observeChartsShowMissing(homeSettings.activeProfileId) }
        .collectAsStateWithLifecycle(initialValue = homeSettings.chartsShowMissing(homeSettings.activeProfileId))
    var charts by remember { mutableStateOf<List<ChartRows.Row>>(emptyList()) }
    var chartsLoaded by remember { mutableStateOf(false) }
    var upcoming by remember { mutableStateOf<List<UpcomingGame>>(emptyList()) }
    var upcomingLoaded by remember { mutableStateOf(false) }
    // The chart rows end the TV Shows and Films groups, below the first screen when a row is above
    // them: then they come in later and move nothing in view.
    val rowAboveCharts = {
        rows?.let { it.continueWatching.isNotEmpty() || it.channels.isNotEmpty() || it.favoriteChannels.isNotEmpty() } == true ||
            upcoming.isNotEmpty()
    }
    // Opens when Home has drawn its rows the first time (OpenAfterFirstFrame, below). The loads that
    // this frame does not need wait for it: the sports reads, the charts under other rows and the
    // Now lines.
    val homeDrawn = remember { FirstFrameGate() }
    // Admin → Refresh Charts: read again.
    val chartRefreshes by ChartRows.refreshes.collectAsStateWithLifecycle()
    LaunchedEffect(merged, supportedTypes, showCharts, chartsShowMissing, chartRefreshes) {
        val lists = merged ?: return@LaunchedEffect
        if (!showCharts) {
            charts = emptyList()
            chartsLoaded = true
            return@LaunchedEffect
        }
        // Under a row, the first show does not wait for the charts: then they wait for Home's first frame.
        snapshotFlow { rows != null }.first { it }
        if (rowAboveCharts()) homeDrawn.await()
        charts =
            withContext(Dispatchers.IO) {
                listOf(ContentType.MOVIES, ContentType.TV_SHOWS)
                    .filter { it in supportedTypes }
                    .flatMap { ChartRows.load(context.applicationContext, lists, it) }
            }
        chartsLoaded = true
    }
    // The Upcoming Games row (the sports teams plan → Home row): read apart from the other rows,
    // as it may ask the sports sources; kept in memory and read again at most every 15 minutes
    // (UpcomingGames). Absent for a child or while Admin's Sports switch is off.
    val showSports by remember { homeSettings.observeShowSports() }
        .collectAsStateWithLifecycle(initialValue = homeSettings.showSports)
    LaunchedEffect(reloads, showSports) {
        if (!showSports || !UpcomingGames.enabled(context.applicationContext)) {
            upcoming = emptyList()
            upcomingLoaded = true
            return@LaunchedEffect
        }
        // The saved row first, at once, so Home does not wait for the sports sources.
        if (upcoming.isEmpty()) {
            withContext(Dispatchers.IO) { UpcomingGames.saved(context.applicationContext) }?.let {
                upcoming = it
                upcomingLoaded = true
            }
        }
        // With the saved row on screen, the read waits for Home's first frame; without one, the
        // rows wait for the read.
        if (upcomingLoaded) homeDrawn.await()
        upcoming = withContext(Dispatchers.IO) { UpcomingGames.load(context.applicationContext) }
        upcomingLoaded = true
    }
    // The rows come in together on the first show: placeholder rows until all are read.
    val rowsShown = rememberHomeRowsShown(noSources || (rows != null && upcomingLoaded && (chartsLoaded || rowAboveCharts())))
    OpenAfterFirstFrame(homeDrawn, rowsShown)
    // The game whose sheet is open; saved, so Back from its channel finds it open again.
    var openGame by rememberSaveable { mutableStateOf<String?>(null) }
    val bells = rememberGameBells()
    val nowSec = remember { System.currentTimeMillis() / 1000 }
    // The channels' Now lines, each from its own source's guide, again at each minute.
    LaunchedEffect(merged, rows) {
        val lists = merged ?: return@LaunchedEffect
        val loaded = rows ?: return@LaunchedEffect
        val items = (loaded.channels + loaded.favoriteChannels).map { it.item }.distinctBy { it.sourceKey }
        if (items.isEmpty()) return@LaunchedEffect
        homeDrawn.await()
        while (true) {
            val now = HashMap<String, EpgProgram>()
            for ((source, channels) in items.groupBy { it.providerId }) now += lists.repoFor(source).getNowPlayingFromIndex(channels)
            nowPlaying = now
            val nowMs = System.currentTimeMillis()
            delay(DateUtils.MINUTE_IN_MILLIS - nowMs % DateUtils.MINUTE_IN_MILLIS)
        }
    }

    // Long-press on a card: its menu, as on TV Home, each removal with the Undo snackbar (wishlist
    // UX plan, Phase 6). None on a child's Home.
    val undo = LocalCinemaSnackbar.current
    val child = remember { AppSettings(context.applicationContext).let { it.isChildProfile(it.activeProfileId) } }
    var homeMenu by remember { mutableStateOf<HomeMenu?>(null) }
    // The favourite whose tag dialog is open (favourite tags plan, FT2).
    var tagsTarget by remember { mutableStateOf<FavoriteTagTarget?>(null) }
    tagsTarget?.let { target ->
        val lists = merged
        FavoriteTagsEditor(
            target = target,
            load = { lists?.favoriteTagsDraft(it) ?: FavoriteTagsDraft(emptyList(), emptySet()) },
            onSave = { tags ->
                lists?.let { wantedScope.launchGuarded("Home.saveFavoriteTags") { it.saveFavoriteTags(target, tags) } }
                tagsTarget = null
            },
            onDismiss = { tagsTarget = null },
        )
    }
    homeMenu?.let { menu ->
        val lists = merged
        val done = { reloads++ }
        when (menu) {
            is HomeMenu.Recent -> {
                val markShowFailed = stringResource(R.string.watched_mark_many_failed)
                // The safe action first (UX-D1): Add to Favourites; Remove from Recent stays a plain
                // action, never the main button.
                ItemActionsDialog(
                    title = parseDisplayTitle(menu.name).title.ifBlank { menu.name },
                    isFavorite = menu.isFavorite,
                    onToggleFavorite = {
                        if (lists != null) {
                            val repo = lists.repoFor(menu.providerId)
                            if (!menu.isFavorite) {
                                wantedScope.launchGuarded("Home.addRecentToFavorites") {
                                    repo.addFavoriteSuspend(menu.itemId, menu.name, menu.categoryId, menu.contentType)
                                    done()
                                }
                            } else {
                                wantedScope.launchGuarded("Home.removeRecentFromFavorites") {
                                    repo.removeFavoriteSuspend(menu.itemId, menu.contentType)
                                    done()
                                    undo.show(menu.name) {
                                        wantedScope.launchGuarded("Home.undoRemoveRecentFromFavorites") {
                                            repo.addFavoriteSuspend(menu.itemId, menu.name, menu.categoryId, menu.contentType)
                                            done()
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onDismiss = { homeMenu = null },
                    actions =
                        listOfNotNull(
                            sendToTvMenuAction(menu.send),
                            menu.isShowWatched?.let { showWatched ->
                                MenuAction(
                                    if (showWatched) CinemaIcons.MarkUnwatched else CinemaIcons.MarkWatched,
                                    stringResource(if (showWatched) R.string.watched_unmark_show else R.string.watched_mark_show),
                                ) {
                                    val seriesId = menu.showSeriesId
                                    if (lists != null && seriesId != null) {
                                        wantedScope.launchGuarded("Home.setShowWatched") {
                                            lists
                                                .repoFor(menu.providerId)
                                                .setEpisodesWatched(seriesId, null, !showWatched)
                                                .onSuccess { done() }
                                                .onFailure { e ->
                                                    AppNotices.show(
                                                        markShowFailed + "\n" +
                                                            friendlyErrorMessage(
                                                                e,
                                                                context,
                                                                AppSettings(context.applicationContext).isNerdMode,
                                                            ),
                                                    )
                                                }
                                        }
                                    }
                                }
                            },
                            // A film marked watched leaves Continue Watching: a removal, with its Undo.
                            menu.watchedFilmId?.takeIf { menu.canMarkWatched }?.let { filmId ->
                                MenuAction(CinemaIcons.MarkWatched, stringResource(R.string.watched_mark)) {
                                    if (lists != null) {
                                        val repo = lists.repoFor(menu.providerId)
                                        wantedScope.launchGuarded("Home.markWatched") {
                                            val marked = repo.setWatched(filmId, menu.contentType, true)
                                            done()
                                            marked.onFailure { showWatchedMarkFailure(context, it) }
                                            // No Undo where the server keeps the mark (Jellyfin): its mark
                                            // clears the resume point, which an Undo can't bring back.
                                            if (marked.isSuccess && !repo.keepsWatchStateOnServer) {
                                                undo.show(menu.name) {
                                                    wantedScope.launchGuarded("Home.undoMarkWatched") {
                                                        repo.setWatched(filmId, menu.contentType, false)
                                                        done()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            MenuAction(CinemaIcons.Delete, stringResource(R.string.recent_remove), removal = true) {
                                if (lists != null) {
                                    wantedScope.launchGuarded("Home.removeFromRecent") {
                                        val removal = lists.removeFromRecent(menu.providerId, menu.itemId, menu.contentType)
                                        done()
                                        undo.show(menu.name) {
                                            wantedScope.launchGuarded("Home.undoRemoveFromRecent") {
                                                removal?.let { lists.restoreRecent(it) }
                                                done()
                                            }
                                        }
                                    }
                                }
                            },
                        ),
                )
            }

            is HomeMenu.Favorite -> {
                val item = menu.item
                ItemActionsDialog(
                    title = parseDisplayTitle(item.name).title.ifBlank { item.name },
                    isFavorite = menu.isFavorite,
                    actions = listOfNotNull(sendToTvMenuAction(item.sendItem(menu.contentType, item.providerId))),
                    onToggleFavorite = {
                        if (lists != null) {
                            val repo = lists.repoFor(item.providerId)
                            if (!menu.isFavorite) {
                                // A chart card that is not a favourite yet.
                                wantedScope.launchGuarded("Home.addFavorite") {
                                    repo.addFavoriteSuspend(item.id, item.name, item.categoryId, menu.contentType)
                                    done()
                                }
                            } else {
                                wantedScope.launchGuarded("Home.removeFavorite") {
                                    repo.removeFavoriteSuspend(item.id, menu.contentType)
                                    done()
                                    undo.show(item.name) {
                                        wantedScope.launchGuarded("Home.undoRemoveFavorite") {
                                            repo.addFavoriteSuspend(item.id, item.name, item.categoryId, menu.contentType)
                                            done()
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onDismiss = { homeMenu = null },
                    onEditTags =
                        if (lists?.supportsFavoriteTags(item.providerId) == true) {
                            {
                                val name = parseDisplayTitle(item.name).title.ifBlank { item.name }
                                tagsTarget = FavoriteTagTarget(item.providerId, item.id, menu.contentType, name)
                            }
                        } else {
                            null
                        },
                )
            }

            is HomeMenu.NewEpisodes -> {
                val show = menu.show
                val isFavorite = rows?.favoriteShows.orEmpty().any { it.sourceKey == show.key }
                val repo = lists?.repoFor(show.item.providerId)
                val showTitle = parseDisplayTitle(show.item.name).title.ifBlank { show.item.name }
                val markedMessage = stringResource(R.string.new_episodes_marked_watched_format, showTitle)
                ItemActionsDialog(
                    title = showTitle,
                    isFavorite = isFavorite,
                    onToggleFavorite = {
                        if (repo != null) {
                            wantedScope.launchGuarded("Home.newEpisodesFavorite") {
                                if (isFavorite) {
                                    repo.removeFavoriteSuspend(show.item.id, ContentType.TV_SHOWS)
                                    undo.show(show.item.name) {
                                        wantedScope.launchGuarded("Home.undoNewEpisodesFavorite") {
                                            repo.addFavoriteSuspend(
                                                show.item.id,
                                                show.item.name,
                                                show.item.categoryId,
                                                ContentType.TV_SHOWS,
                                            )
                                            done()
                                        }
                                    }
                                } else {
                                    repo.addFavoriteSuspend(show.item.id, show.item.name, show.item.categoryId, ContentType.TV_SHOWS)
                                }
                                done()
                            }
                        }
                    },
                    onDismiss = { homeMenu = null },
                    actions =
                        listOf(
                            MenuAction(CinemaIcons.MarkWatched, stringResource(R.string.new_episodes_mark_watched)) {
                                if (repo != null) {
                                    wantedScope.launchGuarded("Home.markNewEpisodesWatched") {
                                        repo.setEpisodesWatched(show.item.id, show.episodeIds, watched = true)
                                        done()
                                        undo.showUndo(markedMessage) {
                                            wantedScope.launchGuarded("Home.undoMarkNewEpisodesWatched") {
                                                repo.setEpisodesWatched(show.item.id, show.episodeIds, watched = false)
                                                done()
                                            }
                                        }
                                    }
                                }
                            },
                        ),
                )
            }

            is HomeMenu.Wishlist -> {
                val card = menu.card
                ItemActionsDialog(
                    title = card.entity.title,
                    isFavorite = false,
                    onToggleFavorite = null,
                    onDismiss = { homeMenu = null },
                    actions =
                        listOf(
                            MenuAction(CinemaIcons.Delete, stringResource(R.string.wanted_remove), removal = true) {
                                wantedScope.launchGuarded("Home.removeWanted") {
                                    wantedTitles.remove(card.wantedKey)
                                    undo.show(card.entity.title) {
                                        wantedScope.launchGuarded("Home.undoRemoveWanted") { wantedTitles.add(card.entity) }
                                    }
                                }
                            },
                        ),
                )
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // The plain wash: a poster's would sit pale behind the first row's heading.
        AmbientBackdrop(modifier = Modifier.fillMaxSize())
        Scaffold(
            containerColor = CinemaTheme.colors.clear,
            topBar = { sourceTopBar(onSearch) },
        ) { padding ->
            if (!rowsShown) {
                HomePlaceholderRows(padding)
                return@Scaffold
            }
            val loaded = rows ?: return@Scaffold
            if (loaded.isEmpty && wantedCards.isEmpty() && newEpisodeCards.isEmpty() && charts.isEmpty() && upcoming.isEmpty()) {
                MobileEmptyState(
                    message = stringResource(R.string.home_empty),
                    icon = CinemaIcons.Home,
                    modifier = Modifier.padding(padding),
                )
                return@Scaffold
            }
            HomeRowsColumn(
                loaded,
                charts,
                upcoming,
                onUpcoming = { openGame = it.game.key },
                nowPlaying,
                padding,
                onContinueWatching,
                onChannel = { id, listId, source ->
                    val item =
                        (loaded.favoriteChannels + loaded.channels).map { it.item }.firstOrNull {
                            it.id == id &&
                                it.providerId == source
                        }
                    if (item !=
                        null
                    ) {
                        openFavorite(item, ContentType.LIVE_TV) { onChannel(id, listId, source) }
                    } else {
                        onChannel(id, listId, source)
                    }
                },
                onFavorite = { item, type -> openFavorite(item, type) { onFavorite(item, type) } },
                // A TMDB-only card (follow-up F3) opens the title's TMDB page.
                onChart = { item, type -> TmdbOnlyItem.titleOf(item, type)?.let { onWanted(it.route()) } ?: onFavorite(item, type) },
                onShowMissing = { show -> ChartRows.setShowMissing(context.applicationContext, show) },
                goneStatus = { item, type -> goneLabel.takeIf { gone(item, type) != null } },
                wanted =
                    WantedRow(wantedCards, announced) { card ->
                        if (card.isNew) wantedScope.launchGuarded("Home.wantedSeen") { wantedTitles.markSeen(card.wantedKey) }
                        onWanted(card.route)
                    },
                onBannerSeen = { wantedTitles.markNotifiedLater(announced.map { it.wantedKey }) },
                newEpisodes = NewEpisodesRowData(newEpisodeCards, newEpisodesAnnounced, onNewEpisodes),
                onNewEpisodesBannerSeen = { newEpisodesStore.markToldLater(newEpisodesAnnounced) },
                onMenu = { menu ->
                    when {
                        child -> {}

                        // A Recent card's menu once its favourite state is known.
                        menu is HomeMenu.Recent -> {
                            merged?.let { lists ->
                                wantedScope.launchGuarded("Home.openRecentMenu") {
                                    val repo = lists.repoFor(menu.providerId)
                                    val isFavorite = repo.isFavoriteSuspend(menu.itemId, menu.contentType)
                                    // The same watched actions as the card's row in the lists (consistency
                                    // round 2, finding 24); on Jellyfin the marks go to its server.
                                    val marks = repo.supportsMarkWatched
                                    val isShowWatched =
                                        menu.showSeriesId?.takeIf { marks }?.let { repo.episodesWatchState(it, null) == true }
                                    homeMenu = menu.copy(isFavorite = isFavorite, isShowWatched = isShowWatched, canMarkWatched = marks)
                                }
                            }
                        }

                        else -> {
                            homeMenu = menu
                        }
                    }
                },
            )
        }
    }
    // The sheet keeps the channels it opened with: a later read of the row (a return to Home) does not reorder them.
    // Opening it looks for the game's channels again; the card takes them too.
    val liveSheetGame = openGame?.let { key -> upcoming.firstOrNull { it.game.key == key } }
    val sheetGame = remember(openGame, liveSheetGame != null) { liveSheetGame }
    var sheetChannels by remember(openGame) { mutableStateOf<List<GameChannel>?>(null) }
    LaunchedEffect(openGame, sheetGame != null) {
        val game = sheetGame?.game ?: return@LaunchedEffect
        val found = UpcomingGames.matchAgain(context.applicationContext, game) ?: return@LaunchedEffect
        sheetChannels = found
        upcoming = upcoming.map { if (it.game.key == game.key) it.copy(channels = found) else it }
    }
    if (sheetGame != null) {
        MobileGameSheet(
            game = sheetGame.game,
            channels = sheetChannels ?: sheetGame.channels,
            onPlay = { channel -> onGameChannel(channel.liveRoute()) },
            bells = bells,
            onDismiss = { openGame = null },
            actions = { MobileGameBell(sheetGame.game, bells, nowSec) },
        )
    }
}

@Composable
private fun HomeRowsColumn(
    rows: HomeRows,
    charts: List<ChartRows.Row>,
    // The Upcoming Games row's cards, and a card's tap (its game's sheet).
    upcoming: List<UpcomingGame>,
    onUpcoming: (UpcomingGame) -> Unit,
    nowPlaying: Map<String, EpgProgram>,
    padding: PaddingValues,
    onContinueWatching: (ContinueWatchingItem) -> Unit,
    onChannel: (streamId: String, listId: String, providerId: Long) -> Unit,
    onFavorite: (item: MediaItem, contentType: String) -> Unit,
    // A chart card: opened as a favourite is, without the Gone from source check.
    onChart: (item: MediaItem, contentType: String) -> Unit,
    // A Trending row's switch: also the titles no source has, or not.
    onShowMissing: (Boolean) -> Unit,
    wanted: WantedRow,
    onBannerSeen: () -> Unit,
    newEpisodes: NewEpisodesRowData,
    onNewEpisodesBannerSeen: () -> Unit,
    // A favourite card's short state: Gone from source when its source no longer lists it.
    goneStatus: (MediaItem, String) -> String?,
    // A card's long-press: its menu.
    onMenu: (HomeMenu) -> Unit,
) {
    // One clock for the channel rows, read only in the cards: the time left and the bar move each
    // minute, also when the minute's guide query finds the same programmes.
    val nowEpochSec = rememberNowEpochSecondsState()
    val channelCard: @Composable (LiveRowEntry) -> Unit = { entry ->
        val listId = if (entry.fromFavorites) CategoryViewModel.FAVORITES_CATEGORY_ID else CategoryViewModel.RECENT_CATEGORY_ID
        ChannelCard(
            entry,
            nowPlaying[entry.item.id],
            nowEpochSec.value,
            rows.sourceNames[entry.item.providerId],
            goneStatus(entry.item, ContentType.LIVE_TV),
            onLongClick = {
                onMenu(
                    if (entry.fromFavorites) {
                        HomeMenu.Favorite(entry.item, ContentType.LIVE_TV)
                    } else {
                        HomeMenu.Recent(
                            entry.item.providerId,
                            entry.item.id,
                            ContentType.LIVE_TV,
                            entry.item.name,
                            entry.item.categoryId,
                            send = entry.item.sendItem(ContentType.LIVE_TV, entry.item.providerId),
                        )
                    },
                )
            },
        ) {
            onChannel(entry.item.id, listId, entry.item.providerId)
        }
    }
    val favoritesRow: @Composable (List<MediaItem>, String, Int) -> Unit = { items, contentType, title ->
        HomeRow(stringResource(title), items, { it.sourceKey }) { item ->
            PosterCard(
                title = item.name,
                subtitle = goneStatus(item, contentType),
                thumbnailUrl = item.thumbnailUrl,
                thumbnailType = if (contentType == ContentType.TV_SHOWS) ThumbnailContentType.TV_SHOW else ThumbnailContentType.MOVIE,
                sourceName = rows.sourceNames[item.providerId],
                providerId = item.providerId,
                onLongClick = { onMenu(HomeMenu.Favorite(item, contentType)) },
                titleBadges = false,
                rating = item.metadata.rating,
                badge = showNewBadge(item, contentType),
            ) { onFavorite(item, contentType) }
        }
    }
    // A section's chart rows: the same cards as its favourites; the long-press menu has the
    // favourite switch only. A tap opens the title on the card's own source. A Trending row has its
    // switch at the end of its title, and shows with no card so the switch stays (follow-up F3); its
    // TMDB-only cards are marked Not available, open the TMDB page and have no menu.
    val chartRows: @Composable (String, List<MediaItem>) -> Unit = { contentType, favorites ->
        for (chart in charts.filter { it.chart.contentType == contentType }) {
            val action: (@Composable () -> Unit)? =
                if (chart.chart.canShowMissing) {
                    {
                        MissingTitlesSwitch(on = chart.showsMissing, onChange = onShowMissing)
                    }
                } else {
                    null
                }
            HomeRow(
                stringResource(ChartRows.titleRes(chart.chart)),
                chart.items,
                { it.sourceKey },
                action = action,
                showEmpty = chart.chart.canShowMissing,
            ) { item ->
                val tmdbOnly = item.id.startsWith(TmdbOnlyItem.PREFIX)
                PosterCard(
                    title = item.listTitle ?: item.name,
                    subtitle = null,
                    thumbnailUrl = item.thumbnailUrl,
                    thumbnailType = if (contentType == ContentType.TV_SHOWS) ThumbnailContentType.TV_SHOW else ThumbnailContentType.MOVIE,
                    sourceName = rows.sourceNames[item.providerId],
                    providerId = item.providerId,
                    onLongClick =
                        if (tmdbOnly) {
                            null
                        } else {
                            {
                                val isFavorite = favorites.any { it.sourceKey == item.sourceKey }
                                onMenu(HomeMenu.Favorite(item, contentType, isFavorite))
                            }
                        },
                    notAvailable = tmdbOnly,
                    titleBadges = false,
                    rating = item.metadata.rating,
                    tags = item.listTitle == null,
                    badge = showNewBadge(item, contentType),
                ) { onChart(item, contentType) }
            }
        }
    }
    // The Wishlist rows: one per section, each scrolled to the top of the list by the banner.
    val wantedRows = remember { mapOf(ContentType.TV_SHOWS to PlacedRow(), ContentType.MOVIES to PlacedRow()) }
    val wantedTitle = stringResource(R.string.wanted_title)
    val newEpisodesRow = remember { PlacedRow() }
    // A section's group: its favourites, its Wishlist titles, then its charts; none when all are empty.
    val sectionRows: @Composable (String, List<MediaItem>, Int) -> Unit = { contentType, favorites, title ->
        val wantedCards = wanted.cards.filter { it.entity.contentType == contentType }
        val sectionCharts = charts.filter { it.chart.contentType == contentType }
        val shows = contentType == ContentType.TV_SHOWS
        if ((shows && newEpisodes.cards.isNotEmpty()) || favorites.isNotEmpty() || wantedCards.isNotEmpty() ||
            sectionCharts.any { it.items.isNotEmpty() || it.chart.canShowMissing }
        ) {
            HomeSection(if (shows) ThumbnailContentType.TV_SHOW else ThumbnailContentType.MOVIE) {
                if (shows && newEpisodes.cards.isNotEmpty()) {
                    Box(Modifier.onPlaced { newEpisodesRow.coordinates = it }) {
                        NewEpisodesRow(
                            shows = newEpisodes.cards,
                            sourceNames = rows.sourceNames,
                            onOpen = newEpisodes.onOpen,
                            onMenu = { onMenu(HomeMenu.NewEpisodes(it)) },
                        )
                    }
                }
                favoritesRow(favorites, contentType, title)
                // Only with cards: an empty box would still take a gap.
                if (wantedCards.isNotEmpty()) {
                    Box(Modifier.onPlaced { wantedRows.getValue(contentType).coordinates = it }) {
                        val sectionNew = wantedCards.count { it.isNew }
                        HomeRow(
                            if (sectionNew >
                                0
                            ) {
                                pluralStringResource(R.plurals.wanted_title_new_format, sectionNew, wantedTitle, sectionNew)
                            } else {
                                wantedTitle
                            },
                            wantedCards,
                            { it.key },
                        ) { card -> WantedTitleCard(card, onLongClick = { onMenu(HomeMenu.Wishlist(card)) }) { wanted.onOpen(card) } }
                    }
                }
                chartRows(contentType, favorites)
            }
        }
    }
    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val listViewport = remember { PlacedRow() }
    val gapAboveRow = with(LocalDensity.current) { Spacing.md.roundToPx() }
    // What a tapped banner told: it goes at once, as the store's write takes longer than the scroll
    // and the banner's height would then move the row up, out of the list's top.
    var wantedBannerTapped by remember { mutableStateOf<List<WantedCard>>(emptyList()) }
    var newEpisodesBannerTapped by remember { mutableStateOf<List<NewEpisodeShow>>(emptyList()) }
    val scrollRowToTop: (PlacedRow?) -> Unit = { row ->
        scrollScope.launch {
            // The first frame takes the tapped banner out; the second starts with the new layout.
            repeat(2) { withFrameNanos {} }
            val viewport = listViewport.coordinates?.takeIf { it.isAttached }
            val placed = row?.coordinates?.takeIf { it.isAttached }
            if (viewport != null && placed != null) {
                val rowTop = viewport.localPositionOf(placed).y.roundToInt()
                scrollState.animateScrollTo(scrollState.value + rowTop - gapAboveRow)
            }
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .onPlaced { listViewport.coordinates = it }
                .verticalScroll(scrollState)
                // Ends with the bar's height so the last row scrolls clear of it.
                .padding(bottom = Spacing.md + LocalDockInset.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        if (wanted.announced.isNotEmpty() && wanted.announced != wantedBannerTapped) {
            // The news: tapping it scrolls the Wishlist row of the first title it tells about to the top.
            WantedBanner(pluralStringResource(R.plurals.wanted_banner, wanted.announced.size, wanted.announced.size)) {
                onBannerSeen()
                wantedBannerTapped = wanted.announced
                val type =
                    wanted.announced
                        .first()
                        .entity.contentType
                scrollRowToTop(wantedRows[type])
            }
        }
        if (newEpisodes.announced.isNotEmpty() && newEpisodes.announced != newEpisodesBannerTapped) {
            // The news: tapping it scrolls the New Episodes row to the top of the list.
            WantedBanner(
                pluralStringResource(R.plurals.new_episodes_banner, newEpisodes.announced.size, newEpisodes.announced.size),
                stringResource(R.string.new_episodes_banner_open),
            ) {
                onNewEpisodesBannerSeen()
                newEpisodesBannerTapped = newEpisodes.announced
                scrollRowToTop(newEpisodesRow)
            }
        }
        HomeRow(stringResource(R.string.series_continue_watching_badge), rows.continueWatching, { it.sourceKey }) { item ->
            TitleCard(
                title = item.name,
                subtitle = continueWatchingLine(item),
                thumbnailUrl = item.thumbnailUrl,
                thumbnailType = if (item.contentType == ContentType.TV_SHOWS) ThumbnailContentType.TV_SHOW else ThumbnailContentType.MOVIE,
                progress = item.progress.takeUnless { item.upNext },
                sourceName = rows.sourceNames[item.providerId],
                providerId = item.providerId,
                onLongClick = {
                    onMenu(
                        HomeMenu.Recent(
                            item.providerId,
                            item.id,
                            item.contentType,
                            item.name,
                            item.categoryId,
                            showSeriesId = (item.target as? BrowseTarget.Series)?.seriesId?.raw,
                            watchedFilmId = (item.target as? BrowseTarget.Movie)?.let { item.id },
                            send =
                                item.target?.let {
                                    sendItemOf(
                                        it,
                                        item.contentType,
                                        item.id,
                                        item.name,
                                        item.categoryId,
                                        item.providerId,
                                    )
                                },
                        ),
                    )
                },
            ) { onContinueWatching(item) }
        }
        // Recent channels second, alone like Continue Watching.
        HomeRow(stringResource(R.string.home_live_row_title), rows.channels, { it.item.sourceKey }, content = channelCard)
        // A group per section (Channels, TV Shows, Movies), each on its section's tint, its
        // favourites first.
        if (rows.favoriteChannels.isNotEmpty() || upcoming.isNotEmpty()) {
            HomeSection(ThumbnailContentType.LIVE_TV) {
                // Upcoming games before the favourite channels.
                HomeRow(stringResource(R.string.home_upcoming_games), upcoming, { it.game.key }) { game ->
                    MobileUpcomingGameCard(game, onClick = { onUpcoming(game) })
                }
                HomeRow(
                    stringResource(R.string.home_favorite_channels),
                    rows.favoriteChannels,
                    { it.item.sourceKey },
                    content = channelCard,
                )
            }
        }
        sectionRows(ContentType.TV_SHOWS, rows.favoriteShows, R.string.home_favorite_shows)
        sectionRows(ContentType.MOVIES, rows.favoriteMovies, R.string.home_favorite_movies)
    }
}

/**
 * Whether Home shows its rows: false on the first show of this Home entry until [ready], or until
 * [HOME_ROWS_WAIT_MS] goes by, so one slow row does not keep Home empty. Saved, so a return to Home
 * (Back from a title or the player) shows the rows at once.
 */
@Composable
internal fun rememberHomeRowsShown(ready: Boolean): Boolean {
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready) { if (ready) shown = true }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(HOME_ROWS_WAIT_MS)
            shown = true
        }
    }
    return shown
}

/** Home's rows before they are read: a title bar and a row of card shapes each. Not focusable. */
@Composable
internal fun HomePlaceholderRows(padding: PaddingValues) {
    val width = MobileDimensions.homeCardWidth
    val shape = CinemaTheme.shapes.card
    Column(
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        repeat(PLACEHOLDER_ROWS) {
            Column {
                Box(
                    Modifier
                        .padding(horizontal = Spacing.md)
                        .width(width)
                        .height(Spacing.md)
                        .clip(shape),
                ) {
                    ShimmerPlaceholder(Modifier.fillMaxSize())
                }
                Spacer(modifier = Modifier.height(Spacing.sm))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    contentPadding = PaddingValues(horizontal = Spacing.md),
                    userScrollEnabled = false,
                ) {
                    items(PLACEHOLDER_CARDS) {
                        Box(Modifier.width(width).aspectRatio(CARD_ASPECT).clip(shape)) {
                            ShimmerPlaceholder(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

/** A section's group of rows on Home: its tint behind them, the rows' own gap between them. */
@Composable
private fun HomeSection(
    section: ThumbnailContentType,
    content: @Composable ColumnScope.() -> Unit,
) {
    SectionPanel(
        section = section,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        content = content,
    )
}

/**
 * A Home card's long-press menu: Remove from Recent, from Favourites, or from the Wishlist. A chart
 * card has the Favourite menu, with [Favorite.isFavorite] false when it is not a favourite yet. A
 * Recent card's menu also has Add to / Remove from Favourites ([Recent.isFavorite]).
 */
private sealed interface HomeMenu {
    data class Recent(
        val providerId: Long,
        val itemId: String,
        val contentType: String,
        val name: String,
        val categoryId: String,
        val isFavorite: Boolean = false,
        /** The show a Continue Watching card stands for: Mark show as watched, as in the lists. */
        val showSeriesId: String? = null,
        /** A film's own id on a Continue Watching card: Mark as watched, as in the lists. */
        val watchedFilmId: String? = null,
        /** Read when the menu opens: null hides Mark show as watched. */
        val isShowWatched: Boolean? = null,
        /** Read when the menu opens: whether the source keeps watched marks here. */
        val canMarkWatched: Boolean = false,
        /** The card as one film, episode or channel; null: Send to TV is not offered. */
        val send: SendItem? = null,
    ) : HomeMenu

    class Favorite(
        val item: MediaItem,
        val contentType: String,
        val isFavorite: Boolean = true,
    ) : HomeMenu

    class Wishlist(
        val card: WantedCard,
    ) : HomeMenu

    class NewEpisodes(
        val show: NewEpisodeShow,
    ) : HomeMenu
}

/** Home's Wanted row and banner: the cards, what the banner announces, and what opening a card does. */
private class WantedRow(
    val cards: List<WantedCard>,
    val announced: List<WantedCard>,
    val onOpen: (WantedCard) -> Unit,
)

/** A wanted title: its poster, its name and Available or Not available; dimmed while no source has it. */
@Composable
private fun WantedTitleCard(
    card: WantedCard,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    // "Available · panel-a · FR" (wishlist UX plan, Phase 5).
    val status = card.statusLabel(LocalResources.current)
    PosterCard(
        title = card.listTitle,
        subtitle = listOfNotNull(status, card.entity.year?.toString()).joinToString(" • "),
        thumbnailUrl = card.posterUrl,
        thumbnailType = ThumbnailContentType.MOVIE,
        sourceName = null,
        providerId = 0L,
        onLongClick = onLongClick,
        modifier = Modifier.alpha(if (card.isAvailable) 1f else CinemaAlpha.textDisabled),
        tags = false,
        onClick = onClick,
    )
}

/** Where a part of Home's list is, for a banner's scroll. Not state: only a tap reads it. */
private class PlacedRow {
    var coordinates: LayoutCoordinates? = null
}

/** What Home needs for its New Episodes row and banner (the new episode alerts plan). */
private class NewEpisodesRowData(
    val cards: List<NewEpisodeShow>,
    val announced: List<NewEpisodeShow>,
    val onOpen: (NewEpisodeShow) -> Unit,
)

/** The New badge on a show's card of [contentType]; null on a film's. */
private fun showNewBadge(
    item: MediaItem,
    contentType: String,
): (@Composable () -> Unit)? = if (contentType == ContentType.TV_SHOWS) ({ NewEpisodesBadge(item) }) else null

/**
 * Home's New Episodes row (the new episode alerts plan, NE-D9): one card per show, newest find
 * first, with the New badge and what is new as its second line ("S02E05", "3 new episodes", "New
 * season"). A tap opens the show page on the season of its first new episode; a long press, the
 * card's menu (Mark new episodes as watched, the favourite toggle).
 */
@Composable
internal fun NewEpisodesRow(
    shows: List<NewEpisodeShow>,
    sourceNames: Map<Long, String>,
    onOpen: (NewEpisodeShow) -> Unit,
    onMenu: (NewEpisodeShow) -> Unit,
) {
    val resources = LocalResources.current
    HomeRow(stringResource(R.string.new_episodes_row_title), shows, { it.key }) { show ->
        PosterCard(
            title = show.item.name,
            subtitle = show.statusLine(resources),
            thumbnailUrl = show.item.thumbnailUrl,
            thumbnailType = ThumbnailContentType.TV_SHOW,
            sourceName = sourceNames[show.item.providerId],
            providerId = show.item.providerId,
            onLongClick = { onMenu(show) },
            titleBadges = false,
            // No rating: what is new takes the line, on two lines ("Fizarana vaovao 2" fills a card).
            subtitleLines = 2,
            badge = { NewEpisodesBadge(show.item) },
        ) { onOpen(show) }
    }
}

/** "2 titles you wanted are now available" or "3 shows you follow have new episodes", once; a tap goes to the row. */
@Composable
private fun WantedBanner(
    text: String,
    action: String = stringResource(R.string.wanted_banner_open),
    onClick: () -> Unit,
) {
    CinemaCard(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CinemaIcon(imageVector = CinemaIcons.Bookmark, contentDescription = null, tone = TextTone.Accent)
            CinemaText(text = text, role = TextRole.Body, modifier = Modifier.weight(1f))
            CinemaText(text = action, role = TextRole.Label, tone = TextTone.Accent)
        }
    }
}

/**
 * One titled row of cards; nothing at all when [items] is empty, unless [showEmpty] (then its title
 * alone, and [emptyText] under it when given). [action]: an icon button at the end of the title line.
 */
@Composable
internal fun <T> HomeRow(
    title: String,
    items: List<T>,
    key: (T) -> String,
    action: (@Composable () -> Unit)? = null,
    showEmpty: Boolean = false,
    emptyText: String? = null,
    content: @Composable (T) -> Unit,
) {
    if (items.isEmpty() && !showEmpty) return
    // A card put back at the start (an Undo) would sit off screen to the left: the row keeps its
    // first visible card. While the row is at its start, it shows the new first card.
    val listState = rememberLazyListState()
    val firstKey = items.firstOrNull()?.let(key)
    LaunchedEffect(firstKey) { if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0) }
    Column {
        if (action == null) {
            CinemaText(text = title, role = TextRole.Heading, modifier = Modifier.padding(horizontal = Spacing.md))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = Spacing.md, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CinemaText(text = title, role = TextRole.Heading, modifier = Modifier.weight(1f))
                action()
            }
        }
        if (items.isEmpty()) {
            emptyText?.let { CinemaText(text = it, tone = TextTone.Secondary, modifier = Modifier.padding(horizontal = Spacing.md)) }
            return@Column
        }
        Spacer(modifier = Modifier.height(Spacing.sm))
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = PaddingValues(horizontal = Spacing.md),
        ) {
            items(items, key = key) { content(it) }
        }
    }
}

/**
 * A film or show in Continue Watching: its art in the same 16:9 card as a channel (as on TV Home),
 * resume progress under it when given, its name and [subtitle]. The other film and show rows use
 * [PosterCard].
 */
@Composable
private fun TitleCard(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    thumbnailType: ThumbnailContentType,
    progress: Float?,
    sourceName: String?,
    providerId: Long,
    // Null: no long-press menu (a TMDB-only card).
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val width = MobileDimensions.homeCardWidth
    CinemaCard(modifier = Modifier.width(width).homeCardClicks(onClick, onLongClick)) {
        CinemaThumbnail(
            url = thumbnailUrl,
            fallbackLetter = title.firstOrNull(),
            contentType = thumbnailType,
            overlayGradient = true,
            modifier = Modifier.width(width).aspectRatio(CARD_ASPECT),
        )
        if (progress != null) {
            CinemaProgressBar(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(MobileDimensions.resumeBarHeight),
            )
        } else {
            // No bar, but its height, so the cards in a row line up.
            Spacer(modifier = Modifier.height(MobileDimensions.resumeBarHeight))
        }
        CardLines(title, subtitle, sourceName, providerId, width, titleBadges = false)
    }
}

/** A channel: its logo, the programme's progress, its name and what is on now (or Last watched). */
@Composable
private fun ChannelCard(
    entry: LiveRowEntry,
    now: EpgProgram?,
    nowEpochSec: Long,
    sourceName: String?,
    // Gone from source, first on the second line.
    status: String?,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val width = MobileDimensions.homeCardWidth
    val subtitle =
        listOfNotNull(
            status,
            // The bar runs to the card's edges under the logo, so no text fits beside it. The time left
            // goes before the title instead, so a long title cannot cut it off.
            now?.let { program ->
                listOfNotNull(liveTimeLeft(program, nowEpochSec), stringResource(R.string.epg_now_prefix, program.title))
                    .joinToString(" • ")
            }
                ?: if (entry.lastWatched) stringResource(R.string.home_live_last_watched) else null,
        ).joinToString(" • ").ifEmpty { null }
    CinemaCard(modifier = Modifier.width(width).homeCardClicks(onClick, onLongClick)) {
        CinemaThumbnail(
            url = entry.item.thumbnailUrl,
            fallbackLetter = entry.item.name.firstOrNull(),
            contentType = ThumbnailContentType.LIVE_TV,
            modifier = Modifier.width(width).aspectRatio(CARD_ASPECT),
        )
        // Under the logo, as on TV Home and the resume bar of a film's card.
        if (now != null && now.duration > 0L) {
            CinemaProgressBar(
                progress = { now.elapsedFraction(nowEpochSec) },
                modifier = Modifier.fillMaxWidth().height(MobileDimensions.resumeBarHeight),
            )
        } else {
            // No bar, but its height, so the cards in a row line up.
            Spacer(modifier = Modifier.height(MobileDimensions.resumeBarHeight))
        }
        CardLines(entry.item.name, subtitle, sourceName, entry.item.providerId, width, titleBadges = false)
    }
}

/** "S18E01 • 35m left", "Up next • S18E02" or, for a film, "35m left": a card's width holds no more. */
@Composable
private fun continueWatchingLine(item: ContinueWatchingItem): String {
    // The episode's title repeats the show's name; its number stands for it when there is one.
    val episode =
        item.subtitle?.let { subtitle ->
            val own = episodeTitleWithoutSeries(subtitle, item.name)
            EPISODE_NUMBER.find(own)?.value ?: own
        }
    if (item.upNext) {
        val upNext = stringResource(R.string.continue_watching_up_next)
        return episode?.let { "$upNext • $it" } ?: upNext
    }
    val timeLeft = formatDurationText((item.remainingMs / 1000).toString())
    val left = stringResource(R.string.tv_home_time_left_format, timeLeft)
    return episode?.let { "$it • $left" } ?: left
}

/**
 * Every row from stored data: an offline source holds nothing up. A [child] profile's Home has
 * only Continue watching and its favourite channels, films and shows: no Channels (recent) row
 * (the kids' Home plan, K-D8, the phone's light version). [continueWatching]: the first value of
 * [MergedLists.continueWatching].
 */
private suspend fun loadRows(
    merged: MergedLists,
    supportedTypes: Set<String>,
    child: Boolean,
    continueWatching: List<ContinueWatchingItem>,
): HomeRows =
    withContext(Dispatchers.IO) {
        val hasLive = ContentType.LIVE_TV in supportedTypes
        val last = if (hasLive) merged.lastWatchedChannel() else null
        HomeRows(
            continueWatching = continueWatching,
            channels =
                if (hasLive && !child) {
                    mergeLiveRow(lastItemId = last?.id, recent = merged.recent(ContentType.LIVE_TV), lastSource = last?.providerId)
                } else {
                    emptyList()
                },
            favoriteChannels = if (hasLive) favoriteChannelsRow(merged.favorites(ContentType.LIVE_TV)) else emptyList(),
            favoriteMovies = if (ContentType.MOVIES in supportedTypes) merged.favorites(ContentType.MOVIES) else emptyList(),
            favoriteShows = if (ContentType.TV_SHOWS in supportedTypes) merged.favorites(ContentType.TV_SHOWS) else emptyList(),
            sourceNames = merged.sourceNames,
        )
    }

private const val CARD_ASPECT = 16f / 9f

/** The longest time Home waits for its rows on the first show; a row read later comes in late. */
internal const val HOME_ROWS_WAIT_MS = 3_000L
private const val PLACEHOLDER_ROWS = 3
private const val PLACEHOLDER_CARDS = 6
private val EPISODE_NUMBER = Regex("""S\d{1,3}\s?E\d{1,4}""", RegexOption.IGNORE_CASE)
