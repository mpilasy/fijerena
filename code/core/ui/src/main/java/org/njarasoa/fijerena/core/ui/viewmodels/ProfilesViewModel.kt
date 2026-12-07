package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.UiThemes
import org.njarasoa.fijerena.core.network.profile.ProfileFavorite
import org.njarasoa.fijerena.core.network.profile.ProfileFavorites
import org.njarasoa.fijerena.core.network.profile.ProfilePins
import org.njarasoa.fijerena.core.network.profile.ProfileRepository
import org.njarasoa.fijerena.core.network.profile.SwitchLock
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.TrackLanguagePreference
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.PinRequest
import org.njarasoa.fijerena.core.ui.components.PinSession
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.theme.AccentColours
import org.njarasoa.fijerena.core.ui.theme.CinemaProfileColors
import org.njarasoa.fijerena.core.ui.theme.paletteById
import org.njarasoa.fijerena.core.ui.theme.styleById
import org.njarasoa.fijerena.core.ui.utils.launchGuarded

data class ProfileUi(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val isActive: Boolean,
)

/** A profile's own settings, edited on its profile page for whichever profile it is. */
data class ProfileSettings(
    val admin: Boolean,
    val autoplayNextEpisode: Boolean,
    /** A child profile (the household UX plan): adult categories hidden, never Admin. */
    val child: Boolean = false,
    /** A Nerd ([AppSettings.nerdMode]): sees the stats and extra information. Never a child. */
    val nerd: Boolean = false,
) {
    /**
     * The page shows the Name and PIN rows, except on a child's own page seen by a profile that is not
     * an Admin ([adminView] false): a child does not rename itself or set, change or remove its PIN.
     */
    fun showsNameAndPin(adminView: Boolean): Boolean = adminView || !child
}

/** One of a profile's sources whose content filters its page edits; its name heads the filters. */
data class FilterSource(
    val id: Long,
    val name: String,
)

/**
 * One source on a profile's Sources pane: whether the profile has it ([isOn]), and whether its
 * switch may turn it off — not the profile's last source.
 */
data class ProfileSourceUi(
    val providerKey: String,
    val name: String,
    val isOn: Boolean,
    val canTurnOff: Boolean,
    /** Content filters reach it (a source with a local catalogue: Xtream, Jellyfin); the pane says so of the others. */
    val filterable: Boolean = true,
)

/** Settings → Profiles. See the live sync plan → User profiles. */
class ProfilesViewModel(
    private val context: Context,
    private val repository: ProfileRepository,
    private val appSettings: AppSettings,
) : ViewModel() {
    val profiles: StateFlow<List<ProfileUi>> =
        // The stored profile in use, so a switch live sync makes (the profile in use deleted on
        // another device) shows as well as [switchTo]'s.
        combine(repository.observeProfiles(), appSettings.observeActiveProfileId()) { rows, activeId ->
            sortedByName(rows.map { ProfileUi(it.id, it.name, it.colorIndex, it.id == activeId) })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The profile this device uses, or null until the list has loaded. */
    val activeProfile: StateFlow<ProfileUi?> =
        profiles
            .map { list -> list.firstOrNull { it.isActive } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /**
     * Makes [id] this device's profile, then calls [onSwitched] — on the main thread — so the
     * caller can rebuild its screens. Picking the profile already in use still calls it: from the
     * launch picker that is the normal way in.
     *
     * The child lock ([ProfileRepository.needsAdminPinToSwitch]): a switch away from a child
     * profile does not happen until an Admin's PIN is typed. It sets [leavingChild] instead, for
     * the screen to show the prompt; the prompt calls this again with [pinTyped] true.
     */
    fun switchTo(
        id: String,
        onSwitched: () -> Unit,
        pinTyped: Boolean = false,
    ) {
        // One switch at a time: a second pick while one runs would only queue behind it.
        if (switchJob?.isActive == true) return
        _leavingChild.value = null
        if (id == appSettings.activeProfileId) {
            onSwitched()
            return
        }
        switchJob =
            viewModelScope.launch {
                when (val lock = if (pinTyped) SwitchLock.Free else repository.needsAdminPinToSwitch(id)) {
                    is SwitchLock.AskPin -> {
                        _leavingChild.value =
                            PinRequest.LeaveChild(lock.pinHolders, id, context.getString(R.string.pin_enter_admin))
                    }

                    // Logged where the profiles were read; the device stays on the child.
                    SwitchLock.Refused -> {
                        Unit
                    }

                    SwitchLock.Free -> {
                        _switchingTo.value = profiles.value.firstOrNull { it.id == id }?.name ?: ""
                        try {
                            AppContainer.getInstance(context).switchProfile(id)
                            onSwitched()
                            // Last: the new profile's language restarts the screens, after the caller's navigation.
                            org.njarasoa.fijerena.core.ui.utils.LocaleManager
                                .refresh(context)
                        } finally {
                            _switchingTo.value = null
                        }
                    }
                }
            }
    }

    private var switchJob: Job? = null

    // A switch away from a child profile waiting for an Admin's PIN, for the screen to ask it.
    private val _leavingChild = MutableStateFlow<PinRequest.LeaveChild?>(null)
    val leavingChild: StateFlow<PinRequest.LeaveChild?> = _leavingChild.asStateFlow()

    /** Cancel on the child lock's prompt: the device stays on the child profile. */
    fun cancelLeavingChild() {
        _leavingChild.value = null
    }

    // The name of the profile being switched to while a switch runs, for the picker to say so.
    private val _switchingTo = MutableStateFlow<String?>(null)
    val switchingTo: StateFlow<String?> = _switchingTo.asStateFlow()

    // Why the last delete was refused, for the screen to show; null once dismissed.
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /**
     * Whether [id] is the only Admin profile: it can't turn it off,
     * so there is always one (see [ProfileRepository.ensureAnAdmin], the backstop). From the
     * listed profiles, which a profile page has read; true while they aren't, to be safe.
     */
    fun isLastAdmin(id: String): Boolean = profiles.value.none { it.id != id && appSettings.admin(it.id) }

    /** The profiles' optional PINs (the profile pin plan). */
    val pins = ProfilePins(appSettings)

    /**
     * The Admin profiles with a PIN, in list order (by name). Adding a profile
     * asks none (the profile rules plan, PR-D2).
     */
    fun adminPinHolders(): List<String> = profiles.value.map { it.id }.filter { appSettings.admin(it) && pins.hasPin(it) }

    /**
     * There is a child profile and no Admin has a PIN: Settings asks the admin to set one
     * (the household UX plan, Phase 3), since without it anyone can open
     * Settings, change the filters or become Admin with the 7 taps.
     */
    fun needsAdminPin(): Boolean = profiles.value.any { appSettings.isChildProfile(it.id) } && adminPinHolders().isEmpty()

    /**
     * [id]'s PIN is the last Admin PIN and a child profile exists: removing it stops the child
     * lock, on every linked device (the PIN syncs). Remove PIN's confirm says so. From the listed
     * profiles, which a profile page has read.
     */
    fun isLastAdminPin(id: String): Boolean = adminPinHolders() == listOf(id) && profiles.value.any { appSettings.isChildProfile(it.id) }

    /** [id] has a PIN not typed in this session: picking it asks for it first. */
    fun needsPin(id: String): Boolean = pins.hasPin(id) && !PinSession.isUnlocked(id)

    /** [onAdded] gets the new profile's id, on the main thread. */
    fun addProfile(
        name: String,
        colorIndex: Int,
        child: Boolean = false,
        nerd: Boolean = false,
        onAdded: (String) -> Unit = {},
    ) {
        // A kid adds nothing; only an Admin adds a Nerd (ProfileRules).
        val requested = ProfileSettings(false, true, child, nerd)
        val fields = ProfileRules.add(actor(), ProfileFields(name, colorIndex, requested)) ?: return
        viewModelScope.launch {
            onAdded(repository.addProfile(fields.name, fields.colorIndex, fields.settings.child, fields.settings.nerd))
        }
    }

    /** The profile in use, for [ProfileRules]. */
    private fun actor(): ProfileActor {
        val id = appSettings.activeProfileId
        return ProfileActor(id, appSettings.isChildProfile(id), appSettings.admin(id))
    }

    fun updateProfile(
        id: String,
        name: String,
        colorIndex: Int,
        requested: ProfileSettings,
    ) {
        // Only what changed, so an untouched switch doesn't queue a sync record.
        val stored = settingsOf(id)
        // Who may change what (ProfileRules): a field the profile in use may not change keeps its
        // stored value. A profile that isn't listed is not changed.
        val listed = profiles.value.firstOrNull { it.id == id } ?: return
        val allowed =
            ProfileRules.update(
                actor(),
                id,
                ProfileFields(listed.name, listed.colorIndex, stored),
                ProfileFields(name, colorIndex, requested),
            ) ?: return
        val settings = allowed.settings
        // The last Admin keeps it and can't become a child (its page disables both switches; this
        // guards the rest). A child is never Admin: ProfileRepository.setChildProfile turns it off.
        val lastAdmin = isLastAdmin(id)
        val child = settings.child && !(stored.admin && lastAdmin)
        if (child != stored.child) {
            viewModelScope.launchGuarded("ProfilesViewModel.setChildProfile") { repository.setChildProfile(id, child) }
        }
        val admin = settings.admin || (stored.admin && lastAdmin)
        if (!child && admin != stored.admin) appSettings.setAdmin(id, admin)
        // A child is never a Nerd: ProfileRepository.setChildProfile turns it off.
        if (!child && settings.nerd != stored.nerd) appSettings.setNerdMode(id, settings.nerd)
        if (settings.autoplayNextEpisode != stored.autoplayNextEpisode) {
            appSettings.setAutoplayNextEpisode(id, settings.autoplayNextEpisode)
        }
        viewModelScope.launch { repository.updateProfile(id, allowed.name, allowed.colorIndex) }
    }

    /**
     * The sources whose content filters [profileId]'s page edits: its sources with a local catalogue, in its order
     * (filters hide only Xtream categories and Jellyfin libraries). With two or more the page asks which first (O4).
     * Re-emits when a source or the profile's sources change.
     */
    fun filterSources(profileId: String): Flow<List<FilterSource>> {
        val providers = AppContainer.getInstance(context).providerRepository
        return combine(providers.getAllProviders(), appSettings.observeProfileSourceKeys(profileId)) { all, keys ->
            filterSourcesOf(ProviderRepository.resolveProfileSources(all, keys))
        }
    }

    /** [profileId]'s content filters on [providerId] — any profile, not only the one in use. */
    fun loadCategoryFilters(
        providerId: Long,
        profileId: String,
        onLoaded: (CategoryFilters) -> Unit,
    ) {
        viewModelScope.launchGuarded("ProfilesViewModel.loadCategoryFilters") {
            onLoaded(AppContainer.getInstance(context).providerRepository.getCategoryFilters(providerId, profileId))
        }
    }

    /** Saves [profileId]'s content filters; they apply now only if it is the profile in use. */
    fun saveCategoryFilters(
        providerId: Long,
        profileId: String,
        filters: CategoryFilters,
    ) {
        if (!ProfileRules.changesSetup(actor())) return
        viewModelScope.launchGuarded("ProfilesViewModel.saveCategoryFilters") {
            AppContainer.getInstance(context).providerRepository.setCategoryFilters(providerId, profileId, filters)
        }
    }

    // A child profile's Favourites pane (the kids' Home plan, Phase 3): what its
    // Home shows, read and changed from the admin's Settings.
    private val profileFavorites by lazy { ProfileFavorites(context) }

    /** [profileId]'s favourite films, shows and channels, newest first. */
    suspend fun favoritesOf(profileId: String): List<ProfileFavorite> = profileFavorites.list(profileId)

    /**
     * Titles matching [query] on [profileId]'s sources that [profileId] may see (its content
     * filters, a child's adult rules), each marked when already a favourite. Films, then shows,
     * then channels; at most [FAVORITE_SEARCH_LIMIT] per section and source.
     */
    suspend fun searchFavoritesFor(
        profileId: String,
        query: String,
    ): List<ProfileFavorite> {
        if (query.isBlank()) return emptyList()
        val current = profileFavorites.list(profileId).mapTo(HashSet()) { it.key }
        val container = AppContainer.getInstance(context)
        val found = mutableListOf<ProfileFavorite>()
        for (contentType in listOf(ContentType.MOVIES, ContentType.TV_SHOWS, ContentType.LIVE_TV)) {
            for (providerId in profileFavorites.sourceIds(profileId)) {
                val results = container.getStoredDataRepository(providerId).search(query, contentType, includeExcluded = true)
                val items = results?.getOrNull().orEmpty()
                if (items.isEmpty()) continue
                val visible = profileFavorites.visibility(profileId, providerId, contentType)
                items
                    .filter { visible(it.categoryId, it.name) }
                    .take(FAVORITE_SEARCH_LIMIT)
                    .mapTo(found) {
                        val favorite = ProfileFavorite(providerId, it.id, contentType, it.name, it.categoryId, it.thumbnailUrl)
                        favorite.copy(isFavorite = favorite.key in current)
                    }
            }
        }
        return found
    }

    /** Adds [item] to [profileId]'s favourites ([on]) or takes it out. */
    fun setFavoriteFor(
        profileId: String,
        item: ProfileFavorite,
        on: Boolean,
    ) {
        if (!ProfileRules.changesSetup(actor())) return
        viewModelScope.launchGuarded("ProfilesViewModel.setFavoriteFor") {
            if (on) profileFavorites.add(profileId, item) else profileFavorites.remove(profileId, item)
        }
    }

    /**
     * Every source on this device, each with whether [profileId] has it — for its profile page's
     * Sources pane. Re-emits when a source or the profile's sources change, here or from sync.
     */
    fun profileSources(profileId: String): Flow<List<ProfileSourceUi>> {
        val providers = AppContainer.getInstance(context).providerRepository
        return combine(providers.getAllProviders(), appSettings.observeProfileSourceKeys(profileId)) { all, keys ->
            profileSourceRows(all, keys)
        }
    }

    /** Turns [providerKey] on or off for [profileId]; refused when [rows] say it can't go off. */
    fun setProfileSource(
        profileId: String,
        rows: List<ProfileSourceUi>,
        providerKey: String,
        on: Boolean,
    ) {
        if (!ProfileRules.changesSetup(actor())) return
        toggledSourceKeys(appSettings.profileSourceKeys(profileId).orEmpty(), rows, providerKey, on)
            ?.let { appSettings.setProfileSourceKeys(profileId, it) }
    }

    /** The profile in use is an Admin: it may change sources and content filters. */
    val viewerIsAdmin: Boolean get() = appSettings.isAdmin

    /** [id]'s own settings — not necessarily the profile this device uses. */
    fun settingsOf(id: String): ProfileSettings =
        ProfileSettings(
            appSettings.admin(id),
            appSettings.autoplayNextEpisode(id),
            appSettings.isChildProfile(id),
            appSettings.nerdMode(id),
        )

    /** [id]'s colour theme as applied: a retired or unknown one reads as the one shown instead. */
    fun themeOf(id: String): String = paletteById(appSettings.themeId(id)).id

    /** [id]'s Look as applied: a retired or unknown one reads as the one shown instead. */
    fun uiStyleOf(id: String): String = styleById(appSettings.uiStyleId(id)).id

    /** [id]'s colour theme and Look and Feel; set at once, like its sources (the profile in use repaints). */
    fun setTheme(
        id: String,
        themeId: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setThemeId(id, themeId)
    }

    fun setUiStyle(
        id: String,
        styleId: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setUiStyleId(id, styleId)
    }

    /** [id]'s accent colour as applied: an unknown one reads as Theme Default, which is what shows. */
    fun accentOf(id: String): String = appSettings.accentId(id).takeIf { AccentColours.byId(it) != null } ?: AccentColours.THEME_DEFAULT

    /** Set at once, like the theme: a packaged UI theme does not lock it (it stays the profile's own). */
    fun setAccent(
        id: String,
        accentId: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setAccentId(id, accentId)
    }

    /** Whether [id]'s Home and lists show the focused title's poster behind them. */
    fun posterBackdropOf(id: String): Boolean = appSettings.posterBackdrop(id)

    fun setPosterBackdrop(
        id: String,
        on: Boolean,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setPosterBackdrop(id, on)
    }

    /** [id]'s track languages: the audio and subtitle languages its films and episodes start in. */
    fun trackLanguagesOf(id: String): TrackLanguagePreference = appSettings.trackLanguages(id)

    /** Saved at once, like the theme: [id]'s own, or an Admin's change. */
    fun setAudioLanguage(
        id: String,
        code: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setAudioLanguage(id, code)
    }

    /** [id]'s own app language ("en", "fr", "mg"), or blank to follow the device; the screens restart in it when [id] is in use. */
    fun uiLanguageOf(id: String): String = appSettings.uiLanguage(id)

    fun setUiLanguage(
        id: String,
        code: String,
    ) {
        if (!ProfileRules.changesLook(actor(), id)) return
        appSettings.setUiLanguage(id, code)
        org.njarasoa.fijerena.core.ui.utils.LocaleManager
            .refresh(context)
    }

    fun setSubtitleLanguage(
        id: String,
        value: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setSubtitleLanguage(id, value)
    }

    fun setSubtitlesOtherAudioOnly(
        id: String,
        on: Boolean,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setSubtitlesOtherAudioOnly(id, on)
    }

    fun uiThemeOf(id: String): String = appSettings.uiThemeId(id).takeIf { UiThemes.packaged(it) != null } ?: UiThemes.CUSTOM

    /** Picks [id]'s UI theme; a packaged one also sets its colour theme and Look and Feel. */
    fun setUiTheme(
        id: String,
        uiThemeId: String,
    ) {
        if (ProfileRules.changesLook(actor(), id)) appSettings.setUiThemeId(id, uiThemeId)
    }

    /** [id] uses a packaged UI theme: its colour theme and Look and Feel can't be changed one by one. */
    fun lookLockedOf(id: String): Boolean = UiThemes.packaged(appSettings.uiThemeId(id)) != null

    fun deleteProfile(id: String) {
        // Only an Admin deletes a profile (ProfileRules).
        if (!ProfileRules.delete(actor())) return
        viewModelScope.launch {
            _message.value =
                when (repository.deleteProfile(id)) {
                    ProfileRepository.DeleteBlocked.ACTIVE -> context.getString(R.string.profile_delete_blocked_active)
                    ProfileRepository.DeleteBlocked.LAST -> context.getString(R.string.profile_delete_blocked_last)
                    ProfileRepository.DeleteBlocked.NONE -> null
                }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    /** The colour a new profile starts with: the first one nobody is using yet. */
    fun nextFreeColorIndex(): Int {
        val used = profiles.value.map { it.colorIndex }.toSet()
        val size = CinemaProfileColors.palette.size
        return (0 until size).firstOrNull { it !in used } ?: profiles.value.size % size
    }

    internal companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        // A Favourites pane search: per section and source, enough to find a title without a long list.
        private const val FAVORITE_SEARCH_LIMIT = 20

        /**
         * [providers] as a profile's Sources pane shows them, for a profile with [keys] (its
         * `providerKey`s; null for none stored).
         */
        fun profileSourceRows(
            providers: List<ProviderEntity>,
            keys: Set<String>?,
        ): List<ProfileSourceUi> {
            val onCount = providers.count { keys?.contains(it.providerKey) == true }
            return providers.map { p ->
                val isOn = keys?.contains(p.providerKey) == true
                ProfileSourceUi(p.providerKey, p.name, isOn, isOn && onCount > 1, filterable = MediaProviderFactory.hasLocalCatalogue(p))
            }
        }

        /** The content-filter sources among a profile's [sources]: the ones with a local catalogue. */
        fun filterSourcesOf(sources: List<ProviderEntity>): List<FilterSource> =
            sources.filter { MediaProviderFactory.hasLocalCatalogue(it) }.map { FilterSource(it.id, it.name) }

        /**
         * The keys to store after turning [providerKey] on or off, or null to change nothing (a
         * source that isn't listed, or one that can't go off). Starts from [stored], not from the
         * rows: a key whose source hasn't reached this device yet must not be dropped.
         */
        fun toggledSourceKeys(
            stored: Set<String>,
            rows: List<ProfileSourceUi>,
            providerKey: String,
            on: Boolean,
        ): Set<String>? {
            val row = rows.firstOrNull { it.providerKey == providerKey }
            val onKeys = stored + rows.filter { it.isOn }.map { it.providerKey }
            return when {
                row == null -> null
                on -> onKeys + providerKey
                row.canTurnOff -> onKeys - providerKey
                else -> null
            }
        }
    }
}

/**
 * Profiles as every list shows them: by name, in the app's language, ignoring case and accents;
 * same names stay in the stored order (oldest first).
 */
internal fun sortedByName(profiles: List<ProfileUi>): List<ProfileUi> {
    val collator =
        java.text.Collator
            .getInstance()
            .apply { strength = java.text.Collator.PRIMARY }
    return profiles.sortedWith { a, b -> collator.compare(a.name, b.name) }
}
