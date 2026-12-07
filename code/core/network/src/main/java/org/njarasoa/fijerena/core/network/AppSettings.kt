package org.njarasoa.fijerena.core.network
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.ParentalList
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.sports.ReminderSchedule
import org.njarasoa.fijerena.core.network.sync.DeviceActivity
import org.njarasoa.fijerena.core.network.sync.DeviceBuild
import org.njarasoa.fijerena.core.network.sync.DeviceReport
import org.njarasoa.fijerena.core.network.sync.SettingsSyncQueue
import org.njarasoa.fijerena.core.network.sync.SyncKind
import org.njarasoa.fijerena.core.network.sync.SyncPayloads
import org.njarasoa.fijerena.core.network.tmdb.TmdbKeyStore
import org.njarasoa.fijerena.core.player.audio.NightAudioSetting
import org.njarasoa.fijerena.core.player.domain.TrackLanguagePreference
import org.njarasoa.fijerena.core.player.network.CustomUserAgent
import org.njarasoa.fijerena.core.player.network.DohService
import org.njarasoa.fijerena.core.player.network.SecureDns

class AppSettings(
    private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(
            "app_settings",
            Context.MODE_PRIVATE,
        )
    }

    companion object {
        /** An Admin profile ([admin]): it manages sources, profiles, Parental Controls and backups. */
        private const val KEY_ADMIN = "admin"

        /**
         * Retired: the Admin flag's old name, install-wide (`dev_mode`) and then per profile
         * (`dev_mode_<profileId>`). No longer written nor synced. Read as the fallback until the
         * one-time upgrade ([upgradeAdminKeys]) has run, and applied when an older build still
         * sends it.
         */
        private const val KEY_LEGACY_DEV_MODE = "dev_mode"
        private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"

        /**
         * Retired: the source each profile last picked, from when a device had one source at a
         * time. No longer written nor synced; a value an older build sends is ignored. Read only
         * by the one-time upgrade to per-profile sources ([seedProfileSourcesOnce]).
         */
        private const val KEY_LAST_PROVIDER = "last_provider"
        private const val KEY_PROFILE_SOURCES = "profile_sources"
        private const val KEY_PROFILE_SOURCES_SEEDED = "profile_sources_seeded_v1"
        private const val KEY_PROFILE_SOURCE_RECORDS_QUEUED = "profile_source_records_queued_v1"
        private const val KEY_AUTOPLAY_NEXT_EPISODE = "autoplay_next_episode"

        /** A profile's track languages ([trackLanguages]): per profile and synced. */
        private const val KEY_AUDIO_LANGUAGE = "audio_language"
        private const val KEY_SUBTITLE_LANGUAGE = "subtitle_language"
        private const val KEY_SUBTITLES_OTHER_AUDIO_ONLY = "subtitles_other_audio_only"
        private val TRACK_LANGUAGE_CODE = Regex("[a-z]{2,3}")

        /** A child profile ([isChildProfile]); public for the sync applier, which re-applies the filters. */
        const val KEY_CHILD_PROFILE = "child_profile"

        /** A Nerd profile ([nerdMode]): it sees the stats and extra information. */
        private const val KEY_NERD_MODE = "nerd_mode"
        private const val KEY_RECENT_ROW_SIZE = "recent_row_size"
        private const val KEY_PER_SOURCE_PLAYBACK_MOVED = "per_source_playback_moved_v1"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_FAILURES = "pin_failures"
        private const val KEY_PIN_WAIT_UNTIL = "pin_wait_until"
        private const val KEY_CHILD_LOCK_FAILURES = "child_lock_failures"
        private const val KEY_CHILD_LOCK_WAIT_UNTIL = "child_lock_wait_until"
        private const val KEY_PROVIDER_NAME = "provider_name"
        private const val KEY_FAVORITES_MAX_SIZE = "favorites_max_size"
        private const val KEY_CACHE_EXPIRY_HOURS = "cache_expiry_hours"
        private const val KEY_UI_SCALE = "ui_scale"
        private const val KEY_THEME_ID = "theme_id"
        private const val KEY_UI_STYLE_ID = "ui_style_id"
        private const val KEY_UI_THEME_ID = "ui_theme_id"
        private const val KEY_POSTER_BACKDROP = "poster_backdrop"
        private const val KEY_ACCENT_ID = "accent_id"
        private const val KEY_EPG_URL = "epg_url"
        private const val KEY_EPG_TIMEZONE_OFFSET = "epg_timezone_offset"
        private const val KEY_EPG_AUTO_REFRESH = "epg_auto_refresh"
        private const val KEY_EPG_REFRESH_INTERVAL = "epg_refresh_interval"
        private const val KEY_CONTENT_AUTO_REFRESH = "content_auto_refresh"
        private const val KEY_CONTENT_REFRESH_TIME = "content_refresh_time"
        private const val KEY_CELLULAR_LIVE_MULTIPLIER = "cellular_live_multiplier"
        private const val KEY_CELLULAR_VOD_MULTIPLIER = "cellular_vod_multiplier"
        private const val KEY_HAS_PROVIDER_CACHE = "has_provider_cache"
        private const val KEY_FAVORITE_CATEGORY_ROWS_PURGED = "favorite_category_rows_purged_v1"
        private const val KEY_AUTO_XMLTV_SOURCES_CLEANED = "auto_xmltv_sources_cleaned_v1"
        private const val KEY_EPG_REFRESH_INTERVAL_COPIED = "epg_refresh_interval_copied_v1"
        private const val KEY_WATCH_DELAY_SECONDS = "watch_delay_seconds"
        private const val KEY_SHOW_CLOCK = "show_clock"
        private const val KEY_CLOCK_BACKGROUND = "clock_background"
        private const val KEY_USE_DEFAULT_USER_AGENT = "use_default_user_agent"
        private const val KEY_CUSTOM_USER_AGENT = "custom_user_agent"
        private const val KEY_DOH_SERVICE = "doh_service"
        private const val KEY_DOH_CUSTOM_URL = "doh_custom_url"
        private const val KEY_MATCH_FRAME_RATE = "match_frame_rate"
        private const val KEY_KEY_INPUT_UNTIL = "key_input_until"
        private const val KEY_REMINDER_LEAD_MINUTES = "reminder_lead_minutes"
        private const val KEY_SHOW_TMDB_CHARTS = "show_tmdb_charts"
        private const val KEY_SHOW_SPORTS = "show_sports"
        const val KEY_CHARTS_SHOW_MISSING = "charts_show_missing"
        private const val KEY_NEW_EPISODES_TOLD_AT = "new_episodes_told_at"
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val KEY_EPG_SEARCH_HISTORY = "epg_search_history"
        private const val KEY_LAST_TAB = "last_tab"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_UI_LANGUAGE = "ui_language"
        private const val KEY_SHARE_NOW_PLAYING = "share_now_playing"
        private const val KEY_DIAGNOSTICS_CLEARED_AT = "diagnostics_cleared_at"
        private const val KEY_SHARE_LOGS_WITH_GROUP = "share_logs_with_group"
        private const val KEY_LAST_SHRINK_AT_MS = "last_shrink_at_ms"
        private const val KEY_ORPHAN_SWEEP_PENDING = "orphan_sweep_pending"
        private const val KEY_LAST_SHRINK_DURATION_MS = "last_shrink_duration_ms"
        private const val KEY_LAST_SHRINK_ROWS_REMOVED = "last_shrink_rows_removed"
        private const val KEY_LAST_SHRINK_BYTES_RECLAIMED = "last_shrink_bytes_reclaimed"
        private const val MAX_SEARCH_HISTORY = 20
        const val DEFAULT_WATCH_HISTORY_SIZE = 25
        const val DEFAULT_WATCH_DELAY_SECONDS = 10
        const val MIN_WATCH_DELAY_SECONDS = 5
        const val MAX_WATCH_DELAY_SECONDS = 120
        const val DEFAULT_FAVORITES_MAX_SIZE = 100
        const val DEFAULT_CACHE_EXPIRY_HOURS = 24
        const val DEFAULT_UI_SCALE = 0.8f
        const val DEFAULT_EPG_URL = ""
        const val DEFAULT_EPG_REFRESH_INTERVAL = 24
        const val DEFAULT_CONTENT_REFRESH_TIME = "04:00"
        const val DEFAULT_CELLULAR_MULTIPLIER = 1.0f
        const val DEFAULT_THEME_ID = "deep_night"
        const val DEFAULT_UI_STYLE_ID = "modern"

        /** The accent colour id for the colour theme's own accent: what every profile has until it picks one. */
        const val DEFAULT_ACCENT_ID = "theme"

        /** The app languages a profile can choose. */
        val UI_LANGUAGES = setOf("en", "fr", "mg")

        /**
         * The user's TMDB key: synced like a setting, but stored in [TmdbKeyStore]'s encrypted file,
         * not in these prefs. Sync records are end-to-end encrypted, so the server never sees it.
         */
        const val KEY_TMDB_API_KEY = "tmdb_api_key"

        /** Settings kept the same on every device by live sync; those in [PER_PROFILE_SETTING_KEYS] are per profile. */
        val SYNCED_SETTING_KEYS =
            listOf(
                KEY_THEME_ID,
                KEY_UI_STYLE_ID,
                KEY_UI_THEME_ID,
                KEY_POSTER_BACKDROP,
                KEY_ACCENT_ID,
                KEY_UI_LANGUAGE,
                KEY_ADMIN,
                KEY_AUTOPLAY_NEXT_EPISODE,
                KEY_AUDIO_LANGUAGE,
                KEY_SUBTITLE_LANGUAGE,
                KEY_SUBTITLES_OTHER_AUDIO_ONLY,
                KEY_TMDB_API_KEY,
                KEY_PIN_HASH,
                KEY_CHILD_PROFILE,
                KEY_NERD_MODE,
                KEY_CHARTS_SHOW_MISSING,
            ) + ParentalList.entries.map { it.key }
        val PER_PROFILE_SETTING_KEYS =
            setOf(
                KEY_THEME_ID,
                KEY_UI_STYLE_ID,
                KEY_UI_THEME_ID,
                KEY_POSTER_BACKDROP,
                KEY_ACCENT_ID,
                KEY_UI_LANGUAGE,
                KEY_ADMIN,
                KEY_AUTOPLAY_NEXT_EPISODE,
                KEY_AUDIO_LANGUAGE,
                KEY_SUBTITLE_LANGUAGE,
                KEY_SUBTITLES_OTHER_AUDIO_ONLY,
                KEY_PIN_HASH,
                KEY_CHILD_PROFILE,
                KEY_NERD_MODE,
                KEY_CHARTS_SHOW_MISSING,
            )

        /**
         * A profile's sources sync one record per source — `profile_source:<providerKey>`, true or
         * false — not as one list: last writer wins per record, so two devices turning on different
         * sources before they sync both keep them, a source a device added while unlinked survives
         * it joining a group, and turning one off still beats an older "on". A whole-list
         * `profile_sources` record from a build before this is ignored.
         */
        const val PROFILE_SOURCE_SETTING_PREFIX = "profile_source:"

        fun profileSourceSettingKey(providerKey: String) = PROFILE_SOURCE_SETTING_PREFIX + providerKey

        /**
         * A live sync device's name as the group calls it, one shared record per device —
         * `device_name:<deviceId>`, the name or "" for the server's (the device's model, set when
         * it joined). End-to-end encrypted like every record, so the server never sees it.
         */
        const val DEVICE_NAME_SETTING_PREFIX = "device_name:"

        fun deviceNameSettingKey(deviceId: String) = DEVICE_NAME_SETTING_PREFIX + deviceId

        /**
         * The app build a live sync device runs, one shared record per device —
         * `device_build:<deviceId>`, a [DeviceBuild] as JSON, written by that device only (the
         * device builds plan). An older build ignores the key.
         */
        const val DEVICE_BUILD_SETTING_PREFIX = "device_build:"

        fun deviceBuildSettingKey(deviceId: String) = DEVICE_BUILD_SETTING_PREFIX + deviceId

        /** The longest [DEVICE_BUILD_SETTING_PREFIX] value kept: far above a real one, so a bad record can't fill the prefs. */
        private const val MAX_DEVICE_BUILD_LENGTH = 1_000

        /**
         * When a person last used a live sync device, one shared record per device —
         * `device_activity:<deviceId>`, a [DeviceActivity] as JSON, written by that device only (the
         * background sync ping plan). An older build ignores the key.
         */
        const val DEVICE_ACTIVITY_SETTING_PREFIX = "device_activity:"

        fun deviceActivitySettingKey(deviceId: String) = DEVICE_ACTIVITY_SETTING_PREFIX + deviceId

        /** The longest [DEVICE_ACTIVITY_SETTING_PREFIX] value kept: far above a real one, so a bad record can't fill the prefs. */
        private const val MAX_DEVICE_ACTIVITY_LENGTH = 200

        /**
         * A short summary of a live sync device's recent crashes and errors, one shared record per
         * device — `device_report:<deviceId>`, a [DeviceReport] as JSON, written by that device only
         * (the device diagnostics sync plan). An older build ignores the key.
         */
        const val DEVICE_REPORT_SETTING_PREFIX = "device_report:"

        fun deviceReportSettingKey(deviceId: String) = DEVICE_REPORT_SETTING_PREFIX + deviceId

        /** The longest [DEVICE_REPORT_SETTING_PREFIX] value kept; a report has at most 12,000 characters. */
        const val MAX_DEVICE_REPORT_LENGTH = 16_000

        /** A report that did not change goes again after this time, for a device that updated since and ignored it before. */
        const val DEVICE_REPORT_RESEND_MS = 24 * 60 * 60 * 1000L

        /** The whole-list setting key a build before per-source records synced. */
        const val LEGACY_PROFILE_SOURCES_SETTING = KEY_PROFILE_SOURCES

        private val sourceKeysSerializer = ListSerializer(String.serializer())

        /** The Parental controls lists' setting keys: shared, not per profile. */
        val PARENTAL_KEYS = ParentalList.entries.map { it.key }.toSet()

        /**
         * Reset Settings (Admin → This Device → Danger Zone) removes these keys, so each one reads
         * its default again: this device's own settings, none of them synced, so the reset does
         * not reach the sync group. It keeps every synced setting ([SYNCED_SETTING_KEYS]: looks,
         * track languages, Admin, PINs, Nerd, child, Parental lists, the TMDB key), the profile in
         * use, each profile's sources, the live sync switches (Share What's Playing, Share Logs),
         * the one-time upgrade marks, the search histories and the stored figures. Sources, their
         * logins, profiles, history and favourites are not in these prefs.
         */
        val DEVICE_SETTING_KEYS =
            listOf(
                KEY_LANGUAGE,
                KEY_UI_SCALE,
                KEY_RECENT_ROW_SIZE,
                KEY_WATCH_DELAY_SECONDS,
                KEY_REMINDER_LEAD_MINUTES,
                KEY_SHOW_CLOCK,
                KEY_CLOCK_BACKGROUND,
                NightAudioSetting.KEY,
                KEY_MATCH_FRAME_RATE,
                KEY_KEY_INPUT_UNTIL,
                KEY_DOH_SERVICE,
                KEY_DOH_CUSTOM_URL,
                KEY_USE_DEFAULT_USER_AGENT,
                KEY_CUSTOM_USER_AGENT,
                KEY_SHOW_TMDB_CHARTS,
                KEY_SHOW_SPORTS,
                KEY_CONTENT_AUTO_REFRESH,
                KEY_CONTENT_REFRESH_TIME,
                KEY_EPG_TIMEZONE_OFFSET,
            )
        const val MAX_DEVICE_NAME_LENGTH = 64
        const val MIN_CELLULAR_MULTIPLIER = 0.5f
        const val MAX_CELLULAR_MULTIPLIER = 3.0f
    }

    /**
     * The profile using this device. Per device and never synced: the TV and a phone are often in
     * different hands at the same time. See the live sync plan → User profiles.
     */
    var activeProfileId: String
        get() = prefs.getString(KEY_ACTIVE_PROFILE_ID, null) ?: ProfileEntity.DEFAULT_ID
        set(value) = prefs.edit { putString(KEY_ACTIVE_PROFILE_ID, value) }

    /**
     * Writes to disk now the changes that `apply()` still has in its queue. Call it off the main
     * thread before the process ends on purpose (Restart App), so no setting is lost.
     */
    fun flush() {
        prefs.edit(commit = true) {}
    }

    /** Reset Settings: removes [DEVICE_SETTING_KEYS] and writes the change at once. Off the main thread. */
    fun resetDeviceSettings() {
        prefs.edit(commit = true) { DEVICE_SETTING_KEYS.forEach(::remove) }
    }

    /**
     * Whether live sync tells the group what this device is playing. Per device — not per profile
     * and never synced (not in [SYNCED_SETTING_KEYS]): turning it on for the kids' TV must not turn
     * it on everywhere. Off until turned on; a device that joins a group turns it on
     * (`SyncSettingsViewModel`). See the live sync now playing plan.
     */
    var shareNowPlaying: Boolean
        get() = prefs.getBoolean(KEY_SHARE_NOW_PLAYING, false)
        set(value) = prefs.edit { putBoolean(KEY_SHARE_NOW_PLAYING, value) }

    /**
     * When Logs was last cleared on this device (epoch ms), or 0. Local only. The device report
     * leaves out older entries, so Clear clears it too, also the exits that the system keeps (the
     * device diagnostics sync plan).
     */
    var diagnosticsClearedAt: Long
        get() = prefs.getLong(KEY_DIAGNOSTICS_CLEARED_AT, 0L)
        set(value) = prefs.edit { putLong(KEY_DIAGNOSTICS_CLEARED_AT, value) }

    /**
     * Whether live sync tells the group a summary of this device's crashes and errors (the device
     * diagnostics sync plan). Per device and never synced, as [shareNowPlaying]. On until turned
     * off: a TV that is hard to reach then reports with no visit.
     */
    var shareLogsWithGroup: Boolean
        get() = prefs.getBoolean(KEY_SHARE_LOGS_WITH_GROUP, true)
        set(value) = prefs.edit { putBoolean(KEY_SHARE_LOGS_WITH_GROUP, value) }

    /**
     * Night Audio (quieter loud sounds, clearer speech). Per device — not per profile and never
     * synced (not in [SYNCED_SETTING_KEYS]): night viewing is a room thing. Off until turned on, and
     * it stays on until turned off. The player service reads the same key directly and follows
     * every change, so this property is the one place to write it. See the Night Audio plan.
     */
    var nightAudio: Boolean
        get() = prefs.getBoolean(NightAudioSetting.KEY, false)
        set(value) = prefs.edit { putBoolean(NightAudioSetting.KEY, value) }

    /**
     * Match Frame Rate (TV, This Device): the full-screen player asks the display for a mode at
     * the frame rate of the content. Per device, never synced (not in [SYNCED_SETTING_KEYS]) and
     * not exported: each TV and its HDMI chain react in their own way. Off until turned on: the
     * screen goes black for a few seconds at each change. See the match frame rate plan.
     */
    var matchFrameRate: Boolean
        get() = prefs.getBoolean(KEY_MATCH_FRAME_RATE, false)
        set(value) = prefs.edit { putBoolean(KEY_MATCH_FRAME_RATE, value) }

    /** [nightAudio], now and on every change (from the player menu or This Device). */
    fun observeNightAudio(): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(nightAudio) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(nightAudio)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * The active profile is an Admin — each profile has its own flag, off until turned on. See
     * the profile scoped settings plan. Falls back to the old keys until [upgradeAdminKeys] has run.
     */
    var isAdmin: Boolean
        get() = admin(activeProfileId)
        set(value) = setAdmin(activeProfileId, value)

    /**
     * [profileId] is an Admin, whichever profile this device uses (its profile page edits it).
     * Before [upgradeAdminKeys] has run, the old `dev_mode_<profileId>`, then the install-wide
     * `dev_mode`, is the fallback.
     */
    fun admin(profileId: String): Boolean =
        prefs.getBoolean(
            adminKey(profileId),
            prefs.getBoolean(legacyDevModeKey(profileId), prefs.getBoolean(KEY_LEGACY_DEV_MODE, false)),
        )

    fun setAdmin(
        profileId: String,
        enabled: Boolean,
    ) {
        prefs.edit { putBoolean(adminKey(profileId), enabled) }
        SettingsSyncQueue.setting(context, KEY_ADMIN, profileId)
    }

    /**
     * [profileId] is a child's: every Xtream source shows it only what Parental controls let through
     * ([org.njarasoa.fijerena.core.network.provider.CategoryFilters.child]) and it is never
     * Admin. Per profile and synced; off until turned on. See the household UX plan, Phase 1.
     */
    fun isChildProfile(profileId: String): Boolean = prefs.getBoolean(profileKey(KEY_CHILD_PROFILE, profileId), false)

    /**
     * Makes [profileId] a child's or not. A profile that becomes a child's starts with no search
     * history: the searches typed before were a grown-up's, and a child must not see them.
     */
    fun setChildProfile(
        profileId: String,
        child: Boolean,
    ) {
        val becomesChild = child && !isChildProfile(profileId)
        prefs.edit {
            if (becomesChild) removeSearchHistories(profileId)
            putBoolean(profileKey(KEY_CHILD_PROFILE, profileId), child)
        }
        SettingsSyncQueue.setting(context, KEY_CHILD_PROFILE, profileId)
    }

    /**
     * The active profile is a Nerd: it sees the stats and extra information (source badges, stream
     * statistics, raw error text). Per profile and synced; off until turned on. A child is never a
     * Nerd. See the Nerd role plan.
     */
    val isNerdMode: Boolean get() = nerdMode(activeProfileId)

    /** [profileId] is a Nerd, whichever profile this device uses; never for a child. */
    fun nerdMode(profileId: String): Boolean = !isChildProfile(profileId) && storedNerdMode(profileId)

    /** [profileId]'s stored Nerd flag, also on a child, for the code that clears it there. */
    fun storedNerdMode(profileId: String): Boolean = prefs.getBoolean(profileKey(KEY_NERD_MODE, profileId), false)

    fun setNerdMode(
        profileId: String,
        enabled: Boolean,
    ) {
        prefs.edit { putBoolean(profileKey(KEY_NERD_MODE, profileId), enabled) }
        SettingsSyncQueue.setting(context, KEY_NERD_MODE, profileId)
    }

    /** Drops a deleted profile's Nerd flag. */
    fun removeNerdMode(profileId: String) = prefs.edit { remove(profileKey(KEY_NERD_MODE, profileId)) }

    /** Drops a deleted profile's child flag. */
    fun removeChildProfile(profileId: String) = prefs.edit { remove(profileKey(KEY_CHILD_PROFILE, profileId)) }

    /**
     * One-time upgrade of the Admin flag's old keys: copies each `dev_mode_<profileId>` to
     * `admin_<profileId>` (unless that profile already has it), gives every other profile in
     * [profileIds] the install-wide `dev_mode` flag when there is one, then removes all the old
     * keys, so profiles added later start off.
     */
    fun upgradeAdminKeys(profileIds: List<String>) {
        val all = prefs.all
        val perProfile = all.keys.filter { it.startsWith(legacyDevModeKey("")) }
        if (perProfile.isEmpty() && KEY_LEGACY_DEV_MODE !in all) return
        val installWide = all[KEY_LEGACY_DEV_MODE] as? Boolean
        prefs.edit {
            perProfile.forEach { old ->
                val id = old.removePrefix(legacyDevModeKey(""))
                val value = all[old] as? Boolean
                if (value != null && adminKey(id) !in all) putBoolean(adminKey(id), value)
                remove(old)
            }
            if (installWide != null) {
                profileIds
                    .filterNot { adminKey(it) in all || legacyDevModeKey(it) in all }
                    .forEach { putBoolean(adminKey(it), installWide) }
            }
            remove(KEY_LEGACY_DEV_MODE)
        }
    }

    /**
     * Whether the active profile's TV-show episodes roll on to the next one, after a short
     * countdown, when they end. Per profile and synced, like [isAdmin]; off until turned on.
     */
    var autoplayNextEpisode: Boolean
        get() = autoplayNextEpisode(activeProfileId)
        set(value) = setAutoplayNextEpisode(activeProfileId, value)

    /** [profileId]'s "Play next episode automatically", whichever profile this device uses. */
    fun autoplayNextEpisode(profileId: String): Boolean = prefs.getBoolean(profileKey(KEY_AUTOPLAY_NEXT_EPISODE, profileId), false)

    fun setAutoplayNextEpisode(
        profileId: String,
        enabled: Boolean,
    ) {
        prefs.edit { putBoolean(profileKey(KEY_AUTOPLAY_NEXT_EPISODE, profileId), enabled) }
        SettingsSyncQueue.setting(context, KEY_AUTOPLAY_NEXT_EPISODE, profileId)
    }

    /**
     * The active profile's track languages: the audio and subtitle languages that films and
     * episodes start in when they have no saved track choice (the preferred track languages plan).
     */
    val trackLanguages: TrackLanguagePreference
        get() = trackLanguages(activeProfileId)

    /** [profileId]'s track languages; blank values and the switch on until set. */
    fun trackLanguages(profileId: String): TrackLanguagePreference =
        TrackLanguagePreference(
            audio = prefs.getString(profileKey(KEY_AUDIO_LANGUAGE, profileId), null).orEmpty(),
            subtitle = prefs.getString(profileKey(KEY_SUBTITLE_LANGUAGE, profileId), null).orEmpty(),
            subtitlesOtherAudioOnly = prefs.getBoolean(profileKey(KEY_SUBTITLES_OTHER_AUDIO_ONLY, profileId), true),
        )

    /** [profileId]'s audio language: an ISO 639-1 code, or blank for no setting. */
    fun setAudioLanguage(
        profileId: String,
        code: String,
    ) {
        prefs.edit { putString(profileKey(KEY_AUDIO_LANGUAGE, profileId), code) }
        SettingsSyncQueue.setting(context, KEY_AUDIO_LANGUAGE, profileId)
    }

    /** [profileId]'s subtitle language: an ISO 639-1 code, [TrackLanguagePreference.SUBTITLES_OFF], or blank for the stream's default. */
    fun setSubtitleLanguage(
        profileId: String,
        value: String,
    ) {
        prefs.edit { putString(profileKey(KEY_SUBTITLE_LANGUAGE, profileId), value) }
        SettingsSyncQueue.setting(context, KEY_SUBTITLE_LANGUAGE, profileId)
    }

    fun setSubtitlesOtherAudioOnly(
        profileId: String,
        on: Boolean,
    ) {
        prefs.edit { putBoolean(profileKey(KEY_SUBTITLES_OTHER_AUDIO_ONLY, profileId), on) }
        SettingsSyncQueue.setting(context, KEY_SUBTITLES_OTHER_AUDIO_ONLY, profileId)
    }

    /**
     * How many cards each Recent row shows, on this device: the rows merge every source, so one
     * number rather than one per source (D4). 1–100.
     */
    var recentRowSize: Int
        get() = prefs.getInt(KEY_RECENT_ROW_SIZE, DEFAULT_WATCH_HISTORY_SIZE)
        set(value) = prefs.edit { putInt(KEY_RECENT_ROW_SIZE, value.coerceIn(1, 100)) }

    /**
     * Once: the per-source Recent row size becomes [recentRowSize] (per device), the largest size
     * any source had ([sourceRecentSizes]). Written here only, not synced: every device works the
     * same answer out from the same sources.
     */
    fun movePerSourcePlaybackOnce(sourceRecentSizes: List<Int>) {
        if (prefs.getBoolean(KEY_PER_SOURCE_PLAYBACK_MOVED, false)) return
        prefs.edit {
            if (!prefs.contains(KEY_RECENT_ROW_SIZE)) {
                sourceRecentSizes.maxOrNull()?.let { putInt(KEY_RECENT_ROW_SIZE, it.coerceIn(1, 100)) }
            }
            putBoolean(KEY_PER_SOURCE_PLAYBACK_MOVED, true)
        }
    }

    /** The source [profileId] last picked under the retired [KEY_LAST_PROVIDER], if this device has it stored. */
    private fun lastProviderKey(profileId: String): String? = prefs.getString(profileKey(KEY_LAST_PROVIDER, profileId), null)

    /**
     * The `providerKey`s of the sources [profileId] has (multi-source plan, P1): per profile and
     * synced, so a profile has the same sources on every device. Null when nothing is stored — a
     * profile from before [seedProfileSourcesOnce], or one synced in from an older build. Keys of
     * sources this device doesn't have (deleted, or not synced here yet) are kept: the resolver
     * (`ProviderRepository.profileSources`) skips them. See
     * the multi-source search history plan → Phase 2.
     */
    fun profileSourceKeys(profileId: String): Set<String>? =
        decodeSourceKeys(prefs.getString(profileKey(KEY_PROFILE_SOURCES, profileId), null))

    fun setProfileSourceKeys(
        profileId: String,
        keys: Set<String>,
    ) {
        val before = profileSourceKeys(profileId)
        if (before == keys) return
        prefs.edit { putString(profileKey(KEY_PROFILE_SOURCES, profileId), encodeSourceKeys(keys)) }
        val changed = if (before == null) keys else (keys - before) + (before - keys)
        changed.forEach { SettingsSyncQueue.setting(context, profileSourceSettingKey(it), profileId) }
    }

    /** Turns [providerKey] on for [profileId], keeping the sources it already has. */
    fun addProfileSource(
        profileId: String,
        providerKey: String,
    ) = setProfileSourceKeys(profileId, profileSourceKeys(profileId).orEmpty() + providerKey)

    /**
     * The active profile and its Admin flag ([isAdmin]), now and whenever either changes (a
     * profile switch, the switch on its page, or a value received from another device).
     */
    fun observeAdmin(): Flow<Pair<String, Boolean>> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(activeProfileId to isAdmin) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(activeProfileId to isAdmin)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** [isNerdMode], now and whenever it changes (a profile switch, a switch, a value from another device). */
    fun observeNerdMode(): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(isNerdMode) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(isNerdMode)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** [profileSourceKeys], now and on every change (an edit here or a value received from another device). */
    fun observeProfileSourceKeys(profileId: String): Flow<Set<String>?> {
        val stored = profileKey(KEY_PROFILE_SOURCES, profileId)
        return callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed == stored) trySend(profileSourceKeys(profileId))
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(profileSourceKeys(profileId))
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()
    }

    /**
     * One-time upgrade (multi-source plan, O2): each profile in [profileIds] gets only the source it
     * last picked ([lastProviderKey], when [existingKeys] still has it); one that never picked gets
     * [activeKey], the source this device is on. A profile that already has its sources — received
     * from another device before this ran — keeps them. Per device and not sent: every device works
     * it out the same from the synced last pick, and sending it could overwrite a choice made on a
     * device that upgraded first. A new link sends it with everything else (`LocalRecords`).
     */
    fun seedProfileSourcesOnce(
        profileIds: List<String>,
        existingKeys: Set<String>,
        activeKey: String?,
    ) {
        if (prefs.getBoolean(KEY_PROFILE_SOURCES_SEEDED, false)) return
        prefs.edit(commit = true) {
            profileIds.filterNot { prefs.contains(profileKey(KEY_PROFILE_SOURCES, it)) }.forEach { id ->
                val key = lastProviderKey(id)?.takeIf { it in existingKeys } ?: activeKey
                if (key != null) putString(profileKey(KEY_PROFILE_SOURCES, id), encodeSourceKeys(setOf(key)))
            }
            putBoolean(KEY_PROFILE_SOURCES_SEEDED, true)
        }
    }

    /**
     * One-time upgrade flag: whether this device has seeded the per-source `profile_source:<key>`
     * records (see `ProfileRepository.migrateLegacyProfileSettings`).
     */
    var profileSourceRecordsQueued: Boolean
        get() = prefs.getBoolean(KEY_PROFILE_SOURCE_RECORDS_QUEUED, false)
        set(value) = prefs.edit { putBoolean(KEY_PROFILE_SOURCE_RECORDS_QUEUED, value) }

    /** The name the group gave live sync device [deviceId]; null when it has none (the server's name then). */
    fun deviceName(deviceId: String): String? = prefs.getString(DEVICE_NAME_SETTING_PREFIX + deviceId, null)?.takeIf { it.isNotBlank() }

    /** Every device's name set here or received, by device id ("" for one put back to the server's). */
    fun deviceNames(): Map<String, String> =
        prefs.all.entries
            .filter { it.key.startsWith(DEVICE_NAME_SETTING_PREFIX) }
            .associate { it.key.removePrefix(DEVICE_NAME_SETTING_PREFIX) to (it.value as? String).orEmpty() }

    /** Names live sync device [deviceId] for the whole group; blank goes back to the server's name. */
    fun setDeviceName(
        deviceId: String,
        name: String,
    ) {
        prefs.edit { putString(DEVICE_NAME_SETTING_PREFIX + deviceId, name.trim().take(MAX_DEVICE_NAME_LENGTH)) }
        SettingsSyncQueue.setting(context, deviceNameSettingKey(deviceId))
    }

    /** Every device's reported build, by device id; a value that doesn't read is left out. */
    fun deviceBuilds(): Map<String, DeviceBuild> =
        prefs.all.entries
            .filter { it.key.startsWith(DEVICE_BUILD_SETTING_PREFIX) }
            .mapNotNull { (key, value) -> decodeDeviceBuild(value as? String)?.let { key.removePrefix(DEVICE_BUILD_SETTING_PREFIX) to it } }
            .toMap()

    /**
     * Records this device's [build] for its group, only when it differs from the one recorded: a
     * new install, an update or an Android update sends one record, a plain start none. True when
     * it was recorded.
     */
    fun reportDeviceBuild(
        deviceId: String,
        build: DeviceBuild,
    ): Boolean {
        val key = deviceBuildSettingKey(deviceId)
        if (decodeDeviceBuild(prefs.getString(key, null)) == build) return false
        prefs.edit { putString(key, SyncPayloads.json.encodeToString(DeviceBuild.serializer(), build)) }
        SettingsSyncQueue.setting(context, key)
        return true
    }

    /** [deviceBuilds], now and on every change (a device reporting a new build). */
    fun observeDeviceBuilds(): Flow<Map<String, DeviceBuild>> =
        callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed?.startsWith(DEVICE_BUILD_SETTING_PREFIX) == true) trySend(deviceBuilds())
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(deviceBuilds())
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** Every device's last use, by device id; a value that doesn't read is left out (the background sync ping plan). */
    fun deviceActivities(): Map<String, DeviceActivity> =
        prefs.all.entries
            .filter { it.key.startsWith(DEVICE_ACTIVITY_SETTING_PREFIX) }
            .mapNotNull { (key, value) ->
                decodeDeviceActivity(value as? String)?.let { key.removePrefix(DEVICE_ACTIVITY_SETTING_PREFIX) to it }
            }.toMap()

    /**
     * Records that a person used this device at [lastActiveAt] (wall clock) for its group, when it is
     * later than the one recorded: an earlier time never replaces a later one. True when it was
     * recorded and queued to send.
     */
    fun reportDeviceActivity(
        deviceId: String,
        lastActiveAt: Long,
    ): Boolean {
        val key = deviceActivitySettingKey(deviceId)
        val recorded = decodeDeviceActivity(prefs.getString(key, null))?.lastActiveAt ?: 0L
        if (lastActiveAt <= recorded) return false
        prefs.edit {
            putString(key, SyncPayloads.json.encodeToString(DeviceActivity.serializer(), DeviceActivity(lastActiveAt)))
        }
        SettingsSyncQueue.setting(context, key)
        return true
    }

    /** [deviceActivities], now and on every change (a device reporting a later use). */
    fun observeDeviceActivities(): Flow<Map<String, DeviceActivity>> =
        callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed?.startsWith(DEVICE_ACTIVITY_SETTING_PREFIX) == true) trySend(deviceActivities())
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(deviceActivities())
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    private fun decodeDeviceActivity(text: String?): DeviceActivity? =
        text?.let {
            try {
                SyncPayloads.json.decodeFromString(DeviceActivity.serializer(), it)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

    private fun decodeDeviceBuild(text: String?): DeviceBuild? =
        text?.let {
            try {
                SyncPayloads.json.decodeFromString(DeviceBuild.serializer(), it)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

    /** Every device's report, by device id; a value that doesn't read is left out (the device diagnostics sync plan). */
    fun deviceReports(): Map<String, DeviceReport> =
        prefs.all.entries
            .filter { it.key.startsWith(DEVICE_REPORT_SETTING_PREFIX) }
            .mapNotNull { (key, value) ->
                decodeDeviceReport(value as? String)?.let { key.removePrefix(DEVICE_REPORT_SETTING_PREFIX) to it }
            }.toMap()

    /**
     * Records this device's [report] for its group when it differs from the one recorded (its send
     * time aside), or when the one recorded is [DEVICE_REPORT_RESEND_MS] old. True when it was
     * recorded and queued to send.
     */
    fun reportDeviceReport(
        deviceId: String,
        report: DeviceReport,
    ): Boolean {
        val key = deviceReportSettingKey(deviceId)
        val stored = decodeDeviceReport(prefs.getString(key, null))
        val send =
            stored == null ||
                stored.copy(sentAt = 0) != report.copy(sentAt = 0) ||
                report.sentAt - stored.sentAt >= DEVICE_REPORT_RESEND_MS
        if (send) {
            prefs.edit { putString(key, SyncPayloads.json.encodeToString(DeviceReport.serializer(), report)) }
            SettingsSyncQueue.setting(context, key)
        }
        return send
    }

    /** [deviceReports], now and on every change (a device sending a new report). */
    fun observeDeviceReports(): Flow<Map<String, DeviceReport>> =
        callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed?.startsWith(DEVICE_REPORT_SETTING_PREFIX) == true) trySend(deviceReports())
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(deviceReports())
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    private fun decodeDeviceReport(text: String?): DeviceReport? =
        text?.let {
            try {
                SyncPayloads.json.decodeFromString(DeviceReport.serializer(), it)
            } catch (e: IllegalArgumentException) {
                // cancellation-ok: non-suspend
                null
            }
        }

    /** [deviceNames] with blanks left out, now and on every change (a rename here or from another device). */
    fun observeDeviceNames(): Flow<Map<String, String>> =
        callbackFlow {
            val current = { deviceNames().filterValues { it.isNotBlank() } }
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed?.startsWith(DEVICE_NAME_SETTING_PREFIX) == true) trySend(current())
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(current())
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** Drops a deleted profile's sources. */
    fun removeProfileSources(profileId: String) = prefs.edit { remove(profileKey(KEY_PROFILE_SOURCES, profileId)) }

    private fun encodeSourceKeys(keys: Set<String>): String = Json.encodeToString(sourceKeysSerializer, keys.sorted())

    /** Null for nothing stored, or for a value that isn't a JSON array of strings. */
    private fun decodeSourceKeys(raw: String?): Set<String>? =
        raw?.let {
            try {
                Json.decodeFromString(sourceKeysSerializer, it).toSet()
            } catch (_: IllegalArgumentException) {
                // cancellation-ok: non-suspend
                null
            }
        }

    /**
     * A setting received from another device (live sync): written straight to prefs, not through
     * the setters, which would queue it to be sent back. Keys not in [SYNCED_SETTING_KEYS] are
     * ignored: a newer version may sync more, and an older one still sends the retired guide
     * auto-refresh keys. The exception is `dev_mode`, the Admin flag's old name: it goes to the
     * Admin flag. A value this version can't use (a blank theme, a switch that is not a boolean) is
     * dropped and the local value stays, so one bad record can't break every linked device (R-09).
     * An unknown theme id is kept: `paletteById` falls back to the default palette.
     */
    fun applyRemoteSetting(
        key: String,
        profileId: String,
        value: kotlinx.serialization.json.JsonPrimitive,
    ) {
        when {
            key == KEY_TMDB_API_KEY -> {
                if (value.isString) TmdbKeyStore(context).applyRemote(value.content)
            }

            key.startsWith(DEVICE_NAME_SETTING_PREFIX) -> {
                if (value.isString) prefs.edit { putString(key, value.content.trim().take(MAX_DEVICE_NAME_LENGTH)) }
            }

            key.startsWith(DEVICE_BUILD_SETTING_PREFIX) -> {
                applyRemoteText(key, value, MAX_DEVICE_BUILD_LENGTH)
            }

            key.startsWith(DEVICE_REPORT_SETTING_PREFIX) -> {
                applyRemoteText(key, value, MAX_DEVICE_REPORT_LENGTH)
            }

            key.startsWith(DEVICE_ACTIVITY_SETTING_PREFIX) -> {
                applyRemoteText(key, value, MAX_DEVICE_ACTIVITY_LENGTH)
            }

            key.startsWith(PROFILE_SOURCE_SETTING_PREFIX) -> {
                applyRemoteProfileSource(key, profileId, value)
            }

            else -> {
                applyRemotePlainSetting(key, profileId, value)
            }
        }
    }

    /** A text value kept as it came, under its own key, when it is not longer than [maxLength]. */
    private fun applyRemoteText(
        key: String,
        value: kotlinx.serialization.json.JsonPrimitive,
        maxLength: Int,
    ) {
        if (value.isString && value.content.length <= maxLength) prefs.edit { putString(key, value.content) }
    }

    /** One source of a profile turned on or off on another device (see [PROFILE_SOURCE_SETTING_PREFIX]). */
    private fun applyRemoteProfileSource(
        key: String,
        profileId: String,
        value: kotlinx.serialization.json.JsonPrimitive,
    ) {
        val on = value.booleanOrNull
        val providerKey = key.removePrefix(PROFILE_SOURCE_SETTING_PREFIX)
        val current = profileSourceKeys(profileId)
        // Off for a profile with nothing stored changes nothing: an empty list would mean "no sources".
        if (on != null && providerKey.isNotEmpty() && (current != null || on)) {
            val updated = if (on) current.orEmpty() + providerKey else current.orEmpty() - providerKey
            prefs.edit { putString(profileKey(KEY_PROFILE_SOURCES, profileId), encodeSourceKeys(updated)) }
        }
    }

    /** A setting of [SYNCED_SETTING_KEYS] (or `dev_mode`) received from another device; any other key is ignored. */
    private fun applyRemotePlainSetting(
        key: String,
        profileId: String,
        value: kotlinx.serialization.json.JsonPrimitive,
    ) {
        prefs.edit {
            when (key) {
                // KEY_LEGACY_DEV_MODE: the same flag as an older build still sends it.
                KEY_ADMIN, KEY_LEGACY_DEV_MODE -> {
                    value.booleanOrNull?.let { putBoolean(adminKey(profileId), it) }
                }

                KEY_AUTOPLAY_NEXT_EPISODE, KEY_POSTER_BACKDROP, KEY_CHARTS_SHOW_MISSING, KEY_NERD_MODE, KEY_SUBTITLES_OTHER_AUDIO_ONLY -> {
                    if (profileId != SyncKind.SHARED) value.booleanOrNull?.let { putBoolean(profileKey(key, profileId), it) }
                }

                KEY_CHILD_PROFILE -> {
                    if (profileId != SyncKind.SHARED) {
                        value.booleanOrNull?.let { child ->
                            if (child && !isChildProfile(profileId)) removeSearchHistories(profileId)
                            putBoolean(profileKey(key, profileId), child)
                        }
                    }
                }

                // Blank: the PIN was removed.
                KEY_PIN_HASH -> {
                    if (profileId != SyncKind.SHARED && value.isString) putString(profileKey(key, profileId), value.content)
                }

                in PARENTAL_KEYS -> {
                    if (value.isString) putString(key, value.content)
                }

                // A blank value, a 2- or 3-letter code, or (subtitles) "off"; any other value is dropped.
                KEY_AUDIO_LANGUAGE, KEY_SUBTITLE_LANGUAGE -> {
                    if (profileId != SyncKind.SHARED && value.isString && isTrackLanguage(key, value.content)) {
                        putString(profileKey(key, profileId), value.content)
                    }
                }

                // Blank: follow the device. Any other value that is not an app language is dropped.
                KEY_UI_LANGUAGE -> {
                    if (profileId != SyncKind.SHARED && value.isString && (value.content.isEmpty() || value.content in UI_LANGUAGES)) {
                        putString(profileKey(key, profileId), value.content)
                    }
                }

                // A device-wide theme an older build sends (profile id SHARED) has no profile to go to: dropped.
                KEY_THEME_ID, KEY_UI_STYLE_ID, KEY_UI_THEME_ID, KEY_ACCENT_ID -> {
                    if (profileId != SyncKind.SHARED && value.isString && value.content.isNotBlank()) {
                        putString(profileKey(key, profileId), value.content)
                    }
                }
            }
        }
    }

    /** The value of a synced setting as it is sent — [profileId] matters only for [PER_PROFILE_SETTING_KEYS]. */
    fun syncedSetting(
        key: String,
        profileId: String,
    ): kotlinx.serialization.json.JsonPrimitive? =
        when {
            key == KEY_TMDB_API_KEY -> {
                TmdbKeyStore(context).let { store -> if (store.hasValue()) kotlinx.serialization.json.JsonPrimitive(store.key) else null }
            }

            key.startsWith(DEVICE_NAME_SETTING_PREFIX) || key.startsWith(DEVICE_BUILD_SETTING_PREFIX) ||
                key.startsWith(DEVICE_REPORT_SETTING_PREFIX) || key.startsWith(DEVICE_ACTIVITY_SETTING_PREFIX) -> {
                prefs.getString(key, null)?.let { kotlinx.serialization.json.JsonPrimitive(it) }
            }

            key.startsWith(PROFILE_SOURCE_SETTING_PREFIX) -> {
                profileSourceKeys(profileId)?.let { keys ->
                    kotlinx.serialization.json.JsonPrimitive(key.removePrefix(PROFILE_SOURCE_SETTING_PREFIX) in keys)
                }
            }

            else -> {
                plainSyncedSetting(key, profileId)
            }
        }

    /** [syncedSetting] for a key of [SYNCED_SETTING_KEYS]; null when nothing is stored. */
    private fun plainSyncedSetting(
        key: String,
        profileId: String,
    ): kotlinx.serialization.json.JsonPrimitive? {
        val stored = if (key in PER_PROFILE_SETTING_KEYS) profileKey(key, profileId) else key
        return when {
            !prefs.contains(stored) -> {
                null
            }

            key in
                setOf(
                    KEY_ADMIN,
                    KEY_AUTOPLAY_NEXT_EPISODE,
                    KEY_CHILD_PROFILE,
                    KEY_NERD_MODE,
                    KEY_POSTER_BACKDROP,
                    KEY_CHARTS_SHOW_MISSING,
                    KEY_SUBTITLES_OTHER_AUDIO_ONLY,
                ) -> {
                kotlinx.serialization.json.JsonPrimitive(prefs.getBoolean(stored, false))
            }

            key in
                setOf(
                    KEY_THEME_ID,
                    KEY_UI_STYLE_ID,
                    KEY_UI_THEME_ID,
                    KEY_ACCENT_ID,
                    KEY_UI_LANGUAGE,
                    KEY_PIN_HASH,
                    KEY_AUDIO_LANGUAGE,
                    KEY_SUBTITLE_LANGUAGE,
                ) ||
                key in PARENTAL_KEYS -> {
                kotlinx.serialization.json.JsonPrimitive(prefs.getString(stored, null))
            }

            else -> {
                null
            }
        }
    }

    /** Drops a deleted profile's Admin flag. */
    fun removeAdmin(profileId: String) =
        prefs.edit {
            remove(adminKey(profileId))
            remove(legacyDevModeKey(profileId))
        }

    /**
     * [profileId]'s PIN as stored by `ProfilePins` (`salt:hash`), or null without one. Per profile
     * and synced, so one PIN works on every device; a removed PIN is kept blank so the removal
     * syncs too.
     */
    fun pinHash(profileId: String): String? = prefs.getString(profileKey(KEY_PIN_HASH, profileId), null)?.takeIf { it.isNotBlank() }

    fun setPinHash(
        profileId: String,
        hash: String?,
    ) {
        prefs.edit { putString(profileKey(KEY_PIN_HASH, profileId), hash.orEmpty()) }
        SettingsSyncQueue.setting(context, KEY_PIN_HASH, profileId)
    }

    /** Wrong PINs in a row for [profileId] on this device (not synced). */
    fun pinFailures(profileId: String): Int = prefs.getInt(profileKey(KEY_PIN_FAILURES, profileId), 0)

    /** When [profileId]'s PIN may be tried again on this device, epoch ms; 0 when it may now. */
    fun pinWaitUntil(profileId: String): Long = prefs.getLong(profileKey(KEY_PIN_WAIT_UNTIL, profileId), 0L)

    fun setPinThrottle(
        profileId: String,
        failures: Int,
        waitUntil: Long,
    ) = prefs.edit {
        putInt(profileKey(KEY_PIN_FAILURES, profileId), failures)
        putLong(profileKey(KEY_PIN_WAIT_UNTIL, profileId), waitUntil)
    }

    /**
     * Wrong PINs in a row typed to leave a child profile on this device (not synced). The child lock
     * counts them apart from each profile's own count, so a child's guesses never start a wait on
     * the Admin's Settings PIN.
     */
    val childLockFailures: Int get() = prefs.getInt(KEY_CHILD_LOCK_FAILURES, 0)

    /** When a PIN to leave a child profile may be tried again on this device, epoch ms; 0 when it may now. */
    val childLockWaitUntil: Long get() = prefs.getLong(KEY_CHILD_LOCK_WAIT_UNTIL, 0L)

    fun setChildLockThrottle(
        failures: Int,
        waitUntil: Long,
    ) = prefs.edit {
        putInt(KEY_CHILD_LOCK_FAILURES, failures)
        putLong(KEY_CHILD_LOCK_WAIT_UNTIL, waitUntil)
    }

    /** Drops a deleted profile's PIN and its wrong-PIN count. */
    fun removePin(profileId: String) =
        prefs.edit {
            remove(profileKey(KEY_PIN_HASH, profileId))
            remove(profileKey(KEY_PIN_FAILURES, profileId))
            remove(profileKey(KEY_PIN_WAIT_UNTIL, profileId))
        }

    /** Drops a deleted profile's autoplay-next-episode choice. */
    fun removeAutoplayNextEpisode(profileId: String) = prefs.edit { remove(profileKey(KEY_AUTOPLAY_NEXT_EPISODE, profileId)) }

    /** Drops a deleted profile's track languages. */
    fun removeTrackLanguages(profileId: String) =
        prefs.edit {
            remove(profileKey(KEY_AUDIO_LANGUAGE, profileId))
            remove(profileKey(KEY_SUBTITLE_LANGUAGE, profileId))
            remove(profileKey(KEY_SUBTITLES_OTHER_AUDIO_ONLY, profileId))
        }

    /** A track language value this version can keep: blank, 2 or 3 lower-case letters, or "off" for subtitles. */
    private fun isTrackLanguage(
        key: String,
        value: String,
    ): Boolean =
        value.isEmpty() ||
            (TRACK_LANGUAGE_CODE.matches(value) && (key == KEY_SUBTITLE_LANGUAGE || value != TrackLanguagePreference.SUBTITLES_OFF))

    fun removeChartsShowMissing(profileId: String) = prefs.edit { remove(profileKey(KEY_CHARTS_SHOW_MISSING, profileId)) }

    private fun adminKey(profileId: String) = profileKey(KEY_ADMIN, profileId)

    private fun legacyDevModeKey(profileId: String) = profileKey(KEY_LEGACY_DEV_MODE, profileId)

    private fun profileKey(
        key: String,
        profileId: String,
    ) = "${key}_$profileId"

    var providerName: String
        get() = prefs.getString(KEY_PROVIDER_NAME, "My Provider") ?: "My Provider"
        set(value) = prefs.edit { putString(KEY_PROVIDER_NAME, value) }

    var favoritesMaxSize: Int
        get() = prefs.getInt(KEY_FAVORITES_MAX_SIZE, DEFAULT_FAVORITES_MAX_SIZE)
        set(value) {
            val clampedValue = value.coerceIn(10, 500)
            prefs.edit { putInt(KEY_FAVORITES_MAX_SIZE, clampedValue) }
        }

    var cacheExpiryHours: Int
        get() = prefs.getInt(KEY_CACHE_EXPIRY_HOURS, DEFAULT_CACHE_EXPIRY_HOURS)
        set(value) {
            val clampedValue = value.coerceIn(1, 168)
            prefs.edit { putInt(KEY_CACHE_EXPIRY_HOURS, clampedValue) }
        }

    val cacheExpiryMs: Long
        get() = cacheExpiryHours * 60 * 60 * 1000L

    /**
     * TV's Text & grid size as picked: 0.4f (8K), 0.6f (4K), 0.8f (HD), 1.0f (SD), or null for
     * Auto — never picked, or Auto picked — where the TV app works it out from the screen.
     */
    var uiScaleChoice: Float?
        get() = if (prefs.contains(KEY_UI_SCALE)) prefs.getFloat(KEY_UI_SCALE, DEFAULT_UI_SCALE) else null
        set(value) {
            prefs.edit { if (value == null) remove(KEY_UI_SCALE) else putFloat(KEY_UI_SCALE, value.coerceIn(0.4f, 1.0f)) }
        }

    /**
     * The active profile's colour theme. Per profile and synced, like [isAdmin]; falls back to the
     * device-wide theme this replaced until [copyLegacyLookToProfiles] has run.
     */
    var themeId: String
        get() = themeId(activeProfileId)
        set(value) = setThemeId(activeProfileId, value)

    /** [profileId]'s colour theme in use: its packaged UI theme's, else its own. */
    fun themeId(profileId: String): String = look(profileId).themeId

    private fun storedThemeId(profileId: String): String =
        prefs.getString(profileKey(KEY_THEME_ID, profileId), null)
            ?: prefs.getString(KEY_THEME_ID, null)
            ?: DEFAULT_THEME_ID

    fun setThemeId(
        profileId: String,
        value: String,
    ) {
        prefs.edit { putString(profileKey(KEY_THEME_ID, profileId), value) }
        SettingsSyncQueue.setting(context, KEY_THEME_ID, profileId)
    }

    /**
     * The active profile's Look and Feel (shape/type/icon/grid/dialog character), independent of
     * [themeId]'s colour. Per profile and synced, like [themeId].
     */
    var uiStyleId: String
        get() = uiStyleId(activeProfileId)
        set(value) = setUiStyleId(activeProfileId, value)

    /** [profileId]'s Look and Feel in use: its packaged UI theme's, else its own. */
    fun uiStyleId(profileId: String): String = look(profileId).uiStyleId

    private fun storedUiStyleId(profileId: String): String =
        prefs.getString(profileKey(KEY_UI_STYLE_ID, profileId), null)
            ?: prefs.getString(KEY_UI_STYLE_ID, null)
            ?: DEFAULT_UI_STYLE_ID

    fun setUiStyleId(
        profileId: String,
        value: String,
    ) {
        prefs.edit { putString(profileKey(KEY_UI_STYLE_ID, profileId), value) }
        SettingsSyncQueue.setting(context, KEY_UI_STYLE_ID, profileId)
    }

    /**
     * The active profile's UI theme ([UiThemes.CUSTOM] or a packaged one's id). Per profile and
     * synced, like [themeId]. See the UI themes plan.
     */
    var uiThemeId: String
        get() = uiThemeId(activeProfileId)
        set(value) = setUiThemeId(activeProfileId, value)

    fun uiThemeId(profileId: String): String = prefs.getString(profileKey(KEY_UI_THEME_ID, profileId), null) ?: UiThemes.CUSTOM

    /**
     * Picks [profileId]'s UI theme. A packaged one also writes its colour theme and Look and Feel as
     * the profile's own, so a build that does not know it shows the same look.
     */
    fun setUiThemeId(
        profileId: String,
        value: String,
    ) {
        prefs.edit { putString(profileKey(KEY_UI_THEME_ID, profileId), value) }
        SettingsSyncQueue.setting(context, KEY_UI_THEME_ID, profileId)
        UiThemes.packaged(value)?.let {
            setThemeId(profileId, it.themeId)
            setUiStyleId(profileId, it.uiStyleId)
        }
    }

    /**
     * Whether the focused title's poster shows behind the active profile's Home and lists (the
     * blurred wash, and the title art on TV Home). Per profile and synced; on until turned off.
     */
    val posterBackdrop: Boolean
        get() = posterBackdrop(activeProfileId)

    fun posterBackdrop(profileId: String): Boolean = prefs.getBoolean(profileKey(KEY_POSTER_BACKDROP, profileId), true)

    fun setPosterBackdrop(
        profileId: String,
        enabled: Boolean,
    ) {
        prefs.edit { putBoolean(profileKey(KEY_POSTER_BACKDROP, profileId), enabled) }
        SettingsSyncQueue.setting(context, KEY_POSTER_BACKDROP, profileId)
    }

    /**
     * [profileId]'s accent colour: [DEFAULT_ACCENT_ID] (the colour theme's own accent) or a preset's
     * id. Per profile and synced, like [posterBackdrop]; a packaged UI theme does not change it. An
     * id this build does not know shows the theme's own accent.
     */
    fun accentId(profileId: String): String = prefs.getString(profileKey(KEY_ACCENT_ID, profileId), null) ?: DEFAULT_ACCENT_ID

    fun setAccentId(
        profileId: String,
        value: String,
    ) {
        prefs.edit { putString(profileKey(KEY_ACCENT_ID, profileId), value) }
        SettingsSyncQueue.setting(context, KEY_ACCENT_ID, profileId)
    }

    /** [profileId]'s look in use: its packaged UI theme's values, else its own. */
    fun look(profileId: String): ProfileLook =
        UiThemes.resolveLook(
            uiThemeId(profileId),
            ProfileLook(
                storedThemeId(profileId),
                storedUiStyleId(profileId),
                posterBackdrop(profileId),
                accentId(profileId),
            ),
        )

    /**
     * A new profile starts with [fromProfileId]'s UI theme, colour theme, Look and Feel, poster
     * background and accent colour (the profile that made it).
     */
    fun copyLook(
        fromProfileId: String,
        toProfileId: String,
    ) {
        setThemeId(toProfileId, themeId(fromProfileId))
        setUiStyleId(toProfileId, uiStyleId(fromProfileId))
        setPosterBackdrop(toProfileId, posterBackdrop(fromProfileId))
        setAccentId(toProfileId, accentId(fromProfileId))
        setUiThemeId(toProfileId, uiThemeId(fromProfileId))
    }

    /**
     * One-time upgrade: gives every profile in [profileIds] the device-wide colour theme and Look
     * and Feel (unless it already has its own), then drops them. Not sent: each device gives its
     * profiles its own look, which is what they saw there before; a later change syncs.
     */
    fun copyLegacyLookToProfiles(profileIds: List<String>) {
        val keys = listOf(KEY_THEME_ID, KEY_UI_STYLE_ID).filter { prefs.contains(it) }
        if (keys.isEmpty()) return
        prefs.edit {
            keys.forEach { key ->
                val legacy = prefs.getString(key, null)
                profileIds.filterNot { prefs.contains(profileKey(key, it)) }.forEach { putString(profileKey(key, it), legacy) }
                remove(key)
            }
        }
    }

    /** [activeProfileId], and again whenever it changes — here or by a switch live sync makes. */
    fun observeActiveProfileId(): Flow<String> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(activeProfileId) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(activeProfileId)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    fun observeLook(): Flow<ProfileLook> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(look(activeProfileId)) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(look(activeProfileId))
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /** Drops a deleted profile's colour theme, Look and Feel, UI theme, poster background and accent colour. */
    fun removeLook(profileId: String) =
        prefs.edit {
            remove(profileKey(KEY_THEME_ID, profileId))
            remove(profileKey(KEY_UI_STYLE_ID, profileId))
            remove(profileKey(KEY_UI_THEME_ID, profileId))
            remove(profileKey(KEY_POSTER_BACKDROP, profileId))
            remove(profileKey(KEY_ACCENT_ID, profileId))
        }

    /** App language, an ISO 639-1 code: "en", "fr" or "mg". */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "en") ?: "en"
        set(value) = prefs.edit { putString(KEY_LANGUAGE, value) }

    /**
     * [profileId]'s own app language, "en", "fr" or "mg", or blank to follow this device's [language].
     * Per profile and synced, unlike the device's own choice, which stays on the device.
     */
    fun uiLanguage(profileId: String): String =
        prefs.getString(profileKey(KEY_UI_LANGUAGE, profileId), null)?.takeIf { it in UI_LANGUAGES }.orEmpty()

    fun setUiLanguage(
        profileId: String,
        code: String,
    ) {
        prefs.edit { putString(profileKey(KEY_UI_LANGUAGE, profileId), code.takeIf { it in UI_LANGUAGES }.orEmpty()) }
        SettingsSyncQueue.setting(context, KEY_UI_LANGUAGE, profileId)
    }

    /** The app language in use: the active profile's own, else this device's [language]. */
    val effectiveLanguage: String
        get() = uiLanguage(activeProfileId).ifEmpty { language }

    /** Drops a deleted profile's language. */
    fun removeUiLanguage(profileId: String) = prefs.edit { remove(profileKey(KEY_UI_LANGUAGE, profileId)) }

    /**
     * The retired device-wide external XMLTV EPG URL, read only by the one-time migration to guide
     * sources. Empty string means none.
     */
    var epgUrl: String
        get() = prefs.getString(KEY_EPG_URL, DEFAULT_EPG_URL) ?: DEFAULT_EPG_URL
        set(value) = prefs.edit { putString(KEY_EPG_URL, value.trim()) }

    /**
     * The retired device-wide guide auto-refresh, read only: each guide source has its own
     * interval (`epg_source.refresh_interval_hours`), set on its row. Nothing writes, syncs or
     * exports these; they are the interval that
     * [org.njarasoa.fijerena.core.network.xmltv.EpgRefreshSchedule.copyLegacyIntervalOnce] copies
     * once, and the one a source without its own interval uses.
     */
    val epgAutoRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_EPG_AUTO_REFRESH, true)

    /** Hours, -1 = never. Retired, see [epgAutoRefreshEnabled]. */
    val epgRefreshInterval: Int
        get() = prefs.getInt(KEY_EPG_REFRESH_INTERVAL, DEFAULT_EPG_REFRESH_INTERVAL)

    /** Automatic background refresh of provider content (categories and streams). */
    var contentAutoRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_CONTENT_AUTO_REFRESH, true)
        set(value) = prefs.edit { putBoolean(KEY_CONTENT_AUTO_REFRESH, value) }

    /** Content refresh start time, HH:mm. */
    var contentRefreshTime: String
        get() = prefs.getString(KEY_CONTENT_REFRESH_TIME, DEFAULT_CONTENT_REFRESH_TIME) ?: DEFAULT_CONTENT_REFRESH_TIME
        set(value) = prefs.edit { putString(KEY_CONTENT_REFRESH_TIME, value) }

    /**
     * Timezone offset override for XMLTV times, in hours (8 for UTC+8). When not 0, it replaces the
     * offset in XMLTV timestamps, for sources that label local times as UTC (+0000). 0 keeps the
     * offset in the data.
     */
    var epgTimezoneOffsetHours: Int
        get() = prefs.getInt(KEY_EPG_TIMEZONE_OFFSET, 0)
        set(value) {
            val clamped = value.coerceIn(-12, 14)
            prefs.edit { putInt(KEY_EPG_TIMEZONE_OFFSET, clamped) }
        }

    /**
     * The cellular buffer multiplier for Live TV (0.5x - 3.0x) an older build let the user set.
     * No longer shown or applied (the player always uses 1.0x, UX overhaul A-W5); kept so settings
     * export / import of older files keeps its field.
     */
    var cellularLiveMultiplier: Float
        get() = prefs.getFloat(KEY_CELLULAR_LIVE_MULTIPLIER, DEFAULT_CELLULAR_MULTIPLIER)
        set(value) {
            val clamped = value.coerceIn(MIN_CELLULAR_MULTIPLIER, MAX_CELLULAR_MULTIPLIER)
            prefs.edit { putFloat(KEY_CELLULAR_LIVE_MULTIPLIER, clamped) }
        }

    /** As [cellularLiveMultiplier], for VOD: kept for export / import only, never applied. */
    var cellularVodMultiplier: Float
        get() = prefs.getFloat(KEY_CELLULAR_VOD_MULTIPLIER, DEFAULT_CELLULAR_MULTIPLIER)
        set(value) {
            val clamped = value.coerceIn(MIN_CELLULAR_MULTIPLIER, MAX_CELLULAR_MULTIPLIER)
            prefs.edit { putFloat(KEY_CELLULAR_VOD_MULTIPLIER, clamped) }
        }

    /** Delay in seconds before a live channel counts as watched. */
    var watchDelaySeconds: Int
        get() = prefs.getInt(KEY_WATCH_DELAY_SECONDS, DEFAULT_WATCH_DELAY_SECONDS)
        set(value) {
            val clamped = value.coerceIn(MIN_WATCH_DELAY_SECONDS, MAX_WATCH_DELAY_SECONDS)
            prefs.edit { putInt(KEY_WATCH_DELAY_SECONDS, clamped) }
        }

    /**
     * The screens' clock at the top right (the TV clock plan).
     * This device's: not per profile, not synced, not exported. On by default on a TV, off on a
     * phone: many phones show the time all the time. The player's controls always show it.
     */
    var showClock: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CLOCK, context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
        set(value) = prefs.edit { putBoolean(KEY_SHOW_CLOCK, value) }

    /**
     * Background style of the TV clock (`TvClockPlate` and the player's top-of-hour clock).
     * This device's: not per profile, not synced, not exported. Defaults to [ClockBackground.LIGHT].
     */
    var clockBackground: ClockBackground
        get() = ClockBackground.fromKey(prefs.getString(KEY_CLOCK_BACKGROUND, null))
        set(value) = prefs.edit { putString(KEY_CLOCK_BACKGROUND, value.key) }

    /**
     * Use Default User-Agent (a Nerd's row in Admin → This Device): on, each call sends its own
     * User-Agent; off, every call sends [customUserAgent] (when it is not blank). This device's:
     * not per profile, not synced, not exported. Each change goes to [CustomUserAgent] at once.
     */
    var useDefaultUserAgent: Boolean
        get() = prefs.getBoolean(KEY_USE_DEFAULT_USER_AGENT, true)
        set(value) {
            prefs.edit { putBoolean(KEY_USE_DEFAULT_USER_AGENT, value) }
            applyUserAgent()
        }

    /** The User-Agent that every call sends while [useDefaultUserAgent] is off; kept when it is turned back on. */
    var customUserAgent: String
        get() = prefs.getString(KEY_CUSTOM_USER_AGENT, null).orEmpty()
        set(value) {
            prefs.edit { putString(KEY_CUSTOM_USER_AGENT, CustomUserAgent.clean(value)) }
            applyUserAgent()
        }

    /** Hands the User-Agent setting to every call ([CustomUserAgent]): at start and on each change. */
    fun applyUserAgent() = CustomUserAgent.set(customUserAgent.takeUnless { useDefaultUserAgent })

    /**
     * DNS over HTTPS (Admin → This Device): the service that finds the servers' addresses for
     * every call, off by default. This device's: not per profile, not synced, not exported. Each
     * change goes to [SecureDns] at once.
     */
    var dohService: DohService
        get() = DohService.fromKey(prefs.getString(KEY_DOH_SERVICE, null))
        set(value) {
            prefs.edit { putString(KEY_DOH_SERVICE, value.key) }
            applyDns()
        }

    /** The https address of the Custom DoH service; kept when another service is chosen. */
    var dohCustomUrl: String
        get() = prefs.getString(KEY_DOH_CUSTOM_URL, null).orEmpty()
        set(value) {
            prefs.edit { putString(KEY_DOH_CUSTOM_URL, value.trim()) }
            applyDns()
        }

    /** Hands the DNS over HTTPS setting to every call ([SecureDns]): at start and on each change. */
    fun applyDns() = SecureDns.set(dohService, dohCustomUrl)

    /**
     * When Show Key Input ends (TV, Admin → This Device), in ms since the epoch; 0 or a time past:
     * off. While it lasts, every key the app receives is listed over the screens. This device's:
     * not per profile, not synced, not exported.
     */
    var keyInputUntil: Long
        get() = prefs.getLong(KEY_KEY_INPUT_UNTIL, 0L)
        set(value) = prefs.edit { putLong(KEY_KEY_INPUT_UNTIL, value) }

    fun observeKeyInputUntil(): Flow<Long> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(keyInputUntil) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(keyInputUntil)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * How many minutes before the start a reminder rings on this device, one of
     * [ReminderSchedule.LEAD_CHOICES_MINUTES]. A device setting: reminders ring only on the device
     * where they were set, so it is not per profile and not synced. Set it through
     * `GameReminders.setLeadMinutes`, which moves the alarms already set.
     */
    var reminderLeadMinutes: Int
        get() =
            prefs
                .getInt(KEY_REMINDER_LEAD_MINUTES, ReminderSchedule.DEFAULT_LEAD_MINUTES)
                .takeIf { it in ReminderSchedule.LEAD_CHOICES_MINUTES } ?: ReminderSchedule.DEFAULT_LEAD_MINUTES
        set(value) = prefs.edit { putInt(KEY_REMINDER_LEAD_MINUTES, value) }

    fun observeReminderLeadMinutes(): Flow<Int> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(reminderLeadMinutes) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(reminderLeadMinutes)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    fun observeShowClock(): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(showClock) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(showClock)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    fun observeClockBackground(): Flow<ClockBackground> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(clockBackground) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(clockBackground)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * The TMDB chart rows on Home and the Charts lists (the TMDB charts plan).
     * This device's, set in Admin: not per profile, not synced, not exported. On by default; they
     * show only with a TMDB key anyway. Off, no chart page is read.
     */
    var showTmdbCharts: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TMDB_CHARTS, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_TMDB_CHARTS, value) }

    fun observeShowTmdbCharts(): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(showTmdbCharts) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(showTmdbCharts)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * The sports teams, leagues and games (the sports teams plan, SP-D9): the
     * data comes from sports APIs the project does not control. This device's, set in Admin: not
     * per profile, not synced, not exported. On by default. Off, no sports API is called.
     */
    var showSports: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SPORTS, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_SPORTS, value) }

    fun observeShowSports(): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(showSports) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(showSports)
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * Whether a profile's Trending rows also show the titles no source has (the TMDB charts plan,
     * follow-up). Set on the row itself; per profile, synced to the profile on every device. Off by
     * default.
     */

    /**
     * The newest find of new episodes that the Home banner told a profile about, on this device
     * (the new episode alerts plan). Not synced: each device finds new episodes on its own.
     */
    fun newEpisodesToldAt(profileId: String): Long = prefs.getLong(profileKey(KEY_NEW_EPISODES_TOLD_AT, profileId), 0L)

    fun setNewEpisodesToldAt(
        profileId: String,
        foundAt: Long,
    ) {
        prefs.edit { putLong(profileKey(KEY_NEW_EPISODES_TOLD_AT, profileId), foundAt) }
    }

    fun chartsShowMissing(profileId: String): Boolean = prefs.getBoolean(profileKey(KEY_CHARTS_SHOW_MISSING, profileId), false)

    fun setChartsShowMissing(
        profileId: String,
        show: Boolean,
    ) {
        prefs.edit { putBoolean(profileKey(KEY_CHARTS_SHOW_MISSING, profileId), show) }
        SettingsSyncQueue.setting(context, KEY_CHARTS_SHOW_MISSING, profileId)
    }

    fun observeChartsShowMissing(profileId: String): Flow<Boolean> =
        callbackFlow {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(chartsShowMissing(profileId)) }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            send(chartsShowMissing(profileId))
            awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.distinctUntilChanged()

    /**
     * Whether at least one provider exists, for a fast cold start without a Room query. Update it
     * whenever a provider is added or removed.
     */
    var hasProviderCache: Boolean
        get() = prefs.getBoolean(KEY_HAS_PROVIDER_CACHE, false)
        set(value) = prefs.edit { putBoolean(KEY_HAS_PROVIDER_CACHE, value) }

    /**
     * A provider deletion started and hasn't finished its catalogue cleanup: the next app start
     * sweeps for orphaned catalogue rows. Per device, never synced. See
     * `ProviderRepository.sweepOrphanedCatalogData`.
     */

    /**
     * The entries of a Parental controls list (the parental controls plan): the
     * same for the whole household, synced. Its [ParentalList.defaults] until
     * [seedParentalListsOnce] has stored them.
     */
    fun parentalList(list: ParentalList): List<String> =
        prefs.getString(list.key, null)?.let { stored ->
            try {
                Json.decodeFromString(sourceKeysSerializer, stored)
            } catch (_: Exception) {
                // cancellation-ok: not suspend code; a list that cannot be read gives the app's words
                null
            }
        } ?: list.defaults

    /** The admin changed [list]: stored and sent to the other devices. */
    fun setParentalList(
        list: ParentalList,
        entries: List<String>,
    ) {
        prefs.edit { putString(list.key, encodeParentalList(entries)) }
        SettingsSyncQueue.setting(context, list.key)
    }

    /** A child profile's rules, from the lists stored on this device. */
    fun parentalRules(): ParentalRules =
        ParentalRules(
            kidsCategories = parentalList(ParentalList.KIDS_CATEGORIES),
            kidsFilmCategories = parentalList(ParentalList.KIDS_FILM_CATEGORIES),
            adultCategories = parentalList(ParentalList.ADULT_CATEGORIES),
            hiddenTitles = parentalList(ParentalList.HIDDEN_TITLES),
            exceptions = parentalList(ParentalList.EXCEPTIONS),
        )

    /**
     * Once per list: stores the app's words, so a later app update does not change the list (P-D2).
     * Not sent: a list another device sends replaces it. True when a list was stored now.
     */
    fun seedParentalListsOnce(): Boolean {
        val missing = ParentalList.entries.filterNot { prefs.contains(it.key) }
        if (missing.isNotEmpty()) prefs.edit { missing.forEach { putString(it.key, encodeParentalList(it.defaults)) } }
        return missing.isNotEmpty()
    }

    private fun encodeParentalList(entries: List<String>): String =
        Json.encodeToString(sourceKeysSerializer, entries.map { it.trim() }.filter { it.isNotEmpty() }.distinct())

    var orphanSweepPending: Boolean
        get() = prefs.getBoolean(KEY_ORPHAN_SWEEP_PENDING, false)
        set(value) = prefs.edit { putBoolean(KEY_ORPHAN_SWEEP_PENDING, value) }

    /** One-time flag: [FavoriteCategoryRowCleanup] has run on this install. Per device, never synced. */
    var favoriteCategoryRowsPurged: Boolean
        get() = prefs.getBoolean(KEY_FAVORITE_CATEGORY_ROWS_PURGED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_FAVORITE_CATEGORY_ROWS_PURGED, value) }

    /** One-time flag: [org.njarasoa.fijerena.core.network.xtream.manager.AutoXmltvSources.cleanUpOnce] has run on this install. Per device, never synced. */
    var autoXmltvSourcesCleaned: Boolean
        get() = prefs.getBoolean(KEY_AUTO_XMLTV_SOURCES_CLEANED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_AUTO_XMLTV_SOURCES_CLEANED, value) }

    /** One-time flag: [org.njarasoa.fijerena.core.network.xmltv.EpgRefreshSchedule.copyLegacyIntervalOnce] has run on this install. Per device, never synced. */
    var epgRefreshIntervalCopied: Boolean
        get() = prefs.getBoolean(KEY_EPG_REFRESH_INTERVAL_COPIED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_EPG_REFRESH_INTERVAL_COPIED, value) }

    // Search and EPG search history belong to the active profile, like Admin: stored
    // under `<key>_<profileId>`. Per device and never synced.

    /** The active profile's search history, most recent first. */
    fun getSearchHistory(): List<String> = readHistory(KEY_SEARCH_HISTORY)

    /** Adds a search term, without duplicates (any case), capped at [MAX_SEARCH_HISTORY]. */
    fun addSearchHistory(query: String) = addToHistory(KEY_SEARCH_HISTORY, query)

    fun removeSearchHistory(query: String) = removeFromHistory(KEY_SEARCH_HISTORY, query)

    fun clearSearchHistory() {
        prefs.edit { remove(historyKey(KEY_SEARCH_HISTORY, activeProfileId)) }
    }

    /** The active profile's EPG search history, most recent first. */
    fun getEpgSearchHistory(): List<String> = readHistory(KEY_EPG_SEARCH_HISTORY)

    /** Adds an EPG search term, without duplicates (any case), capped at [MAX_SEARCH_HISTORY]. */
    fun addEpgSearchHistory(query: String) = addToHistory(KEY_EPG_SEARCH_HISTORY, query)

    fun removeEpgSearchHistory(query: String) = removeFromHistory(KEY_EPG_SEARCH_HISTORY, query)

    fun clearEpgSearchHistory() {
        prefs.edit { remove(historyKey(KEY_EPG_SEARCH_HISTORY, activeProfileId)) }
    }

    /**
     * One-time upgrade: the install-wide search histories from before they were per profile go to
     * the default profile (unless it already has its own, or is a child's: they are a grown-up's
     * searches), so other profiles start empty.
     */
    fun moveLegacySearchHistoryToDefaultProfile() {
        val legacyKeys = listOf(KEY_SEARCH_HISTORY, KEY_EPG_SEARCH_HISTORY).filter { prefs.contains(it) }
        if (legacyKeys.isEmpty()) return
        val toDefault = !isChildProfile(ProfileEntity.DEFAULT_ID)
        prefs.edit {
            legacyKeys.forEach { legacy ->
                val target = historyKey(legacy, ProfileEntity.DEFAULT_ID)
                if (toDefault && !prefs.contains(target)) putString(target, prefs.getString(legacy, null))
                remove(legacy)
            }
        }
    }

    /** Drops a deleted profile's search and EPG search history. */
    fun removeProfileSearchHistory(profileId: String) = prefs.edit { removeSearchHistories(profileId) }

    private fun SharedPreferences.Editor.removeSearchHistories(profileId: String) {
        remove(historyKey(KEY_SEARCH_HISTORY, profileId))
        remove(historyKey(KEY_EPG_SEARCH_HISTORY, profileId))
    }

    /**
     * The section (a `ContentType`) the active profile last had open in the phone's bottom bar,
     * which the app opens on next time. Per device and never synced, like the search history.
     */
    var lastTab: String?
        get() = prefs.getString(profileKey(KEY_LAST_TAB, activeProfileId), null)
        set(value) = prefs.edit { putString(profileKey(KEY_LAST_TAB, activeProfileId), value) }

    /** Drops a deleted profile's last tab. */
    fun removeLastTab(profileId: String) = prefs.edit { remove(profileKey(KEY_LAST_TAB, profileId)) }

    private fun historyKey(
        key: String,
        profileId: String,
    ) = "${key}_$profileId"

    private fun readHistory(key: String): List<String> {
        val joined = prefs.getString(historyKey(key, activeProfileId), null) ?: return emptyList()
        return joined.split("\u001F").filter { it.isNotBlank() }
    }

    private fun addToHistory(
        key: String,
        query: String,
    ) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val current = readHistory(key).toMutableList()
        current.removeAll { it.equals(trimmed, ignoreCase = true) }
        current.add(0, trimmed)
        val capped = current.take(MAX_SEARCH_HISTORY)
        prefs.edit { putString(historyKey(key, activeProfileId), capped.joinToString("\u001F")) }
    }

    private fun removeFromHistory(
        key: String,
        query: String,
    ) {
        val current = readHistory(key).toMutableList()
        current.removeAll { it.equals(query, ignoreCase = true) }
        prefs.edit { putString(historyKey(key, activeProfileId), current.joinToString("\u001F")) }
    }

    var lastShrinkAtMs: Long
        get() = prefs.getLong(KEY_LAST_SHRINK_AT_MS, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_SHRINK_AT_MS, value) }

    var lastShrinkDurationMs: Long
        get() = prefs.getLong(KEY_LAST_SHRINK_DURATION_MS, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_SHRINK_DURATION_MS, value) }

    var lastShrinkRowsRemoved: Long
        get() = prefs.getLong(KEY_LAST_SHRINK_ROWS_REMOVED, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_SHRINK_ROWS_REMOVED, value) }

    var lastShrinkBytesReclaimed: Long
        get() = prefs.getLong(KEY_LAST_SHRINK_BYTES_RECLAIMED, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_SHRINK_BYTES_RECLAIMED, value) }

    fun saveShrinkStats(
        durationMs: Long,
        rowsRemoved: Long,
        bytesReclaimed: Long,
    ) {
        prefs.edit {
            putLong(KEY_LAST_SHRINK_AT_MS, System.currentTimeMillis())
            putLong(KEY_LAST_SHRINK_DURATION_MS, durationMs)
            putLong(KEY_LAST_SHRINK_ROWS_REMOVED, rowsRemoved)
            putLong(KEY_LAST_SHRINK_BYTES_RECLAIMED, bytesReclaimed)
        }
    }
}
