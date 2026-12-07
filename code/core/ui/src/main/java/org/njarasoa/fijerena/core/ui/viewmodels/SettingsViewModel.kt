package org.njarasoa.fijerena.core.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.AccountManager
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.ClockBackground
import org.njarasoa.fijerena.core.network.SettingsExportManager
import org.njarasoa.fijerena.core.network.friendlyErrorMessage
import org.njarasoa.fijerena.core.network.profile.ProfileRepository
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.sports.GameReminders
import org.njarasoa.fijerena.core.network.sports.ReminderSchedule
import org.njarasoa.fijerena.core.player.network.DohService
import org.njarasoa.fijerena.core.player.network.SecureDns
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.utils.AdminTaps
import org.njarasoa.fijerena.core.ui.utils.NumberUtils
import org.njarasoa.fijerena.core.ui.utils.launchGuarded

data class SettingsUiState(
    /**
     * The profile in use's sources (id to name), in its order — Manage sources' value, and what the
     * phone's Edit Source row chooses from. There is no source in use (multi-source plan, Phase 6).
     */
    val profileSources: List<Pair<Long, String>> = emptyList(),
    /**
     * A source on the device has live channels, so it can have guide sources: the Guide Sources
     * row shows (every source on the device, not only the profile's: the one guide sources page plan).
     */
    val hasGuideSources: Boolean = false,
    val themeId: String = "deep_night",
    val uiStyleId: String = "modern",
    val isAdmin: Boolean = false,
    /** The profile in use is a Nerd: messages show their raw error text, Shrink Database its figures. */
    val isNerdMode: Boolean = false,
    /** A profile is Admin, so the 7 taps on the version do nothing (PR-3). Yes until the list has loaded. */
    val adminExists: Boolean = true,
    /**
     * The profile in use is a child's: its Settings show only its own page and About, not the
     * groups that change the whole device (Playback, Display).
     */
    val isChildProfile: Boolean = false,
    val language: String = "en",
    val watchDelaySeconds: Int = AppSettings.DEFAULT_WATCH_DELAY_SECONDS,
    val showClock: Boolean = false,
    val clockBackground: ClockBackground = ClockBackground.DEFAULT,
    val useDefaultUserAgent: Boolean = true,
    val customUserAgent: String = "",
    /** DNS over HTTPS (This Device): the service, and the Custom address kept for it. */
    val dohService: DohService = DohService.OFF,
    val dohCustomUrl: String = "",
    /** TV: the full-screen player asks for a display mode at the video's frame rate (the match frame rate plan). */
    val matchFrameRate: Boolean = false,
    /** Minutes before the start a reminder rings on this device (the Reminders page plan, RP-D11). */
    val reminderLeadMinutes: Int = ReminderSchedule.DEFAULT_LEAD_MINUTES,
    val showTmdbCharts: Boolean = true,
    val showSports: Boolean = true,
    val recentRowSize: Int = AppSettings.DEFAULT_WATCH_HISTORY_SIZE,
    /** TV's Text & grid size as picked; null: Auto. */
    val uiScale: Float? = null,
    val exportImportMessage: String? = null,
    val isPruningDatabase: Boolean = false,
    val databaseMaintenanceMessage: String? = null,
    val lastShrinkAtMs: Long = 0L,
    val lastShrinkDurationMs: Long = 0L,
    val lastShrinkRowsRemoved: Long = 0L,
    val lastShrinkBytesReclaimed: Long = 0L,
)

class SettingsViewModel(
    private val context: Context,
    private val appSettings: AppSettings,
    private val providerRepo: ProviderRepository,
    private val exportManager: SettingsExportManager,
    private val profileRepo: ProfileRepository,
) : ViewModel() {
    /** Every profile's id, null until the list has loaded. */
    private var profileIds: List<String>? = null

    private val _uiState =
        MutableStateFlow(
            SettingsUiState(
                themeId = appSettings.themeId,
                uiStyleId = appSettings.uiStyleId,
                isAdmin = appSettings.isAdmin,
                isNerdMode = appSettings.isNerdMode,
                isChildProfile = appSettings.isChildProfile(appSettings.activeProfileId),
                language = appSettings.language,
                watchDelaySeconds = appSettings.watchDelaySeconds,
                showClock = appSettings.showClock,
                clockBackground = appSettings.clockBackground,
                useDefaultUserAgent = appSettings.useDefaultUserAgent,
                customUserAgent = appSettings.customUserAgent,
                dohService = appSettings.dohService,
                dohCustomUrl = appSettings.dohCustomUrl,
                matchFrameRate = appSettings.matchFrameRate,
                reminderLeadMinutes = appSettings.reminderLeadMinutes,
                showTmdbCharts = appSettings.showTmdbCharts,
                showSports = appSettings.showSports,
                recentRowSize = appSettings.recentRowSize,
                uiScale = appSettings.uiScaleChoice,
                lastShrinkAtMs = appSettings.lastShrinkAtMs,
                lastShrinkDurationMs = appSettings.lastShrinkDurationMs,
                lastShrinkRowsRemoved = appSettings.lastShrinkRowsRemoved,
                lastShrinkBytesReclaimed = appSettings.lastShrinkBytesReclaimed,
            ),
        )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Read again whenever the profile's sources change (one turned on or off on its page, added
        // or deleted), so Manage sources and Edit Source follow without reopening Settings.
        viewModelScope.launchGuarded("SettingsViewModel.followProfileSources") {
            providerRepo.profileSourceSet(appSettings.activeProfileId).collect { refreshProviderInfo() }
        }
        // Admin as it changes, not only on resume: on a new install the first profile gets it
        // in the background at start (ProfileRepository.ensureAnAdmin), maybe after Settings opened.
        viewModelScope.launchGuarded("SettingsViewModel.followAdmin") {
            appSettings.observeAdmin().collect { refreshAdmin() }
        }
        viewModelScope.launchGuarded("SettingsViewModel.followNerdMode") {
            appSettings.observeNerdMode().collect { nerd -> _uiState.value = _uiState.value.copy(isNerdMode = nerd) }
        }
        viewModelScope.launchGuarded("SettingsViewModel.followProfiles") {
            profileRepo.observeProfiles().collect { rows ->
                profileIds = rows.map { it.id }
                refreshAdmin()
            }
        }
        // The profile's colour theme and Look and Feel, also when another device changes them.
        viewModelScope.launchGuarded("SettingsViewModel.followLook") {
            appSettings.observeLook().collect { (themeId, uiStyleId) ->
                _uiState.value = _uiState.value.copy(themeId = themeId, uiStyleId = uiStyleId)
            }
        }
        // Sync EPG indexer state to ensure status card is accurate
        viewModelScope.launch {
            org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
                .getInstance(context)
                .initialize()
        }
    }

    fun refreshProviderInfo() {
        viewModelScope.launchGuarded("SettingsViewModel.refreshProviderInfo") {
            // One read for both: a second one delays the state, and focus can land before it.
            val all = providerRepo.getAllProvidersList()
            val entities = ProviderRepository.resolveProfileSources(all, appSettings.profileSourceKeys(appSettings.activeProfileId))
            val hasGuideSources =
                all.any {
                    org.njarasoa.fijerena.core.network.MediaProviderFactory
                        .hasLiveTv(it)
                }
            _uiState.value =
                _uiState.value.copy(
                    profileSources = entities.map { it.id to it.name },
                    hasGuideSources = hasGuideSources,
                )
        }
    }

    /** Re-reads the active profile's Admin and child flag, which its profile page may have changed. */
    fun refreshAdmin() {
        _uiState.value =
            _uiState.value.copy(
                isAdmin = appSettings.isAdmin,
                isChildProfile = appSettings.isChildProfile(appSettings.activeProfileId),
                adminExists = adminExists(),
            )
    }

    private fun adminExists(): Boolean = AdminTaps.adminExists(profileIds, appSettings::admin)

    /**
     * The 7th tap on the version row: Admin on for the profile in use, only while no profile
     * is Admin (the profile rules plan, PR-3). Returns whether it is on now.
     */
    fun enableAdmin(): Boolean {
        // A child profile is never Admin (the household UX plan).
        val allowed = !appSettings.isChildProfile(appSettings.activeProfileId) && !adminExists()
        if (allowed) appSettings.isAdmin = true
        refreshAdmin()
        return allowed
    }

    // Language, the Recent delay and Recent's size change the whole device: an Admin's only (the
    // profile rules plan). The screens show them to an Admin only, behind its PIN.

    fun updateLanguage(language: String) {
        if (!appSettings.isAdmin) return
        org.njarasoa.fijerena.core.ui.utils.LocaleManager
            .updateLocale(context, language)
        _uiState.value = _uiState.value.copy(language = language)
    }

    fun updateWatchDelay(seconds: Int) {
        if (!appSettings.isAdmin) return
        appSettings.watchDelaySeconds = seconds
        _uiState.value = _uiState.value.copy(watchDelaySeconds = seconds)
    }

    fun updateShowClock(show: Boolean) {
        if (!appSettings.isAdmin) return
        appSettings.showClock = show
        _uiState.value = _uiState.value.copy(showClock = show)
    }

    fun updateClockBackground(background: ClockBackground) {
        if (appSettings.isAdmin) {
            appSettings.clockBackground = background
            _uiState.value = _uiState.value.copy(clockBackground = background)
        }
    }

    /** Use Default User-Agent (a Nerd's row in This Device): on, each call's own; off, [updateCustomUserAgent]'s on every call. */
    fun updateUseDefaultUserAgent(useDefault: Boolean) {
        if (!appSettings.isAdmin || !appSettings.isNerdMode) return
        appSettings.useDefaultUserAgent = useDefault
        _uiState.value = _uiState.value.copy(useDefaultUserAgent = useDefault)
    }

    /** The User-Agent that every call sends while Use Default User-Agent is off; kept cleaned (printable ASCII). */
    fun updateCustomUserAgent(text: String) {
        if (!appSettings.isAdmin || !appSettings.isNerdMode) return
        appSettings.customUserAgent = text
        _uiState.value = _uiState.value.copy(customUserAgent = appSettings.customUserAgent)
    }

    /**
     * DNS over HTTPS (Admin → This Device): [service] for every call; Custom with [customUrl],
     * which must be an https address ([SecureDns.parseCustomUrl]), else nothing changes.
     */
    fun updateDoh(
        service: DohService,
        customUrl: String? = null,
    ) {
        val urlOk = service != DohService.CUSTOM || customUrl?.let(SecureDns::parseCustomUrl) != null
        if (appSettings.isAdmin && urlOk) {
            if (service == DohService.CUSTOM && customUrl != null) appSettings.dohCustomUrl = customUrl
            appSettings.dohService = service
            _uiState.value = _uiState.value.copy(dohService = service, dohCustomUrl = appSettings.dohCustomUrl)
        }
    }

    fun updateMatchFrameRate(on: Boolean) {
        if (appSettings.isAdmin) {
            appSettings.matchFrameRate = on
            _uiState.value = _uiState.value.copy(matchFrameRate = on)
        }
    }

    fun updateNightAudio(on: Boolean) {
        if (!appSettings.isAdmin) return
        appSettings.nightAudio = on
    }

    /** This device's reminder time; the alarms already set move to it. */
    fun updateReminderLeadMinutes(minutes: Int) {
        if (!appSettings.isAdmin) return
        _uiState.value = _uiState.value.copy(reminderLeadMinutes = minutes)
        viewModelScope.launchGuarded("SettingsViewModel.updateReminderLeadMinutes", Dispatchers.IO) {
            GameReminders.getInstance(context).setLeadMinutes(appSettings, minutes)
        }
    }

    fun updateShowTmdbCharts(show: Boolean) {
        if (!appSettings.isAdmin) return
        appSettings.showTmdbCharts = show
        _uiState.value = _uiState.value.copy(showTmdbCharts = show)
    }

    fun updateShowSports(show: Boolean) {
        if (!appSettings.isAdmin) return
        appSettings.showSports = show
        _uiState.value = _uiState.value.copy(showSports = show)
    }

    fun updateRecentRowSize(size: Int) {
        if (!appSettings.isAdmin) return
        appSettings.recentRowSize = size
        _uiState.value = _uiState.value.copy(recentRowSize = appSettings.recentRowSize)
    }

    fun updateUiScale(scale: Float?) {
        // The screens apply uiScale through a global callback; it is kept here so the state agrees.
        _uiState.value = _uiState.value.copy(uiScale = scale)
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(exportImportMessage = null)
    }

    fun doImport(
        parsed: SettingsExportManager.ParsedImport,
        resolution: SettingsExportManager.ConflictResolution,
        options: SettingsExportManager.ImportOptions,
    ) {
        viewModelScope.launch {
            val result = exportManager.importFromParsed(parsed, resolution, options)

            val message = result.toSummary(context)

            if (result.isSuccess) {
                // Refresh global settings from AppSettings (they were updated inside exportManager.importFromJson)
                if (options.importGlobalSettings) {
                    _uiState.value =
                        _uiState.value.copy(
                            themeId = appSettings.themeId,
                            uiStyleId = appSettings.uiStyleId,
                            isAdmin = appSettings.isAdmin,
                            language = appSettings.language,
                            showClock = appSettings.showClock,
                            clockBackground = appSettings.clockBackground,
                            watchDelaySeconds = appSettings.watchDelaySeconds,
                            recentRowSize = appSettings.recentRowSize,
                            uiScale = appSettings.uiScaleChoice,
                        )
                }

                refreshProviderInfo()
                _uiState.value = _uiState.value.copy(exportImportMessage = message)
            } else {
                _uiState.value = _uiState.value.copy(exportImportMessage = message)
            }
        }
    }

    fun setExportImportMessage(message: String?) {
        _uiState.value = _uiState.value.copy(exportImportMessage = message)
    }

    fun clearDatabaseMaintenanceMessage() {
        _uiState.value = _uiState.value.copy(databaseMaintenanceMessage = null)
    }

    /** Settings → "Shrink Database" — see [ProviderRepository.pruneOrphanedCatalogData]. */
    fun pruneDatabase() {
        // A failed shrink (full disk, locked database) ends the spinner with the reason instead of crashing.
        viewModelScope.launchGuarded(
            "SettingsViewModel.pruneDatabase",
            onError = { e ->
                _uiState.value =
                    _uiState.value.copy(
                        isPruningDatabase = false,
                        databaseMaintenanceMessage = friendlyErrorMessage(e, context, appSettings.isNerdMode),
                    )
            },
        ) {
            _uiState.value = _uiState.value.copy(isPruningDatabase = true, databaseMaintenanceMessage = null)
            val result = providerRepo.pruneOrphanedCatalogData(userRequested = true)
            val message =
                if (result.rowsRemoved == 0L) {
                    context.getString(R.string.settings_shrink_database_nothing_to_clean)
                } else {
                    val rows = result.rowsRemoved.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    context.resources.getQuantityString(
                        R.plurals.settings_shrink_database_result_format,
                        rows,
                        rows,
                        NumberUtils.formatBytes(context.resources, result.bytesReclaimed),
                    )
                }
            _uiState.value =
                _uiState.value.copy(
                    isPruningDatabase = false,
                    databaseMaintenanceMessage = message,
                    lastShrinkAtMs = appSettings.lastShrinkAtMs,
                    lastShrinkDurationMs = appSettings.lastShrinkDurationMs,
                    lastShrinkRowsRemoved = appSettings.lastShrinkRowsRemoved,
                    lastShrinkBytesReclaimed = appSettings.lastShrinkBytesReclaimed,
                )
        }
    }
}
