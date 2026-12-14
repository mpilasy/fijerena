package org.njarasoa.fijerena.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.UiThemes
import org.njarasoa.fijerena.core.network.profile.SwitchLock
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.AccentSwatch
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.PaletteSwatches
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.ProfilePinFlow
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.profileLanguageChoices
import org.njarasoa.fijerena.core.ui.components.profileLanguageLabel
import org.njarasoa.fijerena.core.ui.components.rememberPinPromptState
import org.njarasoa.fijerena.core.ui.components.rememberProfilePinFlow
import org.njarasoa.fijerena.core.ui.home.SourceChoice
import org.njarasoa.fijerena.core.ui.theme.AccentColours
import org.njarasoa.fijerena.core.ui.theme.AllPalettes
import org.njarasoa.fijerena.core.ui.theme.AllUiStyles
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.packagedUiThemesFor
import org.njarasoa.fijerena.core.ui.theme.paletteById
import org.njarasoa.fijerena.core.ui.theme.palettesFor
import org.njarasoa.fijerena.core.ui.theme.sortedAsUiThemes
import org.njarasoa.fijerena.core.ui.theme.styleById
import org.njarasoa.fijerena.core.ui.theme.uiThemeNameRes
import org.njarasoa.fijerena.core.ui.theme.withAccent
import org.njarasoa.fijerena.core.ui.utils.audioLanguageChoices
import org.njarasoa.fijerena.core.ui.utils.isSubtitleLanguage
import org.njarasoa.fijerena.core.ui.utils.shownAudioLanguage
import org.njarasoa.fijerena.core.ui.utils.subtitleLanguageChoices
import org.njarasoa.fijerena.core.ui.utils.trackLanguageLabel
import org.njarasoa.fijerena.core.ui.viewmodels.FilterSource
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileSettings
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.feature.contentselection.components.MobileSourceChooserDialog
import org.njarasoa.fijerena.feature.provider.components.MobileCategoryFilterDialog
import org.njarasoa.fijerena.feature.settings.components.ProfileColourPicker
import org.njarasoa.fijerena.feature.settings.components.ProfileNameField
import org.njarasoa.fijerena.feature.settings.components.SettingsGroupHeader
import org.njarasoa.fijerena.feature.settings.components.SettingsListRow
import org.njarasoa.fijerena.feature.settings.components.SettingsPickerDialog
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.CinemaSwitchRow
import org.njarasoa.fijerena.ui.components.LeaveChildPinDialog
import org.njarasoa.fijerena.ui.components.MobileScreenHeader
import org.njarasoa.fijerena.ui.components.PinDialog
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaDialogActionButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaOutlinedButton
import org.njarasoa.fijerena.ui.theme.MobileDimensions
import org.njarasoa.fijerena.ui.theme.PreviewTheme
import org.njarasoa.fijerena.ui.theme.ProvideLook
import org.njarasoa.fijerena.ui.theme.ProvideLookAndAccent
import org.njarasoa.fijerena.ui.theme.Spacing
import java.text.Collator

/**
 * A profile's page (`Screen.ProfileEdit`, D8): name, colour, its own Admin flag and Play next
 * episode automatically, Sources › (with two or more sources), Content filters › (this profile's,
 * on one of its Xtream sources — picked first when it has several, O4 of
 * the multi-source search history plan), Switch to this profile, and Delete
 * last. Every change applies at once; the name applies when the page is left. Content filters
 * are saved by their own editor's Save. See the sources guide profiles plan → P9.
 *
 * The personal rows are [ProfileOwnRows], which Settings also shows for the profile in use; Admin →
 * Profiles ([adminRows]) adds the Admin rows (the admin settings plan, AS-D1).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileProfileEditScreen(
    profileId: String,
    // Settings' own: saving and deleting run in its scope, so leaving this page doesn't cancel them.
    viewModel: ProfilesViewModel,
    onBack: () -> Unit,
    onProfileSwitched: () -> Unit,
    /** Admin → Profiles: the Admin rows too (Child, Admin, sources, content filters, Delete). */
    adminRows: Boolean = false,
    /** A child's page, admin view: "Parental controls ›" (the page is saved first). */
    onParentalControls: () -> Unit = {},
) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val switchingTo by viewModel.switchingTo.collectAsStateWithLifecycle()
    // Keep Back from leaving this screen while a profile switch is running.
    BackHandler(enabled = switchingTo != null) {}
    // Content filters act on Xtream catalogues only (as they did in Edit Source).
    val filterSources by remember(profileId) { viewModel.filterSources(profileId) }.collectAsStateWithLifecycle(emptyList())
    val sources by remember(profileId) { viewModel.profileSources(profileId) }.collectAsStateWithLifecycle(emptyList())
    val profile = profiles.firstOrNull { it.id == profileId }

    // The page's own leave (applies a changed name first); onBack until the profile has loaded. A
    // plain holder, not state: it is set during composition.
    val leavePage = remember { LeaveAction(onBack) }
    Scaffold(
        topBar = {
            MobileScreenHeader(
                // Your Profile: the profile in use edits its own page, as on TV.
                title = stringResource(if (adminRows) R.string.profile_dialog_edit_title else R.string.profile_own_page_title),
                onBack = { if (switchingTo == null) leavePage.action() },
            )
        },
    ) { paddingValues ->
        // Until the list has loaded there is nothing to edit; a profile deleted elsewhere closes it.
        if (profile == null) {
            LaunchedEffect(profiles) { if (profiles.isNotEmpty()) onBack() }
        } else {
            val stored = remember(profileId) { viewModel.settingsOf(profileId) }
            var name by rememberSaveable(profileId) { mutableStateOf(profile.name) }
            var colorIndex by rememberSaveable(profileId) { mutableIntStateOf(profile.colorIndex) }
            var admin by rememberSaveable(profileId) { mutableStateOf(stored.admin) }
            var autoplayNextEpisode by rememberSaveable(profileId) { mutableStateOf(stored.autoplayNextEpisode) }
            var child by rememberSaveable(profileId) { mutableStateOf(stored.child) }
            var nerd by rememberSaveable(profileId) { mutableStateOf(stored.nerd) }
            var editingFilters by remember { mutableStateOf<Pair<FilterSource, CategoryFilters>?>(null) }
            var choosingFiltersSource by remember { mutableStateOf(false) }
            val editFilters = { source: FilterSource ->
                viewModel.loadCategoryFilters(source.id, profileId) { editingFilters = source to it }
            }
            var confirmDelete by remember { mutableStateOf(false) }
            // "Set a PIN ›" under the Child switch: the PIN of the Admin profile in use.
            var choosingAdminPin by remember { mutableStateOf(false) }
            if (choosingAdminPin) {
                profiles.firstOrNull { it.isActive }?.let { inUse ->
                    val warning = if (viewModel.isLastAdmin(inUse.id)) stringResource(R.string.pin_last_admin_warning) else null
                    PinDialog(
                        state = rememberPinPromptState(viewModel.pins, PinRequest.Choose(inUse.id, warning)) { choosingAdminPin = false },
                        onCancel = { choosingAdminPin = false },
                    )
                }
            }
            // "Switch to this profile" away from a child profile asks an Admin's PIN (the child lock).
            LeaveChildPinDialog(viewModel, onProfileSwitched)
            var editingSources by rememberSaveable { mutableStateOf(false) }
            // The profile in use and the last one left can't be deleted (ProfileRepository refuses both).
            val canDelete = adminRows && !profile.isActive && profiles.size > 1

            // Every change applies at once, as in the rest of Settings; the name when the page is left
            // (a blank one is dropped, the old name kept).
            val apply = { nameNow: String ->
                viewModel.updateProfile(
                    profileId,
                    nameNow.trim().ifEmpty { profile.name },
                    colorIndex,
                    stored.copy(admin = admin, autoplayNextEpisode = autoplayNextEpisode, child = child, nerd = nerd),
                )
            }
            val leave = {
                if (switchingTo == null) {
                    apply(name)
                    onBack()
                }
            }
            BackHandler(onBack = leave)
            leavePage.action = leave
            val inset = Modifier.padding(horizontal = Spacing.md)

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .verticalScroll(rememberScrollState())
                        // The page ends clear of the bottom bar.
                        .padding(top = Spacing.sm, bottom = Spacing.sm + LocalDockInset.current),
                verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
            ) {
                // The personal rows, as Settings shows them for the profile in use.
                ProfileOwnRows(
                    profile = profile,
                    viewModel = viewModel,
                    stored = stored,
                    name = name,
                    onNameChange = { name = it },
                    colorIndex = colorIndex,
                    onColorIndexChange = {
                        colorIndex = it
                        apply(name)
                    },
                    autoplayNextEpisode = autoplayNextEpisode,
                    onAutoplayNextEpisodeChange = {
                        autoplayNextEpisode = it
                        apply(name)
                    },
                    child = child,
                    nerd = nerd,
                    onNerdChange = {
                        nerd = it
                        apply(name)
                    },
                )

                // The admin's: Admin for this profile, its sources and its
                // content filters (the parental control).
                if (adminRows) {
                    SettingsGroupHeader(stringResource(R.string.profile_section_admin))
                    // There is always an Admin: the only one can't turn it off, nor be a child's.
                    val listed by viewModel.profiles.collectAsStateWithLifecycle()
                    val lastAdmin = remember(profileId, listed) { viewModel.isLastAdmin(profileId) }
                    CinemaSwitchRow(
                        label = stringResource(R.string.profile_child_title),
                        checked = child,
                        onCheckedChange = {
                            child = it
                            if (it) {
                                admin = false
                                nerd = false
                            }
                            apply(name)
                        },
                        supportingText =
                            stringResource(
                                if (admin && lastAdmin) R.string.profile_child_last_admin else R.string.profile_child_desc_phone,
                            ),
                        enabled = !(admin && lastAdmin),
                        modifier = inset,
                    )
                    // No Admin has a PIN, so the child lock does nothing: the admin in use sets one here.
                    if (SwitchLock.ON && child && viewModel.adminPinHolders().isEmpty()) {
                        SettingsListRow(
                            title = stringResource(R.string.profile_child_set_pin),
                            summary = stringResource(R.string.profile_child_no_pin_warning),
                            onClick = { choosingAdminPin = true },
                        )
                    }
                    // A child profile (adult categories hidden) is never Admin.
                    if (!child) {
                        CinemaSwitchRow(
                            label = stringResource(R.string.settings_admin_title),
                            checked = admin,
                            onCheckedChange = {
                                admin = it
                                apply(name)
                            },
                            supportingText = if (lastAdmin) stringResource(R.string.settings_admin_last) else null,
                            enabled = !lastAdmin,
                            modifier = inset,
                        )
                    }
                    // With one source there is nothing to choose: it stays on.
                    if (sources.size > 1) {
                        SettingsListRow(
                            title = stringResource(R.string.profile_sources_title),
                            summary = stringResource(R.string.profile_sources_count_format, sources.count { it.isOn }, sources.size),
                            onClick = { editingSources = true },
                        )
                    }
                    if (filterSources.isNotEmpty()) {
                        SettingsListRow(
                            title = stringResource(R.string.profile_content_filters_title),
                            summary = filterSources.joinToString { it.name },
                            onClick = {
                                when (val choice = SourceChoice.of(filterSources)) {
                                    is SourceChoice.One -> editFilters(choice.source)
                                    is SourceChoice.Ask -> choosingFiltersSource = true
                                    SourceChoice.None -> Unit
                                }
                            },
                        )
                    }
                    // The household's word lists, which decide what every child sees.
                    if (child) {
                        SettingsListRow(
                            title = stringResource(R.string.parental_controls_title),
                            summary = stringResource(R.string.profile_parental_controls_desc),
                            onClick = {
                                apply(name)
                                onParentalControls()
                            },
                        )
                    }
                }

                Column(
                    modifier = inset.padding(top = CinemaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
                ) {
                    // Switching to the profile already in use would do nothing.
                    if (!profile.isActive) {
                        CinemaOutlinedButton(
                            onClick = {
                                apply(name)
                                viewModel.switchTo(profileId, onProfileSwitched)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = switchingTo == null,
                        ) { CinemaText(stringResource(R.string.profile_switch_to_button), role = TextRole.Label, tone = TextTone.Inherit) }
                    }
                    if (canDelete) {
                        CinemaButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.Danger) {
                            CinemaText(stringResource(R.string.profile_delete_button), role = TextRole.Label, tone = TextTone.Inherit)
                        }
                    }
                }
            }

            editingFilters?.let { (filtersSource, filters) ->
                MobileCategoryFilterDialog(
                    title = stringResource(R.string.provider_section_content_filters_format, filtersSource.name),
                    currentFilters = filters,
                    onSave = { newFilters ->
                        viewModel.saveCategoryFilters(filtersSource.id, profileId, newFilters)
                        editingFilters = null
                    },
                    onDismiss = { editingFilters = null },
                )
            }

            if (choosingFiltersSource) {
                MobileSourceChooserDialog(
                    sources = filterSources.map { it.id to it.name },
                    onChosen = { id ->
                        choosingFiltersSource = false
                        filterSources.firstOrNull { it.id == id }?.let(editFilters)
                    },
                    onDismiss = { choosingFiltersSource = false },
                )
            }

            if (editingSources) {
                // Each switch is saved at once, like the filters' own Save; Close only closes.
                CinemaAlertDialog(
                    onDismissRequest = { editingSources = false },
                    title = stringResource(R.string.profile_sources_title),
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
                        ) {
                            CinemaText(stringResource(R.string.profile_sources_desc), tone = TextTone.Secondary)
                            sources.forEach { source ->
                                CinemaSwitchRow(
                                    label = source.name,
                                    checked = source.isOn,
                                    onCheckedChange = { viewModel.setProfileSource(profileId, sources, source.providerKey, it) },
                                    supportingText = if (source.filterable) null else stringResource(R.string.profile_source_no_filters),
                                )
                            }
                        }
                    },
                    cancel = DialogAction(stringResource(R.string.common_close)) { editingSources = false },
                )
            }

            if (confirmDelete) {
                CinemaAlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = stringResource(R.string.profile_delete_confirm_title, profile.name),
                    text = { CinemaText(stringResource(R.string.profile_delete_confirm_text), tone = TextTone.Secondary) },
                    danger =
                        DialogAction(stringResource(R.string.profile_delete_button)) {
                            confirmDelete = false
                            viewModel.deleteProfile(profileId)
                            onBack()
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { confirmDelete = false },
                )
            }
        }
    }
}

/** Holds what the top bar's back arrow does, set once the page knows how to apply its name. */
private class LeaveAction(
    var action: () -> Unit,
)

/**
 * A profile's personal rows: name, colour, PIN (a child's own: colour only), Nerd (not on a
 * [child]'s), Look and Playback, with their pickers and the PIN flow. Its page shows them, and
 * Settings shows them for the profile in use (the admin settings plan). Each change applies at
 * once; the caller saves the name, colour, Nerd and Play next episode it holds.
 */
@Composable
internal fun ProfileOwnRows(
    profile: ProfileUi,
    viewModel: ProfilesViewModel,
    stored: ProfileSettings,
    name: String,
    onNameChange: (String) -> Unit,
    colorIndex: Int,
    onColorIndexChange: (Int) -> Unit,
    autoplayNextEpisode: Boolean,
    onAutoplayNextEpisodeChange: (Boolean) -> Unit,
    child: Boolean,
    nerd: Boolean,
    onNerdChange: (Boolean) -> Unit,
) {
    val profileId = profile.id
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val inset = Modifier.padding(horizontal = Spacing.md)
    // The admin-only themes are the admin's.
    val adminView = remember { viewModel.viewerIsAdmin }
    // A child's own page has no Name and no PIN.
    val showsNameAndPin = stored.showsNameAndPin(adminView)
    // The profile's colour theme and Look and Feel: saved on OK in their pickers.
    var themeId by remember(profileId) { mutableStateOf(viewModel.themeOf(profileId)) }
    var uiStyleId by remember(profileId) { mutableStateOf(viewModel.uiStyleOf(profileId)) }
    var posterBackdrop by remember(profileId) { mutableStateOf(viewModel.posterBackdropOf(profileId)) }
    // The profile's accent colour: used only under Custom; a packaged UI theme has its own accent.
    var accentId by remember(profileId) { mutableStateOf(viewModel.accentOf(profileId)) }
    // A packaged UI theme sets the colour theme and the Look and Feel (the UI themes plan).
    var uiThemeId by remember(profileId) { mutableStateOf(viewModel.uiThemeOf(profileId)) }
    val lookLocked = uiThemeId != UiThemes.CUSTOM
    var choosingUiTheme by rememberSaveable { mutableStateOf(false) }
    if (choosingUiTheme) {
        // Each UI theme's colour theme and Look; Custom is the profile's own (as last saved).
        val looks =
            mapOf(UiThemes.CUSTOM to (themeId to uiStyleId)) +
                packagedUiThemesFor(adminView, uiThemeId).associate { it.id to (it.themeId to it.uiStyleId) }
        SettingsPickerDialog(
            title = stringResource(R.string.ui_theme_title),
            options = looks.keys.map { stringResource(uiThemeNameRes(it)) to it }.sortedAsUiThemes({ it.second }, { it.first }),
            selected = uiThemeId,
            // Each row in its theme's font and accent, with its colours beside it.
            preview = { id -> looks[id]?.let { PaletteSwatches(paletteById(it.first)) } },
            inLook = { id, row -> looks[id]?.let { ProvideLookAndAccent(it.first, it.second, row) } ?: row() },
            // The dialog takes the marked theme; OK saves it.
            previewIn = { id, dialog ->
                looks[id]?.let {
                    PreviewTheme(
                        it.first,
                        it.second,
                        if (id ==
                            UiThemes.CUSTOM
                        ) {
                            accentId
                        } else {
                            AccentColours.THEME_DEFAULT
                        },
                        dialog,
                    )
                }
                    ?: dialog()
            },
            onSelect = { id ->
                uiThemeId = id
                viewModel.setUiTheme(profileId, id)
                themeId = viewModel.themeOf(profileId)
                uiStyleId = viewModel.uiStyleOf(profileId)
                choosingUiTheme = false
            },
            onDismiss = { choosingUiTheme = false },
        )
    }
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    var choosingLook by rememberSaveable { mutableStateOf(false) }
    if (choosingTheme) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_theme_section_title),
            // Alphabetical in the app's language.
            options =
                palettesFor(adminView, themeId)
                    .map {
                        stringResource(it.nameRes) to it.id
                    }.sortedWith(compareBy(Collator.getInstance()) { it.first }),
            selected = themeId,
            preview = { id -> PaletteSwatches(paletteById(id)) },
            previewIn = { id, dialog -> PreviewTheme(id, uiStyleId, accentId, dialog) },
            onSelect = { id ->
                themeId = id
                viewModel.setTheme(profileId, id)
                choosingTheme = false
            },
            onDismiss = { choosingTheme = false },
        )
    }
    if (choosingLook) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_ui_style_section_title),
            options =
                AllUiStyles
                    .map {
                        stringResource(
                            it.nameRes,
                        ) to it.id
                    }.sortedWith(compareBy(Collator.getInstance()) { it.first }),
            selected = uiStyleId,
            // Each row drawn in its own Look: font, corners, focus.
            inLook = { id, row -> ProvideLook(styleById(id), row) },
            previewIn = { id, dialog -> PreviewTheme(themeId, id, accentId, dialog) },
            onSelect = { id ->
                uiStyleId = id
                viewModel.setUiStyle(profileId, id)
                choosingLook = false
            },
            onDismiss = { choosingLook = false },
        )
    }
    var choosingAccent by rememberSaveable { mutableStateOf(false) }
    if (choosingAccent) {
        SettingsPickerDialog(
            title = stringResource(R.string.accent_colour_title),
            options = AccentColours.ids.map { stringResource(AccentColours.nameRes(it)) to it },
            selected = accentId,
            // Each choice as a dot of the accent it gives on this theme; the chosen one has a check mark.
            // A tap saves it at once, so the app shows it.
            preview = { id ->
                AccentSwatch(paletteById(themeId).withAccent(id), selected = id == accentId, size = MobileDimensions.iconLarge)
            },
            onSelect = { id ->
                accentId = id
                viewModel.setAccent(profileId, id)
                choosingAccent = false
            },
            onDismiss = { choosingAccent = false },
        )
    }
    // The profile's track languages: saved as they are picked, like the theme.
    var trackLanguages by remember(profileId) { mutableStateOf(viewModel.trackLanguagesOf(profileId)) }
    var choosingAudioLanguage by rememberSaveable { mutableStateOf(false) }
    var choosingSubtitleLanguage by rememberSaveable { mutableStateOf(false) }
    var uiLanguage by remember(profileId) { mutableStateOf(viewModel.uiLanguageOf(profileId)) }
    var choosingUiLanguage by rememberSaveable { mutableStateOf(false) }
    if (choosingUiLanguage) {
        SettingsPickerDialog(
            title = stringResource(R.string.profile_language_title),
            options = profileLanguageChoices(),
            selected = uiLanguage,
            onSelect = { code ->
                uiLanguage = code
                viewModel.setUiLanguage(profileId, code)
                choosingUiLanguage = false
            },
            onDismiss = { choosingUiLanguage = false },
        )
    }
    if (choosingAudioLanguage) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_audio_language_title),
            options = audioLanguageChoices(trackLanguages.audio),
            selected = shownAudioLanguage(trackLanguages.audio),
            onSelect = { code ->
                trackLanguages = trackLanguages.copy(audio = code)
                viewModel.setAudioLanguage(profileId, code)
                choosingAudioLanguage = false
            },
            onDismiss = { choosingAudioLanguage = false },
        )
    }
    if (choosingSubtitleLanguage) {
        SettingsPickerDialog(
            title = stringResource(R.string.settings_subtitle_language_title),
            options = subtitleLanguageChoices(trackLanguages.subtitle),
            selected = trackLanguages.subtitle,
            onSelect = { value ->
                trackLanguages = trackLanguages.copy(subtitle = value)
                viewModel.setSubtitleLanguage(profileId, value)
                choosingSubtitleLanguage = false
            },
            onDismiss = { choosingSubtitleLanguage = false },
        )
    }
    // The PIN row (the profile pin plan): saved as it is set, like the theme.
    val onlyAdmin = remember(profileId, profiles) { viewModel.isLastAdmin(profileId) }
    val pinFlow =
        rememberProfilePinFlow(
            pins = viewModel.pins,
            profileId = profileId,
            own = profile.isActive,
            lastAdmin = stored.admin && onlyAdmin,
        )
    pinFlow.request?.let { request ->
        PinDialog(
            state = rememberPinPromptState(viewModel.pins, request, onDone = pinFlow::promptDone),
            onCancel = pinFlow::cancel,
        )
    }
    if (pinFlow.step == ProfilePinFlow.Step.OPTIONS) {
        CinemaAlertDialog(
            onDismissRequest = pinFlow::cancel,
            title = stringResource(R.string.profile_pin_title),
            // As on TV: Change PIN the main action, Remove PIN the danger one (it asks to confirm).
            main = DialogAction(stringResource(R.string.profile_pin_change), onClick = pinFlow::change),
            danger = DialogAction(stringResource(R.string.profile_pin_remove), onClick = pinFlow::remove),
            cancel = DialogAction(stringResource(R.string.common_cancel), onClick = pinFlow::cancel),
        )
    }
    if (pinFlow.step == ProfilePinFlow.Step.CONFIRM_REMOVE) {
        // The last Admin PIN with a child profile: the child lock stops too, on every linked device.
        val lastAdminPin = remember(profileId, profiles) { viewModel.isLastAdminPin(profileId) }
        CinemaAlertDialog(
            onDismissRequest = pinFlow::cancel,
            title = stringResource(R.string.profile_pin_remove_confirm_title),
            text = {
                CinemaText(
                    listOfNotNull(
                        stringResource(R.string.profile_pin_remove_confirm_text),
                        if (SwitchLock.ON && lastAdminPin) stringResource(R.string.profile_pin_remove_last_admin) else null,
                    ).joinToString(" "),
                    tone = TextTone.Secondary,
                )
            },
            danger = DialogAction(stringResource(R.string.profile_pin_remove), onClick = pinFlow::confirmRemove),
            cancel = DialogAction(stringResource(R.string.common_cancel), onClick = pinFlow::cancel),
        )
    }
    // The profile: name, colour, PIN (a child's own page: colour only).
    Column(modifier = inset, verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm)) {
        if (showsNameAndPin) {
            ProfileNameField(name = name, onNameChange = onNameChange, showError = name.isBlank())
        }
        ProfileColourPicker(colorIndex = colorIndex, onPick = onColorIndexChange)
    }
    if (showsNameAndPin) {
        SettingsListRow(
            title = stringResource(R.string.profile_pin_title),
            summary =
                stringResource(if (pinFlow.hasPin) R.string.profile_pin_on else R.string.profile_pin_off) + " · " +
                    stringResource(R.string.profile_pin_desc),
            onClick = pinFlow::start,
        )
    }
    // Nerd (the Nerd role plan): never a child's; an Admin sets it on any grown-up, a grown-up on
    // itself, without the PIN.
    if (!child) {
        CinemaSwitchRow(
            label = stringResource(R.string.profile_nerd_title),
            supportingText = stringResource(R.string.profile_nerd_desc),
            checked = nerd,
            onCheckedChange = onNerdChange,
            enabled = adminView || profile.isActive,
            modifier = inset,
        )
    }

    SettingsListRow(
        title = stringResource(R.string.profile_language_title),
        summary = profileLanguageLabel(uiLanguage) + " · " + stringResource(R.string.profile_language_desc),
        onClick = { choosingUiLanguage = true },
    )
    SettingsGroupHeader(stringResource(R.string.profile_section_look))
    SettingsListRow(
        title = stringResource(R.string.ui_theme_title),
        summary = stringResource(uiThemeNameRes(uiThemeId)) + " · " + stringResource(R.string.ui_theme_desc),
        onClick = { choosingUiTheme = true },
    )
    SettingsListRow(
        title = stringResource(R.string.settings_theme_section_title),
        summary = AllPalettes.firstOrNull { it.id == themeId }?.let { stringResource(it.nameRes) } ?: themeId,
        onClick = { choosingTheme = true },
        enabled = !lookLocked,
    )
    SettingsListRow(
        title = stringResource(R.string.settings_ui_style_section_title),
        summary = AllUiStyles.firstOrNull { it.id == uiStyleId }?.let { stringResource(it.nameRes) } ?: uiStyleId,
        onClick = { choosingLook = true },
        enabled = !lookLocked,
    )
    val shownAccentId = if (lookLocked) AccentColours.THEME_DEFAULT else accentId
    SettingsListRow(
        title = stringResource(R.string.accent_colour_title),
        summary = stringResource(AccentColours.nameRes(shownAccentId)) + " · " + stringResource(R.string.accent_colour_desc),
        leading = { AccentSwatch(paletteById(themeId).withAccent(shownAccentId), selected = false, size = MobileDimensions.iconMedium) },
        onClick = { choosingAccent = true },
        enabled = !lookLocked,
    )
    CinemaSwitchRow(
        label = stringResource(R.string.profile_poster_backdrop_title),
        supportingText = stringResource(R.string.profile_poster_backdrop_desc),
        checked = posterBackdrop,
        onCheckedChange = {
            posterBackdrop = it
            viewModel.setPosterBackdrop(profileId, it)
        },
        modifier = inset,
    )

    SettingsGroupHeader(stringResource(R.string.settings_playback_section_title))
    CinemaSwitchRow(
        label = stringResource(R.string.settings_autoplay_next_episode_title),
        checked = autoplayNextEpisode,
        onCheckedChange = onAutoplayNextEpisodeChange,
        modifier = inset,
    )
    SettingsListRow(
        title = stringResource(R.string.settings_audio_language_title),
        summary =
            trackLanguageLabel(shownAudioLanguage(trackLanguages.audio)) + " · " + stringResource(R.string.settings_audio_language_desc),
        onClick = { choosingAudioLanguage = true },
    )
    SettingsListRow(
        title = stringResource(R.string.settings_subtitle_language_title),
        summary = trackLanguageLabel(trackLanguages.subtitle),
        onClick = { choosingSubtitleLanguage = true },
    )
    // Only for a subtitle language: with Stream Default or Off, the switch does nothing.
    if (isSubtitleLanguage(trackLanguages.subtitle)) {
        CinemaSwitchRow(
            label = stringResource(R.string.settings_subtitles_other_audio_title),
            checked = trackLanguages.subtitlesOtherAudioOnly,
            onCheckedChange = {
                trackLanguages = trackLanguages.copy(subtitlesOtherAudioOnly = it)
                viewModel.setSubtitlesOtherAudioOnly(profileId, it)
            },
            modifier = inset,
        )
    }
}

/**
 * Settings' Your Profile: the personal rows of the profile in use, in place of a page of their own.
 * Each change applies at once; the name when Settings is left (a blank one is dropped, the old name
 * kept), as on the page. The caller keys it by [profile]'s id.
 */
@Composable
internal fun YourProfileRows(
    profile: ProfileUi,
    viewModel: ProfilesViewModel,
) {
    val stored = remember { viewModel.settingsOf(profile.id) }
    // Follow a change made elsewhere (Admin → Profiles → this profile), so leaving Settings does not
    // write an old name or colour back.
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    var colorIndex by remember(profile.colorIndex) { mutableIntStateOf(profile.colorIndex) }
    var autoplayNextEpisode by remember { mutableStateOf(stored.autoplayNextEpisode) }
    // The stored flag, followed: a change from Admin → Profiles, or from another device, shows here,
    // and a later change of colour or name does not write an old value back.
    val context = LocalContext.current.applicationContext
    val storedNerd by remember(context) { AppSettings(context).observeNerdMode() }.collectAsStateWithLifecycle(stored.nerd)
    var nerd by remember(storedNerd) { mutableStateOf(storedNerd) }
    val apply = {
        viewModel.updateProfile(
            profile.id,
            name.trim().ifEmpty { profile.name },
            colorIndex,
            viewModel.settingsOf(profile.id).copy(autoplayNextEpisode = autoplayNextEpisode, nerd = nerd),
        )
    }
    // The last composition's: the name as typed, against the name as saved.
    val saveName by rememberUpdatedState { if (name.isNotBlank() && name.trim() != profile.name) apply() }
    DisposableEffect(Unit) { onDispose { saveName() } }
    Column(verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm)) {
        ProfileOwnRows(
            profile = profile,
            viewModel = viewModel,
            stored = stored,
            name = name,
            onNameChange = { name = it },
            colorIndex = colorIndex,
            onColorIndexChange = {
                colorIndex = it
                apply()
            },
            autoplayNextEpisode = autoplayNextEpisode,
            onAutoplayNextEpisodeChange = {
                autoplayNextEpisode = it
                apply()
            },
            child = stored.child,
            nerd = nerd,
            onNerdChange = {
                nerd = it
                apply()
            },
        )
    }
}
