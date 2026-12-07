package org.njarasoa.fijerena.core.ui.settings

import androidx.annotation.StringRes
import org.njarasoa.fijerena.core.ui.R
import java.text.Normalizer
import java.util.Locale

/*
 * The list that Settings' search field looks in (the browse polish plan, Phase 5). Settings' rows
 * are written inline on each app, so this list names them once: each row's title, its description,
 * the page it is on and who sees it. `SettingsSearchEntriesDriftTest` (core/ui tests) fails when a
 * row title in the Settings code is not here.
 */

/**
 * A place in Settings: a group of Settings (a TV rail row, a phone section) or a separate screen
 * that Settings opens. [titleRes] is the name a result shows after the setting's name ("Night
 * Audio · This Device"). [adminOnly]: only an Admin sees the page, and it asks the PIN of the
 * profile in use first, as its row does today.
 */
enum class SettingsPage(
    @StringRes val titleRes: Int,
    val adminOnly: Boolean = false,
) {
    // The groups, in TV rail order (TV `SettingsGroup`, phone `AdminGroup` and the list's sections).
    YOUR_PROFILE(R.string.profile_own_page_title),
    ADMIN_PROFILES(R.string.settings_profiles_title, adminOnly = true),
    PARENTAL_CONTROLS(R.string.parental_controls_title, adminOnly = true),
    THIS_DEVICE(R.string.settings_group_this_device, adminOnly = true),
    SOURCE_GUIDE(R.string.settings_group_source_guide, adminOnly = true),
    SYNC_BACKUP(R.string.settings_group_sync_backup, adminOnly = true),
    ABOUT(R.string.settings_about_section_title),

    // The separate screens that Settings opens.
    MANAGE_SOURCES(R.string.settings_provider_manage_button, adminOnly = true),
    GUIDE_SOURCES(R.string.epg_management_screen_title, adminOnly = true),
    LIVE_SYNC(R.string.live_sync_title, adminOnly = true),
    ABOUT_APP(R.string.about_title),
    DEVICE_INFO(R.string.device_info_open),
    LOGS(R.string.settings_diagnostics_title),
}

/**
 * A TV row that opens a picker or a sub-page in place of its group's rows (TV `SettingPicker`).
 * The phone opens the same choice as a dialog where it has one.
 */
enum class SettingsSearchPicker {
    LANGUAGE,
    TEXT_SIZE,
    RECENT_SIZE,
    WATCH_DELAY,
    REMINDER_TIME,
    CLOCK_BACKGROUND,
    DOH,
    GUIDE_MAINTENANCE,
    TMDB_KEY,
    PARENTAL_CHECK,
}

/** A state that a row needs before Settings shows it. */
enum class SettingsCondition {
    /** The device has a source with live channels (the Guide Sources row). */
    HAS_GUIDE_SOURCES,

    /** TMDB Charts is on (the Refresh Charts row). */
    TMDB_CHARTS,

    /** A backup file is in Downloads (the Restore from Downloads row). */
    QUICK_IMPORT,

    /** The profile in use has a subtitle language (Only When the Audio Is in Another Language). */
    SUBTITLE_LANGUAGE,

    /** The device is in a live sync group (the Danger Zone's Leave Sync Group row). */
    IN_SYNC_GROUP,
}

/** The app a row is on. */
enum class SettingsApp { TV, PHONE }

/**
 * One searchable row of Settings.
 *
 * [page] is where the row is: the result shows its name, and OK opens it. [opens] is a separate
 * screen that the row opens (Manage Sources): OK goes there instead. [picker] is the TV picker the
 * row opens. Who sees the entry: an Admin only when [page] (or [opens]) is an Admin page, a Nerd
 * only when [nerdOnly], and only while [condition] holds. [apps]: the apps that have the row.
 */
data class SettingsSearchEntry(
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int? = null,
    val page: SettingsPage,
    val opens: SettingsPage? = null,
    val picker: SettingsSearchPicker? = null,
    val nerdOnly: Boolean = false,
    val condition: SettingsCondition? = null,
    val apps: Set<SettingsApp> = BOTH_APPS,
) {
    /** The page that OK goes to. */
    val target: SettingsPage get() = opens ?: page

    /** True when only an Admin sees the entry. */
    val adminOnly: Boolean get() = page.adminOnly || opens?.adminOnly == true
}

/** What the viewer is and has: the entries [searchSettings] may give. */
data class SettingsSearchGates(
    val app: SettingsApp,
    val admin: Boolean,
    val nerd: Boolean,
    val conditions: Set<SettingsCondition> = emptySet(),
) {
    fun allows(entry: SettingsSearchEntry): Boolean =
        app in entry.apps &&
            (admin || !entry.adminOnly) &&
            (nerd || !entry.nerdOnly) &&
            (entry.condition == null || entry.condition in conditions)
}

private val BOTH_APPS = setOf(SettingsApp.TV, SettingsApp.PHONE)
private val TV_ONLY = setOf(SettingsApp.TV)

/**
 * The entries [gates] allow whose title or description has every word of [query], ignoring case
 * and accents ("theme" finds "Thème"). [text] gives a string resource's text in the app language.
 * Title matches come first, then description matches, each in the order of [entries]. A blank
 * query gives nothing.
 */
fun searchSettings(
    query: String,
    entries: List<SettingsSearchEntry>,
    gates: SettingsSearchGates,
    text: (Int) -> String,
): List<SettingsSearchEntry> {
    val words = foldForSearch(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val allowed = entries.filter(gates::allows)
    val byTitle = allowed.filter { entry -> foldForSearch(text(entry.titleRes)).let { title -> words.all(title::contains) } }
    val byDescription =
        (allowed - byTitle.toSet()).filter { entry ->
            val haystack = foldForSearch(text(entry.titleRes) + " " + entry.descriptionRes?.let(text).orEmpty())
            words.all(haystack::contains)
        }
    return byTitle + byDescription
}

/** [value] in lower case, without accents, with each run of white space as one space. */
fun foldForSearch(value: String): String =
    Normalizer
        .normalize(value, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(WHITE_SPACE, " ")
        .trim()

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WHITE_SPACE = Regex("\\s+")

/**
 * Every searchable row of Settings on both apps, page by page in TV rail order. A new row in
 * Settings gets an entry here (CONTRIBUTING.md; the drift test checks it). A group itself is an
 * entry too, so its name finds it.
 */
val settingsSearchEntries: List<SettingsSearchEntry> =
    listOf(
        // Your Profile: the profile in use's own rows.
        SettingsSearchEntry(R.string.profile_own_page_title, page = SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.profile_name_label, page = SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.profile_color_label, page = SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.profile_pin_title, R.string.profile_pin_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.profile_nerd_title, R.string.profile_nerd_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.ui_theme_title, R.string.ui_theme_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.settings_theme_section_title, R.string.settings_theme_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.accent_colour_title, R.string.accent_colour_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.settings_ui_style_section_title, R.string.settings_ui_style_desc_tv, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.profile_poster_backdrop_title, R.string.profile_poster_backdrop_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(
            R.string.settings_autoplay_next_episode_title,
            R.string.settings_autoplay_next_episode_desc,
            SettingsPage.YOUR_PROFILE,
        ),
        SettingsSearchEntry(R.string.profile_language_title, R.string.profile_language_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.settings_audio_language_title, R.string.settings_audio_language_desc, SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(R.string.settings_subtitle_language_title, page = SettingsPage.YOUR_PROFILE),
        SettingsSearchEntry(
            R.string.settings_subtitles_other_audio_title,
            page = SettingsPage.YOUR_PROFILE,
            condition = SettingsCondition.SUBTITLE_LANGUAGE,
        ),
        // Admin → Profiles, and the Admin rows of a profile's page there.
        SettingsSearchEntry(R.string.settings_profiles_title, page = SettingsPage.ADMIN_PROFILES),
        SettingsSearchEntry(R.string.profile_child_title, R.string.profile_child_desc, SettingsPage.ADMIN_PROFILES),
        SettingsSearchEntry(
            R.string.profile_favorites_title,
            R.string.profile_favorites_row_desc,
            SettingsPage.ADMIN_PROFILES,
            apps = TV_ONLY,
        ),
        SettingsSearchEntry(R.string.settings_admin_title, R.string.settings_admin_desc, SettingsPage.ADMIN_PROFILES),
        SettingsSearchEntry(R.string.profile_sources_title, page = SettingsPage.ADMIN_PROFILES),
        SettingsSearchEntry(R.string.profile_content_filters_title, R.string.provider_category_filters_desc, SettingsPage.ADMIN_PROFILES),
        // Admin → Parental Controls.
        SettingsSearchEntry(R.string.parental_controls_title, R.string.profile_parental_controls_desc, SettingsPage.PARENTAL_CONTROLS),
        SettingsSearchEntry(
            R.string.parental_list_kids_categories,
            R.string.parental_list_kids_categories_desc,
            SettingsPage.PARENTAL_CONTROLS,
        ),
        SettingsSearchEntry(
            R.string.parental_list_kids_film_categories,
            R.string.parental_list_kids_film_categories_desc,
            SettingsPage.PARENTAL_CONTROLS,
        ),
        SettingsSearchEntry(
            R.string.parental_list_adult_categories,
            R.string.parental_list_adult_categories_desc,
            SettingsPage.PARENTAL_CONTROLS,
        ),
        SettingsSearchEntry(
            R.string.parental_list_hidden_titles,
            R.string.parental_list_hidden_titles_desc,
            SettingsPage.PARENTAL_CONTROLS,
        ),
        SettingsSearchEntry(R.string.parental_list_exceptions, R.string.parental_list_exceptions_desc, SettingsPage.PARENTAL_CONTROLS),
        SettingsSearchEntry(
            R.string.parental_check_title,
            R.string.parental_check_desc,
            SettingsPage.PARENTAL_CONTROLS,
            picker = SettingsSearchPicker.PARENTAL_CHECK,
        ),
        SettingsSearchEntry(
            R.string.parental_profile_filters_title,
            R.string.parental_profile_filters_desc,
            SettingsPage.PARENTAL_CONTROLS,
        ),
        // Admin → This Device.
        SettingsSearchEntry(R.string.settings_group_this_device, R.string.settings_group_this_device_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(
            R.string.settings_language,
            R.string.settings_language_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.LANGUAGE,
        ),
        SettingsSearchEntry(
            R.string.settings_ui_scale_section_title,
            R.string.settings_ui_scale_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.TEXT_SIZE,
            apps = TV_ONLY,
        ),
        SettingsSearchEntry(
            R.string.settings_recent_row_size_title,
            R.string.settings_recent_row_size_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.RECENT_SIZE,
        ),
        SettingsSearchEntry(
            R.string.settings_watch_delay_row_title,
            R.string.settings_playback_watch_delay_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.WATCH_DELAY,
        ),
        SettingsSearchEntry(
            R.string.reminders_lead_title,
            R.string.reminders_lead_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.REMINDER_TIME,
        ),
        SettingsSearchEntry(R.string.settings_show_clock_title, R.string.settings_show_clock_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(
            R.string.settings_clock_background_title,
            R.string.settings_clock_background_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.CLOCK_BACKGROUND,
            apps = TV_ONLY,
        ),
        SettingsSearchEntry(R.string.night_audio_title, R.string.night_audio_summary, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(
            R.string.settings_match_frame_rate_title,
            R.string.settings_match_frame_rate_desc,
            SettingsPage.THIS_DEVICE,
            apps = TV_ONLY,
        ),
        SettingsSearchEntry(R.string.settings_key_input_title, R.string.settings_key_input_desc, SettingsPage.THIS_DEVICE, apps = TV_ONLY),
        SettingsSearchEntry(
            R.string.settings_doh_title,
            R.string.settings_doh_desc,
            SettingsPage.THIS_DEVICE,
            picker = SettingsSearchPicker.DOH,
        ),
        SettingsSearchEntry(R.string.settings_user_agent_default_title, page = SettingsPage.THIS_DEVICE, nerdOnly = true),
        SettingsSearchEntry(R.string.settings_user_agent_custom_title, page = SettingsPage.THIS_DEVICE, nerdOnly = true),
        // Admin → This Device → Danger Zone.
        SettingsSearchEntry(R.string.settings_restart_app_title, R.string.settings_restart_app_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(R.string.settings_clear_image_cache_title, R.string.settings_clear_image_cache_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(R.string.settings_clear_guide_title, R.string.settings_clear_guide_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(R.string.settings_clear_catalogue_title, R.string.settings_clear_catalogue_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(
            R.string.settings_leave_sync_group_title,
            R.string.settings_leave_sync_group_desc,
            SettingsPage.THIS_DEVICE,
            condition = SettingsCondition.IN_SYNC_GROUP,
        ),
        SettingsSearchEntry(R.string.settings_reset_settings_title, R.string.settings_reset_settings_desc, SettingsPage.THIS_DEVICE),
        SettingsSearchEntry(R.string.settings_reset_app_title, R.string.settings_reset_app_desc, SettingsPage.THIS_DEVICE),
        // Admin → Sources & Guide.
        SettingsSearchEntry(R.string.settings_group_source_guide, R.string.settings_group_source_guide_desc, SettingsPage.SOURCE_GUIDE),
        SettingsSearchEntry(
            R.string.settings_provider_manage_button,
            page = SettingsPage.SOURCE_GUIDE,
            opens = SettingsPage.MANAGE_SOURCES,
        ),
        SettingsSearchEntry(
            R.string.epg_management_screen_title,
            R.string.settings_guide_sources_desc,
            SettingsPage.SOURCE_GUIDE,
            opens = SettingsPage.GUIDE_SOURCES,
            condition = SettingsCondition.HAS_GUIDE_SOURCES,
        ),
        SettingsSearchEntry(
            R.string.settings_guide_maintenance_title,
            R.string.epg_maintenance_desc,
            SettingsPage.SOURCE_GUIDE,
            picker = SettingsSearchPicker.GUIDE_MAINTENANCE,
        ),
        SettingsSearchEntry(
            R.string.tmdb_settings_title,
            R.string.tmdb_settings_desc,
            SettingsPage.SOURCE_GUIDE,
            picker = SettingsSearchPicker.TMDB_KEY,
        ),
        SettingsSearchEntry(R.string.tmdb_charts_title, R.string.tmdb_charts_desc, SettingsPage.SOURCE_GUIDE),
        SettingsSearchEntry(
            R.string.tmdb_charts_refresh_title,
            R.string.tmdb_charts_refresh_desc,
            SettingsPage.SOURCE_GUIDE,
            condition = SettingsCondition.TMDB_CHARTS,
        ),
        SettingsSearchEntry(R.string.sports_switch_title, R.string.sports_switch_desc, SettingsPage.SOURCE_GUIDE),
        SettingsSearchEntry(R.string.settings_shrink_database_button, R.string.settings_shrink_database_desc, SettingsPage.SOURCE_GUIDE),
        // Admin → Sync & Backup, and the switches of the Live Sync screen.
        SettingsSearchEntry(R.string.settings_group_sync_backup, R.string.settings_group_sync_backup_desc, SettingsPage.SYNC_BACKUP),
        SettingsSearchEntry(R.string.live_sync_title, page = SettingsPage.SYNC_BACKUP, opens = SettingsPage.LIVE_SYNC),
        SettingsSearchEntry(R.string.settings_export_button, R.string.settings_export_import_desc, SettingsPage.SYNC_BACKUP),
        SettingsSearchEntry(R.string.settings_import_button, R.string.settings_import_desc, SettingsPage.SYNC_BACKUP),
        SettingsSearchEntry(
            R.string.settings_quick_import_button,
            page = SettingsPage.SYNC_BACKUP,
            condition = SettingsCondition.QUICK_IMPORT,
        ),
        SettingsSearchEntry(R.string.live_sync_share_logs, R.string.live_sync_share_logs_desc, SettingsPage.LIVE_SYNC),
        SettingsSearchEntry(R.string.live_sync_share_playing, R.string.live_sync_share_playing_desc, SettingsPage.LIVE_SYNC),
        // About, and the pages of About Fijerena.
        SettingsSearchEntry(R.string.settings_about_section_title, page = SettingsPage.ABOUT),
        SettingsSearchEntry(R.string.about_title, R.string.about_desc, SettingsPage.ABOUT, opens = SettingsPage.ABOUT_APP),
        SettingsSearchEntry(R.string.device_info_open, R.string.device_info_desc, SettingsPage.ABOUT, opens = SettingsPage.DEVICE_INFO),
        SettingsSearchEntry(
            R.string.settings_diagnostics_title,
            R.string.settings_diagnostics_desc,
            SettingsPage.ABOUT,
            opens = SettingsPage.LOGS,
        ),
        SettingsSearchEntry(R.string.terms_title, R.string.terms_desc, SettingsPage.ABOUT_APP),
        SettingsSearchEntry(R.string.licenses_title, R.string.licenses_desc, SettingsPage.ABOUT_APP),
    )
