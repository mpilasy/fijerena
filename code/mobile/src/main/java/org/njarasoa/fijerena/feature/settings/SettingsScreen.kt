package org.njarasoa.fijerena.feature.settings

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.BuildConfig
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.SettingsExportManager
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.sports.ReminderSchedule
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaSpinner
import org.njarasoa.fijerena.core.ui.components.CinemaSwitch
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.SettingsRowKind
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.liveSyncStatusLine
import org.njarasoa.fijerena.core.ui.components.nightAudioDescription
import org.njarasoa.fijerena.core.ui.components.rememberNightAudioOn
import org.njarasoa.fijerena.core.ui.components.rememberPinPromptState
import org.njarasoa.fijerena.core.ui.home.ChartRows
import org.njarasoa.fijerena.core.ui.settings.LocalSettingsRowTargets
import org.njarasoa.fijerena.core.ui.settings.SettingsApp
import org.njarasoa.fijerena.core.ui.settings.SettingsCondition
import org.njarasoa.fijerena.core.ui.settings.SettingsPage
import org.njarasoa.fijerena.core.ui.settings.SettingsRowTargets
import org.njarasoa.fijerena.core.ui.settings.SettingsSearchEntry
import org.njarasoa.fijerena.core.ui.settings.SettingsSearchGates
import org.njarasoa.fijerena.core.ui.settings.SettingsSearchPicker
import org.njarasoa.fijerena.core.ui.settings.searchSettings
import org.njarasoa.fijerena.core.ui.settings.settingsSearchEntries
import org.njarasoa.fijerena.core.ui.sports.reminderLeadLabel
import org.njarasoa.fijerena.core.ui.sync.SyncManager
import org.njarasoa.fijerena.core.ui.theme.AllPalettes
import org.njarasoa.fijerena.core.ui.theme.AllUiStyles
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.utils.AppNotices
import org.njarasoa.fijerena.core.ui.utils.NumberUtils
import org.njarasoa.fijerena.core.ui.utils.isSubtitleLanguage
import org.njarasoa.fijerena.core.ui.viewmodels.DangerZoneViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.EpgManagementViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsUiState
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModelFactory
import org.njarasoa.fijerena.core.ui.viewmodels.TmdbKeyViewModel
import org.njarasoa.fijerena.feature.settings.components.DangerZoneRows
import org.njarasoa.fijerena.feature.settings.components.DohSettingsRow
import org.njarasoa.fijerena.feature.settings.components.GuideMaintenanceRow
import org.njarasoa.fijerena.feature.settings.components.ImportConflictDialog
import org.njarasoa.fijerena.feature.settings.components.ImportOptionsDialog
import org.njarasoa.fijerena.feature.settings.components.ProfilesSettingsRows
import org.njarasoa.fijerena.feature.settings.components.SettingsCollapsibleHeader
import org.njarasoa.fijerena.feature.settings.components.SettingsListRow
import org.njarasoa.fijerena.feature.settings.components.SettingsPickerDialog
import org.njarasoa.fijerena.feature.settings.components.TmdbKeyDialog
import org.njarasoa.fijerena.feature.settings.components.TmdbKeySettingsRow
import org.njarasoa.fijerena.feature.settings.components.UserAgentSettingsRows
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.CinemaSearchField
import org.njarasoa.fijerena.ui.components.CinemaSwitchRow
import org.njarasoa.fijerena.ui.components.MobileEmptyState
import org.njarasoa.fijerena.ui.components.MobileScreenHeader
import org.njarasoa.fijerena.ui.components.PinDialog
import org.njarasoa.fijerena.ui.components.buttons.IconAction
import org.njarasoa.fijerena.ui.theme.MobileDimensions
import org.njarasoa.fijerena.ui.theme.Spacing

/**
 * Settings as one grouped preference list: Your Profile (the personal rows of the profile in use,
 * in place) and About, which everyone opens. For an Admin, the five Admin sections between them,
 * each opening its own page after the PIN (the Admin sections plan).
 */
@Composable
fun MobileSettingsScreen(
    // Null when Settings is a tab root (no back arrow).
    onBack: (() -> Unit)?,
    onManageProviders: () -> Unit = {},
    onDiagnostics: () -> Unit = {},
    onDeviceInfo: () -> Unit = {},
    onAbout: () -> Unit = {},
    onLiveSync: () -> Unit = {},
    onGuideSources: () -> Unit = {},
    /** Admin → Profiles: a profile's page with its Admin rows too. */
    onAdminProfile: (profileId: String) -> Unit = {},
    onParentalControls: () -> Unit = {},
    /** Parental Controls with Check a Source open, for a search result. */
    onParentalCheck: () -> Unit = onParentalControls,
    onProviderChanged: () -> Unit,
) {
    // The rows of Settings register here by title (SettingsListRow, CinemaSwitchRow), so a tap on
    // a search result can scroll to its row.
    val rowTargets = remember { SettingsRowTargets() }
    CompositionLocalProvider(LocalSettingsRowTargets provides rowTargets) {
        MobileSettingsContent(
            rowTargets = rowTargets,
            onBack = onBack,
            onManageProviders = onManageProviders,
            onDiagnostics = onDiagnostics,
            onDeviceInfo = onDeviceInfo,
            onAbout = onAbout,
            onLiveSync = onLiveSync,
            onGuideSources = onGuideSources,
            onAdminProfile = onAdminProfile,
            onParentalControls = onParentalControls,
            onParentalCheck = onParentalCheck,
            onProviderChanged = onProviderChanged,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileSettingsContent(
    rowTargets: SettingsRowTargets,
    onBack: (() -> Unit)?,
    onManageProviders: () -> Unit,
    onDiagnostics: () -> Unit,
    onDeviceInfo: () -> Unit,
    onAbout: () -> Unit,
    onLiveSync: () -> Unit,
    onGuideSources: () -> Unit,
    onAdminProfile: (profileId: String) -> Unit,
    onParentalControls: () -> Unit,
    onParentalCheck: () -> Unit,
    onProviderChanged: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val profilesViewModel: ProfilesViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val profiles by profilesViewModel.profiles.collectAsStateWithLifecycle()
    // A profile just added opens its page (sources, filters, PIN are the next things to set) once
    // the list shows it — its page closes itself on a list without it.
    var openWhenListed by rememberSaveable { mutableStateOf<String?>(null) }
    // The sections of the main page start closed. A search result inside one opens it first.
    var profileSectionOpen by rememberSaveable { mutableStateOf(false) }
    var adminSectionOpen by rememberSaveable { mutableStateOf(false) }
    var aboutSectionOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(profiles, openWhenListed) {
        if (profiles.any { it.id == openWhenListed }) {
            openWhenListed?.let(onAdminProfile)
            openWhenListed = null
        }
    }
    val profilesMessage by profilesViewModel.message.collectAsStateWithLifecycle()
    // Settings opens without the PIN; Admin (shared setup, this device, the list of profiles) asks
    // the PIN of the profile in use once, on the way into its page.
    val inUse by profilesViewModel.activeProfile.collectAsStateWithLifecycle()
    var guardedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val guarded: (() -> Unit) -> Unit = { action ->
        if (inUse?.let { profilesViewModel.needsPin(it.id) } == true) guardedAction = action else action()
    }
    guardedAction?.let { action ->
        inUse?.let { profile ->
            PinDialog(
                state =
                    rememberPinPromptState(
                        profilesViewModel.pins,
                        PinRequest.Check(profile.id, stringResource(R.string.pin_enter_for, profile.name)),
                    ) {
                        guardedAction = null
                        action()
                    },
                onCancel = { guardedAction = null },
            )
        }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Guide auto-refresh and maintenance are device-wide, so no provider id (A-9).
    val epgViewModel: EpgManagementViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val tmdbKeyViewModel: TmdbKeyViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val dangerZone: DangerZoneViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val lifecycleOwner = LocalLifecycleOwner.current
    // Back from a profile's page: the profile in use may have had its Admin flag changed; a
    // TMDB 401 elsewhere may have turned the key's status to refused.
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(lifecycleState) {
        if (lifecycleState == Lifecycle.State.RESUMED) {
            viewModel.refreshAdmin()
            tmdbKeyViewModel.refresh()
        }
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            epgViewModel.userMessage.collect { message ->
                AppNotices.show(message.asString(context))
            }
        }
    }

    val providerRepo = remember { ProviderRepository(context.applicationContext) }
    val exportManager = remember { SettingsExportManager(context.applicationContext) }
    val coroutineScope = rememberCoroutineScope()

    var pendingParsedImport by remember { mutableStateOf<SettingsExportManager.ParsedImport?>(null) }
    var showConflictDialog by remember { mutableStateOf(false) }
    var showImportOptionsDialog by remember { mutableStateOf(false) }
    var pendingImportOptions by remember { mutableStateOf(SettingsExportManager.ImportOptions()) }

    // The backup was started by Reset App's Back Up First: a saved one goes back to its dialog.
    var backUpForReset by remember { mutableStateOf(false) }

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            val forReset = backUpForReset
            backUpForReset = false
            if (uri != null) {
                coroutineScope.launch {
                    val success = exportManager.exportToUri(uri)
                    if (forReset) {
                        // The message would show under Sync & Backup, out of sight: the dialog says it instead.
                        if (success) dangerZone.backedUp() else AppNotices.show(resources.getString(R.string.settings_export_failed))
                    } else {
                        viewModel.setExportImportMessage(
                            if (success) {
                                resources.getString(R.string.settings_export_success)
                            } else {
                                resources.getString(R.string.settings_export_failed)
                            },
                        )
                    }
                }
            }
        }

    val importLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) {
                coroutineScope.launch {
                    val parseResult = exportManager.parseImportUri(uri)
                    parseResult
                        .onSuccess { parsed ->
                            pendingParsedImport = parsed
                            pendingImportOptions = SettingsExportManager.ImportOptions()
                            showImportOptionsDialog = true
                        }.onFailure { e ->
                            viewModel.setExportImportMessage(
                                resources.getString(R.string.settings_import_failed, friendlyErrorMessage(e, context, uiState.isNerdMode)),
                            )
                        }
                }
            }
        }

    // Imports what was parsed with [resolution], once: a second tap after the first cleared the
    // pending import does nothing rather than crash or import twice (R-20).
    val resolveImport: (SettingsExportManager.ConflictResolution) -> Unit = { resolution ->
        showConflictDialog = false
        pendingParsedImport?.let { parsed ->
            pendingParsedImport = null
            viewModel.doImport(parsed, resolution, pendingImportOptions)
        }
    }

    // Import options dialog. The dialog shows what was parsed when it composed; its buttons read
    // the live state.
    val parsedImport = pendingParsedImport
    if (showImportOptionsDialog && parsedImport != null) {
        ImportOptionsDialog(
            parsed = parsedImport,
            initialOptions = pendingImportOptions,
            onDismiss = {
                showImportOptionsDialog = false
                if (!showConflictDialog) pendingParsedImport = null
            },
            onConfirm = { options ->
                pendingParsedImport?.let { p ->
                    pendingImportOptions = options
                    if (options.importProviders && p.hasConflicts) {
                        showConflictDialog = true
                        showImportOptionsDialog = false
                    } else {
                        pendingParsedImport = null
                        showImportOptionsDialog = false
                        viewModel.doImport(p, SettingsExportManager.ConflictResolution.SKIP, options)
                    }
                }
            },
        )
    }

    if (showConflictDialog && parsedImport != null) {
        ImportConflictDialog(
            conflicts = parsedImport.conflictingProviders,
            onDismiss = {
                showConflictDialog = false
                pendingParsedImport = null
            },
            onOverwrite = { resolveImport(SettingsExportManager.ConflictResolution.OVERWRITE) },
            onDuplicate = { resolveImport(SettingsExportManager.ConflictResolution.DUPLICATE) },
            onSkip = { resolveImport(SettingsExportManager.ConflictResolution.SKIP) },
        )
    }

    var showLanguagePicker by remember { mutableStateOf(false) }
    var showWatchDelayPicker by remember { mutableStateOf(false) }
    var showRecentSizePicker by remember { mutableStateOf(false) }
    var showReminderLeadPicker by remember { mutableStateOf(false) }
    if (showRecentSizePicker) {
        // The TV's presets; a size kept from a source before the move stays as its own choice.
        val sizes = (RECENT_ROW_SIZES + uiState.recentRowSize).distinct().sorted()
        SettingsPickerDialog(
            title = stringResource(R.string.settings_recent_row_size_title),
            options = sizes.map { it.toString() to it },
            selected = uiState.recentRowSize,
            onSelect = { size ->
                viewModel.updateRecentRowSize(size)
                showRecentSizePicker = false
            },
            onDismiss = { showRecentSizePicker = false },
        )
    }
    var showTmdbKeyDialog by remember { mutableStateOf(false) }

    if (showTmdbKeyDialog) {
        TmdbKeyDialog(viewModel = tmdbKeyViewModel, onDismiss = { showTmdbKeyDialog = false })
    }

    if (showLanguagePicker) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_language),
            options =
                listOf(
                    stringResource(R.string.settings_language_en) to "en",
                    stringResource(R.string.settings_language_mg) to "mg",
                    stringResource(R.string.settings_language_fr) to "fr",
                ),
            selected = uiState.language,
            onSelect = { code ->
                viewModel.updateLanguage(code)
                showLanguagePicker = false
                (context as? android.app.Activity)?.recreate()
            },
            onDismiss = { showLanguagePicker = false },
        )
    }
    if (showReminderLeadPicker) {
        SettingsPickerDialog(
            title = stringResource(R.string.reminders_lead_title),
            options = ReminderSchedule.LEAD_CHOICES_MINUTES.map { reminderLeadLabel(context.resources, it) to it },
            selected = uiState.reminderLeadMinutes,
            onSelect = { minutes ->
                viewModel.updateReminderLeadMinutes(minutes)
                showReminderLeadPicker = false
            },
            onDismiss = { showReminderLeadPicker = false },
        )
    }
    if (showWatchDelayPicker) {
        WatchDelayPickerDialog(
            seconds = uiState.watchDelaySeconds,
            onSecondsChange = viewModel::updateWatchDelay,
            onDismiss = { showWatchDelayPicker = false },
        )
    }

    // The Admin section open as its own page in place of Settings' list (null: the list); Back
    // returns to the list. Its row opens it after the PIN of the profile in use, once per session
    // (PinSession); the rows inside ask nothing more. Saveable, so a language change (Activity
    // recreate) and a round trip through a screen it opens come back to it.
    var adminSection by rememberSaveable { mutableStateOf<AdminGroup?>(null) }
    // Admin turned off, or the session locked again (a long time in the background): back to
    // the list, so the Admin rows are not open without the PIN.
    val adminLocked = adminSection != null && (!uiState.isAdmin || inUse?.let { profilesViewModel.needsPin(it.id) } == true)
    LaunchedEffect(adminLocked) {
        if (adminLocked) adminSection = null
    }
    val adminBack: () -> Unit = { adminSection = null }
    BackHandler(enabled = adminSection != null) { adminBack() }
    // Settings' list keeps its scroll while a section is open, so Back lands on the section's row;
    // a section opens at its top.
    val settingsListState = rememberLazyListState()
    val sectionListState = key(adminSection) { rememberLazyListState() }
    val listState = if (adminSection == null) settingsListState else sectionListState

    // Search (the browse polish plan, Phase 5): the field tops Settings' list, and the results take
    // the place of the rows below it while the query is not blank. The query stays while a result's
    // page is open, so Back comes back to the results.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val quickImportReady = remember { exportManager.getQuickImportPath() != null }
    val inSyncGroup by dangerZone.inSyncGroup.collectAsStateWithLifecycle()
    val subtitleLanguage = inUse?.let { isSubtitleLanguage(profilesViewModel.trackLanguagesOf(it.id).subtitle) } == true
    val searchGates =
        SettingsSearchGates(
            app = SettingsApp.PHONE,
            admin = uiState.isAdmin,
            nerd = uiState.isNerdMode,
            conditions =
                setOfNotNull(
                    SettingsCondition.HAS_GUIDE_SOURCES.takeIf { uiState.hasGuideSources },
                    SettingsCondition.TMDB_CHARTS.takeIf { uiState.showTmdbCharts },
                    SettingsCondition.QUICK_IMPORT.takeIf { quickImportReady },
                    SettingsCondition.SUBTITLE_LANGUAGE.takeIf { subtitleLanguage },
                    SettingsCondition.IN_SYNC_GROUP.takeIf { inSyncGroup },
                ),
        )
    val searchResults =
        remember(searchQuery, searchGates, resources) {
            searchSettings(searchQuery, settingsSearchEntries, searchGates, resources::getString)
        }
    // A tap on a result opens its page as its row does: an Admin page after the PIN, a screen of
    // its own, or Settings' list at the row's section. On a page of Settings, the row with the
    // result's title then scrolls into view, and opens its dialog when TV opens a picker for it.
    val showRow: suspend (SettingsSearchEntry) -> Unit = { entry ->
        // No row with the title (a section's own name, a row of a profile's page, a row that is
        // hidden now): the page stays at its top.
        rowTargets.awaitRow(resources.getString(entry.titleRes))?.let { row ->
            row.bringIntoView.bringIntoView()
            if (entry.picker != null) row.open()
        }
    }
    val openSearchResult: (SettingsSearchEntry) -> Unit = { entry ->
        val open: () -> Unit = {
            focusManager.clearFocus()
            when (entry.target) {
                SettingsPage.YOUR_PROFILE, SettingsPage.ABOUT -> {
                    searchQuery = ""
                    if (entry.target == SettingsPage.YOUR_PROFILE) profileSectionOpen = true else aboutSectionOpen = true
                    // The field, Your Profile, the Admin sections (an Admin's), About.
                    val index =
                        if (entry.target == SettingsPage.YOUR_PROFILE) {
                            0
                        } else if (uiState.isAdmin) {
                            ABOUT_ITEM_ADMIN
                        } else {
                            ABOUT_ITEM
                        }
                    coroutineScope.launch {
                        settingsListState.scrollToItem(index)
                        showRow(entry)
                    }
                }

                SettingsPage.ADMIN_PROFILES -> {
                    adminSection = AdminGroup.PROFILES
                    coroutineScope.launch { showRow(entry) }
                }

                // Its own screen; Check a Source opens there as from its row.
                SettingsPage.PARENTAL_CONTROLS -> {
                    if (entry.picker == SettingsSearchPicker.PARENTAL_CHECK) onParentalCheck() else onParentalControls()
                }

                SettingsPage.THIS_DEVICE -> {
                    adminSection = AdminGroup.THIS_DEVICE
                    coroutineScope.launch { showRow(entry) }
                }

                SettingsPage.SOURCE_GUIDE -> {
                    adminSection = AdminGroup.SOURCE_GUIDE
                    coroutineScope.launch { showRow(entry) }
                }

                SettingsPage.SYNC_BACKUP -> {
                    adminSection = AdminGroup.SYNC_BACKUP
                    coroutineScope.launch { showRow(entry) }
                }

                SettingsPage.MANAGE_SOURCES -> {
                    onManageProviders()
                }

                SettingsPage.GUIDE_SOURCES -> {
                    onGuideSources()
                }

                SettingsPage.LIVE_SYNC -> {
                    onLiveSync()
                }

                SettingsPage.ABOUT_APP -> {
                    onAbout()
                }

                SettingsPage.DEVICE_INFO -> {
                    onDeviceInfo()
                }

                SettingsPage.LOGS -> {
                    onDiagnostics()
                }
            }
        }
        if (entry.adminOnly) guarded(open) else open()
    }

    Scaffold(
        topBar = {
            MobileScreenHeader(
                title = stringResource(adminSection?.titleRes ?: R.string.settings_title),
                onBack = if (adminSection != null) adminBack else onBack,
            )
        },
    ) { paddingValues ->
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            contentPadding = PaddingValues(bottom = Spacing.lg + LocalDockInset.current),
        ) {
            if (adminSection == null) {
                item(key = "search") {
                    CinemaSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = stringResource(R.string.settings_search_hint),
                        modifier = Modifier.fillMaxWidth().padding(start = Spacing.md, top = Spacing.sm, end = Spacing.md),
                        leadingIcon = { CinemaIcon(imageVector = CinemaIcons.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconAction(
                                    onClick = { searchQuery = "" },
                                    icon = CinemaIcons.Close,
                                    label = stringResource(R.string.provider_clear_button),
                                    tone = TextTone.Primary,
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    )
                }
            }
            if (adminSection == null && searchQuery.isNotBlank()) {
                // The results, one row each: the setting's name, and its page under it.
                if (searchResults.isEmpty()) {
                    item(key = "searchEmpty") {
                        MobileEmptyState(message = stringResource(R.string.settings_search_no_results), icon = CinemaIcons.Search)
                    }
                }
                items(searchResults) { entry ->
                    // A result is not the row it names: no row target.
                    CompositionLocalProvider(LocalSettingsRowTargets provides null) {
                        SettingsListRow(
                            title = stringResource(entry.titleRes),
                            summary = stringResource(entry.page.titleRes).takeIf { entry.page.titleRes != entry.titleRes },
                            onClick = { openSearchResult(entry) },
                        )
                    }
                }
            } else if (adminSection == null) {
                // === Your Profile === first, since it decides whose favourites and history the rest
                // is about: the personal rows of the profile in use, in place, no PIN; Add Profile
                // for a grown-up that is not an admin.
                item {
                    SettingsCollapsibleHeader(
                        title = stringResource(R.string.profile_own_page_title),
                        expanded = profileSectionOpen,
                        onToggle = { profileSectionOpen = !profileSectionOpen },
                    )
                    if (profileSectionOpen) {
                        inUse?.let { profile -> key(profile.id) { YourProfileRows(profile, profilesViewModel) } }
                        ProfilesRows(profilesViewModel, profiles, profilesMessage, uiState, admin = false, onEditProfile = {}) {
                            openWhenListed = it
                        }
                    }
                }

                // For an Admin: the Admin sections, in TV's rail order, under a heading of their own
                // (without one they read as rows of the Playback group above). Each opens its own
                // page after the PIN; Parental Controls opens its own screen.
                if (uiState.isAdmin) {
                    item {
                        SettingsCollapsibleHeader(
                            title = stringResource(R.string.settings_group_admin),
                            expanded = adminSectionOpen,
                            onToggle = { adminSectionOpen = !adminSectionOpen },
                        )
                        if (adminSectionOpen) {
                            AdminGroup.visibleFor(admin = true).forEach { group ->
                                SettingsListRow(
                                    title = stringResource(group.titleRes),
                                    summary = group.summary(profiles),
                                    onClick = {
                                        guarded {
                                            if (group ==
                                                AdminGroup.PARENTAL_CONTROLS
                                            ) {
                                                onParentalControls()
                                            } else {
                                                adminSection = group
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // === About ===
                item {
                    SettingsCollapsibleHeader(
                        title = stringResource(R.string.settings_about_section_title),
                        expanded = aboutSectionOpen,
                        onToggle = { aboutSectionOpen = !aboutSectionOpen },
                    )
                    if (aboutSectionOpen) {
                        SettingsListRow(
                            title = stringResource(R.string.about_title),
                            summary = stringResource(R.string.about_desc_version_format, BuildConfig.VERSION_NAME),
                            onClick = onAbout,
                        )
                        SettingsListRow(
                            title = stringResource(R.string.device_info_open),
                            summary = stringResource(R.string.device_info_desc),
                            onClick = onDeviceInfo,
                        )
                        // Logs (code name Diagnostics): read-only, for everyone who has Settings.
                        SettingsListRow(
                            title = stringResource(R.string.settings_diagnostics_title),
                            summary = stringResource(R.string.settings_diagnostics_desc),
                            onClick = onDiagnostics,
                        )
                    }
                }
            } else {
                // One Admin section on its page, its rows in their order; the top bar has its name.
                when (adminSection) {
                    // Never a page: its row opens its own screen.
                    AdminGroup.PARENTAL_CONTROLS, null -> {}

                    // The list of every profile; a profile's row opens its page, with its Admin rows.
                    AdminGroup.PROFILES -> {
                        item {
                            ProfilesRows(profilesViewModel, profiles, profilesMessage, uiState, admin = true, onAdminProfile) {
                                openWhenListed = it
                            }
                        }
                    }

                    // This device's settings.
                    AdminGroup.THIS_DEVICE -> {
                        item {
                            SettingsListRow(
                                title = stringResource(R.string.settings_language),
                                summary =
                                    when (uiState.language) {
                                        "en" -> stringResource(R.string.settings_language_en)
                                        "mg" -> stringResource(R.string.settings_language_mg)
                                        "fr" -> stringResource(R.string.settings_language_fr)
                                        else -> uiState.language
                                    },
                                onClick = { showLanguagePicker = true },
                            )
                            SettingsListRow(
                                title = stringResource(R.string.settings_recent_row_size_title),
                                summary = uiState.recentRowSize.toString(),
                                onClick = { showRecentSizePicker = true },
                            )
                            SettingsListRow(
                                title = stringResource(R.string.settings_watch_delay_row_title),
                                summary = stringResource(R.string.settings_seconds_short_format, uiState.watchDelaySeconds),
                                onClick = { showWatchDelayPicker = true },
                            )
                            SettingsListRow(
                                title = stringResource(R.string.reminders_lead_title),
                                summary = reminderLeadLabel(context.resources, uiState.reminderLeadMinutes),
                                onClick = { showReminderLeadPicker = true },
                            )
                            CinemaSwitchRow(
                                checked = uiState.showClock,
                                onCheckedChange = viewModel::updateShowClock,
                                label = stringResource(R.string.settings_show_clock_title),
                                modifier = Modifier.padding(horizontal = Spacing.md),
                                supportingText = stringResource(R.string.settings_show_clock_desc),
                            )
                            CinemaSwitchRow(
                                checked = rememberNightAudioOn(),
                                onCheckedChange = viewModel::updateNightAudio,
                                label = stringResource(R.string.night_audio_title),
                                modifier = Modifier.padding(horizontal = Spacing.md),
                                supportingText = nightAudioDescription(),
                            )
                            DohSettingsRow(
                                service = uiState.dohService,
                                customUrl = uiState.dohCustomUrl,
                                onChange = viewModel::updateDoh,
                            )
                            // A Nerd's only: what every call sends as its User-Agent.
                            if (uiState.isNerdMode) {
                                UserAgentSettingsRows(
                                    useDefault = uiState.useDefaultUserAgent,
                                    custom = uiState.customUserAgent,
                                    onUseDefault = viewModel::updateUseDefaultUserAgent,
                                    onCustom = viewModel::updateCustomUserAgent,
                                )
                            }
                            // In the same item as the rows above, so a search result can scroll to it.
                            DangerZoneRows(
                                viewModel = dangerZone,
                                pins = profilesViewModel.pins,
                                profileId = inUse?.id,
                                profileName = inUse?.name.orEmpty(),
                                onClearGuide = epgViewModel::clearDatabase,
                                onBackUp = {
                                    backUpForReset = true
                                    exportLauncher.launch("fijerena_settings.json")
                                },
                            )
                        }
                    }

                    AdminGroup.SOURCE_GUIDE -> {
                        item {
                            // Switching, editing and adding sources live on the Sources list (D6).
                            SettingsListRow(
                                title = stringResource(R.string.settings_provider_manage_button),
                                summary = manageSourcesSummary(uiState),
                                onClick = onManageProviders,
                            )
                            // Only sources with live channels have guide sources: one page for all of
                            // them (the one guide sources page plan), shown when the device has one.
                            if (uiState.hasGuideSources) {
                                SettingsListRow(
                                    title = stringResource(R.string.epg_management_screen_title),
                                    summary = stringResource(R.string.settings_guide_sources_desc),
                                    onClick = onGuideSources,
                                )
                            }
                            GuideMaintenanceRow(viewModel = epgViewModel)
                            TmdbKeySettingsRow(viewModel = tmdbKeyViewModel, onOpen = { showTmdbKeyDialog = true })
                            CinemaSwitchRow(
                                checked = uiState.showTmdbCharts,
                                onCheckedChange = viewModel::updateShowTmdbCharts,
                                label = stringResource(R.string.tmdb_charts_title),
                                modifier = Modifier.padding(horizontal = Spacing.md),
                                supportingText = stringResource(R.string.tmdb_charts_desc),
                            )
                            if (uiState.showTmdbCharts) {
                                var chartsRefreshed by remember { mutableStateOf(false) }
                                val chartsContext = LocalContext.current
                                SettingsListRow(
                                    title = stringResource(R.string.tmdb_charts_refresh_title),
                                    summary =
                                        stringResource(
                                            if (chartsRefreshed) {
                                                R.string.tmdb_charts_refresh_done
                                            } else {
                                                R.string.tmdb_charts_refresh_desc
                                            },
                                        ),
                                    onClick = {
                                        coroutineScope.launch {
                                            ChartRows.refresh(chartsContext.applicationContext)
                                            chartsRefreshed = true
                                        }
                                    },
                                    kind = SettingsRowKind.Action,
                                )
                            }
                            CinemaSwitchRow(
                                checked = uiState.showSports,
                                onCheckedChange = viewModel::updateShowSports,
                                label = stringResource(R.string.sports_switch_title),
                                modifier = Modifier.padding(horizontal = Spacing.md),
                                supportingText = stringResource(R.string.sports_switch_desc),
                            )
                            // Shrink Database ends the section, in the same item as the other
                            // rows, so it is composed with them and a search result can scroll to it.
                            ShrinkDatabaseRows(uiState, viewModel)
                        }
                    }

                    // Shared setup and backups (with source logins).
                    AdminGroup.SYNC_BACKUP -> {
                        item {
                            LiveSyncRow(onOpen = onLiveSync)
                            SettingsListRow(
                                title = stringResource(R.string.settings_export_button),
                                summary = stringResource(R.string.settings_export_import_desc),
                                kind = SettingsRowKind.Action,
                                onClick = { exportLauncher.launch("fijerena_settings.json") },
                            )
                            SettingsListRow(
                                title = stringResource(R.string.settings_import_button),
                                summary = stringResource(R.string.settings_import_desc),
                                kind = SettingsRowKind.Action,
                                onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                            )
                            // Only when there is a backup in Downloads to restore (a developer's shortcut).
                            val quickImportReady = remember { exportManager.getQuickImportPath() != null }
                            if (quickImportReady) {
                                val fileNotFoundText = stringResource(R.string.settings_quick_import_not_found)
                                SettingsListRow(
                                    title = stringResource(R.string.settings_quick_import_button),
                                    kind = SettingsRowKind.Action,
                                    onClick = {
                                        val path = exportManager.getQuickImportPath()
                                        if (path != null) {
                                            coroutineScope.launch {
                                                val parseResult = exportManager.parseImportPath(path)
                                                parseResult
                                                    .onSuccess { parsed ->
                                                        pendingParsedImport = parsed
                                                        pendingImportOptions = SettingsExportManager.ImportOptions()
                                                        showImportOptionsDialog = true
                                                    }.onFailure { e ->
                                                        viewModel.setExportImportMessage(
                                                            resources.getString(
                                                                R.string.settings_import_failed,
                                                                friendlyErrorMessage(e, context, uiState.isNerdMode),
                                                            ),
                                                        )
                                                    }
                                            }
                                        } else {
                                            viewModel.setExportImportMessage(fileNotFoundText)
                                        }
                                    },
                                )
                            }
                            uiState.exportImportMessage?.let { SettingsMessage(it) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shrink Database, the end of Sources & Guide: housekeeping, the catalogue's leftovers. It asks
 * first (rule 7), as on TV, and shows what the last run removed.
 */
@Composable
private fun ShrinkDatabaseRows(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {
    var confirmShrink by remember { mutableStateOf(false) }
    SettingsListRow(
        title =
            stringResource(
                if (uiState.isPruningDatabase) {
                    R.string.settings_shrink_database_button_running
                } else {
                    R.string.settings_shrink_database_button
                },
            ),
        summary = stringResource(R.string.settings_shrink_database_desc),
        trailing = {
            if (uiState.isPruningDatabase) {
                CinemaSpinner(modifier = Modifier.size(MobileDimensions.progressIndicatorSmall))
            }
        },
        // Heavy maintenance asks first (rule 7), as on TV.
        onClick = { confirmShrink = true },
        enabled = !uiState.isPruningDatabase,
        kind = SettingsRowKind.Action,
    )
    if (confirmShrink) {
        CinemaAlertDialog(
            onDismissRequest = { confirmShrink = false },
            title = stringResource(R.string.settings_shrink_database_confirm_title),
            text = {
                CinemaText(
                    stringResource(R.string.settings_shrink_database_confirm_message),
                    tone = TextTone.Secondary,
                )
            },
            main =
                DialogAction(stringResource(R.string.settings_shrink_database_confirm_action)) {
                    confirmShrink = false
                    viewModel.pruneDatabase()
                },
            cancel = DialogAction(stringResource(R.string.common_cancel)) { confirmShrink = false },
        )
    }
    uiState.databaseMaintenanceMessage?.let { SettingsMessage(it) }
    // Only when the last run found something: "0 records deleted" says nothing.
    if (uiState.lastShrinkAtMs > 0L &&
        (uiState.lastShrinkRowsRemoved > 0 || uiState.lastShrinkBytesReclaimed > 0)
    ) {
        val time = NumberUtils.formatTimestamp(LocalContext.current, uiState.lastShrinkAtMs)
        val duration = NumberUtils.formatDuration(LocalResources.current, uiState.lastShrinkDurationMs)
        SettingsMessage(stringResource(R.string.settings_shrink_database_dev_stats_time, time, duration))
        val bytesStr = NumberUtils.formatBytes(LocalResources.current, uiState.lastShrinkBytesReclaimed)
        SettingsMessage(
            pluralStringResource(
                R.plurals.settings_shrink_database_dev_stats_delta,
                uiState.lastShrinkRowsRemoved.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                uiState.lastShrinkRowsRemoved,
                bytesStr,
            ),
        )
    }
}

/**
 * The phone's Admin sections, in TV's rail order: rows of Settings under an Admin heading, for an
 * Admin only (the Admin sections plan). Each one opens its own page after
 * the PIN; Parental Controls opens its own screen.
 */
enum class AdminGroup(
    @StringRes val titleRes: Int,
) {
    // For an Admin, the list of every profile (SG-D2).
    PROFILES(R.string.settings_profiles_title),
    PARENTAL_CONTROLS(R.string.parental_controls_title),
    THIS_DEVICE(R.string.settings_group_this_device),
    SOURCE_GUIDE(R.string.settings_group_source_guide),
    SYNC_BACKUP(R.string.settings_group_sync_backup),
    ;

    companion object {
        /** The Admin groups Settings lists: all of them for an Admin ([admin]), else none. */
        fun visibleFor(admin: Boolean): List<AdminGroup> = if (admin) entries else emptyList()
    }
}

/** What a section's row on Settings says is inside it: the profiles' names, else what it holds. */
@Composable
private fun AdminGroup.summary(profiles: List<ProfileUi>): String =
    when (this) {
        AdminGroup.PROFILES -> profiles.joinToString { it.name }
        AdminGroup.PARENTAL_CONTROLS -> stringResource(R.string.profile_parental_controls_desc)
        AdminGroup.THIS_DEVICE -> stringResource(R.string.settings_group_this_device_desc)
        AdminGroup.SOURCE_GUIDE -> stringResource(R.string.settings_group_source_guide_desc)
        AdminGroup.SYNC_BACKUP -> stringResource(R.string.settings_group_sync_backup_desc)
    }

/**
 * Profiles' rows: on the Admin page ([admin]) every profile, else none (Settings shows the viewer's
 * own rows in place). Add Profile for any grown-up, with no PIN (the profile rules plan, PR-D2).
 * Only an Admin edits another profile, so only an Admin's new profile opens its page ([onAdded]).
 */
@Composable
private fun ProfilesRows(
    profilesViewModel: ProfilesViewModel,
    profiles: List<ProfileUi>,
    message: String?,
    uiState: SettingsUiState,
    admin: Boolean,
    onEditProfile: (String) -> Unit,
    onAdded: (String) -> Unit,
) {
    ProfilesSettingsRows(
        profiles = profiles,
        message = message,
        newProfileColorIndex = profilesViewModel::nextFreeColorIndex,
        onAdd = { name, colorIndex, child, nerd ->
            profilesViewModel.addProfile(name, colorIndex, child, nerd) { if (uiState.isAdmin) onAdded(it) }
        },
        onEdit = onEditProfile,
        onDismissMessage = profilesViewModel::clearMessage,
        adminMode = admin,
        canAddProfile = !uiState.isChildProfile && admin == uiState.isAdmin,
        pinNudge = profilesViewModel.pins.takeIf { profilesViewModel.needsAdminPin() },
        pinNudgeLastAdmin = profiles.firstOrNull { it.isActive }?.let { profilesViewModel.isLastAdmin(it.id) } == true,
        noAdminPin = profilesViewModel.adminPinHolders().isEmpty(),
    )
}

/** Live sync's line in Settings: whether it's on, and the way into its own screen. */
@Composable
private fun LiveSyncRow(onOpen: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val status by SyncManager.getInstance(app).status.collectAsStateWithLifecycle()
    SettingsListRow(
        title = stringResource(R.string.live_sync_title),
        summary = liveSyncStatusLine(status),
        onClick = onOpen,
    )
}

/**
 * Watch delay picker: presets plus "Custom", which reveals the free 5–120 field. A stored value
 * outside the presets is listed as its own "(custom)" entry so it reads as selected.
 */
@Composable
private fun WatchDelayPickerDialog(
    seconds: Int,
    onSecondsChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var customOpen by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf(seconds.toString()) }
    val presetOptions =
        WATCH_DELAY_PRESETS.map { preset -> stringResource(R.string.settings_seconds_short_format, preset) to preset }
    val storedOption =
        if (seconds in WATCH_DELAY_PRESETS) {
            emptyList()
        } else {
            listOf(
                stringResource(
                    R.string.settings_custom_value_format,
                    stringResource(R.string.settings_seconds_short_format, seconds),
                ) to seconds,
            )
        }
    SettingsPickerDialog(
        title = stringResource(R.string.settings_watch_delay_row_title),
        options = presetOptions + storedOption + (stringResource(R.string.common_custom) to WATCH_DELAY_CUSTOM),
        selected = if (customOpen) WATCH_DELAY_CUSTOM else seconds,
        onSelect = { value ->
            if (value == WATCH_DELAY_CUSTOM) {
                customOpen = true
            } else {
                onSecondsChange(value)
                onDismiss()
            }
        },
        onDismiss = onDismiss,
        footer =
            if (customOpen) {
                {
                    CinemaTextField(
                        value = customText,
                        onValueChange = { newValue ->
                            customText = newValue
                            newValue.toIntOrNull()?.let(onSecondsChange)
                        },
                        label = stringResource(R.string.settings_watch_delay_label),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText =
                            stringResource(
                                R.string.settings_watch_delay_range_format,
                                AppSettings.MIN_WATCH_DELAY_SECONDS,
                                AppSettings.MAX_WATCH_DELAY_SECONDS,
                            ),
                    )
                }
            } else {
                null
            },
    )
}

@Composable
private fun SettingsMessage(text: String) {
    CinemaText(
        text,
        role = TextRole.BodySmall,
        tone = TextTone.Secondary,
        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xxs),
    )
}

private val WATCH_DELAY_PRESETS = listOf(5, 10, 15, 30, 60, 120)
private const val WATCH_DELAY_CUSTOM = -1

/** Manage sources' value: the profile's sources; their details are on the Sources list. */
@Composable
private fun manageSourcesSummary(uiState: SettingsUiState): String =
    uiState.profileSources.joinToString { it.second }.ifEmpty { stringResource(R.string.provider_none_label) }

// The list's item of About, under the search field, Your Profile and (for an Admin) the Admin sections.
private const val ABOUT_ITEM = 2
private const val ABOUT_ITEM_ADMIN = 3

// Display's Items in Recent presets, as on TV; 25 (AppSettings.DEFAULT_WATCH_HISTORY_SIZE) is one.
private val RECENT_ROW_SIZES = listOf(5, 10, 15, 20, 25, 30, 40, 50, 75, 100)
