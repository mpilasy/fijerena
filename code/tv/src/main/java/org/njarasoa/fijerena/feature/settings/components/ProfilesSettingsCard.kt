@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.njarasoa.fijerena.feature.settings.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import org.njarasoa.fijerena.core.network.UiThemes
import org.njarasoa.fijerena.core.network.profile.ProfilePins
import org.njarasoa.fijerena.core.network.profile.SwitchLock
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.AccentSwatch
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.PaletteSwatches
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.ProfileAvatar
import org.njarasoa.fijerena.core.ui.components.ProfilePinFlow
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.profileColourName
import org.njarasoa.fijerena.core.ui.components.profileLanguageChoices
import org.njarasoa.fijerena.core.ui.components.profileLanguageLabel
import org.njarasoa.fijerena.core.ui.components.rememberPinPromptState
import org.njarasoa.fijerena.core.ui.components.rememberProfilePinFlow
import org.njarasoa.fijerena.core.ui.home.SourceChoice
import org.njarasoa.fijerena.core.ui.theme.AccentColours
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaAccent
import org.njarasoa.fijerena.core.ui.theme.CinemaAccentLight
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaError
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaProfileColors
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTextSecondary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.theme.packagedUiThemesFor
import org.njarasoa.fijerena.core.ui.theme.paletteById
import org.njarasoa.fijerena.core.ui.theme.sortedAsUiThemes
import org.njarasoa.fijerena.core.ui.theme.uiThemeNameRes
import org.njarasoa.fijerena.core.ui.theme.withAccent
import org.njarasoa.fijerena.core.ui.utils.audioLanguageChoices
import org.njarasoa.fijerena.core.ui.utils.isSubtitleLanguage
import org.njarasoa.fijerena.core.ui.utils.shownAudioLanguage
import org.njarasoa.fijerena.core.ui.utils.subtitleLanguageChoices
import org.njarasoa.fijerena.core.ui.utils.trackLanguageLabel
import org.njarasoa.fijerena.core.ui.viewmodels.FilterSource
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileSourceUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.feature.provider.components.CategoryFilterDialog
import org.njarasoa.fijerena.feature.provider.components.ConfirmActionDialog
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.ReadOnlyFieldWithEdit
import org.njarasoa.fijerena.ui.components.TvIcon
import org.njarasoa.fijerena.ui.components.TvPinDialog
import org.njarasoa.fijerena.ui.components.TvSourceChooserDialog
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaButtonArea
import org.njarasoa.fijerena.ui.components.buttons.CinemaDangerButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaPrimaryButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaSecondaryButton
import org.njarasoa.fijerena.ui.components.buttons.TvIconAction
import org.njarasoa.fijerena.ui.components.cards.TvCard
import org.njarasoa.fijerena.ui.components.cards.TvCardLooks
import org.njarasoa.fijerena.ui.components.input.TvInputListItem
import org.njarasoa.fijerena.ui.components.input.TvSwitchRow
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.theme.ProvideLookAndAccent
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.ThemePreview
import org.njarasoa.fijerena.ui.theme.TvDimensions
import org.njarasoa.fijerena.ui.theme.scaled

/**
 * Settings → Admin → Profiles: the profile rows (OK opens the profile's page, [onEdit]) and Add profile.
 * See the live sync plan → User profiles.
 */
@Composable
fun ProfilesSettingsCard(
    profiles: List<ProfileUi>,
    message: String?,
    newProfileColorIndex: () -> Int,
    onAdd: (name: String, colorIndex: Int, child: Boolean, nerd: Boolean) -> Unit,
    onEdit: (ProfileUi) -> Unit,
    onDismissMessage: () -> Unit,
    scale: Float,
    /** Goes on the card's first focusable (the first profile row, else Add profile) — the pane's entry row. */
    firstRowModifier: Modifier = Modifier,
    /** Goes on each profile row: where Back from its page lands. */
    rowModifier: (ProfileUi) -> Modifier = { Modifier },
    /**
     * Set when a child profile exists and no Admin has a PIN ([ProfilesViewModel.needsAdminPin]):
     * a first row offers the profile in use a PIN, chosen here with these [pins].
     */
    pinNudge: ProfilePins? = null,
    /** The profile in use is the only Admin: choosing its PIN warns how hard a forgotten one is. */
    pinNudgeLastAdmin: Boolean = false,
    /** No Admin has a PIN: see [ProfileAddDialog]. */
    noAdminPin: Boolean = false,
) {
    var adding by remember { mutableStateOf(false) }
    var choosingPin by remember { mutableStateOf(false) }
    var pinChosen by remember { mutableStateOf(false) }
    val nudgeFor = profiles.firstOrNull { it.isActive }?.takeIf { pinNudge != null && !pinChosen }
    // The nudge row goes once its PIN is chosen, and it had the focus: the first profile takes it.
    val firstProfile = remember { FocusRequester() }
    LaunchedEffect(pinChosen) {
        if (pinChosen) runCatching { firstProfile.requestFocus() }
    }

    // Admin's Profiles header names the card: no title of its own.
    SettingsSection(description = stringResource(R.string.settings_profiles_description)) {
        if (nudgeFor != null) {
            SettingsRow(
                title = stringResource(R.string.settings_pin_nudge_title),
                description = stringResource(R.string.settings_pin_nudge_desc),
                onClick = { choosingPin = true },
                modifier = firstRowModifier,
                leading = {
                    TvIcon(
                        imageVector = CinemaIcons.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(TvDimensions.iconMedium),
                    )
                },
            )
        }
        profiles.forEachIndexed { index, profile ->
            SettingsRow(
                title = profile.name,
                description = if (profile.isActive) stringResource(R.string.settings_profiles_active_marker) else null,
                onClick = {
                    onDismissMessage()
                    onEdit(profile)
                },
                modifier =
                    (if (index == 0 && nudgeFor == null) firstRowModifier else Modifier)
                        .then(if (index == 0) Modifier.focusRequester(firstProfile) else Modifier)
                        .then(rowModifier(profile)),
                leading = {
                    ProfileAvatar(
                        name = profile.name,
                        colorIndex = profile.colorIndex,
                        size = TvDimensions.iconMedium,
                        initialRole = TextRole.Label,
                    )
                },
            )
        }
        if (message != null) {
            CinemaText(message, role = TextRole.Body, tone = TextTone.Danger)
        }
        // Add is an icon action at the end of the list it adds to, as on every Settings page.
        TvIconAction(
            onClick = {
                onDismissMessage()
                adding = true
            },
            icon = CinemaIcons.Add,
            label = stringResource(R.string.settings_profiles_add),
            modifier = if (profiles.isEmpty()) firstRowModifier else Modifier,
        )
    }

    if (choosingPin && nudgeFor != null && pinNudge != null) {
        val prompt =
            rememberPinPromptState(
                pinNudge,
                PinRequest.Choose(nudgeFor.id, if (pinNudgeLastAdmin) stringResource(R.string.pin_last_admin_warning) else null),
            ) {
                choosingPin = false
                pinChosen = true
            }
        TvPinDialog(state = prompt, onCancel = { choosingPin = false })
    }

    if (adding) {
        ProfileAddDialog(
            initialColorIndex = remember { newProfileColorIndex() },
            onSave = { name, color, child, nerd ->
                onAdd(name, color, child, nerd)
                adding = false
            },
            onDismiss = { adding = false },
            scale = scale,
            noAdminPin = noAdminPin,
            // Admin's card: an Admin adds a Nerd (ProfileRules).
            nerdSwitch = true,
        )
    }
}

/**
 * A profile's page, in place of the Profiles group's rows (D8): name, colour, its own Admin flag
 * and Play next episode automatically, Sources › (with two or more sources), Content filters ›
 * (this profile's, on one of its Xtream sources, picked first when it has several; O4 of
 * the multi-source search history plan), Switch to this profile, and Delete
 * last. Every change applies at once; the name when the page is left (Left or Back). Content
 * filters are saved by their own editor's Save.
 *
 * Your Profile shows the page of the profile in use: [focusOnOpen] false leaves focus on the
 * Settings rail, and entering the pane lands on [entryModifier] (the name row); [title] reads "Your
 * profile" there. [adminRows] (Child, Admin, Sources, Content filters, a kid's Favourites and
 * Parental controls) shows only in Admin → Profiles (the admin settings plan, AS-D1).
 *
 * [canAddProfile] (a grown-up's own page, not an Admin) adds an Add profile row above Switch and
 * Delete; the new profile is not opened, as only an Admin edits another one.
 */
@Composable
fun ProfileEditPane(
    profile: ProfileUi,
    viewModel: ProfilesViewModel,
    canDelete: Boolean,
    onSaved: () -> Unit,
    onSwitch: () -> Unit,
    onDeleted: () -> Unit,
    onBack: () -> Unit,
    scale: Float,
    /** The profile in use is an Admin: the Admin themes show. */
    adminView: Boolean = true,
    /** The page is Admin's (Admin → Profiles): the Admin rows show. */
    adminRows: Boolean = adminView,
    focusOnOpen: Boolean = true,
    entryModifier: Modifier = Modifier,
    title: String = stringResource(R.string.profile_dialog_edit_title),
    /** A child's page, admin view: "Parental controls ›" opens that group (the page is saved first). */
    onParentalControls: () -> Unit = {},
    canAddProfile: Boolean = false,
) {
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var colorIndex by rememberSaveable(profile.id) { mutableIntStateOf(profile.colorIndex) }
    val stored = remember(profile.id) { viewModel.settingsOf(profile.id) }
    var admin by rememberSaveable(profile.id) { mutableStateOf(stored.admin) }
    var autoplayNextEpisode by rememberSaveable(profile.id) { mutableStateOf(stored.autoplayNextEpisode) }
    var child by rememberSaveable(profile.id) { mutableStateOf(stored.child) }
    var nerd by rememberSaveable(profile.id) { mutableStateOf(stored.nerd) }
    // A child's own page has no Name and no PIN; the page then starts on Colour.
    val showsNameAndPin = stored.showsNameAndPin(adminView)
    var showNameError by remember { mutableStateOf(false) }
    // Every change applies at once, as in the rest of Settings; the name when the page is left
    // (a blank one is dropped, the old name kept).
    val apply = {
        viewModel.updateProfile(
            profile.id,
            name.trim().ifEmpty { profile.name },
            colorIndex,
            stored.copy(admin = admin, autoplayNextEpisode = autoplayNextEpisode, child = child, nerd = nerd),
        )
    }
    val leave = {
        apply()
        onSaved()
    }
    var choosingColour by rememberSaveable { mutableStateOf(false) }
    var returnToColour by remember { mutableStateOf(false) }
    // The profile's colour theme and Look and Feel: saved as they are picked, like its sources.
    var themeId by remember(profile.id) { mutableStateOf(viewModel.themeOf(profile.id)) }
    var uiStyleId by remember(profile.id) { mutableStateOf(viewModel.uiStyleOf(profile.id)) }
    var posterBackdrop by remember(profile.id) { mutableStateOf(viewModel.posterBackdropOf(profile.id)) }
    // The profile's accent colour: used only under Custom; a packaged UI theme has its own accent.
    var accentId by remember(profile.id) { mutableStateOf(viewModel.accentOf(profile.id)) }
    var choosingAccent by rememberSaveable { mutableStateOf(false) }
    var returnToAccent by remember { mutableStateOf(false) }
    val accentFocus = remember { FocusRequester() }
    // The profile's track languages: saved as they are picked, like the theme.
    var trackLanguages by remember(profile.id) { mutableStateOf(viewModel.trackLanguagesOf(profile.id)) }
    var uiLanguage by remember(profile.id) { mutableStateOf(viewModel.uiLanguageOf(profile.id)) }
    var choosingAudioLanguage by rememberSaveable { mutableStateOf(false) }
    var choosingSubtitleLanguage by rememberSaveable { mutableStateOf(false) }
    var returnToAudioLanguage by remember { mutableStateOf(false) }
    var returnToSubtitleLanguage by remember { mutableStateOf(false) }
    var choosingUiLanguage by rememberSaveable { mutableStateOf(false) }
    var returnToUiLanguage by remember { mutableStateOf(false) }
    val uiLanguageFocus = remember { FocusRequester() }
    val audioLanguageFocus = remember { FocusRequester() }
    val subtitleLanguageFocus = remember { FocusRequester() }
    // A packaged UI theme sets the colour theme and the Look and Feel (the UI themes plan).
    var uiThemeId by remember(profile.id) { mutableStateOf(viewModel.uiThemeOf(profile.id)) }
    val lookLocked = uiThemeId != UiThemes.CUSTOM
    var choosingUiTheme by rememberSaveable { mutableStateOf(false) }
    var returnToUiTheme by remember { mutableStateOf(false) }
    val uiThemeFocus = remember { FocusRequester() }
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    var choosingLook by rememberSaveable { mutableStateOf(false) }
    var returnToTheme by remember { mutableStateOf(false) }
    var returnToLook by remember { mutableStateOf(false) }
    val themeFocus = remember { FocusRequester() }
    val lookFocus = remember { FocusRequester() }
    var choosingSources by rememberSaveable { mutableStateOf(false) }
    var returnToSources by remember { mutableStateOf(false) }
    // A child profile's Favourites pane (kids' Home plan, Phase 3), and how many it has.
    var choosingFavorites by rememberSaveable { mutableStateOf(false) }
    var returnToFavorites by remember { mutableStateOf(false) }
    val favoritesFocus = remember { FocusRequester() }
    var favoriteCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(profile.id, child, choosingFavorites) {
        if (child && adminRows && !choosingFavorites) favoriteCount = viewModel.favoritesOf(profile.id).size
    }
    var editingFilters by remember { mutableStateOf<Pair<FilterSource, CategoryFilters>?>(null) }
    var choosingFiltersSource by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val addFocus = remember { FocusRequester() }
    // Set when a dialog opened from the page closes: focus goes back to the row that opened it.
    var refocus by remember { mutableStateOf<FocusRequester?>(null) }
    val nameFocus = remember { FocusRequester() }
    val colourFocus = remember { FocusRequester() }
    val filtersFocus = remember { FocusRequester() }
    val sourcesFocus = remember { FocusRequester() }
    val deleteFocus = remember { FocusRequester() }
    val pinFocus = remember { FocusRequester() }
    val childFocus = remember { FocusRequester() }
    val setPinFocus = remember { FocusRequester() }
    // "Set a PIN ›" under the Child switch: the PIN of the Admin profile in use.
    var choosingAdminPin by remember { mutableStateOf(false) }
    // The PIN row (the profile pin plan): saved as it is set, like the theme.
    val everyone by viewModel.profiles.collectAsStateWithLifecycle()
    val onlyAdmin = remember(profile.id, everyone) { viewModel.isLastAdmin(profile.id) }
    val pinFlow =
        rememberProfilePinFlow(
            pins = viewModel.pins,
            profileId = profile.id,
            own = profile.isActive,
            lastAdmin = stored.admin && onlyAdmin,
        )

    // Content filters act on Xtream catalogues only (as they did in Edit Source).
    val filterSources by remember(profile.id) { viewModel.filterSources(profile.id) }.collectAsStateWithLifecycle(emptyList())
    val editFilters = { source: FilterSource ->
        viewModel.loadCategoryFilters(source.id, profile.id) { editingFilters = source to it }
    }
    val sources by remember(profile.id) { viewModel.profileSources(profile.id) }.collectAsStateWithLifecycle(emptyList())

    if (choosingColour) {
        SettingsPickerPane(
            title = stringResource(R.string.profile_color_label),
            options =
                CinemaProfileColors.palette.indices.map { index ->
                    PickerOption(
                        label = profileColourName(index),
                        value = index,
                        preview = { ColourDot(index, scale) },
                    )
                },
            selectedValue = colorIndex,
            onPick = {
                colorIndex = it
                apply()
            },
            onBack = {
                returnToColour = true
                choosingColour = false
            },
        )
    } else if (choosingAudioLanguage) {
        SettingsPickerPane(
            title = stringResource(R.string.settings_audio_language_title),
            options = audioLanguageChoices(trackLanguages.audio).map { (label, code) -> PickerOption(label, code) },
            selectedValue = shownAudioLanguage(trackLanguages.audio),
            onPick = {
                trackLanguages = trackLanguages.copy(audio = it)
                viewModel.setAudioLanguage(profile.id, it)
            },
            onBack = {
                returnToAudioLanguage = true
                choosingAudioLanguage = false
            },
        )
    } else if (choosingSubtitleLanguage) {
        SettingsPickerPane(
            title = stringResource(R.string.settings_subtitle_language_title),
            options = subtitleLanguageChoices(trackLanguages.subtitle).map { (label, value) -> PickerOption(label, value) },
            selectedValue = trackLanguages.subtitle,
            onPick = {
                trackLanguages = trackLanguages.copy(subtitle = it)
                viewModel.setSubtitleLanguage(profile.id, it)
            },
            onBack = {
                returnToSubtitleLanguage = true
                choosingSubtitleLanguage = false
            },
        )
    } else if (choosingUiLanguage) {
        SettingsPickerPane(
            title = stringResource(R.string.profile_language_title),
            options = profileLanguageChoices().map { (label, code) -> PickerOption(label, code) },
            selectedValue = uiLanguage,
            onPick = {
                uiLanguage = it
                viewModel.setUiLanguage(profile.id, it)
            },
            onBack = {
                returnToUiLanguage = true
                choosingUiLanguage = false
            },
        )
    } else if (choosingUiTheme) {
        // Each UI theme's colour theme and Look; Custom is the profile's own (as last saved).
        val looks =
            mapOf(UiThemes.CUSTOM to (themeId to uiStyleId)) +
                packagedUiThemesFor(adminView, uiThemeId).associate { it.id to (it.themeId to it.uiStyleId) }
        SettingsPickerPane(
            title = stringResource(R.string.ui_theme_title),
            options =
                looks
                    .map { (id, look) ->
                        // Each row in its theme's font and accent, with its colours beside it.
                        PickerOption(
                            stringResource(uiThemeNameRes(id)),
                            id,
                            preview = { PaletteSwatches(paletteById(look.first)) },
                            inLook = { ProvideLookAndAccent(look.first, look.second, it) },
                        )
                    }.sortedAsUiThemes({ it.value }, { it.label }),
            selectedValue = uiThemeId,
            // The pane previews the focused UI theme; the app's theme changes only on OK.
            paneLook = { id, content ->
                looks[id]?.let {
                    ThemePreview(
                        it.first,
                        it.second,
                        if (id ==
                            UiThemes.CUSTOM
                        ) {
                            accentId
                        } else {
                            AccentColours.THEME_DEFAULT
                        },
                        content,
                    )
                }
                    ?: content()
            },
            onPick = {
                uiThemeId = it
                viewModel.setUiTheme(profile.id, it)
                themeId = viewModel.themeOf(profile.id)
                uiStyleId = viewModel.uiStyleOf(profile.id)
            },
            onBack = {
                returnToUiTheme = true
                choosingUiTheme = false
            },
        )
    } else if (choosingTheme) {
        ThemePickerPane(
            selectedThemeId = themeId,
            admin = adminView,
            onPick = {
                themeId = it
                viewModel.setTheme(profile.id, it)
            },
            onBack = {
                returnToTheme = true
                choosingTheme = false
            },
        )
    } else if (choosingLook) {
        UiStylePickerPane(
            selectedUiStyleId = uiStyleId,
            onPick = {
                uiStyleId = it
                viewModel.setUiStyle(profile.id, it)
            },
            onBack = {
                returnToLook = true
                choosingLook = false
            },
        )
    } else if (choosingAccent) {
        SettingsPickerPane(
            title = stringResource(R.string.accent_colour_title),
            options =
                AccentColours.ids.map { id ->
                    // Each choice as a dot of the accent it gives on this theme; the chosen one has a check mark.
                    PickerOption(
                        stringResource(AccentColours.nameRes(id)),
                        id,
                        preview = {
                            AccentSwatch(
                                paletteById(themeId).withAccent(id),
                                selected = id == accentId,
                                size = TvDimensions.iconMedium.scaled(scale),
                            )
                        },
                    )
                },
            selectedValue = accentId,
            // The pane previews the focused accent; the app's theme changes only on OK.
            paneLook = { id, content -> ThemePreview(themeId, uiStyleId, id, content) },
            onPick = {
                accentId = it
                viewModel.setAccent(profile.id, it)
            },
            onBack = {
                returnToAccent = true
                choosingAccent = false
            },
        )
    } else if (choosingFavorites) {
        ProfileFavoritesPane(
            profile = profile,
            viewModel = viewModel,
            onBack = {
                returnToFavorites = true
                choosingFavorites = false
            },
        )
    } else if (choosingSources) {
        ProfileSourcesPane(
            sources = sources,
            onToggle = { key, on -> viewModel.setProfileSource(profile.id, sources, key, on) },
            onBack = {
                returnToSources = true
                choosingSources = false
            },
        )
    } else {
        LaunchedEffect(Unit) {
            val target =
                when {
                    returnToColour -> colourFocus
                    returnToUiLanguage -> uiLanguageFocus
                    returnToAudioLanguage -> audioLanguageFocus
                    returnToSubtitleLanguage -> subtitleLanguageFocus
                    returnToUiTheme -> uiThemeFocus
                    returnToTheme -> themeFocus
                    returnToLook -> lookFocus
                    returnToAccent -> accentFocus
                    returnToSources -> sourcesFocus
                    returnToFavorites -> favoritesFocus
                    focusOnOpen -> if (showsNameAndPin) nameFocus else colourFocus
                    else -> null
                }
            target?.requestFocusWithRetry()
            returnToColour = false
            returnToUiLanguage = false
            returnToAudioLanguage = false
            returnToSubtitleLanguage = false
            returnToUiTheme = false
            returnToTheme = false
            returnToLook = false
            returnToAccent = false
            returnToSources = false
            returnToFavorites = false
        }
        LaunchedEffect(refocus) {
            refocus?.requestFocusWithRetry()
            refocus = null
        }

        // Left and Back leave the page (Left = back one level). Taken in onKeyEvent, after the focused
        // control: the name field keeps Left for its cursor and Back to cancel its edit. A Back whose press
        // the field took is also swallowed on release, or it would close the page too. Shown without focus
        // (focusOnOpen false), Back belongs to the Settings rail until the page has focus.
        var backPressed by remember { mutableStateOf(false) }
        var pageHasFocus by remember { mutableStateOf(false) }
        BackHandler(enabled = focusOnOpen || pageHasFocus, onBack = leave)
        Column(
            modifier =
                Modifier.fillMaxSize().onFocusChanged { pageHasFocus = it.hasFocus }.onKeyEvent { event ->
                    when (event.key) {
                        Key.Back -> {
                            if (event.type == KeyEventType.KeyDown) {
                                backPressed = true
                            } else if (backPressed) {
                                backPressed = false
                                leave()
                            }
                            true
                        }

                        Key.DirectionLeft -> {
                            if (event.type == KeyEventType.KeyDown) leave()
                            true
                        }

                        else -> {
                            false
                        }
                    }
                },
        ) {
            CinemaText(
                "‹ $title",
                modifier = Modifier.padding(horizontal = Spacing.xs),
                role = TextRole.Title,
                tone = TextTone.Primary,
            )
            Spacer(modifier = Modifier.height(Spacing.sm))
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (showsNameAndPin) {
                    ReadOnlyFieldWithEdit(
                        value = name,
                        onValueChange = {
                            name = it
                            showNameError = false
                        },
                        label = stringResource(R.string.profile_name_label),
                        keyboardOptions = FieldKeyboards.Name,
                        modifier = entryModifier,
                        editButtonFocusRequester = nameFocus,
                    )
                }
                if (showNameError) {
                    CinemaText(
                        stringResource(R.string.profile_error_name_required),
                        role = TextRole.Body,
                        tone = TextTone.Danger,
                    )
                }
                SettingsRow(
                    title = stringResource(R.string.profile_color_label),
                    description = null,
                    onClick = { choosingColour = true },
                    modifier = if (showsNameAndPin) Modifier else entryModifier,
                    focusRequester = colourFocus,
                    leading = { ColourDot(colorIndex, scale) },
                )
                if (showsNameAndPin) {
                    SettingsRow(
                        title = stringResource(R.string.profile_pin_title),
                        description = stringResource(R.string.profile_pin_desc),
                        value = stringResource(if (pinFlow.hasPin) R.string.profile_pin_on else R.string.profile_pin_off),
                        onClick = pinFlow::start,
                        focusRequester = pinFocus,
                    )
                }
                // Nerd (the Nerd role plan): never a child's; an Admin sets it on any grown-up, a
                // grown-up on itself, without the PIN.
                if (!child) {
                    TvSwitchRow(
                        checked = nerd,
                        onCheckedChange = {
                            nerd = it
                            apply()
                        },
                        label = stringResource(R.string.profile_nerd_title),
                        description = stringResource(R.string.profile_nerd_desc),
                        enabled = adminView || profile.isActive,
                    )
                }
                SettingsRow(
                    title = stringResource(R.string.profile_language_title),
                    description = stringResource(R.string.profile_language_desc),
                    value = profileLanguageLabel(uiLanguage),
                    onClick = { choosingUiLanguage = true },
                    focusRequester = uiLanguageFocus,
                )
                CinemaText(stringResource(R.string.profile_section_look), role = TextRole.Heading, tone = TextTone.Primary)
                SettingsRow(
                    title = stringResource(R.string.ui_theme_title),
                    description = stringResource(R.string.ui_theme_desc),
                    value = stringResource(uiThemeNameRes(uiThemeId)),
                    onClick = { choosingUiTheme = true },
                    focusRequester = uiThemeFocus,
                )
                ThemeSettingsRows(
                    selectedThemeId = themeId,
                    onOpenThemePicker = { choosingTheme = true },
                    selectedUiStyleId = uiStyleId,
                    onOpenUiStylePicker = { choosingLook = true },
                    themeRowFocusRequester = themeFocus,
                    uiStyleRowFocusRequester = lookFocus,
                    enabled = !lookLocked,
                )
                val shownAccentId = if (lookLocked) AccentColours.THEME_DEFAULT else accentId
                SettingsRow(
                    title = stringResource(R.string.accent_colour_title),
                    description = stringResource(R.string.accent_colour_desc),
                    value = stringResource(AccentColours.nameRes(shownAccentId)),
                    onClick = { choosingAccent = true },
                    focusRequester = accentFocus,
                    enabled = !lookLocked,
                    leading = {
                        AccentSwatch(
                            paletteById(themeId).withAccent(shownAccentId),
                            selected = false,
                            size = TvDimensions.iconMedium.scaled(scale),
                        )
                    },
                )
                TvSwitchRow(
                    checked = posterBackdrop,
                    onCheckedChange = {
                        posterBackdrop = it
                        viewModel.setPosterBackdrop(profile.id, it)
                    },
                    label = stringResource(R.string.profile_poster_backdrop_title),
                    description = stringResource(R.string.profile_poster_backdrop_desc),
                )
                CinemaText(stringResource(R.string.settings_playback_section_title), role = TextRole.Heading, tone = TextTone.Primary)
                TvSwitchRow(
                    checked = autoplayNextEpisode,
                    onCheckedChange = {
                        autoplayNextEpisode = it
                        apply()
                    },
                    label = stringResource(R.string.settings_autoplay_next_episode_title),
                    description = stringResource(R.string.settings_autoplay_next_episode_desc),
                )
                SettingsRow(
                    title = stringResource(R.string.settings_audio_language_title),
                    description = stringResource(R.string.settings_audio_language_desc),
                    value = trackLanguageLabel(shownAudioLanguage(trackLanguages.audio)),
                    onClick = { choosingAudioLanguage = true },
                    focusRequester = audioLanguageFocus,
                )
                SettingsRow(
                    title = stringResource(R.string.settings_subtitle_language_title),
                    description = null,
                    value = trackLanguageLabel(trackLanguages.subtitle),
                    onClick = { choosingSubtitleLanguage = true },
                    focusRequester = subtitleLanguageFocus,
                )
                // Only for a subtitle language: with Stream Default or Off, the switch does nothing.
                if (isSubtitleLanguage(trackLanguages.subtitle)) {
                    TvSwitchRow(
                        checked = trackLanguages.subtitlesOtherAudioOnly,
                        onCheckedChange = {
                            trackLanguages = trackLanguages.copy(subtitlesOtherAudioOnly = it)
                            viewModel.setSubtitlesOtherAudioOnly(profile.id, it)
                        },
                        label = stringResource(R.string.settings_subtitles_other_audio_title),
                    )
                }
                // The admin's rows: Admin for this profile, its sources and its content filters (the parental
                // control).
                if (adminRows) {
                    CinemaText(stringResource(R.string.profile_section_admin), role = TextRole.Heading, tone = TextTone.Primary)
                }
                if (adminRows) {
                    // There is always an Admin: the only one can't turn it off, nor be a child's.
                    val listed by viewModel.profiles.collectAsStateWithLifecycle()
                    val lastAdmin = remember(profile.id, listed) { viewModel.isLastAdmin(profile.id) }
                    TvSwitchRow(
                        checked = child,
                        onCheckedChange = {
                            child = it
                            if (it) {
                                admin = false
                                nerd = false
                            }
                            apply()
                        },
                        label = stringResource(R.string.profile_child_title),
                        description =
                            stringResource(
                                if (admin && lastAdmin) R.string.profile_child_last_admin else R.string.profile_child_desc,
                            ),
                        enabled = !(admin && lastAdmin),
                        modifier = Modifier.focusRequester(childFocus),
                    )
                    // No Admin has a PIN, so the child lock does nothing: the admin in use sets one here.
                    if (SwitchLock.ON && child && viewModel.adminPinHolders().isEmpty()) {
                        SettingsRow(
                            title = stringResource(R.string.profile_child_set_pin),
                            description = stringResource(R.string.profile_child_no_pin_warning),
                            onClick = { choosingAdminPin = true },
                            focusRequester = setPinFocus,
                        )
                    }
                    // What a child's Home shows: filled here, not by the child.
                    if (child) {
                        SettingsRow(
                            title = stringResource(R.string.profile_favorites_title),
                            description = stringResource(R.string.profile_favorites_row_desc),
                            value = favoriteCount?.toString(),
                            onClick = { choosingFavorites = true },
                            focusRequester = favoritesFocus,
                        )
                    }
                    // A child profile (adult categories hidden) is never Admin.
                    if (!child) {
                        TvSwitchRow(
                            checked = admin,
                            onCheckedChange = {
                                admin = it
                                apply()
                            },
                            label = stringResource(R.string.settings_admin_title),
                            description =
                                stringResource(
                                    if (lastAdmin) R.string.settings_admin_last else R.string.settings_admin_desc,
                                ),
                            enabled = !lastAdmin,
                        )
                    }
                }
                // With one source there is nothing to choose: it stays on.
                // Sources and Content filters (the parental control) are admin-only.
                if (adminRows && sources.size > 1) {
                    SettingsRow(
                        title = stringResource(R.string.profile_sources_title),
                        description = null,
                        value = stringResource(R.string.profile_sources_count_format, sources.count { it.isOn }, sources.size),
                        onClick = { choosingSources = true },
                        focusRequester = sourcesFocus,
                    )
                }
                if (adminRows && filterSources.isNotEmpty()) {
                    SettingsRow(
                        title = stringResource(R.string.profile_content_filters_title),
                        description = stringResource(R.string.provider_category_filters_desc),
                        value = filterSources.joinToString { it.name },
                        onClick = {
                            when (val choice = SourceChoice.of(filterSources)) {
                                is SourceChoice.One -> editFilters(choice.source)
                                is SourceChoice.Ask -> choosingFiltersSource = true
                                SourceChoice.None -> Unit
                            }
                        },
                        focusRequester = filtersFocus,
                    )
                }
                // The household's word lists, which decide what every child sees.
                if (adminRows && child) {
                    SettingsRow(
                        title = stringResource(R.string.parental_controls_title),
                        description = stringResource(R.string.profile_parental_controls_desc),
                        onClick = {
                            apply()
                            onParentalControls()
                        },
                    )
                }
                if (canAddProfile) {
                    TvIconAction(
                        onClick = { adding = true },
                        icon = CinemaIcons.Add,
                        label = stringResource(R.string.settings_profiles_add),
                        modifier = Modifier.focusRequester(addFocus),
                    )
                }
                CinemaButtonArea(modifier = Modifier.align(Alignment.End)) {
                    // Switching to the profile already in use would do nothing.
                    if (!profile.isActive) {
                        CinemaSecondaryButton(
                            onClick = {
                                apply()
                                onSwitch()
                            },
                            text = stringResource(R.string.profile_switch_to_button),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // The profile in use and the last one cannot be deleted (ProfileRepository refuses both), so the
                    // button is not offered.
                    if (canDelete) {
                        CinemaDangerButton(
                            onClick = { confirmDelete = true },
                            text = stringResource(R.string.profile_delete_button),
                            modifier = Modifier.fillMaxWidth().focusRequester(deleteFocus),
                        )
                    }
                }
            }
        }

        if (choosingFiltersSource) {
            TvSourceChooserDialog(
                sources = filterSources.map { it.id to it.name },
                onChosen = { id ->
                    choosingFiltersSource = false
                    filterSources.firstOrNull { it.id == id }?.let(editFilters)
                },
                onDismiss = {
                    choosingFiltersSource = false
                    refocus = filtersFocus
                },
            )
        }

        editingFilters?.let { (filtersSource, filters) ->
            CategoryFilterDialog(
                title = stringResource(R.string.provider_section_content_filters_format, filtersSource.name),
                currentFilters = filters,
                onSave = { newFilters ->
                    viewModel.saveCategoryFilters(filtersSource.id, profile.id, newFilters)
                    editingFilters = null
                    refocus = filtersFocus
                },
                onDismiss = {
                    editingFilters = null
                    refocus = filtersFocus
                },
            )
        }

        if (choosingAdminPin) {
            everyone.firstOrNull { it.isActive }?.let { inUse ->
                val warning = if (viewModel.isLastAdmin(inUse.id)) stringResource(R.string.pin_last_admin_warning) else null
                TvPinDialog(
                    state =
                        rememberPinPromptState(viewModel.pins, PinRequest.Choose(inUse.id, warning)) {
                            choosingAdminPin = false
                            // The row is gone: focus goes back to the Child switch.
                            refocus = childFocus
                        },
                    onCancel = {
                        choosingAdminPin = false
                        refocus = setPinFocus
                    },
                )
            }
        }

        pinFlow.request?.let { request ->
            val prompt =
                rememberPinPromptState(viewModel.pins, request) {
                    pinFlow.promptDone()
                    if (pinFlow.step == null) refocus = pinFocus
                }
            TvPinDialog(
                state = prompt,
                onCancel = {
                    pinFlow.cancel()
                    refocus = pinFocus
                },
            )
        }
        if (pinFlow.step == ProfilePinFlow.Step.OPTIONS) {
            val closeOptions = {
                pinFlow.cancel()
                refocus = pinFocus
            }
            CinemaAlertDialog(
                onDismissRequest = closeOptions,
                title = stringResource(R.string.profile_pin_title),
                main = DialogAction(stringResource(R.string.profile_pin_change), onClick = pinFlow::change),
                danger = DialogAction(stringResource(R.string.profile_pin_remove), onClick = pinFlow::remove),
                cancel = DialogAction(stringResource(R.string.common_cancel), onClick = closeOptions),
            )
        }
        if (pinFlow.step == ProfilePinFlow.Step.CONFIRM_REMOVE) {
            // The last Admin PIN with a child profile: the child lock stops too, on every linked device.
            val lastAdminPin = remember(profile.id, everyone) { viewModel.isLastAdminPin(profile.id) }
            ConfirmActionDialog(
                title = stringResource(R.string.profile_pin_remove_confirm_title),
                text =
                    listOfNotNull(
                        stringResource(R.string.profile_pin_remove_confirm_text),
                        if (SwitchLock.ON && lastAdminPin) stringResource(R.string.profile_pin_remove_last_admin) else null,
                    ).joinToString(" "),
                confirmText = stringResource(R.string.profile_pin_remove),
                onConfirm = {
                    pinFlow.confirmRemove()
                    refocus = pinFocus
                },
                onDismiss = {
                    pinFlow.cancel()
                    refocus = pinFocus
                },
            )
        }
        if (adding) {
            ProfileAddDialog(
                initialColorIndex = remember { viewModel.nextFreeColorIndex() },
                onSave = { newName, color, newChild, newNerd ->
                    viewModel.addProfile(newName, color, newChild, newNerd)
                    adding = false
                    refocus = addFocus
                },
                onDismiss = {
                    adding = false
                    refocus = addFocus
                },
                scale = scale,
                noAdminPin = viewModel.adminPinHolders().isEmpty(),
                nerdSwitch = adminView,
            )
        }
        if (confirmDelete) {
            ConfirmActionDialog(
                title = stringResource(R.string.profile_delete_confirm_title, profile.name),
                text = stringResource(R.string.profile_delete_confirm_text),
                confirmText = stringResource(R.string.profile_delete_button),
                onConfirm = {
                    confirmDelete = false
                    viewModel.deleteProfile(profile.id)
                    onDeleted()
                },
                onDismiss = {
                    confirmDelete = false
                    refocus = deleteFocus
                },
            )
        }
    }
}

/**
 * A profile's Sources, in place of its page like the colour picker: every source on this device
 * with a switch, each change saved at once (multi-source plan, Phase 2). The explanation sits
 * above the list, always on screen, so no row hides it. Focus opens on the first source; Back and
 * Left leave (taken in `onPreviewKeyEvent` on the root, as in [SettingsPickerPane]). A switch that
 * may not go off — the profile's last source, or the one in use here — stays on when pressed.
 */
@Composable
private fun ProfileSourcesPane(
    sources: List<ProfileSourceUi>,
    onToggle: (providerKey: String, on: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusWithRetry() }

    Column(
        modifier =
            Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.Back -> {
                        if (event.type == KeyEventType.KeyUp) onBack()
                        true
                    }

                    Key.DirectionLeft -> {
                        if (event.type == KeyEventType.KeyDown) onBack()
                        true
                    }

                    else -> {
                        false
                    }
                }
            },
    ) {
        CinemaText(
            "‹ ${stringResource(R.string.profile_sources_title)}",
            modifier = Modifier.padding(horizontal = Spacing.xs),
            role = TextRole.Title,
            tone = TextTone.Primary,
        )
        CinemaText(
            stringResource(R.string.profile_sources_desc),
            modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            role = TextRole.Body,
            tone = TextTone.Secondary,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            itemsIndexed(sources, key = { _, source -> source.providerKey }) { index, source ->
                TvSwitchRow(
                    checked = source.isOn,
                    onCheckedChange = { onToggle(source.providerKey, it) },
                    label = source.name,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    description = if (source.filterable) null else stringResource(R.string.profile_source_no_filters),
                )
            }
        }
    }
}

/**
 * New profile: a name, a colour, whether it is a child's and, for an Admin ([nerdSwitch]), whether
 * it is a Nerd (never a child's). Its other settings start off; it's edited on its page afterwards.
 */
@Composable
internal fun ProfileAddDialog(
    initialColorIndex: Int,
    onSave: (name: String, colorIndex: Int, child: Boolean, nerd: Boolean) -> Unit,
    onDismiss: () -> Unit,
    scale: Float,
    /** No Admin has a PIN: a Child switch turned on warns that the child lock does nothing yet. */
    noAdminPin: Boolean = false,
    /** The profile in use is an Admin: the Nerd switch shows (only an Admin adds a Nerd). */
    nerdSwitch: Boolean = false,
) {
    var name by remember { mutableStateOf("") }
    var colorIndex by remember { mutableIntStateOf(initialColorIndex) }
    var child by remember { mutableStateOf(false) }
    var nerd by remember { mutableStateOf(false) }
    val showsNerd = nerdSwitch && !child
    var showNameError by remember { mutableStateOf(false) }
    // Without an initial focus the dialog opens with focus nowhere and D-pad presses go nowhere.
    val nameFocusRequester = remember { FocusRequester() }
    // Down from the last row goes to Save, not to Cancel below it on the left.
    val saveFocusRequester = remember { FocusRequester() }

    CinemaAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.profile_dialog_add_title),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm.scaled(scale))) {
                ReadOnlyFieldWithEdit(
                    value = name,
                    onValueChange = {
                        name = it
                        showNameError = false
                    },
                    label = stringResource(R.string.profile_name_label),
                    keyboardOptions = FieldKeyboards.Name,
                    editButtonFocusRequester = nameFocusRequester,
                )
                if (showNameError) {
                    CinemaText(
                        stringResource(R.string.profile_error_name_required),
                        role = TextRole.Body,
                        tone = TextTone.Danger,
                    )
                }
                CinemaText(stringResource(R.string.profile_color_label), role = TextRole.Body, tone = TextTone.Secondary)
                // Two rows: the whole palette on one line doesn't fit the dialog's width.
                CinemaProfileColors.palette.indices.chunked(SWATCHES_PER_ROW).forEach { rowIndices ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm.scaled(scale))) {
                        rowIndices.forEach { index ->
                            ColorSwatch(
                                index = index,
                                selected = index == colorIndex,
                                onClick = { colorIndex = index },
                                scale = scale,
                            )
                        }
                    }
                }
                TvSwitchRow(
                    checked = child,
                    onCheckedChange = { child = it },
                    label = stringResource(R.string.profile_child_title),
                    description =
                        listOfNotNull(
                            stringResource(R.string.profile_child_desc),
                            if (SwitchLock.ON && child && noAdminPin) stringResource(R.string.profile_child_no_pin_warning) else null,
                        ).joinToString("\n"),
                    modifier = if (showsNerd) Modifier else Modifier.focusProperties { down = saveFocusRequester },
                )
                if (showsNerd) {
                    TvSwitchRow(
                        checked = nerd,
                        onCheckedChange = { nerd = it },
                        label = stringResource(R.string.profile_nerd_title),
                        description = stringResource(R.string.profile_nerd_desc),
                        modifier = Modifier.focusProperties { down = saveFocusRequester },
                    )
                }
            }
        },
        main =
            DialogAction(stringResource(R.string.profile_save_button), focusRequester = saveFocusRequester) {
                if (name.isBlank()) {
                    showNameError = true
                } else {
                    onSave(name, colorIndex, child, showsNerd && nerd)
                }
            },
        cancel = DialogAction(stringResource(R.string.common_cancel), onClick = onDismiss),
        initialFocus = nameFocusRequester,
    )
}

private const val SWATCHES_PER_ROW = 4

/** A profile colour as a plain dot, for the page's Colour row and its picker. */
@Composable
private fun ColourDot(
    index: Int,
    scale: Float,
) {
    ProfileAvatar(
        name = "",
        colorIndex = index,
        size = TvDimensions.iconMedium.scaled(scale),
        initialRole = TextRole.Label,
    )
}

@Composable
private fun ColorSwatch(
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    scale: Float,
) {
    val color = CinemaProfileColors.forIndex(index)
    val label = profileColourName(index)
    TvCard(
        onClick = onClick,
        modifier =
            Modifier
                .size(TvDimensions.iconLarge.scaled(scale))
                .semantics {
                    contentDescription = label
                    this.selected = selected
                },
        look = TvCardLooks.swatch(color, selected, scale),
    ) {}
}
