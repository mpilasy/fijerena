package org.njarasoa.fijerena.feature.category.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexState
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.ImmutableCategoryList
import org.njarasoa.fijerena.core.ui.components.ImmutableMediaList
import org.njarasoa.fijerena.core.ui.components.ImmutableNowPlaying
import org.njarasoa.fijerena.core.ui.components.ImmutableStringSet
import org.njarasoa.fijerena.core.ui.components.ImmutableWatchProgress
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaAnimation
import org.njarasoa.fijerena.core.ui.theme.CinemaError
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSurface
import org.njarasoa.fijerena.core.ui.theme.CinemaSurfaceVariant
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTextSecondary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.viewmodels.CategoryViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.partitionVirtual
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.KeyHint
import org.njarasoa.fijerena.ui.components.KeyLabel
import org.njarasoa.fijerena.ui.components.TvKeyHints
import org.njarasoa.fijerena.ui.components.TvScreenHeader
import org.njarasoa.fijerena.ui.components.TvUndoBar
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.TvIconAction
import org.njarasoa.fijerena.ui.components.input.NavReturnFocusEffect
import org.njarasoa.fijerena.ui.components.input.navReturnFocusTarget
import org.njarasoa.fijerena.ui.components.input.rememberNavReturnFocus
import org.njarasoa.fijerena.ui.components.input.rememberPaneFocus
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.components.rememberUndoBarState
import org.njarasoa.fijerena.ui.components.undoOnRemoteKeys
import org.njarasoa.fijerena.ui.theme.Spacing

@Composable
internal fun TwoColumnLayout(
    categoryViewModel: CategoryViewModel,
    categories: ImmutableCategoryList,
    selectedCategoryId: String?,
    /** The selection's [MediaCategory.key][org.njarasoa.fijerena.core.player.domain.MediaCategory.key]: id and source. */
    selectedCategoryKey: String?,
    streams: ImmutableMediaList?,
    streamsLoading: Boolean,
    categoriesRefreshing: Boolean,
    lastPlayedItemId: String?,
    // [lastPlayedItemId]'s source: the current marker never lights the same id on another source.
    lastPlayedSource: Long = 0L,
    nowPlaying: ImmutableNowPlaying,
    contentType: String,
    /** Live TV, Back from the preview: the channel it was playing (LT6). */
    returnedPlayingId: String? = null,
    favoriteIds: ImmutableStringSet = ImmutableStringSet(),
    favoriteCategoryIds: ImmutableStringSet = ImmutableStringSet(),
    watchProgress: ImmutableWatchProgress = ImmutableWatchProgress(),
    watchedIds: ImmutableStringSet = ImmutableStringSet(),
    supportsNativeEpg: Boolean,
    epgIndexState: EpgIndexState,
    /** A category picked: its id and source (0 for a virtual list). */
    onCategorySelected: (categoryId: String, source: Long) -> Unit,
    onStreamSelected: (streamId: String, streamName: String, categoryId: String, target: BrowseTarget, providerId: Long) -> Unit,
    onRefreshCategories: () -> Unit,
    onRefreshStreams: (String) -> Unit,
    onEpgClick: (categoryId: String, categoryName: String, source: Long) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appSettings = remember { AppSettings(context.applicationContext) }
    var providerName by remember { mutableStateOf("") }

    // The list's own source's name, from the database (shown while the list has only that source).
    LaunchedEffect(categoryViewModel.sourceId) {
        val repo =
            org.njarasoa.fijerena.core.network.provider
                .ProviderRepository(context.applicationContext)
        repo.getProviderById(categoryViewModel.sourceId)?.let { providerName = it.name }
    }

    // By key: the list holds every source's categories, the same id on two of them (Phase 6).
    val categoryMap =
        remember(categories) {
            categories.associateBy { it.key }
        }
    val selectedCategory = selectedCategoryKey?.let { categoryMap[it] }
    // Each source's name while the list mixes several: the selected category's is the header's.
    val sourceNames by categoryViewModel.sourceNames.collectAsStateWithLifecycle()
    // The source's own categories: Recent, Favourites and the like are modes, not categories.
    val categoryCount = remember(categories) { categories.count { !it.isVirtual } }

    // The tab row over the items (the tv browse tabs plan): the category last picked, then the
    // virtual lists. The picked category stays, and stays marked in its pane, while a virtual list
    // is open, so its tab goes back to it.
    var lastPickedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val pickedCategory = selectedCategory?.takeUnless { it.isVirtual } ?: lastPickedKey?.let { categoryMap[it] }
    SideEffect { lastPickedKey = pickedCategory?.key }
    val tabs = remember(categories, pickedCategory) { listOfNotNull(pickedCategory) + categories.partitionVirtual().first }
    // While a tab has focus, a list that opens under it does not take focus: focus selects the tabs.
    var tabsFocused by remember { mutableStateOf(false) }
    // The Favourites list's tag filter and its Manage Tags (favourite tags plan, FT3).
    val favoriteTags by categoryViewModel.favoriteTags.collectAsStateWithLifecycle()
    val selectedFavoriteTag by categoryViewModel.selectedFavoriteTag.collectAsStateWithLifecycle()
    val tagTabsEntry = remember { FocusRequester() }
    var managingTags by remember { mutableStateOf(false) }
    if (managingTags) {
        TvManageFavoriteTagsDialog(
            load = categoryViewModel::profileFavoriteTags,
            onRename = categoryViewModel::renameFavoriteTag,
            onDelete = categoryViewModel::deleteFavoriteTag,
            onDismiss = { managingTags = false },
        )
    }

    // Back from the TV Guide lands on the header button that opened it. Runs once the screen is
    // RESUMED, after CategoryList's and StreamList's own focus effects, so it has the last word. Rows
    // opened from the stream list are StreamList's job (openedItemId).
    val returnFocus = rememberNavReturnFocus()
    NavReturnFocusEffect(returnFocus)

    // The two columns are panes (Modifier.tvPane): Left/Right move between them and land on the
    // selected category / the remembered item; Up/Down stay in their column. Both remember their
    // row across the Back round trip.
    val categoriesPane = rememberPaneFocus()
    val itemsPane = rememberPaneFocus()

    // Back from the Live TV preview (LT6): the channel it was playing is the current channel here;
    // lastPlayedItemId moves only after the watch delay, so it still names the one that opened the
    // preview. When the list has that channel, the items pane lands on its row and remembers it; when
    // it does not (played from another list, or not in Recent yet), focus stays on the selected category.
    val currentItemId = returnedPlayingId ?: lastPlayedItemId
    val playingNotListed =
        remember(returnedPlayingId, streams, streamsLoading) {
            returnedPlayingId != null && !streamsLoading && streams != null && streams.none { it.id == returnedPlayingId }
        }

    // One Refresh for the screen (TV UI audit #5), in the header: the categories and the list on screen.
    val refreshing = categoriesRefreshing || streamsLoading
    var targetRotation by remember { mutableStateOf(0f) }
    // Keyed on the flag: the loop never returns, so a false value has to cancel it.
    LaunchedEffect(refreshing) {
        if (refreshing) {
            while (true) {
                targetRotation = (targetRotation + 360f) % 3600f
                kotlinx.coroutines.delay(CinemaAnimation.loadingDebounceMs)
            }
        }
    }
    val rotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = tween(durationMillis = CinemaAnimation.fadeInDurationMs, easing = LinearEasing),
        label = "refresh_rotation",
    )

    // A removal's Undo (the tv recents favorites plan → A): the bar at the
    // screen's foot, Menu undoes while it shows. Gone when another list is picked.
    val undoBar = rememberUndoBarState()
    LaunchedEffect(selectedCategoryKey) { undoBar.dismiss() }

    // Edit mode of the Recent / Favourites list (plan → A): the pencil in the header turns it on
    // and off; Back or another list ends it. Clear Recent, in Recent's, asks once.
    val canEdit =
        selectedCategoryId == CategoryViewModel.FAVORITES_CATEGORY_ID ||
            (selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID && categoryViewModel.supportsRemoveFromRecent)
    var editMode by remember(selectedCategoryId) { mutableStateOf(false) }
    var confirmClearRecent by remember { mutableStateOf(false) }
    // Clear Recent exists only in edit mode: ending the mode while it has focus (Back, from the header)
    // removes the focused button, so focus goes to the pencil then. Read at the Back press: the
    // button's focus callback has already said "not focused" by the time an effect could look.
    var clearRecentFocused by remember { mutableStateOf(false) }
    var refocusEditAction by remember { mutableStateOf(false) }
    val editActionFocus = remember { FocusRequester() }
    LaunchedEffect(editMode, refocusEditAction) {
        if (!editMode && refocusEditAction) {
            refocusEditAction = false
            editActionFocus.requestFocusWithRetry()
        }
    }
    if (confirmClearRecent) {
        ClearRecentDialog(
            onConfirm = {
                confirmClearRecent = false
                categoryViewModel.clearRecent()
            },
            onDismiss = { confirmClearRecent = false },
        )
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .undoOnRemoteKeys(undoBar)
                .onPreviewKeyEvent { event ->
                    // Back ends edit mode before anything else takes it — in onPreviewKeyEvent, as a
                    // BackHandler misses the first press while a row holds focus (NAVIGATION_GUIDE →
                    // "TV Back on Detail Screens"). Both edges are consumed; the release acts.
                    val isBack = editMode && event.key == Key.Back
                    if (isBack && event.type == KeyEventType.KeyUp) {
                        refocusEditAction = clearRecentFocused
                        editMode = false
                    }
                    isBack
                },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // TV UI audit X6: the section is the title, the source and its category count the subtitle, the
            // icon actions at the end. The source: the list's own with one source; the selected category's
            // while the list mixes several (Phase 6); none on a virtual list (Recent, Favourites). The count
            // stays.
            val headerSource =
                if (sourceNames.isEmpty()) providerName.ifEmpty { null } else selectedCategory?.let { sourceNames[it.providerId] }
            TvScreenHeader(
                title = sectionTitle(contentType),
                subtitle =
                    listOfNotNull(
                        headerSource,
                        pluralStringResource(R.plurals.category_count_format, categoryCount, categoryCount),
                    ).joinToString(" · "),
            ) {
                val hasEpgData =
                    supportsNativeEpg ||
                        epgIndexState is EpgIndexState.Indexed
                if (contentType == ContentType.LIVE_TV && selectedCategoryId != null && hasEpgData) {
                    if (selectedCategory != null) {
                        TvIconAction(
                            onClick = {
                                returnFocus.leaveFrom(RETURN_TV_GUIDE)
                                onEpgClick(selectedCategoryId, selectedCategory.name, selectedCategory.providerId)
                            },
                            icon = CinemaIcons.DateRange,
                            label = stringResource(R.string.common_tv_guide),
                            modifier = Modifier.navReturnFocusTarget(returnFocus, RETURN_TV_GUIDE),
                        )
                    }
                }
                if (editMode && selectedCategoryId == CategoryViewModel.RECENT_CATEGORY_ID) {
                    TvIconAction(
                        onClick = { confirmClearRecent = true },
                        icon = CinemaIcons.DeleteForever,
                        label = stringResource(R.string.recent_clear),
                        danger = true,
                        modifier = Modifier.onFocusChanged { clearRecentFocused = it.isFocused },
                    )
                }
                if (canEdit) {
                    TvIconAction(
                        onClick = { editMode = !editMode },
                        icon = CinemaIcons.Edit,
                        label = stringResource(if (editMode) R.string.edit_list_done else R.string.edit_list_action),
                        modifier = Modifier.focusRequester(editActionFocus),
                    )
                }
                TvIconAction(
                    onClick = {
                        // Never disabled while it runs (a focused button that disables drops focus):
                        // a press while refreshing is ignored instead.
                        if (!refreshing) {
                            onRefreshCategories()
                            selectedCategoryId?.let(onRefreshStreams)
                        }
                    },
                    icon = CinemaIcons.Refresh,
                    label = stringResource(R.string.common_refresh),
                    iconModifier = Modifier.rotate(rotation),
                )
            }

            // A source expiring within a week, or expired: not focusable, the focus order is unchanged.
            SourceExpiryBanner(modifier = Modifier.padding(bottom = Spacing.sm))

            if (contentType == ContentType.LIVE_TV) {
                val epgErrorMessage =
                    when (epgIndexState) {
                        is EpgIndexState.Failed -> stringResource(R.string.epg_indexing_failed)
                        is EpgIndexState.Indexing -> stringResource(R.string.epg_indexing_progress, epgIndexState.progressPercent)
                        else -> null
                    }
                if (epgErrorMessage != null) {
                    CinemaText(
                        text = epgErrorMessage,
                        tone = if (epgIndexState is EpgIndexState.Indexing) TextTone.Secondary else TextTone.Danger,
                        modifier = Modifier.padding(bottom = Spacing.sm),
                    )
                }
            }

            Row(
                // Leaves room for the Undo bar under it while the bar shows, instead of the bar
                // covering the list's bottom row.
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                CategoryList(
                    categories = categories,
                    selectedCategoryKey = pickedCategory?.key,
                    contentType = contentType,
                    categoryViewModel = categoryViewModel,
                    favoriteCategoryIds = favoriteCategoryIds,
                    onCategorySelected = onCategorySelected,
                    paneFocus = categoriesPane,
                    itemsPane = itemsPane,
                    // Entry focus (F-C-1): the selected category only while the item pane has nothing
                    // to land on; once the category's rows are there (or on Back, when they already
                    // are) StreamList lands on its entry row.
                    focusSelectedOnOpen = streams.isNullOrEmpty() || playingNotListed,
                    undoBar = undoBar,
                    modifier =
                        Modifier
                            .weight(0.3f)
                            .fillMaxHeight(),
                )

                StreamList(
                    streams = streams,
                    streamsLoading = streamsLoading,
                    selectedCategoryId = selectedCategoryId,
                    selectedCategoryKey = selectedCategoryKey,
                    selectedCategoryName = selectedCategory?.name,
                    lastPlayedItemId = currentItemId,
                    // A channel handed back by the preview names no source: by id within the list.
                    lastPlayedSource = if (returnedPlayingId != null) 0L else lastPlayedSource,
                    nowPlaying = nowPlaying,
                    contentType = contentType,
                    categoryViewModel = categoryViewModel,
                    favoriteIds = favoriteIds,
                    watchProgress = watchProgress,
                    watchedIds = watchedIds,
                    onStreamSelected = { streamId, streamName, categoryId, target, providerId ->
                        // A row of "Recent Categories"/"Favourite Categories" browses, it does not play, on its own source;
                        // one of a source this list does not hold opens on that source (its own route).
                        if (target is BrowseTarget.CategoryRef && !categoryViewModel.isOtherSource(providerId)) {
                            onCategorySelected(target.categoryId, providerId)
                        } else {
                            onStreamSelected(streamId, streamName, categoryId, target, providerId)
                        }
                    },
                    onRefreshStreams = onRefreshStreams,
                    paneFocus = itemsPane,
                    categoriesPane = categoriesPane,
                    takeEntryFocus = !playingNotListed && !tabsFocused,
                    undoBar = undoBar,
                    editMode = editMode,
                    tabRow =
                        if (tabs.isEmpty()) {
                            null
                        } else {
                            {
                                // The Favourites list's tags under the tabs (favourite tags plan, FT3).
                                val showTags = selectedCategoryId == CategoryViewModel.FAVORITES_CATEGORY_ID && favoriteTags.isNotEmpty()
                                Column(modifier = Modifier.fillMaxWidth().onFocusChanged { tabsFocused = it.hasFocus }) {
                                    BrowseTabs(
                                        tabs = tabs,
                                        selectedKey = selectedCategoryKey,
                                        onTabSelected = { onCategorySelected(it.id, it.providerId) },
                                        categoriesPane = categoriesPane,
                                        itemsPane = itemsPane,
                                        modifier = Modifier.fillMaxWidth(),
                                        below = if (showTags) tagTabsEntry else null,
                                    )
                                    if (showTags) {
                                        FavoriteTagTabs(
                                            tags = favoriteTags,
                                            selected = selectedFavoriteTag,
                                            onSelect = categoryViewModel::selectFavoriteTag,
                                            onManage = { managingTags = true },
                                            entry = tagTabsEntry,
                                            categoriesPane = categoriesPane,
                                            itemsPane = itemsPane,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        },
                    modifier =
                        Modifier
                            .weight(0.7f)
                            .fillMaxHeight(),
                )
            }
            TvUndoBar(undoBar)
            // The rows' keys. Not while there is no row, in edit mode (OK removes a row then) or
            // while the Undo bar takes Hold OK.
            TvKeyHints(
                hints =
                    listOf(
                        KeyHint(KeyLabel.OK, if (contentType == ContentType.LIVE_TV) R.string.key_hint_watch else R.string.key_hint_open),
                        KeyHint(KeyLabel.LEFT, R.string.search_tab_categories),
                        KeyHint(KeyLabel.HOLD_OK, R.string.key_hint_options),
                    ),
                visible = !streams.isNullOrEmpty() && !editMode && !undoBar.isShowing,
            )
        }
    }
}

/**
 * Clear Recent's one confirmation (the only confirmed removal, plan → A): focus opens on Cancel,
 * never on the destructive action (focus contract rule 7).
 */
@Composable
private fun ClearRecentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.recent_clear_confirm_title),
        text = {
            CinemaText(text = stringResource(R.string.recent_clear_confirm_message), tone = TextTone.Secondary)
        },
        danger = DialogAction(stringResource(R.string.recent_clear), onClick = onConfirm),
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
    )
}

// Keys for the header buttons that navigate away — see rememberNavReturnFocus.
private const val RETURN_TV_GUIDE = "tvGuide"
