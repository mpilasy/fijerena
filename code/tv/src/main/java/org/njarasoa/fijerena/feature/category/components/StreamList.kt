package org.njarasoa.fijerena.feature.category.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Card
import androidx.tv.material3.CardBorder
import androidx.tv.material3.CardColors
import androidx.tv.material3.CardGlow
import androidx.tv.material3.CardScale
import androidx.tv.material3.CardShape
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.wanted.GoneFavorite
import org.njarasoa.fijerena.core.network.wanted.TmdbOnlyItem
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.ParsedTitle
import org.njarasoa.fijerena.core.player.domain.browseTarget
import org.njarasoa.fijerena.core.player.domain.categoryKey
import org.njarasoa.fijerena.core.player.domain.categoryNameAsTag
import org.njarasoa.fijerena.core.player.domain.isLastPlayed
import org.njarasoa.fijerena.core.player.domain.parseDisplayTitle
import org.njarasoa.fijerena.core.player.domain.rowDisplayTitle
import org.njarasoa.fijerena.core.player.domain.showSeriesId
import org.njarasoa.fijerena.core.player.domain.sourceKey
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.extractYear
import org.njarasoa.fijerena.core.player.model.formatDuration
import org.njarasoa.fijerena.core.player.model.formatRating
import org.njarasoa.fijerena.core.player.model.hasMeaningfulDuration
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CatchupBadge
import org.njarasoa.fijerena.core.ui.components.CinemaProgressBar
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaThumbnail
import org.njarasoa.fijerena.core.ui.components.ImmutableMediaList
import org.njarasoa.fijerena.core.ui.components.ImmutableNowPlaying
import org.njarasoa.fijerena.core.ui.components.ImmutableStringSet
import org.njarasoa.fijerena.core.ui.components.ImmutableWatchProgress
import org.njarasoa.fijerena.core.ui.components.LanguageBadge
import org.njarasoa.fijerena.core.ui.components.LiveProgrammeBar
import org.njarasoa.fijerena.core.ui.components.MenuAction
import org.njarasoa.fijerena.core.ui.components.PanelCorner
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.SkeletonList
import org.njarasoa.fijerena.core.ui.components.SourceBadge
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.ThumbnailContentType
import org.njarasoa.fijerena.core.ui.components.TitleBadges
import org.njarasoa.fijerena.core.ui.components.bounceMarquee
import org.njarasoa.fijerena.core.ui.components.liveTimeLeft
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberNowEpochSecondsState
import org.njarasoa.fijerena.core.ui.components.staggeredEntrance
import org.njarasoa.fijerena.core.ui.components.titleBadgesDescription
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.njarasoa.fijerena.core.ui.model.FavoriteMenuTarget
import org.njarasoa.fijerena.core.ui.model.FavoriteTagTarget
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesBadge
import org.njarasoa.fijerena.core.ui.theme.CinemaAccent
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaCornerRadius
import org.njarasoa.fijerena.core.ui.theme.CinemaError
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSuccess
import org.njarasoa.fijerena.core.ui.theme.CinemaSurfaceVariant
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTextSecondary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.LocalUiStyle
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.viewmodels.CategoryViewModel
import org.njarasoa.fijerena.core.ui.wanted.LocalOpenWanted
import org.njarasoa.fijerena.core.ui.wanted.NotAvailableMark
import org.njarasoa.fijerena.core.ui.wanted.route
import org.njarasoa.fijerena.ui.components.TvActionMenu
import org.njarasoa.fijerena.ui.components.TvEmptyState
import org.njarasoa.fijerena.ui.components.TvIcon
import org.njarasoa.fijerena.ui.components.UndoBarState
import org.njarasoa.fijerena.ui.components.cards.TvCard
import org.njarasoa.fijerena.ui.components.cards.TvCardLook
import org.njarasoa.fijerena.ui.components.cards.TvCardLooks
import org.njarasoa.fijerena.ui.components.cards.TvListRowDefaults
import org.njarasoa.fijerena.ui.components.cards.TvRowTitle
import org.njarasoa.fijerena.ui.components.input.PaneFocusState
import org.njarasoa.fijerena.ui.components.input.currentIndicator
import org.njarasoa.fijerena.ui.components.input.pageKeys
import org.njarasoa.fijerena.ui.components.input.paneItem
import org.njarasoa.fijerena.ui.components.input.rememberPaneFocus
import org.njarasoa.fijerena.ui.components.input.tvPane
import org.njarasoa.fijerena.ui.theme.CinemaOrangeLight
import org.njarasoa.fijerena.ui.theme.CornerRadius
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.TvDimensions

/** A stream row's look (a content list row), built once per list instead of once per row. */
@Composable
internal fun streamCardStyle(): TvCardLook = TvCardLooks.listRow()

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun StreamList(
    streams: ImmutableMediaList?,
    streamsLoading: Boolean,
    selectedCategoryId: String?,
    selectedCategoryName: String?,
    lastPlayedItemId: String?,
    // [lastPlayedItemId]'s source (0: any), so the same id on another source isn't current (Phase 6).
    lastPlayedSource: Long = 0L,
    nowPlaying: ImmutableNowPlaying,
    contentType: String,
    categoryViewModel: CategoryViewModel,
    /**
     * The list's identity across sources (the category's key): per-list state (the row last opened,
     * the empty state's focus) is keyed on it, so the same category id on another source is
     * another list. Defaults to [selectedCategoryId] (a virtual list, or the panel's tabs).
     */
    selectedCategoryKey: String? = selectedCategoryId,
    // Per-row state, keyed by the row's sourceKey (multi-source plan, Phase 6).
    favoriteIds: ImmutableStringSet = ImmutableStringSet(),
    watchProgress: ImmutableWatchProgress = ImmutableWatchProgress(),
    watchedIds: ImmutableStringSet = ImmutableStringSet(),
    /** [providerId]: the row's source (a merged Recent / Favourites row), 0 for the list's own. */
    onStreamSelected: (streamId: String, streamName: String, categoryId: String, target: BrowseTarget, providerId: Long) -> Unit,
    onRefreshStreams: (String) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailScale: Float = 1f,
    /**
     * This column's pane in a two-pane screen (see `Modifier.tvPane`): Left leaves it for
     * [categoriesPane], and the list takes entry focus once loaded (F-C-1). Null keeps the list
     * a plain column that only follows [lastPlayedItemId].
     */
    paneFocus: PaneFocusState? = null,
    categoriesPane: PaneFocusState? = null,
    /**
     * False when focus belongs elsewhere on this open: the list takes neither entry focus nor the
     * target row's, now or later, and its empty state's button does not either (Back from the Live
     * TV preview when this list lacks the channel that was playing, LT6; a browse tab focused, the
     * tv browse tabs plan). D-pad entry still lands on the remembered row.
     */
    takeEntryFocus: Boolean = true,
    /** The title and count above the rows. The Live TV preview panel draws its tab row instead (LT2). */
    showHeader: Boolean = true,
    /** Browse's tab row (the tv browse tabs plan), under the title and over the rows; it never scrolls. */
    tabRow: (@Composable () -> Unit)? = null,
    /** False: Hold OK / Menu on a row opens nothing (a child profile's, kids' Home plan Phase 2). */
    rowActions: Boolean = true,
    /**
     * An empty list shows this text alone — no Refresh button, nothing focusable — so focus
     * stays where it was (the preview panel's tab row, L-10). Null keeps the focusable Refresh.
     */
    emptyMessage: String? = null,
    /** Shows the Undo of a removal made here; the screen or panel holding the list draws it. */
    undoBar: UndoBarState,
    /**
     * Edit mode of the Recent / Favourites list (browse only): OK on a row removes it at once, a
     * ✕ on the focused row in place of the ⋮ (the tv recents favorites plan → A).
     */
    editMode: Boolean = false,
) {
    val listState = rememberLazyListState()

    val cardStyle = streamCardStyle()
    val isRecentList = selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID
    val isFavoritesList =
        selectedCategoryId == CategoryViewModel.FAVORITES_CATEGORY_ID || selectedCategoryId == CategoryViewModel.FAVORITE_CATEGORIES_ID
    val isWatchable = contentType == ContentType.MOVIES || contentType == ContentType.TV_SHOWS
    val canRemoveFromRecent = isRecentList && categoryViewModel.supportsRemoveFromRecent
    // The section's Wanted list (wanted titles plan, Phase 5): a row opens its source copy or its
    // TMDB page; its menu and edit mode remove it from the list.
    val isWantedList = selectedCategoryId == CategoryViewModel.WANTED_CATEGORY_ID
    val openWanted = LocalOpenWanted.current
    val rowStatus by categoryViewModel.rowStatus.collectAsStateWithLifecycle()
    val goneLabel = stringResource(R.string.favorite_gone_from_source)

    // Separator rows from the provider ("####### ETHIOPIA VIP #######", TV UI audit #24) are headings,
    // not channels: non-focusable section headers that Up/Down pass over, never played.
    // Rows are keyed by source and id (sourceKey): Recent and Favourites mix the profile's sources, and
    // the same id on two of them is two rows (multi-source plan, Phase 4).
    val markerIds =
        remember(streams) {
            streams?.filter { it.isSeparatorRow }?.mapTo(HashSet()) { it.sourceKey }.orEmpty()
        }
    // Each source's name while the list mixes several: a badge on its rows.
    val sourceNames by categoryViewModel.sourceNames.collectAsStateWithLifecycle()
    val categoryNames by categoryViewModel.categoryNames.collectAsStateWithLifecycle()

    // Channels whose source keeps an archive get a catch-up badge. Asked per list, so the Live TV
    // panel's Recent and Favourites tabs, which the browse list doesn't cover, get it too.
    val catchupDays by produceState(emptyMap<String, Int>(), streams) {
        value = streams?.let { categoryViewModel.catchupDays(it) }.orEmpty()
    }
    // One clock for the list, read only in the rows: their time left and bar move each minute.
    val nowEpochSec = rememberNowEpochSecondsState()

    // A removal (the tv recents favorites plan, A) happens at once, with an Undo bar instead of a
    // confirmation. When the row leaves the list, focus goes to the row that took its place once the
    // new list shows (rowFocusAfterChange below); the Undo brings the row back, with focus on it.
    val currentStreams by rememberUpdatedState(streams)
    var rowFocusAfterChange by remember { mutableStateOf<RowFocusAfterChange?>(null) }
    val rowKeys: (ImmutableMediaList?) -> List<String> = { list ->
        list?.mapNotNull { it.sourceKey.takeUnless(markerIds::contains) }.orEmpty()
    }
    val showUndo: (MediaItem, () -> Unit, Boolean) -> Unit = { item, undo, rowLeaves ->
        if (rowLeaves) rowFocusAfterChange = RowFocusAfterChange(streams, item.sourceKey, rowKeys(streams))
        undoBar.show(parseDisplayTitle(item.name).title.ifBlank { item.name }) {
            undo()
            if (rowLeaves) rowFocusAfterChange = RowFocusAfterChange(currentStreams, item.sourceKey, rowKeys(currentStreams))
        }
    }
    val removeFromRecent: (MediaItem) -> Unit = { item ->
        showUndo(item, categoryViewModel.removeFromRecent(item.id, contentType, item.seriesId, item.providerId), true)
    }
    val removeFavorite: (MediaItem) -> Unit = { item ->
        showUndo(item, categoryViewModel.removeFavorite(item, contentType), isFavoritesList)
    }
    val removeWanted: (MediaItem) -> Unit = { item ->
        categoryViewModel.wantedCardOf(item)?.let { showUndo(item, categoryViewModel.removeWanted(it), true) }
    }
    var wantedMenuItem by remember { mutableStateOf<MediaItem?>(null) }
    // A favourite its source no longer lists, opened (wanted titles plan → Favourites gone from
    // their source): with another copy, a menu moves it there; without, a message says so.
    var goneMenu by remember { mutableStateOf<Pair<MediaItem, GoneFavorite>?>(null) }
    goneMenu?.let { (item, gone) ->
        TvActionMenu(
            title = stringResource(R.string.favorite_gone_message, parseDisplayTitle(item.name).title.ifBlank { item.name }),
            actions =
                listOf(
                    MenuAction(icon = CinemaIcons.SwapHoriz, label = stringResource(R.string.favorite_move_to_copy), onClick = {
                        categoryViewModel.moveToCopy(item, gone)
                    }),
                ),
            onDismiss = { goneMenu = null },
        )
    }
    val goneResources = LocalResources.current
    wantedMenuItem?.let { item ->
        TvActionMenu(
            // The row's own title: the year is on the row's second line.
            title = parseDisplayTitle(item.name).titleWithoutYear.ifBlank { item.name },
            actions =
                listOf(
                    MenuAction(icon = CinemaIcons.Delete, label = stringResource(R.string.wanted_remove), removal = true, onClick = {
                        removeWanted(item)
                    }),
                ),
            onDismiss = { wantedMenuItem = null },
        )
    }

    // Row actions (UX overhaul plan Part II P3): long-press OK or the Menu key opens this menu for the
    // row. The target is built from the live sets, so the menu shows the row's current state.
    var actionsItem by remember { mutableStateOf<MediaItem?>(null) }
    // The favourite whose tag dialog is open (favourite tags plan, FT2).
    var tagsTarget by remember { mutableStateOf<FavoriteTagTarget?>(null) }
    tagsTarget?.let { target ->
        TvFavoriteTagsEditor(
            target = target,
            load = categoryViewModel::favoriteTagsDraft,
            onSave = { tags ->
                categoryViewModel.saveFavoriteTags(target, tags)
                tagsTarget = null
            },
            onDismiss = { tagsTarget = null },
        )
    }
    actionsItem?.let { item ->
        // On the Favourites list every row is one; elsewhere (the Live TV panel's tabs, whose rows
        // the browse list's favoriteIds may not cover) the repository says.
        val isFavorite =
            isFavoritesList || item.sourceKey in favoriteIds || categoryViewModel.isFavorite(item.id, contentType, item.providerId)
        // A show row (the season show watched plan, Phase 3) offers "Mark show watched / unwatched" for all
        // its episodes instead of the one-item toggle (on Jellyfin each episode is marked on its server).
        // The menu opens once its wording is known.
        val showSeriesId = item.showSeriesId(contentType)
        // The row's own source decides, not the list's: a Jellyfin row keeps its history on its server.
        val canRemoveRow = canRemoveFromRecent && categoryViewModel.canRemoveFromRecent(item.providerId)
        val showMarkId = showSeriesId?.takeIf { categoryViewModel.supportsWatchedMark }
        val canMarkItem = isWatchable && showSeriesId == null && categoryViewModel.supportsWatchedMark
        var isShowWatched by remember(item) { mutableStateOf<Boolean?>(null) }
        var showStateKnown by remember(item) { mutableStateOf(showMarkId == null) }
        LaunchedEffect(item) {
            if (showMarkId != null) {
                isShowWatched = categoryViewModel.showWatchState(showMarkId, item.providerId)
                showStateKnown = true
            }
        }
        val context = LocalContext.current
        if (showStateKnown) {
            FavoriteContextMenuDialog(
                target =
                    FavoriteMenuTarget.Stream(
                        itemId = item.id,
                        itemName = item.name,
                        categoryId = item.categoryId,
                        contentType = contentType,
                        isFavorite = isFavorite,
                        isWatched = if (canMarkItem) item.sourceKey in watchedIds else null,
                        isInRecent = canRemoveRow,
                        seriesId = item.seriesId,
                        isShowWatched = isShowWatched,
                    ),
                onConfirm = {
                    if (isFavorite) {
                        removeFavorite(item)
                    } else {
                        categoryViewModel.toggleFavoriteStream(item.id, item.name, item.categoryId, contentType, item.providerId)
                    }
                },
                onDismiss = { actionsItem = null },
                onToggleWatched =
                    if (canMarkItem) ({ categoryViewModel.toggleWatchedStream(item.id, contentType, item.providerId) }) else null,
                onToggleShowWatched =
                    showMarkId?.let { seriesId ->
                        {
                            categoryViewModel.setShowWatched(seriesId, isShowWatched != true, item.providerId) { message ->
                                AppNotices.show(message)
                            }
                        }
                    },
                onRemoveFromRecent = if (canRemoveRow) ({ removeFromRecent(item) }) else null,
                onEditTags =
                    if (item.target !is BrowseTarget.CategoryRef && categoryViewModel.supportsFavoriteTags(item.providerId)) {
                        {
                            tagsTarget =
                                FavoriteTagTarget(
                                    item.providerId,
                                    item.id,
                                    contentType,
                                    parseDisplayTitle(item.name).titleWithoutYear.ifBlank { item.name },
                                )
                        }
                    } else {
                        null
                    },
            )
        }
    }

    // Scroll to and focus the opened or last played item, on first load and on return from
    // details/player. Without a pane, keyed on the list, so a list switch resets it: else a second visit
    // to a list with the same lastPlayedItemId counted as handled and focus stayed where the disposed
    // card left it. In a pane, not keyed: OK on a category keeps focus there, Right enters the list on
    // its remembered row (F-C-5), and the Live TV panel's tabs switch the list without taking focus off
    // the tab row (LT2).
    var lastFocusedItemId by remember(if (paneFocus == null) selectedCategoryKey else null) { mutableStateOf<String?>(null) }

    // Film/show row last opened from this list. Opening details plays nothing, so lastPlayedItemId
    // never points at it, and on Back CategoryList's "focus the selected category" effect won.
    // Saveable, so it survives the navigation round trip; keyed on the list. Live TV keeps following
    // lastPlayedItemId, which follows channel zapping in the player.
    var openedItemId by rememberSaveable(selectedCategoryKey) { mutableStateOf<String?>(null) }
    // A separator is never a focus target, even when played once. The last played item is an id: its
    // row's key is the first row with that id.
    val lastPlayedKey =
        remember(streams, lastPlayedItemId, lastPlayedSource) {
            streams?.firstOrNull { it.isLastPlayed(lastPlayedItemId, lastPlayedSource) }?.sourceKey
        }
    // Films and shows: the last played item as the list first had it this visit, so only an item played
    // since is a target; a first entry opens at the top, not mid-list. Live TV keeps following the
    // playing channel: Back from the preview hands focus to this list for it, and a list rebuilt on that
    // return took it for the entry value, so nothing had focus.
    val listReady = !streamsLoading && !streams.isNullOrEmpty()
    val entryLastPlayedKey by rememberSaveable(selectedCategoryKey, listReady) { mutableStateOf(if (listReady) lastPlayedKey else null) }
    val playedThisVisit =
        if (contentType == ContentType.LIVE_TV) lastPlayedKey else lastPlayedKey?.takeIf { listReady && it != entryLastPlayedKey }
    val focusTargetId = (openedItemId ?: playedThisVisit)?.takeUnless { it in markerIds }

    // The entrance animation plays once per item: D-pad scrolling recycles item compositions all the
    // time, so without this guard it replays on every focus move. Keyed on streams, so the set resets on
    // a category switch and stays small.
    val enteredStreamIds = remember(streams) { mutableSetOf<String>() }

    // Keyed on the target's position, not on `streams`: a guide source emits the list again and again
    // as programme info arrives. When the target cannot take focus (a list hidden behind the full-screen
    // player), every relaunch failed again and flooded the log.
    val focusTargetIndex = remember(streams, focusTargetId) { streams?.indexOfFirst { it.sourceKey == focusTargetId } ?: -1 }
    val pane = paneFocus ?: rememberPaneFocus()
    pane.bind(
        selectedKey = focusTargetId,
        // Entry lands on the first channel, never on a separator above it.
        firstKey = streams?.firstOrNull { it.sourceKey !in markerIds }?.sourceKey,
        listState = listState,
        indexOf = { key -> if (key in markerIds) -1 else streams?.indexOfFirst { it.sourceKey == key } ?: -1 },
    )
    // Entry focus (F-C-1): a pane's list takes focus once per composition when it first has rows,
    // even with no target — on the remembered row (a Back return), else the first.
    var entryPending by remember { mutableStateOf(paneFocus != null) }
    LaunchedEffect(selectedCategoryKey, streamsLoading, focusTargetId, focusTargetIndex, streams.isNullOrEmpty(), takeEntryFocus) {
        // Skip while loading: a spinner shows, so no Card exists for the FocusRequester, and a failed
        // attempt that still marked the target as handled left focus on the header's Refresh for good.
        if (streamsLoading || streams.isNullOrEmpty()) return@LaunchedEffect
        if (!takeEntryFocus) {
            // The other pane has focus on this open (LT6): count it as handled, so a later list
            // that has the target doesn't pull focus off the category the user is on.
            lastFocusedItemId = focusTargetId
            entryPending = false
            return@LaunchedEffect
        }
        if (focusTargetId != null && focusTargetId != lastFocusedItemId && focusTargetIndex != -1) {
            // The playing channel moved to the top of Recent (the live recent order plan): its row
            // is still composed above the view, and focusing it alone would not scroll it in.
            if (focusTargetIndex == 0) listState.scrollToItem(0)
            // Mark handled only on success, so a failed attempt tries again when the keys change.
            if (pane.focusKey(focusTargetId)) {
                lastFocusedItemId = focusTargetId
                entryPending = false
            }
        } else if (entryPending) {
            if (pane.focusEntry()) entryPending = false
        }
    }

    LaunchedEffect(streams, streamsLoading, rowFocusAfterChange) {
        val change = rowFocusAfterChange
        if (change == null || streamsLoading || streams === change.from) return@LaunchedEffect
        rowFocusAfterChange = null
        // Null: the list is empty now; its empty state (or the panel's tab row) takes focus.
        rowAfterChange(change.oldKeys, change.key, rowKeys(streams))?.let { pane.focusKey(it) }
    }

    Column(modifier = modifier) {
        if (showHeader) {
            StreamListHeader(
                itemCount = streams?.let { it.size - markerIds.size },
                selectedCategoryId = selectedCategoryId,
                selectedCategoryName = selectedCategoryName,
                contentType = contentType,
                categoryViewModel = categoryViewModel,
            )
        }
        tabRow?.invoke()
        if (editMode) {
            // What the mode does, under the list's title (plan → A, "Edit" mode).
            CinemaText(
                text = stringResource(if (isRecentList) R.string.edit_recent_hint else R.string.edit_favorites_hint),
                tone = TextTone.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = Spacing.sm),
            )
        }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .panel(PanelFill.RaisedFaint, PanelCorner.Chip)
                    .then(
                        // The screen header above stays outside the pane: Up from the first row
                        // reaches it. Right goes nowhere (R1).
                        if (paneFocus != null) Modifier.tvPane(paneFocus, exitLeft = categoriesPane) else Modifier,
                    )
                    // CH+/CH- and Page Up/Down: a screen of rows at a time (UX-D9).
                    .pageKeys(listState, pane) { index -> streams?.getOrNull(index)?.sourceKey?.takeUnless(markerIds::contains) },
        ) {
            when {
                streamsLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(Spacing.sm),
                    ) {
                        SkeletonList(
                            rowCount = 6,
                            rowHeight = TvDimensions.cardHeight,
                            thumbnailWidth = TvDimensions.posterWidth * thumbnailScale,
                            thumbnailHeight = TvDimensions.posterHeight * thumbnailScale,
                            verticalSpacing = LocalUiStyle.current.grid.spacing,
                        )
                    }
                }

                streams.isNullOrEmpty() && emptyMessage != null -> {
                    // Nothing focusable: focus stays on the panel's tab row (L-10).
                    TvEmptyState(
                        message = emptyMessage,
                        icon = sectionIcon(contentType),
                    )
                }

                streams.isNullOrEmpty() -> {
                    // The empty state's Refresh takes focus (on each category, keyed): when the last item goes (the only
                    // favourite removed), focus has nowhere else to land and falls to the window root, where the D-pad
                    // does nothing. An empty Recent or Favourites says what fills it, and its button goes to the
                    // categories: a refresh would find nothing more (household UX plan, K2).
                    val virtualList =
                        streams != null &&
                            categoriesPane != null &&
                            (isRecentList || selectedCategoryId == CategoryViewModel.FAVORITES_CATEGORY_ID)
                    key(selectedCategoryKey) {
                        if (virtualList) {
                            val scope = rememberCoroutineScope()
                            TvEmptyState(
                                message =
                                    stringResource(if (isRecentList) R.string.browse_recent_empty else R.string.browse_favorites_empty),
                                icon = sectionIcon(contentType),
                                actionLabel = stringResource(R.string.browse_open_categories),
                                onAction = { scope.launch { categoriesPane?.focusEntry() } },
                                takeFocus = takeEntryFocus,
                            )
                        } else {
                            TvEmptyState(
                                message = if (streams == null) selectCategoryText(contentType) else noItemsText(contentType),
                                icon = sectionIcon(contentType),
                                actionLabel = selectedCategoryId?.let { stringResource(R.string.common_refresh) },
                                onAction = selectedCategoryId?.let { categoryId -> { onRefreshStreams(categoryId) } },
                                takeFocus = takeEntryFocus,
                            )
                        }
                    }
                }

                else -> {
                    // See MinimalBringIntoView: the list opens with its first row whole, and a row
                    // focused below the fold scrolls in only as far as it must.
                    CompositionLocalProvider(LocalBringIntoViewSpec provides MinimalBringIntoView) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(LocalUiStyle.current.grid.spacing),
                        ) {
                            itemsIndexed(
                                items = streams,
                                key = { _, item -> item.sourceKey },
                                contentType = { _, item -> if (item.sourceKey in markerIds) "separator" else "stream" },
                            ) { index, item ->
                                if (item.sourceKey in markerIds) {
                                    SeparatorRow(name = item.name)
                                } else {
                                    StreamItem(
                                        item = item,
                                        // Only where the list mixes sources: an ordinary category is one source's.
                                        sourceName =
                                            sourceNames[item.providerId].takeIf {
                                                CategoryViewModel.mixesSources(
                                                    selectedCategoryId,
                                                )
                                            },
                                        categoryName = categoryNames[categoryKey(item.categoryId, item.providerId)],
                                        // The Live TV panel's tabs list rows the browse state doesn't hold: a
                                        // favourite there asks for its own gone state.
                                        status = rowStatus[item.sourceKey] ?: goneLabel.takeIf { categoryViewModel.goneOf(item) != null },
                                        isFavorite = item.sourceKey in favoriteIds,
                                        watchProgress = watchProgress[item.sourceKey] ?: 0f,
                                        isWatched = item.sourceKey in watchedIds,
                                        nowPlayingProgram = nowPlaying[item.sourceKey],
                                        nowEpochSec = nowEpochSec.value,
                                        catchupDays = catchupDays[item.sourceKey] ?: 0,
                                        isCurrent = item.isLastPlayed(lastPlayedItemId, lastPlayedSource),
                                        editMode = editMode,
                                        onClick = {
                                            val gone = if (editMode) null else categoryViewModel.goneOf(item)
                                            // The Charts list's TMDB-only rows (Trending, its switch on): no source has the title.
                                            val tmdbOnly = if (editMode) null else TmdbOnlyItem.titleOf(item, contentType)
                                            when {
                                                editMode && isWantedList -> {
                                                    removeWanted(item)
                                                }

                                                isWantedList -> {
                                                    categoryViewModel.wantedCardOf(item)?.let { card ->
                                                        lastFocusedItemId = item.sourceKey
                                                        openedItemId = item.sourceKey
                                                        categoryViewModel.openingWanted(card)
                                                        openWanted(card.route)
                                                    }
                                                }

                                                tmdbOnly != null -> {
                                                    lastFocusedItemId = item.sourceKey
                                                    openedItemId = item.sourceKey
                                                    openWanted(tmdbOnly.route())
                                                }

                                                editMode && isRecentList -> {
                                                    removeFromRecent(item)
                                                }

                                                gone != null -> {
                                                    if (gone.copy != null) {
                                                        goneMenu = item to gone
                                                    } else {
                                                        val name = parseDisplayTitle(item.name).title.ifBlank { item.name }
                                                        AppNotices.show(goneResources.getString(R.string.favorite_gone_message, name))
                                                    }
                                                }

                                                editMode -> {
                                                    removeFavorite(item)
                                                }

                                                else -> {
                                                    if (isWatchable) {
                                                        // Already focused: mark handled too, so the effect above
                                                        // doesn't scroll this row to the top as the screen leaves.
                                                        lastFocusedItemId = item.sourceKey
                                                        openedItemId = item.sourceKey
                                                    }
                                                    onStreamSelected(
                                                        item.id,
                                                        item.name,
                                                        item.categoryId,
                                                        item.browseTarget(contentType),
                                                        item.providerId,
                                                    )
                                                }
                                            }
                                        },
                                        onOpenActions = {
                                            when {
                                                // A TMDB-only row has no action: no source has the title.
                                                !rowActions || item.isTmdbOnly -> Unit

                                                isWantedList -> wantedMenuItem = item

                                                else -> actionsItem = item
                                            }
                                        },
                                        cardModifier = Modifier.paneItem(pane, item.sourceKey),
                                        thumbnailScale = thumbnailScale,
                                        cardStyle = cardStyle,
                                        modifier =
                                            // Remembered per item, so a recomposition of a visible item gets the same answer. Called bare, add()
                                            // returned false on the first recomposition and dropped staggeredEntrance in mid-animation.
                                            if (remember(item.sourceKey) { enteredStreamIds.add(item.sourceKey) }) {
                                                Modifier.staggeredEntrance(index)
                                            } else {
                                                Modifier
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The list's title and its count above a [StreamList]'s rows; the screen's Refresh is in its header. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamListHeader(
    /** Rows that are channels, films or shows (separators left out); null before a list is loaded. */
    itemCount: Int?,
    selectedCategoryId: String?,
    selectedCategoryName: String?,
    contentType: String,
    categoryViewModel: CategoryViewModel,
) {
    // One line, title then count, so this pane starts level with the categories pane beside it.
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        CinemaText(
            text = selectedCategoryName ?: stringResource(R.string.category_select_category),
            role = TextRole.Title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
        )
        if (itemCount != null) {
            // Recent Categories and Favourite Categories list categories, not channels or films.
            val countLabel =
                when (selectedCategoryId) {
                    CategoryViewModel.RECENTLY_VIEWED_CATEGORIES_ID, CategoryViewModel.FAVORITE_CATEGORIES_ID -> {
                        pluralStringResource(R.plurals.category_count_format, itemCount, itemCount)
                    }

                    else -> {
                        itemCountText(contentType, itemCount)
                    }
                }
            val countText =
                buildString {
                    append(countLabel)
                    if (LocalNerd.current && selectedCategoryId != null) {
                        categoryViewModel.getPayloadSize(selectedCategoryId)?.let {
                            append(" | $it")
                        }
                        categoryViewModel.getFetchTime(selectedCategoryId)?.let {
                            append(" in $it")
                        }
                    }
                }
            CinemaText(
                text = countText,
                tone = TextTone.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/**
 * A provider's separator row ("####### ETHIOPIA VIP #######") as what it is: a heading over the
 * channels that follow, text only, never focusable (TV UI audit #24).
 */
@Composable
private fun SeparatorRow(name: String) {
    CinemaText(
        text =
            name
                .trim()
                .trim('#')
                .trim()
                .ifEmpty { name.trim() },
        role = TextRole.Heading,
        tone = TextTone.Secondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier.padding(
                start =
                    Spacing.md + Spacing.sm,
                end = Spacing.md,
                top = Spacing.sm,
            ),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
// internal, not private: StreamItemTest (Robolectric) checks the row's one accessibility node.
@Composable
internal fun StreamItem(
    item: MediaItem,
    /**
     * The row's source, where the list mixes several (Recent, Favourites): a badge opening its
     * second line, before [categoryName] (films, shows, and a channel without a Now line) or the Now line.
     */
    sourceName: String? = null,
    categoryName: String? = null,
    /** A short state shown first on the second line: Available / Not available, Gone from source. */
    status: String? = null,
    isFavorite: Boolean = false,
    watchProgress: Float = 0f,
    isWatched: Boolean = false,
    nowPlayingProgram: EpgProgram? = null,
    /** The list's clock: the time left on the Now line and its bar. */
    nowEpochSec: Long,
    /** Days the channel's archive keeps (catch-up), 0 for none: a badge at the start of the second line. */
    catchupDays: Int = 0,
    /** The channel playing / the last played item: the P5 "current" bar and title colour. */
    isCurrent: Boolean = false,
    /** Edit mode: OK removes the row, and the focused row shows a ✕ instead of the ⋮. */
    editMode: Boolean = false,
    onClick: () -> Unit,
    /** Long-press OK or the Menu key: open the row's action menu (P3). */
    onOpenActions: () -> Unit,
    /** Applied to the card itself (the focusable), not the row. */
    cardModifier: Modifier = Modifier,
    thumbnailScale: Float = 1f,
    cardStyle: TvCardLook,
    modifier: Modifier = Modifier,
) {
    // Marquee only while focused: BounceMarqueeNode invalidates draw every frame while its text
    // overflows, and IPTV names often overflow, so every visible row ran two per-frame loops (title +
    // "Now:"). At rest both look the same: fraction 0 draws the clipped text a plain Text does.
    var isFocused by remember { mutableStateOf(false) }
    // A TMDB title no source has (the Charts list's Trending): marked, and no ⋮, as it has no action.
    val tmdbOnly = item.isTmdbOnly

    TvCard(
        onClick = onClick,
        onLongClick = onOpenActions,
        modifier =
            modifier
                .padding(horizontal = Spacing.md)
                .fillMaxWidth()
                .then(cardModifier)
                .onFocusChanged { isFocused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || event.key != Key.Menu) return@onKeyEvent false
                    onOpenActions()
                    true
                },
        look = cardStyle,
    ) {
        // Its code is left out when the category already opens with it. A Charts or Wishlist row
        // shows its TMDB title as it is, without the name's tags (MediaItem.listTitle).
        val parsedTitle =
            remember(item.name, item.listTitle, categoryName) {
                val parsed = parseDisplayTitle(item.name).withoutCodeOf(categoryName)
                item.listTitle?.let { ParsedTitle(it, badge = null, year = parsed.year) } ?: parsed
            }
        // The year goes to the line under it, with the length and rating.
        val displayTitle = rowDisplayTitle(parsedTitle, item.name, categoryName) ?: stringResource(R.string.content_untitled)
        // Films and shows: what the row already carries — year · length · rating (TV UI
        // audit #11). The rating is a plain number: a star here means favourite (X9).
        val metaLine =
            remember(item.metadata, parsedTitle.year, status) {
                listOfNotNull(
                    status,
                    (extractYear(item.metadata.year, item.metadata.releaseDate, null) ?: parsedTitle.year)?.toString(),
                    item.metadata.duration
                        ?.takeIf(::hasMeaningfulDuration)
                        ?.let(::formatDuration),
                    item.metadata.rating
                        ?.takeIf { it.isNotBlank() && it.trim().toDoubleOrNull() != 0.0 }
                        ?.let(::formatRating),
                ).joinToString(" · ")
            }
        val nowLine = nowPlayingProgram?.let { stringResource(R.string.epg_now_prefix, it.title) }
        // The time left shows beside the bar, not after the title: in the preview's narrow panel a long
        // title cut it off.
        val timeLeft = nowPlayingProgram?.takeIf { it.duration > 0L }?.let { liveTimeLeft(it, nowEpochSec) }
        // A category named by one tag ("en", "4k") shows as a badge, as a title's tags do.
        val categoryTag = remember(categoryName) { categoryNameAsTag(categoryName) }
        val categoryText = categoryName.takeIf { categoryTag == null }
        // Badges show for a Nerd only (SourceBadge).
        val sourceLine = sourceName?.takeIf { LocalNerd.current }
        val sourceLineText =
            when {
                sourceLine == null -> {
                    null
                }

                item.mediaType == MediaType.LIVE_CHANNEL -> {
                    listOfNotNull(
                        status,
                        nowLine ?: categoryText,
                    ).joinToString(" · ").ifEmpty { null }
                }

                // The year first, so a long category can't push it off the line.
                else -> {
                    listOfNotNull(metaLine.ifEmpty { null }, categoryText).joinToString(" · ").ifEmpty { null }
                }
            }
        // One accessibility node for the row's content, read as its parts were. With an accessibility
        // service on (a button-remapping app on a TV box), Compose diffs every semantics node on scroll, and a node per
        // text and badge was the biggest cost of a frame (the codebase robustness plan,
        // Phase 4 measurement).
        val description =
            listOfNotNull(
                "★".takeIf { isFavorite },
                stringResource(R.string.content_watched_badge).takeIf { isWatched },
                stringResource(R.string.wanted_not_available).takeIf { tmdbOnly },
                if (catchupDays > 0) pluralStringResource(R.plurals.catchup_badge_description, catchupDays, catchupDays) else null,
                displayTitle,
                sourceLine?.let { stringResource(R.string.source_badge_description, it) },
                titleBadgesDescription(parsedTitle),
                categoryTag,
                if (sourceLine != null) sourceLineText else metaLine.ifEmpty { null },
                nowLine.takeIf { sourceLine == null },
                timeLeft,
                when {
                    isFocused && editMode -> stringResource(R.string.edit_remove_row)
                    isFocused && !tmdbOnly -> stringResource(R.string.row_actions_hint)
                    else -> null
                },
            ).joinToString(", ")
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = description }
                    .currentIndicator(isCurrent)
                    .padding(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            // The resume bar sits on the thumbnail's bottom edge, inside its row (TV UI audit #11): under the
            // row it read as the next row's. A category row (Recent and Favourite Categories) has no artwork, so
            // no tile.
            val thumbnailShape = CinemaTheme.shapes.card
            if (item.target !is BrowseTarget.CategoryRef) {
                Box(
                    modifier =
                        Modifier
                            .size(
                                width = TvDimensions.posterWidth * thumbnailScale,
                                height = TvDimensions.posterHeight * thumbnailScale,
                            ).clip(thumbnailShape),
                ) {
                    // A channel's logo is drawn whole on a neutral tile; the shading under artwork
                    // would only dim it.
                    val isChannel = item.mediaType == MediaType.LIVE_CHANNEL
                    CinemaThumbnail(
                        url = item.thumbnailUrl,
                        // The clean title's first letter or digit, so a name that opens with a tag,
                        // a space or a symbol still gets its letter tile (TV UI audit #7).
                        fallbackLetter = displayTitle.firstOrNull { it.isLetterOrDigit() } ?: displayTitle.firstOrNull(),
                        contentType = if (isChannel) ThumbnailContentType.LIVE_TV else ThumbnailContentType.DEFAULT,
                        overlayGradient = !isChannel,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (watchProgress > 0f) {
                        CinemaProgressBar(
                            progress = { watchProgress },
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(TvDimensions.resumeBarHeight),
                        )
                    }
                    if (tmdbOnly) {
                        NotAvailableMark(
                            iconSize = TvDimensions.iconSmall,
                            modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.xxs),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isFavorite) {
                        CinemaText(text = "★", role = TextRole.Heading, tone = TextTone.Accent)
                    }

                    if (isWatched) {
                        TvIcon(
                            imageVector = CinemaIcons.CheckCircle,
                            contentDescription = stringResource(R.string.content_watched_badge),
                            tone = TextTone.Success,
                            modifier = Modifier.size(TvDimensions.iconSmall),
                        )
                    }

                    TvRowTitle(
                        // Provider data sometimes sends a blank name ("EN -  (US)"); see mobile's StreamCard.
                        text = displayTitle,
                        isCurrent = isCurrent,
                        isFocused = isFocused,
                        // Cut with an ellipsis at rest; the focused row scrolls its whole title.
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).then(if (isFocused) Modifier.bounceMarquee() else Modifier),
                    )
                    // New episodes of a followed show (the new episode alerts plan).
                    NewEpisodesBadge(item)
                    // The source (Nerd) ends the first line, in the same place on every row.
                    sourceLine?.let { SourceBadge(it, providerId = item.providerId) }
                }
                // The second line: the catch-up badge and the title's badges, then the category, year · length ·
                // rating or the Now line. The catch-up badge is not on the first line: in the preview pane's narrow
                // list it left the focused name only a few letters (TV walk C2).
                val lineText = if (sourceLine != null) sourceLineText else metaLine.ifEmpty { null } ?: nowLine
                if (sourceLine != null || lineText != null || parsedTitle.hasBadges || categoryTag != null || catchupDays > 0) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (catchupDays > 0) CatchupBadge(catchupDays, iconSize = TvDimensions.iconSmall)
                        TitleBadges(parsedTitle)
                        categoryTag?.let { LanguageBadge(it) }
                        lineText?.let { text ->
                            CinemaText(
                                text = text,
                                tone = if (text == nowLine) TextTone.Highlight else TextTone.Secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (isFocused && text == nowLine) Modifier.bounceMarquee() else Modifier,
                            )
                        }
                    }
                }
                // A film's year line keeps a Now line, if it has one, under it.
                nowLine?.takeIf { sourceLine == null && metaLine.isNotEmpty() }?.let { line ->
                    CinemaText(
                        text = line,
                        tone = TextTone.Highlight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (isFocused) Modifier.bounceMarquee() else Modifier,
                    )
                }
                // Under the Now line: how much of the programme has played, and the time left.
                nowPlayingProgram?.takeIf { it.duration > 0L }?.let { program ->
                    LiveProgrammeBar(
                        program = program,
                        nowEpochSec = nowEpochSec,
                        modifier = Modifier.padding(top = Spacing.xxs).fillMaxWidth(),
                        barModifier = Modifier.height(TvDimensions.resumeBarHeight),
                    )
                }
            }

            // The action menu hint: a glyph on the focused row only, not a focus stop (plan Decisions 1).
            when {
                isFocused && editMode -> RowRemoveHint()
                isFocused && !tmdbOnly -> RowActionsHint()
            }
        }
    }
}

/** The "⋮" at the end of a focused content row (StreamList and CategoryList): long-press OK or Menu opens its actions. */
@Composable
internal fun RowActionsHint() {
    TvIcon(
        imageVector = CinemaIcons.MoreVert,
        contentDescription = stringResource(R.string.row_actions_hint),
        tone = TextTone.Secondary,
        modifier = Modifier.size(TvDimensions.iconSmall),
    )
}

/** The ✕ at the end of a focused row in edit mode: OK removes it. A glyph, not a focus stop. */
@Composable
private fun RowRemoveHint() {
    TvIcon(
        imageVector = CinemaIcons.Close,
        contentDescription = stringResource(R.string.edit_remove_row),
        tone = TextTone.Danger,
        modifier = Modifier.size(TvDimensions.iconSmall),
    )
}

/** A TMDB title no source has (`TmdbOnlyItem`): opens its TMDB page and has no row action. */
private val MediaItem.isTmdbOnly: Boolean
    get() = id.startsWith(TmdbOnlyItem.PREFIX)
