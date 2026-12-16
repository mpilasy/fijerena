package org.njarasoa.fijerena.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.navigation.Screen
import org.njarasoa.fijerena.core.navigation.isAdminOnly
import org.njarasoa.fijerena.core.navigation.isPinGuarded
import org.njarasoa.fijerena.core.navigation.navigateOnce
import org.njarasoa.fijerena.core.navigation.navigateToSearch
import org.njarasoa.fijerena.core.navigation.opensHomeAfterSave
import org.njarasoa.fijerena.core.navigation.startsOnAddSource
import org.njarasoa.fijerena.core.network.AccountManager
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.Result
import org.njarasoa.fijerena.core.network.XtreamRepository
import org.njarasoa.fijerena.core.network.profile.ProfileRepository
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.ProvidersDbGuard
import org.njarasoa.fijerena.core.network.sports.GameReminderAlerts
import org.njarasoa.fijerena.core.network.sports.ReminderTune
import org.njarasoa.fijerena.core.network.wanted.TmdbOnlyItem
import org.njarasoa.fijerena.core.player.diagnostics.SafeMode
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.CatchupWindow
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.sourceOr
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.catchup.catchupRoute
import org.njarasoa.fijerena.core.ui.catchup.goBackRoute
import org.njarasoa.fijerena.core.ui.catchup.guideChannelRoute
import org.njarasoa.fijerena.core.ui.components.AppLoadingScreen
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.PinSession
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberPinPromptState
import org.njarasoa.fijerena.core.ui.history.MergedLists
import org.njarasoa.fijerena.core.ui.home.BrowseSource
import org.njarasoa.fijerena.core.ui.home.ProfileSections
import org.njarasoa.fijerena.core.ui.sports.league
import org.njarasoa.fijerena.core.ui.sports.team
import org.njarasoa.fijerena.core.ui.sports.teamsSearch
import org.njarasoa.fijerena.core.ui.sync.PlayHandover
import org.njarasoa.fijerena.core.ui.sync.SyncRemovedNotice
import org.njarasoa.fijerena.core.ui.theme.CinemaAnimation
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SearchViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModelFactory
import org.njarasoa.fijerena.core.ui.wanted.LocalOpenWanted
import org.njarasoa.fijerena.core.ui.wanted.route
import org.njarasoa.fijerena.core.ui.wanted.toTmdbTitle
import org.njarasoa.fijerena.feature.category.TvCategoryGridScreen
import org.njarasoa.fijerena.feature.contentselection.ContentTypeSelectionScreen
import org.njarasoa.fijerena.feature.epg.TvEpgGuideScreen
import org.njarasoa.fijerena.feature.epg.TvEpgManagementScreen
import org.njarasoa.fijerena.feature.epgbrowser.TvEpgBrowserScreen
import org.njarasoa.fijerena.feature.episode.EpisodeSelectionScreen
import org.njarasoa.fijerena.feature.movie.MovieDetailsScreen
import org.njarasoa.fijerena.feature.person.PersonScreen
import org.njarasoa.fijerena.feature.player.TvPlayerScreen
import org.njarasoa.fijerena.feature.profile.ProfilePickerScreen
import org.njarasoa.fijerena.feature.provider.TvAddProviderScreen
import org.njarasoa.fijerena.feature.provider.TvProviderSelectionScreen
import org.njarasoa.fijerena.feature.provider.components.RefusedLoginHost
import org.njarasoa.fijerena.feature.safemode.NewerDataScreen
import org.njarasoa.fijerena.feature.safemode.SafeModeScreen
import org.njarasoa.fijerena.feature.search.SearchScreen
import org.njarasoa.fijerena.feature.sendtotv.TvSendToTvHost
import org.njarasoa.fijerena.feature.settings.SettingsScreen
import org.njarasoa.fijerena.feature.sports.SportsLeagueScreen
import org.njarasoa.fijerena.feature.sports.SportsSectionScreen
import org.njarasoa.fijerena.feature.sports.SportsTeamScreen
import org.njarasoa.fijerena.feature.sports.TvRemindersScreen
import org.njarasoa.fijerena.feature.wanted.TmdbTitleScreen
import org.njarasoa.fijerena.ui.components.KeyInputOverlay
import org.njarasoa.fijerena.ui.components.LocalTvClock
import org.njarasoa.fijerena.ui.components.LocalTvNotice
import org.njarasoa.fijerena.ui.components.TvClockOverlay
import org.njarasoa.fijerena.ui.components.TvClockState
import org.njarasoa.fijerena.ui.components.TvGameReminderBanner
import org.njarasoa.fijerena.ui.components.TvNoticeHost
import org.njarasoa.fijerena.ui.components.TvNoticeState
import org.njarasoa.fijerena.ui.components.TvPanel
import org.njarasoa.fijerena.ui.components.TvPinDialog
import org.njarasoa.fijerena.ui.components.input.NavReturnFocus
import org.njarasoa.fijerena.ui.components.rail.HideTvNavRail
import org.njarasoa.fijerena.ui.components.rail.LocalTvNavRail
import org.njarasoa.fijerena.ui.components.rail.RailItem
import org.njarasoa.fijerena.ui.components.rail.TvNavRailState
import org.njarasoa.fijerena.ui.components.rememberReminderBannerState
import org.njarasoa.fijerena.ui.components.rememberSendBannerState
import org.njarasoa.fijerena.ui.components.reminderBannerKeys
import org.njarasoa.fijerena.ui.components.sendBannerKeys

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvNavHost(
    navController: NavHostController = rememberNavController(),
    onUiScaleChanged: (Float?) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // Which screen a dead D-pad happened on, for Diagnostics (DeadKeyDetector), and the screen of
    // each new crash log entry (the device diagnostics sync plan).
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.collect { entry ->
            val screen =
                entry.destination.route
                    ?.substringAfterLast('.')
                    ?.substringBefore('/')
                    ?.substringBefore('?') ?: "?"
            org.njarasoa.fijerena.ui.DeadKeyDetector.screen = screen
            org.njarasoa.fijerena.core.player.diagnostics.CrashLog.screen = screen
        }
    }

    // Profile, source and live-sync switches start over from Home: every section's saved place may
    // hold the previous one's repository, so it goes too.

    fun clearSectionStacks() = TvSection.entries.forEach { navController.clearBackStack(it.route) }

    // Live sync deleted a source of the profile in use on another device: every screen may hold
    // its repository, so start over from home — what the profile picker does.
    fun startOverFromHome() {
        // Before the graph exists (very first frames) there is nothing to rebuild.
        if (navController.currentBackStackEntry == null) return
        clearSectionStacks()
        navController.navigate(Screen.ContentTypeSelection) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }
    // The profile in use was deleted on another device: whatever was on screen or playing goes,
    // and the profile picker asks who is watching.
    LaunchedEffect(Unit) {
        org.njarasoa.fijerena.core.ui.di.AppContainer
            .getInstance(context)
            .externalSwitches
            .collect {
                if (navController.currentBackStackEntry == null) return@collect
                clearSectionStacks()
                navController.navigate(Screen.ProfilePicker) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            }
    }
    // A deleted source waits for the player to close: what plays keeps playing.
    var sourceDeleted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        org.njarasoa.fijerena.core.ui.di.AppContainer
            .getInstance(context)
            .sourceDeletions
            .collect { sourceDeleted = true }
    }
    val playing =
        navController
            .currentBackStackEntryAsState()
            .value
            ?.destination
            ?.hasRoute<Screen.Player>() == true
    LaunchedEffect(sourceDeleted, playing) {
        if (sourceDeleted && !playing) {
            sourceDeleted = false
            startOverFromHome()
        }
    }
    val accountManager = remember { AccountManager(context.applicationContext) }
    val appSettings = remember { AppSettings(context.applicationContext) }
    // The profile in use is an Admin: only then does it add sources (Home's Add Source, the gate below).
    val admin by remember { appSettings.observeAdmin().map { it.second } }
        .collectAsStateWithLifecycle(initialValue = appSettings.isAdmin)
    // The clock over every screen, for every profile, when this device's Show Clock is on.
    val clock = remember { TvClockState().also { it.background = appSettings.clockBackground } }
    val showClock by remember { appSettings.observeShowClock() }.collectAsStateWithLifecycle(initialValue = appSettings.showClock)
    val clockBackground by remember { appSettings.observeClockBackground() }
        .collectAsStateWithLifecycle(initialValue = appSettings.clockBackground)
    LaunchedEffect(showClock) { clock.off = !showClock }
    LaunchedEffect(clockBackground) { clock.background = clockBackground }
    // The message that TvNoticeHost shows now: the screens' key hints hide under it.
    val notice = remember { TvNoticeState() }
    val coroutineScope = rememberCoroutineScope()

    var hasProvider by remember { mutableStateOf<Boolean?>(null) }
    var initializationComplete by remember { mutableStateOf(false) }
    // "Who's watching?" on every launch once a second profile exists — the TV is shared, so the
    // last person's profile is a poor guess (the live sync plan → User profiles).
    var pickProfileAtLaunch by remember { mutableStateOf(false) }
    // No source at all and an Admin in use: Add Source over Settings at start (E1).
    var addSourceAtStart by remember { mutableStateOf(false) }
    // The app started with no source and has since gone home with its first one (startOverAfterFirstSource).
    var firstSourceHandled by rememberSaveable { mutableStateOf(false) }
    var hasAutoSkippedSingleContentType by rememberSaveable { mutableStateOf(false) }

    // The navigation rail (the tv nav rail plan): drawn over the NavHost, given to
    // every screen as LocalTvNavRail.
    val rail = remember { TvNavRailState() }
    // A fresh Live TV opens its preview on this channel (see openSection), on its source: read once
    // by the section's first composition. Lost with the process, which only means browse instead.
    var liveTvOpenOn by remember { mutableStateOf<MediaItem?>(null) }

    // Live TV opened fresh is the browse screen with the preview as a layer over it, open on the last
    // channel (LT7), so Back from the preview lands on a real browse screen. A restored Live TV ignores
    // it: coming back never starts video on its own. No last channel, no preview: an empty pane would
    // give a first-run user no way to the categories.
    fun openSection(section: TvSection) {
        if (section == TvSection.LIVE_TV) {
            coroutineScope.launch {
                // The newest of the profile's sources' last channels (multi-source plan, Phase 5).
                liveTvOpenOn = MergedLists.forSections(context, live = true)?.lastWatchedChannel()
                navController.showSection(section)
            }
        } else {
            navController.showSection(section)
        }
    }

    // The rail's picks (TvRailNavigation.kt).
    fun selectRailItem(item: RailItem) = navController.selectRailItem(item, rail.current, ::openSection)

    // A Browse entry (O1): an M3U, SMB or local source's own sections, on it alone — pushed over where
    // you are, as Search is, so Back returns there. With several sections, picked in a dialog.
    var browseChoice by remember { mutableStateOf<Pair<BrowseSource, List<String>>?>(null) }

    fun openBrowseSection(
        source: BrowseSource,
        contentType: String,
    ) {
        navController.popSettingsTree()
        navController.navigateOnce(
            Screen.CategoryList(contentType = contentType, showPreviewPane = false, providerId = source.providerId),
        )
    }

    fun browseSource(source: BrowseSource) {
        coroutineScope.launch {
            when (val opening = ProfileSections.opening(context, source.providerId)) {
                // As Home's sign-in prompt: plain navigate, the rail is leaving focus.
                // The sign-in is the source's form, an Admin's only (PR-12): anyone else asks an admin.
                ProfileSections.Opening.SignIn -> {
                    if (admin) {
                        navController.navigate(Screen.AddProvider(editId = source.providerId)) { launchSingleTop = true }
                    } else {
                        AppNotices.show(resources.getString(R.string.browse_sign_in_ask_admin))
                    }
                }

                is ProfileSections.Opening.Sections -> {
                    when (opening.contentTypes.size) {
                        0 -> Unit
                        1 -> openBrowseSection(source, opening.contentTypes.first())
                        else -> browseChoice = source to opening.contentTypes
                    }
                }
            }
        }
    }

    // Start from the cached provider flag at once, then check it against Room.
    suspend fun initializeStartup() {
        val providerRepo = ProviderRepository(context.applicationContext)
        val cachedHasProvider = appSettings.hasProviderCache

        if (cachedHasProvider) {
            val providerCount = providerRepo.getProviderCount()
            hasProvider = providerCount > 0
            appSettings.hasProviderCache = providerCount > 0
        } else {
            // No cached provider: check the DB, and move legacy AccountManager credentials to Room if needed.
            if (providerRepo.getProviderCount() == 0) {
                val legacyCreds = accountManager.exportForMigration()
                if (legacyCreds != null) {
                    val (url, username, password) = legacyCreds
                    val name = appSettings.providerName
                    providerRepo.addProvider(name, url, username, password)
                }
            }

            val providerCount = providerRepo.getProviderCount()
            hasProvider = providerCount > 0
            appSettings.hasProviderCache = providerCount > 0
        }
        if (hasProvider != true) {
            // A new install's first profile becomes Admin in the background startup work, maybe
            // after this point: the start needs it now (the call does nothing when there is one).
            ProfileRepository(context.applicationContext).ensureAnAdmin()
            addSourceAtStart = startsOnAddSource(hasSource = false, admin = appSettings.isAdmin)
        }
        pickProfileAtLaunch = ProfileRepository(context.applicationContext).count() > 1
        initializationComplete = true
    }

    LaunchedEffect(Unit) {
        // A providers.db from a newer build can't be opened: same skip, its own screen.
        if (SafeMode.isActive || ProvidersDbGuard.isBlocked) {
            // Crash-loop safe mode: skip initializeStartup()'s provider lookups, migration and orphan sweep,
            // as any of them may be the crash. The safe-mode screen is the start destination.
            initializationComplete = true
        } else {
            initializeStartup()
        }
    }

    val startDestination =
        remember(initializationComplete, hasProvider) {
            if (!initializationComplete) {
                null
            } else if (ProvidersDbGuard.isBlocked) {
                Screen.NewerData
            } else if (SafeMode.isActive) {
                Screen.SafeMode
            } else if (hasProvider == true && pickProfileAtLaunch) {
                Screen.ProfilePicker
            } else if (hasProvider == true) {
                Screen.ContentTypeSelection
            } else if (addSourceAtStart) {
                // Add Source opens over it (the effect after the NavHost).
                Screen.Settings
            } else {
                // Not Admin: Home says to ask a grown-up for a source.
                Screen.ContentTypeSelection
            }
        }

    // The first source saved: Home, from the root (E1). No screen may keep a repository from before
    // it: clearAllCaches(), then start over like a profile switch (every screen below holds a
    // repository clearAllCaches() just closed). See the rock solid stability resilience plan → F-18.
    fun startOverAfterFirstSource() {
        firstSourceHandled = true
        coroutineScope.launch {
            org.njarasoa.fijerena.core.ui.di.AppContainer
                .getInstance(context)
                .clearAllCaches()
            clearSectionStacks()
            navController.navigateOnce(Screen.ContentTypeSelection) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // The first source came from another device (live sync, a restore) with that household's
    // profiles, which replace this install's own: "Who's watching?" when there is more than one, as at
    // a launch, else Home. Home on the old profile showed no rail (the profile had no sources).
    fun startOverAfterArrivedSource() {
        firstSourceHandled = true
        coroutineScope.launch {
            if (ProfileRepository(context.applicationContext).count() <= 1) {
                startOverAfterFirstSource()
                return@launch
            }
            org.njarasoa.fijerena.core.ui.di.AppContainer
                .getInstance(context)
                .clearAllCaches()
            clearSectionStacks()
            navController.navigateOnce(Screen.ProfilePicker) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // No session restore here: each Xtream source of the profile restores its own when it is first
    // used (AppContainer.getMediaRepository / getStoredDataRepository), as there is no source in use.

    // A category list — a section's browse, or one pushed from Search, a guide or a title — with
    // the routes its rows and header open.
    @Composable
    fun CategoryGrid(
        contentType: String,
        initialCategoryId: String? = null,
        initialStreamId: String? = null,
        showPreviewPane: Boolean = true,
        closeSavedLivePreview: Boolean = false,
        openOnRecent: Boolean = false,
        // The source the list was opened on (0: a section's, every catalogue source merged).
        providerId: Long = 0L,
        // initialStreamId's source when it isn't the list's (0 = the list's).
        initialStreamSource: Long = 0L,
    ) {
        val lastMinutesTitle = stringResource(R.string.catchup_last_30_minutes)
        TvCategoryGridScreen(
            contentType = contentType,
            initialCategoryId = initialCategoryId,
            initialStreamId = initialStreamId,
            initialStreamSource = initialStreamSource,
            showPreviewPane = showPreviewPane,
            closeSavedLivePreview = closeSavedLivePreview,
            openOnRecent = openOnRecent,
            providerId = providerId,
            onStreamSelected = { itemId, streamName, categoryId, target, rowSource ->
                // A merged Recent / Favourites row opens on its own source (multi-source plan, Phase 4).
                val source = rowSource.takeIf { it != 0L } ?: providerId
                when (target) {
                    // Continue Watching: the card stands for the show, so open episode selection with the
                    // last-watched episode's panel already open.
                    is BrowseTarget.Series -> {
                        navController.navigateOnce(
                            Screen.EpisodeSelection(
                                seriesId = target.seriesId.raw,
                                seriesName = streamName,
                                categoryId = categoryId,
                                initialEpisodeId = target.resumeEpisodeId?.raw,
                                providerId = source,
                            ),
                        )
                    }

                    // The card stands for one episode: play it, also when it cannot name its show.
                    is BrowseTarget.Episode -> {
                        navController.navigateOnce(
                            Screen.Player(
                                streamId = target.episodeId.raw,
                                streamName = streamName,
                                categoryId = categoryId,
                                contentType = ContentType.TV_SHOWS,
                                episodeId = target.episodeId.raw,
                                episodeExtension = target.extension,
                                seriesId = target.seriesId?.raw,
                                seriesName = target.seriesName,
                                providerId = source,
                            ),
                        )
                    }

                    is BrowseTarget.Movie -> {
                        navController.navigateOnce(
                            Screen.MovieDetails(
                                movieId = target.movieId,
                                movieName = streamName,
                                categoryId = categoryId,
                                providerId = source,
                            ),
                        )
                    }

                    // Live TV: the preview pane, not full screen. Browse opens its preview as a layer itself
                    // (TvCategoryGridScreen, LT7); this is only the channel panel's fallback for a row it cannot
                    // resolve.
                    is BrowseTarget.Channel -> {
                        navController.navigateOnce(
                            Screen.CategoryList(
                                contentType = contentType,
                                initialCategoryId = categoryId,
                                initialStreamId = target.streamId,
                                providerId = source,
                            ),
                        )
                    }

                    // Browsed into by the list screen itself, unless it is another source's
                    // category (Recent Categories across sources): that source's list, on it.
                    is BrowseTarget.CategoryRef -> {
                        navController.navigateOnce(
                            Screen.CategoryList(
                                contentType = contentType,
                                initialCategoryId = target.categoryId,
                                showPreviewPane = false,
                                providerId = source,
                            ),
                        )
                    }
                }
            },
            onEpgClick = { categoryId, categoryName, focusChannelId, source ->
                // The TV Guide for a category (the header button), or for the playing
                // channel's list from the player's Guide button, on that channel's row — on the
                // category's (or channel's) own source; 0: the list's.
                navController.navigateOnce(
                    Screen.EpgGuide(
                        categoryId = categoryId,
                        categoryName = categoryName,
                        focusChannelId = focusChannelId,
                        providerId = source.takeIf { it != 0L } ?: providerId,
                    ),
                )
            },
            // Start over (catch-up): the programme on air from its start, full screen, on the
            // channel's own source. Back returns to the Live TV preview.
            onStartOver = { program, channel ->
                navController.navigateOnce(catchupRoute(program, channel, channel.providerId.takeIf { it != 0L } ?: providerId))
            },
            // Go back 30 minutes (catch-up): the channel's archive from 30 minutes ago, full screen,
            // for a channel whose guide has no programme on air. Back returns to the Live TV preview.
            onGoBack = { channel ->
                val route =
                    goBackRoute(
                        channel,
                        channel.providerId.takeIf { it != 0L } ?: providerId,
                        lastMinutesTitle,
                    )
                navController.navigateOnce(route)
            },
            onBack = {
                // A single pop lands on what pushed this entry: Home under a section's browse, or the search/EPG
                // screen under a preview it opened. Live TV browse's preview layer closes to browse before this
                // (LT7).
                navController.popBackStack()
            },
            onHome = { navController.popBackStack(Screen.ContentTypeSelection, inclusive = false) },
        )
    }

    // A section's start: its browse, with the preview a layer over Live TV's (showPreviewPane
    // false). Back here goes to the rail instead of Home (the Google TV pattern); Back in the rail
    // goes Home, keeping the section's place. The preview layer's own Back comes first while it is
    // open (its BackHandler is registered later), as do the screen's dialogs.
    @Composable
    fun SectionBrowse(
        section: TvSection,
        entry: NavBackStackEntry,
    ) {
        val openOn = remember { liveTvOpenOn.takeIf { section == TvSection.LIVE_TV }?.also { liveTvOpenOn = null } }
        val closeSavedPreview = remember { entry.savedStateHandle.remove<Boolean>(CLOSE_SAVED_LIVE_PREVIEW) == true }
        val openOnRecent = remember { entry.savedStateHandle.remove<Boolean>(OPEN_ON_RECENT) == true }
        BackHandler(enabled = rail.visible) {
            if (rail.expanded || !rail.focusRail()) {
                navController.openHomeOnFirstCard()
                navController.popBackStack(Screen.ContentTypeSelection, inclusive = false, saveState = true)
            }
        }
        CategoryGrid(
            contentType = section.contentType,
            initialStreamId = openOn?.id,
            initialStreamSource = openOn?.providerId ?: 0L,
            showPreviewPane = false,
            closeSavedLivePreview = closeSavedPreview,
            openOnRecent = openOnRecent,
        )
    }

    TvPanel(modifier = Modifier.fillMaxSize()) {
        if (initializationComplete && startDestination != null) {
            CompositionLocalProvider(
                LocalTvNavRail provides rail,
                LocalTvClock provides clock,
                LocalTvNotice provides notice,
                LocalOpenWanted provides { navController.navigateOnce(it) },
            ) {
                val reminderBanner = rememberReminderBannerState()
                val sendBanner = rememberSendBannerState()
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .reminderBannerKeys(reminderBanner)
                            .sendBannerKeys(sendBanner),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        // Declared, not inherited: navigation-compose's default is a 700 ms fade with both screens composed
                        // and drawn, a heavy cost on a TV box (Live TV pushes two entries back to back). A fade, not
                        // mobile's slide: on a D-pad UI a slide reads as drift.
                        enterTransition = { fadeIn(animationSpec = tween(CinemaAnimation.navTransitionMs)) },
                        exitTransition = { fadeOut(animationSpec = tween(CinemaAnimation.navTransitionMs)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(CinemaAnimation.navTransitionMs)) },
                        popExitTransition = { fadeOut(animationSpec = tween(CinemaAnimation.navTransitionMs)) },
                    ) {
                        composable<Screen.ContentTypeSelection> { homeEntry ->
                            // Back must not leave the app from the root screen.
                            BackHandler {}
                            val openOnFirstCard = remember { homeEntry.savedStateHandle.remove<Boolean>(OPEN_HOME_ON_FIRST_CARD) == true }
                            // A tile opens its section where it was left — the rail's place for it too.
                            val navigateToContentType: (org.njarasoa.fijerena.core.navigation.ContentType) -> Unit = { contentType ->
                                TvSection.of(contentType.name)?.let(::openSection)
                            }
                            ContentTypeSelectionScreen(
                                openOnFirstCard = openOnFirstCard,
                                onWantedSelected = { navController.navigateOnce(it) },
                                onGameChannelSelected = { navController.navigateOnce(it) },
                                onCapabilitiesResolved = { mergedTypes ->
                                    // Skip Home when the profile has one section, but only on the first resolve per NavHost, so Back
                                    // to this screen later lands on a real Home.
                                    if (!hasAutoSkippedSingleContentType) {
                                        hasAutoSkippedSingleContentType = true
                                        if (mergedTypes.size == 1) {
                                            org.njarasoa.fijerena.core.navigation.ContentType
                                                .fromString(mergedTypes.first())
                                                ?.let(navigateToContentType)
                                        }
                                    }
                                },
                                onBrowse = ::browseSource,
                                onAddSource = if (admin) ({ navController.navigateOnce(Screen.AddProvider()) }) else null,
                                onEpgBrowser = {
                                    navController.navigateOnce(Screen.EpgBrowser())
                                },
                                // A Live row channel opens its preview, zapping through the list the card
                                // came from (TV home overhaul plan, Phase 4); Back pops back to Home.
                                onLiveChannelSelected = { streamId, listId, source ->
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.LIVE_TV,
                                            initialCategoryId = listId,
                                            initialStreamId = streamId,
                                            providerId = source,
                                        ),
                                    )
                                },
                                // Same routes as the lists' onStreamSelected (item.id is the movie or series id).
                                // A chart's TMDB-only card (no source has it) opens its TMDB page.
                                onFavoriteSelected = { item, favoriteType ->
                                    val tmdbOnly = TmdbOnlyItem.titleOf(item, favoriteType)
                                    if (tmdbOnly != null) {
                                        navController.navigateOnce(tmdbOnly.route())
                                    } else if (favoriteType == ContentType.TV_SHOWS) {
                                        navController.navigateOnce(
                                            Screen.EpisodeSelection(
                                                seriesId = item.id,
                                                seriesName = item.name,
                                                categoryId = item.categoryId,
                                                providerId = item.providerId,
                                            ),
                                        )
                                    } else {
                                        navController.navigateOnce(
                                            Screen.MovieDetails(
                                                movieId = item.id,
                                                movieName = item.name,
                                                categoryId = item.categoryId,
                                                providerId = item.providerId,
                                            ),
                                        )
                                    }
                                },
                                // A New Episodes card: the show page on the season of its first new episode.
                                onNewEpisodesSelected = { show ->
                                    navController.navigateOnce(
                                        Screen.EpisodeSelection(
                                            seriesId = show.item.id,
                                            seriesName = show.item.name,
                                            categoryId = show.item.categoryId,
                                            providerId = show.item.providerId,
                                            initialSeason = show.season,
                                        ),
                                    )
                                },
                                onContinueWatchingSelected = { item ->
                                    // Same dispatch as CategoryList's Recent row (below): a shelf card is another resumable entry.
                                    when (val target = item.target) {
                                        is BrowseTarget.Series -> {
                                            navController.navigateOnce(
                                                Screen.EpisodeSelection(
                                                    seriesId = target.seriesId.raw,
                                                    seriesName = item.name,
                                                    categoryId = item.categoryId,
                                                    initialEpisodeId = target.resumeEpisodeId?.raw,
                                                    providerId = item.providerId,
                                                ),
                                            )
                                        }

                                        is BrowseTarget.Episode -> {
                                            navController.navigateOnce(
                                                Screen.Player(
                                                    streamId = target.episodeId.raw,
                                                    streamName = item.name,
                                                    categoryId = item.categoryId,
                                                    contentType = ContentType.TV_SHOWS,
                                                    episodeId = target.episodeId.raw,
                                                    episodeExtension = target.extension,
                                                    seriesId = target.seriesId?.raw,
                                                    seriesName = target.seriesName,
                                                    providerId = item.providerId,
                                                ),
                                            )
                                        }

                                        is BrowseTarget.Movie -> {
                                            navController.navigateOnce(
                                                Screen.MovieDetails(
                                                    movieId = target.movieId,
                                                    movieName = item.name,
                                                    categoryId = item.categoryId,
                                                    providerId = item.providerId,
                                                ),
                                            )
                                        }

                                        is BrowseTarget.Channel, is BrowseTarget.CategoryRef -> {
                                            Unit
                                        }
                                    }
                                },
                            )
                        }

                        composable<Screen.SyncSettings> {
                            org.njarasoa.fijerena.feature.settings.SyncSettingsScreen(
                                onDeviceLogs = { id, name -> navController.navigateOnce(Screen.DeviceLogs(id, name)) },
                            )
                        }
                        composable<Screen.DeviceLogs> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.DeviceLogs>()
                            org.njarasoa.fijerena.feature.settings
                                .DeviceLogsScreen(route.deviceId, route.deviceName)
                        }

                        composable<Screen.NewerData> {
                            HideTvNavRail()
                            NewerDataScreen()
                        }
                        composable<Screen.SafeMode> {
                            HideTvNavRail()
                            SafeModeScreen(onShowDiagnostics = { navController.navigateOnce(Screen.Diagnostics) })
                        }
                        composable<Screen.Diagnostics> {
                            org.njarasoa.fijerena.feature.settings
                                .DiagnosticsScreen()
                        }
                        composable<Screen.DeviceInfo> {
                            org.njarasoa.fijerena.feature.settings
                                .DeviceInfoScreen()
                        }

                        composable<Screen.About> {
                            org.njarasoa.fijerena.feature.settings.AboutScreen(
                                onTerms = { navController.navigateOnce(Screen.Terms) },
                                onLicenses = { navController.navigateOnce(Screen.Licenses) },
                            )
                        }

                        composable<Screen.Licenses> {
                            org.njarasoa.fijerena.feature.settings.LicensesScreen(
                                onOpen = { id -> navController.navigateOnce(Screen.LicenseDetail(id)) },
                            )
                        }

                        composable<Screen.Terms> {
                            org.njarasoa.fijerena.feature.settings
                                .TermsScreen()
                        }

                        composable<Screen.LicenseDetail> { backStackEntry ->
                            org.njarasoa.fijerena.feature.settings.LicenseDetailScreen(
                                entryId = backStackEntry.toRoute<Screen.LicenseDetail>().entryId,
                            )
                        }

                        composable<Screen.EpgBrowser> { backStackEntry ->
                            val browserScreen = backStackEntry.toRoute<Screen.EpgBrowser>()
                            TvEpgBrowserScreen(
                                categoryId = browserScreen.categoryId,
                                categoryName = browserScreen.categoryName,
                                providerId = browserScreen.providerId,
                                onBack = { navController.navigateUp() },
                                onGuideSources = {
                                    navController.navigateOnce(Screen.EpgManagement())
                                },
                                onReminders = { navController.navigateOnce(Screen.Reminders) },
                                // Its TV Guide opens on Recent (D7); Back from the grid returns here.
                                onTvGuide = { categoryId, categoryName, providerId ->
                                    navController.navigateOnce(
                                        Screen.EpgGuide(categoryId = categoryId, categoryName = categoryName, providerId = providerId),
                                    )
                                },
                                onNavigateToPlayer = { matched ->
                                    // The preview pane, not full screen (see LiveTvSplitLayout). A pushed CategoryList entry, so Back
                                    // from the preview pops back here.
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.LIVE_TV,
                                            initialCategoryId = matched.categoryId,
                                            initialStreamId = matched.streamId.toString(),
                                            providerId = matched.providerId,
                                        ),
                                    )
                                },
                            )
                        }

                        composable<Screen.CategoryList> { backStackEntry ->
                            val categoryListScreen = backStackEntry.toRoute<Screen.CategoryList>()
                            CategoryGrid(
                                contentType = categoryListScreen.contentType,
                                initialCategoryId = categoryListScreen.initialCategoryId,
                                initialStreamId = categoryListScreen.initialStreamId,
                                showPreviewPane = categoryListScreen.showPreviewPane,
                                providerId = categoryListScreen.providerId,
                            )
                        }

                        // The sections' roots: their browse screen, saved with the section's stack.
                        composable<Screen.LiveTvTab> { backStackEntry ->
                            SectionBrowse(TvSection.LIVE_TV, backStackEntry)
                        }
                        composable<Screen.MoviesTab> { backStackEntry ->
                            SectionBrowse(TvSection.MOVIES, backStackEntry)
                        }
                        composable<Screen.TvShowsTab> { backStackEntry ->
                            SectionBrowse(TvSection.TV_SHOWS, backStackEntry)
                        }
                        // The Sports section (the sports teams plan): Back as on a section's start, to
                        // the rail, then Home. A game's channel opens as a guide result.
                        composable<Screen.SportsTab> {
                            BackHandler(enabled = rail.visible) {
                                if (rail.expanded || !rail.focusRail()) {
                                    navController.openHomeOnFirstCard()
                                    navController.popBackStack(Screen.ContentTypeSelection, inclusive = false, saveState = true)
                                }
                            }
                            SportsSectionScreen(
                                onTeamSelected = { navController.navigateOnce(it) },
                                onLeagueSelected = { navController.navigateOnce(it) },
                                onFindTeams = {
                                    navController.navigateToSearch(teamsSearch())
                                },
                                onPlay = { navController.navigateOnce(it) },
                                onReminders = { navController.navigateOnce(Screen.Reminders) },
                            )
                        }
                        // The Reminders page (the Reminders page plan): a channel opens as a guide result.
                        composable<Screen.Reminders> {
                            TvRemindersScreen(
                                onPlay = { navController.navigateOnce(it) },
                                onBack = { navController.navigateUp() },
                            )
                        }

                        composable<Screen.TmdbTitle> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.TmdbTitle>()
                            TmdbTitleScreen(
                                title = remember(route) { route.toTmdbTitle() },
                                // A source has it: its page takes this one's place. navigate, not
                                // navigateOnce: this can fire while the page is still opening.
                                onOpenCopy = { copy ->
                                    navController.navigate(copy.route(route.contentType)) { popUpTo<Screen.TmdbTitle> { inclusive = true } }
                                },
                                onBack = { navController.navigateUp() },
                                onPersonSelected = { id, name, crew -> navController.navigateOnce(Screen.Person(id, name, crew)) },
                                // As on a film or show page: a title no source has opens its TMDB page, else its source's page.
                                onRelatedTitleSelected = { related ->
                                    val tmdbOnly = TmdbOnlyItem.titleOf(related, route.contentType)
                                    when {
                                        tmdbOnly != null -> {
                                            navController.navigateOnce(tmdbOnly.route())
                                        }

                                        route.contentType == ContentType.MOVIES -> {
                                            navController.navigateOnce(
                                                Screen.MovieDetails(
                                                    movieId = related.id,
                                                    movieName = related.name,
                                                    categoryId = related.categoryId,
                                                    providerId = related.providerId,
                                                ),
                                            )
                                        }

                                        else -> {
                                            navController.navigateOnce(
                                                Screen.EpisodeSelection(
                                                    seriesId = related.id,
                                                    seriesName = related.name,
                                                    categoryId = related.categoryId,
                                                    providerId = related.providerId,
                                                ),
                                            )
                                        }
                                    }
                                },
                            )
                        }

                        composable<Screen.Person> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.Person>()
                            PersonScreen(
                                tmdbId = route.tmdbId,
                                name = route.name,
                                crew = route.crew,
                                // As Home's chart cards: a TMDB-only card opens its TMDB page, else the title's source page.
                                onTitleSelected = { item, contentType ->
                                    val tmdbOnly = TmdbOnlyItem.titleOf(item, contentType)
                                    when {
                                        tmdbOnly != null -> {
                                            navController.navigateOnce(tmdbOnly.route())
                                        }

                                        contentType == ContentType.TV_SHOWS -> {
                                            navController.navigateOnce(
                                                Screen.EpisodeSelection(
                                                    seriesId = item.id,
                                                    seriesName = item.name,
                                                    categoryId = item.categoryId,
                                                    providerId = item.providerId,
                                                ),
                                            )
                                        }

                                        else -> {
                                            navController.navigateOnce(
                                                Screen.MovieDetails(
                                                    movieId = item.id,
                                                    movieName = item.name,
                                                    categoryId = item.categoryId,
                                                    providerId = item.providerId,
                                                ),
                                            )
                                        }
                                    }
                                },
                                // A show card of a role: the show on the person's episode or season.
                                onShowSelected = { show, target ->
                                    navController.navigateOnce(
                                        Screen.EpisodeSelection(
                                            seriesId = show.id,
                                            seriesName = show.name,
                                            categoryId = show.categoryId,
                                            initialEpisodeId = target.episodeId,
                                            providerId = show.providerId,
                                            initialSeason = target.season,
                                        ),
                                    )
                                },
                                onBack = { navController.navigateUp() },
                            )
                        }

                        // A team's and a league's page (the sports teams plan). A game's channel opens as a
                        // guide result: the preview on the channel; Back returns to the game sheet.
                        composable<Screen.SportsTeam> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.SportsTeam>()
                            val team = remember(route) { route.team() }
                            if (team == null) {
                                LaunchedEffect(Unit) { navController.navigateUp() }
                            } else {
                                SportsTeamScreen(
                                    team = team,
                                    onPlay = { navController.navigateOnce(it) },
                                    onBack = { navController.navigateUp() },
                                )
                            }
                        }

                        composable<Screen.SportsLeague> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.SportsLeague>()
                            val league = remember(route) { route.league() }
                            if (league == null) {
                                LaunchedEffect(Unit) { navController.navigateUp() }
                            } else {
                                SportsLeagueScreen(
                                    league = league,
                                    onTeamSelected = { navController.navigateOnce(it) },
                                    onPlay = { navController.navigateOnce(it) },
                                    onBack = { navController.navigateUp() },
                                )
                            }
                        }

                        composable<Screen.Search> { backStackEntry ->

                            val searchScreen = backStackEntry.toRoute<Screen.Search>()
                            SearchScreen(
                                contentType = searchScreen.contentType,
                                initialTypeFilter = searchScreen.initialTypeFilter,
                                initialTeamsTab = searchScreen.initialTeamsTab,
                                onTmdbTitleSelected = { navController.navigateOnce(it.route()) },
                                onPersonSelected = { id, name -> navController.navigateOnce(Screen.Person(id, name)) },
                                onTeamSelected = { navController.navigateOnce(it) },
                                onLeagueSelected = { navController.navigateOnce(it) },
                                onSearchEverything =
                                    { query: String ->
                                        navController.navigateToSearch(
                                            Screen.Search(SearchViewModel.CONTENT_TYPE_ALL, initialQuery = query),
                                        )
                                    }.takeIf { searchScreen.contentType != SearchViewModel.CONTENT_TYPE_ALL },
                                onStreamSelected = { itemId, streamName, categoryId, streamContentType, providerId ->
                                    when (streamContentType) {
                                        ContentType.TV_SHOWS -> {
                                            navController.navigateOnce(
                                                Screen.EpisodeSelection(
                                                    seriesId = itemId,
                                                    seriesName = streamName,
                                                    categoryId = categoryId,
                                                    providerId = providerId,
                                                ),
                                            )
                                        }

                                        ContentType.MOVIES -> {
                                            navController.navigateOnce(
                                                Screen.MovieDetails(
                                                    movieId = itemId,
                                                    movieName = streamName,
                                                    categoryId = categoryId,
                                                    providerId = providerId,
                                                ),
                                            )
                                        }

                                        else -> {
                                            // Live TV: the preview pane, not full screen. A pushed entry, so Back from the preview pops back
                                            // to these search results.
                                            navController.navigateOnce(
                                                Screen.CategoryList(
                                                    contentType = streamContentType,
                                                    initialCategoryId = categoryId,
                                                    initialStreamId = itemId,
                                                    providerId = providerId,
                                                ),
                                            )
                                        }
                                    }
                                },
                                onCategorySelected = { categoryId, contentType, providerId ->
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = contentType,
                                            initialCategoryId = categoryId,
                                            providerId = providerId,
                                        ),
                                    )
                                },
                                // As Search the guide: the preview pane on the airing's channel; Back
                                // pops back to the Guide tab.
                                onGuideResult = { matched ->
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.LIVE_TV,
                                            initialCategoryId = matched.categoryId,
                                            initialStreamId = matched.streamId.toString(),
                                            providerId = matched.providerId,
                                        ),
                                    )
                                },
                                onBack = { navController.navigateUp() },
                            )
                        }

                        composable<Screen.MovieDetails> { backStackEntry ->
                            val movieDetailsScreen = backStackEntry.toRoute<Screen.MovieDetails>()
                            MovieDetailsScreen(
                                movieId = movieDetailsScreen.movieId,
                                movieName = movieDetailsScreen.movieName,
                                categoryId = movieDetailsScreen.categoryId,
                                providerId = movieDetailsScreen.providerId,
                                onPlayMovie = { movieId, movieName, extension, startFromBeginning, playedCategoryId ->
                                    navController.navigateOnce(
                                        Screen.Player(
                                            streamId = movieId,
                                            streamName = movieName,
                                            categoryId = playedCategoryId,
                                            contentType = ContentType.MOVIES,
                                            episodeExtension = extension,
                                            startFromBeginning = startFromBeginning,
                                            providerId = movieDetailsScreen.providerId,
                                        ),
                                    )
                                },
                                onCategorySelected = { categoryId ->
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.MOVIES,
                                            initialCategoryId = categoryId,
                                            providerId = movieDetailsScreen.providerId,
                                        ),
                                    )
                                },
                                onBack = {
                                    navController.navigateUp()
                                },
                                onPersonSelected = { id, name, crew -> navController.navigateOnce(Screen.Person(id, name, crew)) },
                                onRelatedTitleSelected = { related ->
                                    // A TMDB title no source has opens its TMDB page (wishlist UX plan, Phase 4).
                                    val tmdbOnly = TmdbOnlyItem.titleOf(related, ContentType.MOVIES)
                                    if (tmdbOnly != null) {
                                        navController.navigateOnce(tmdbOnly.route())
                                    } else {
                                        navController.navigateOnce(
                                            Screen.MovieDetails(
                                                movieId = related.id,
                                                movieName = related.name,
                                                categoryId = related.categoryId,
                                                providerId = related.sourceOr(movieDetailsScreen.providerId),
                                            ),
                                        )
                                    }
                                },
                            )
                        }

                        composable<Screen.EpisodeSelection> { backStackEntry ->
                            val episodeSelectionScreen = backStackEntry.toRoute<Screen.EpisodeSelection>()
                            EpisodeSelectionScreen(
                                seriesId = episodeSelectionScreen.seriesId,
                                seriesName = episodeSelectionScreen.seriesName,
                                categoryId = episodeSelectionScreen.categoryId,
                                initialEpisodeId = episodeSelectionScreen.initialEpisodeId,
                                providerId = episodeSelectionScreen.providerId,
                                initialSeason = episodeSelectionScreen.initialSeason,
                                onEpisodeSelected = { episodeId, episodeTitle, extension, startFromBeginning, series ->
                                    navController.navigateOnce(
                                        Screen.Player(
                                            streamId = episodeId,
                                            streamName = episodeTitle,
                                            categoryId = series.categoryId,
                                            contentType = ContentType.TV_SHOWS,
                                            episodeId = episodeId,
                                            episodeExtension = extension,
                                            seriesId = series.seriesId,
                                            seriesName = series.seriesName,
                                            startFromBeginning = startFromBeginning,
                                            providerId = episodeSelectionScreen.providerId,
                                        ),
                                    )
                                },
                                onCategorySelected = { categoryId ->
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.TV_SHOWS,
                                            initialCategoryId = categoryId,
                                            providerId = episodeSelectionScreen.providerId,
                                        ),
                                    )
                                },
                                onBack = {
                                    navController.navigateUp()
                                },
                                onPersonSelected = { id, name, crew -> navController.navigateOnce(Screen.Person(id, name, crew)) },
                                onRelatedTitleSelected = { related ->
                                    // A TMDB title no source has opens its TMDB page (wishlist UX plan, Phase 4).
                                    val tmdbOnly = TmdbOnlyItem.titleOf(related, ContentType.TV_SHOWS)
                                    if (tmdbOnly != null) {
                                        navController.navigateOnce(tmdbOnly.route())
                                    } else {
                                        navController.navigateOnce(
                                            Screen.EpisodeSelection(
                                                seriesId = related.id,
                                                seriesName = related.name,
                                                categoryId = related.categoryId,
                                                providerId = related.sourceOr(episodeSelectionScreen.providerId),
                                            ),
                                        )
                                    }
                                },
                            )
                        }

                        composable<Screen.EpgGuide> { backStackEntry ->
                            val epgScreen = backStackEntry.toRoute<Screen.EpgGuide>()
                            TvEpgGuideScreen(
                                categoryId = epgScreen.categoryId,
                                categoryName = epgScreen.categoryName,
                                focusChannelId = epgScreen.focusChannelId,
                                providerId = epgScreen.providerId,
                                // Each row on its own source: a Recent or Favourites guide lists every source's.
                                onProgramSelected = { _, channel ->
                                    // The preview pane, not full screen. A pushed entry, so Back from the preview pops back to the guide.
                                    navController.navigateOnce(guideChannelRoute(channel, epgScreen.providerId))
                                },
                                // Catch-up: the programme from the channel's archive, full screen.
                                onWatchFromStart = { program, channel ->
                                    navController.navigateOnce(catchupRoute(program, channel, channel.sourceOr(epgScreen.providerId)))
                                },
                                onChannelSelected = { channel ->
                                    navController.navigateOnce(guideChannelRoute(channel, epgScreen.providerId))
                                },
                                // One search (G-9): "Search the guide", filtered to this guide's channels.
                                onSearch = {
                                    navController.navigateOnce(
                                        Screen.EpgBrowser(
                                            categoryId = epgScreen.categoryId,
                                            categoryName = epgScreen.categoryName,
                                            providerId = epgScreen.providerId,
                                        ),
                                    )
                                },
                                onBack = {
                                    navController.navigateUp()
                                },
                            )
                        }

                        composable<Screen.Player> { backStackEntry ->
                            HideTvNavRail()
                            val playerScreen = backStackEntry.toRoute<Screen.Player>()
                            TvPlayerScreen(
                                streamId = playerScreen.streamId,
                                streamName = playerScreen.streamName,
                                categoryId = playerScreen.categoryId,
                                contentType = playerScreen.contentType,
                                episodeId = playerScreen.episodeId,
                                episodeExtension = playerScreen.episodeExtension,
                                seriesId = playerScreen.seriesId,
                                seriesName = playerScreen.seriesName,
                                startFromBeginning = playerScreen.startFromBeginning,
                                catchup =
                                    playerScreen.catchupStartSec?.let {
                                        CatchupWindow(it, playerScreen.catchupDurationSec, playerScreen.catchupOffsetSec)
                                    },
                                programTitle = playerScreen.programTitle,
                                providerId = playerScreen.providerId,
                                startPositionMs = playerScreen.startPositionMs,
                                // Catch-up's Watch live: the channel's preview in place of the player,
                                // so Back returns where the catch-up was opened from.
                                onWatchLive = {
                                    navController.navigateOnce(
                                        Screen.CategoryList(
                                            contentType = ContentType.LIVE_TV,
                                            initialCategoryId = playerScreen.categoryId,
                                            initialStreamId = playerScreen.streamId,
                                            providerId = playerScreen.providerId,
                                        ),
                                    ) { popUpTo<Screen.Player> { inclusive = true } }
                                },
                                onBack = {
                                    navController.navigateUp()
                                },
                                onHome = { navController.popBackStack(Screen.ContentTypeSelection, inclusive = false) },
                            )
                        }

                        composable<Screen.AddProvider> { backStackEntry ->
                            HideTvNavRail()
                            val addProviderScreen = backStackEntry.toRoute<Screen.AddProvider>()
                            // Read before the save: the first source opens Home once saved (E1).
                            var homeAfterSave by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) {
                                homeAfterSave =
                                    opensHomeAfterSave(
                                        addProviderScreen.editId,
                                        ProviderRepository(context.applicationContext).getProviderCount(),
                                    )
                            }
                            TvAddProviderScreen(
                                editId = addProviderScreen.editId,
                                focusPassword = addProviderScreen.focusPassword,
                                onBack = {
                                    navController.navigateUp()
                                },
                                onSuccess = {
                                    appSettings.hasProviderCache = true
                                    if (homeAfterSave) startOverAfterFirstSource() else navController.navigateUp()
                                },
                                onGuideSources = { id ->
                                    navController.navigateOnce(Screen.EpgManagement(providerId = id))
                                },
                            )
                        }

                        composable<Screen.ProviderSelection> {
                            TvProviderSelectionScreen(
                                onAddProvider = {
                                    navController.navigateOnce(Screen.AddProvider())
                                },
                                onEditProvider = { id ->
                                    navController.navigateOnce(Screen.AddProvider(editId = id))
                                },
                                onManageEpg = { id ->
                                    navController.navigateOnce(Screen.EpgManagement(providerId = id))
                                },
                                onBack = {
                                    navController.navigateUp()
                                },
                            )
                        }

                        composable<Screen.EpgManagement> { backStackEntry ->
                            val epgScreen = backStackEntry.toRoute<Screen.EpgManagement>()
                            TvEpgManagementScreen(
                                providerId = epgScreen.providerId,
                                onBack = { navController.navigateUp() },
                            )
                        }

                        composable<Screen.ProfilePicker> {
                            HideTvNavRail()
                            // The launch picker is the first screen: Back there does not leave the app (household UX plan).
                            // From the rail, Back returns.
                            BackHandler(enabled = navController.previousBackStackEntry == null) {}
                            ProfilePickerScreen(
                                onProfileChosen = {
                                    // Every screen below may hold the previous profile's repository;
                                    // start over from home rather than returning to any of them.
                                    clearSectionStacks()
                                    navController.navigate(Screen.ContentTypeSelection) {
                                        popUpTo(navController.graph.id) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<Screen.Settings> {
                            // Back must not leave the app when Settings is the start destination (no provider).
                            BackHandler(enabled = navController.previousBackStackEntry == null) {}
                            SettingsScreen(
                                onBack = {
                                    navController.navigateUp()
                                },
                                onUiScaleChanged = onUiScaleChanged,
                                onManageProviders = {
                                    navController.navigateOnce(Screen.ProviderSelection)
                                },
                                onLiveSync = {
                                    navController.navigateOnce(Screen.SyncSettings)
                                },
                                onGuideSources = {
                                    navController.navigateOnce(Screen.EpgManagement())
                                },
                                onDiagnostics = {
                                    navController.navigateOnce(Screen.Diagnostics)
                                },
                                onDeviceInfo = {
                                    navController.navigateOnce(Screen.DeviceInfo)
                                },
                                onAbout = {
                                    navController.navigateOnce(Screen.About)
                                },
                                onProfileSwitched = {
                                    // As after the profile picker: every screen below may hold the previous
                                    // profile's repository, so start over from home.
                                    clearSectionStacks()
                                    navController.navigate(Screen.ContentTypeSelection) {
                                        popUpTo(navController.graph.id) { inclusive = true }
                                    }
                                },
                                // Settings opened with no source and has one on its return (a restore,
                                // live sync): Home, as after the first save.
                                onProviderChanged = ::startOverAfterFirstSource,
                            )
                        }
                    }
                    // E1: Add Source over Settings, once (a recreated Activity keeps its back stack).
                    var addSourceOpened by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        if (addSourceAtStart && !addSourceOpened) {
                            addSourceOpened = true
                            navController.navigate(Screen.AddProvider())
                        }
                    }
                    // Started with no source: the first one can arrive from any screen (live sync, a
                    // restore). Settings, the start screen, keeps Back from leaving the app and has no
                    // rail, so without this the app stayed in Settings with no way out. Add Source goes
                    // home by itself after its save, so not while it is open.
                    if (addSourceAtStart && !firstSourceHandled) {
                        val onAddSource =
                            navController
                                .currentBackStackEntryAsState()
                                .value
                                ?.destination
                                ?.hasRoute<Screen.AddProvider>() == true
                        LaunchedEffect(onAddSource) {
                            if (onAddSource) return@LaunchedEffect
                            ProviderRepository(context.applicationContext).getAllProviders().first { it.isNotEmpty() }
                            startOverAfterArrivedSource()
                        }
                    }
                    // Over the screen, under the rail's scrim.
                    TvClockOverlay(clock)
                    // After the NavHost, so it draws over the screen and its scrim covers it.
                    TvSectionRail(
                        rail = rail,
                        navController = navController,
                        onSelect = ::selectRailItem,
                        onBrowse = ::browseSource,
                    )
                    // Over everything: Show Key Input's keys (Admin → This Device).
                    KeyInputOverlay(appSettings)
                    browseChoice?.let { (source, contentTypes) ->
                        BrowseSectionsDialog(
                            source = source,
                            contentTypes = contentTypes,
                            onPick = { contentType ->
                                browseChoice = null
                                openBrowseSection(source, contentType)
                            },
                            onDismiss = { browseChoice = null },
                        )
                    }
                    // A source's server refused the saved password: Enter Password opens the source's form on it.
                    RefusedLoginHost(
                        admin = admin,
                        onSourceForm =
                            navController
                                .currentBackStackEntryAsState()
                                .value
                                ?.destination
                                ?.hasRoute<Screen.AddProvider>() == true,
                        onEnterPassword = { id ->
                            // The source's Browse choice, open under the pop-up, would stay over the form.
                            browseChoice = null
                            navController.navigate(Screen.AddProvider(editId = id, focusPassword = true)) { launchSingleTop = true }
                        },
                    )
                }
                // The app's plain messages (AppNotices), over the screens; never focused.
                TvNoticeHost()
                // A phone of the sync group sends something: ask first, then play it. Waits behind the reminder
                // banner and any dialog. See the send to TV plan.
                TvSendToTvHost(
                    state = sendBanner,
                    isBusy = { navController.currentDestination?.isBusyForSend() != false },
                    activeProfileId = { appSettings.activeProfileId },
                    reminderShowing = GameReminderAlerts.banner.collectAsStateWithLifecycle().value != null,
                    onPlay = { playable ->
                        // Save and stop what plays here first; the sent item takes over the player.
                        PlayHandover.handOver()
                        NavReturnFocus.leaveFromFocused()
                        val destination = navController.currentDestination
                        val switches = playable.profileId != appSettings.activeProfileId
                        val onPicker = destination?.hasRoute<Screen.ProfilePicker>() == true
                        if (switches) {
                            org.njarasoa.fijerena.core.ui.di.AppContainer
                                .getInstance(context)
                                .switchProfile(playable.profileId)
                        }
                        if (switches || onPicker) {
                            clearSectionStacks()
                            navController.navigate(Screen.ContentTypeSelection) {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                        val replacesPlayer = destination?.hasRoute<Screen.Player>() == true && !switches && !onPicker
                        navController.navigate(playable.route) {
                            if (replacesPlayer) popUpTo<Screen.Player> { inclusive = true }
                        }
                        // After the navigation: the new profile's language restarts the screens.
                        if (switches) {
                            org.njarasoa.fijerena.core.ui.utils.LocaleManager
                                .refresh(context)
                        }
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                // A game reminder while the app is on screen, over everything. It takes the remote's
                // keys until it closes, and focus stays where it is. Watch tunes as a tapped reminder
                // notification does (below); Manage reminders opens the Reminders page.
                TvGameReminderBanner(
                    state = reminderBanner,
                    onWatch = { alert -> alert.channel?.let { GameReminderAlerts.requestTune(ReminderTune(alert.profileId, it)) } },
                    onManage = {
                        val destination = navController.currentDestination
                        if (destination != null && canTuneFrom(destination)) navController.navigateOnce(Screen.Reminders)
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                // A tapped game reminder notification, or the banner's Watch: the preview pane on the
                // game's channel, as a guide result opens it. Waits for the profile picker; dropped
                // when the profile in use is not the reminder's.
                val pendingTune by GameReminderAlerts.tune.collectAsStateWithLifecycle()
                val tuneDestination = navController.currentBackStackEntryAsState().value?.destination
                LaunchedEffect(pendingTune, tuneDestination) {
                    if (pendingTune == null || tuneDestination == null || !canTuneFrom(tuneDestination)) return@LaunchedEffect
                    val tune = GameReminderAlerts.takeTune() ?: return@LaunchedEffect
                    if (tune.profileId != appSettings.activeProfileId) return@LaunchedEffect
                    navController.navigateOnce(
                        Screen.CategoryList(
                            contentType = ContentType.LIVE_TV,
                            initialCategoryId = tune.channel.categoryId,
                            initialStreamId = tune.channel.streamId.toString(),
                            providerId = tune.channel.providerId,
                        ),
                    )
                }
                // One-time notice when another device removed this one from its sync group.
                SyncRemovedNotice(canShow = tuneDestination != null && canTuneFrom(tuneDestination))
            }
        } else {
            // Provider lookup, credential migration and session restore run meanwhile.
            AppLoadingScreen()
        }
    }

    // The screens Settings opens ask the PIN of the profile in use, once per session (locked again
    // after a while in the background or a switch of profile); Settings asks it before opening them,
    // this is the backstop. Picking a profile and watching never ask. Cancel goes back to Settings.
    if (startDestination != null) {
        val gateProfiles: ProfilesViewModel = viewModel(factory = SettingsViewModelFactory(context))
        val inUse by gateProfiles.activeProfile.collectAsStateWithLifecycle()
        val entry = navController.currentBackStackEntryAsState().value
        val destination = entry?.destination
        // The household's shared setup (sources, guide sources, live sync, Parental controls) is
        // the Admin's only, whatever opened it: closed at once.
        val refused = !admin && entry.isAdminOnly()
        LaunchedEffect(entry, refused) { if (refused) navController.popBackStack() }
        // A child profile has no Settings: a restored back stack, a switch to a child or a stale
        // route closes it and goes Home. Safe mode's Diagnostics stays.
        val childInSettings =
            remember(entry, inUse?.id) {
                destination?.isSettingsTree() == true && !SafeMode.isActive && appSettings.isChildProfile(appSettings.activeProfileId)
            }
        LaunchedEffect(entry, childInSettings) {
            if (childInSettings) {
                startOverFromHome()
                org.njarasoa.fijerena.core.ui.utils.LocaleManager
                    .refresh(context)
            }
        }
        inUse?.let { profile ->
            LaunchedEffect(profile.id) { PinSession.onActiveProfile(profile.id) }
            if (!refused && !childInSettings && destination.isPinGuarded() && gateProfiles.needsPin(profile.id)) {
                // Nothing of Settings shows behind the prompt.
                Box(Modifier.fillMaxSize().panel(PanelFill.Ground))
                TvPinDialog(
                    state =
                        rememberPinPromptState(
                            gateProfiles.pins,
                            PinRequest.Check(profile.id, stringResource(R.string.pin_enter_for, profile.name)),
                        ) {},
                    onCancel = {
                        while (navController.currentDestination.isPinGuarded() && navController.popBackStack()) Unit
                    },
                )
            }
        }
    }
}

/** A sent item shows no banner over safe mode, the newer-data screen or a setup screen: the TV answers busy. */
private fun androidx.navigation.NavDestination.isBusyForSend(): Boolean =
    hasRoute<Screen.SafeMode>() || hasRoute<Screen.NewerData>() || hasRoute<Screen.AddProvider>()

/** A reminder's channel is not tuned over the profile picker, safe mode or the newer-data screen. */
private fun canTuneFrom(destination: androidx.navigation.NavDestination): Boolean =
    !destination.hasRoute<Screen.ProfilePicker>() && !destination.hasRoute<Screen.SafeMode>() && !destination.hasRoute<Screen.NewerData>()
