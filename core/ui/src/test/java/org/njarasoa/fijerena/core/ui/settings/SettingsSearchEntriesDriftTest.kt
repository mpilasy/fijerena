package org.njarasoa.fijerena.core.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps Settings' search list ([settingsSearchEntries]) the same as the Settings code.
 *
 * The rule: in each Kotlin file under `feature/settings/` of the TV app and of the phone app, every
 * call of a Settings row composable ([ROW_CALLS]: TV `SettingsRow` and `TvSwitchRow`, phone
 * `SettingsListRow` and `CinemaSwitchRow`) whose `title =` or `label =` argument names a string
 * (`R.string.<name>`) must have that string as the title of an entry for that app, or the string
 * must be in [NOT_SETTINGS]. When the argument names more than one string (a title that changes
 * with the state), one of them is enough. A title that is not a string resource (a profile's name)
 * is not checked. The wrapper rows (Language, DNS over HTTPS) are found through the row call inside
 * them.
 *
 * When this test fails, add an entry for the new row to [settingsSearchEntries], or add its title
 * to [NOT_SETTINGS] when the row is not a setting (a status line, a row inside a list).
 */
class SettingsSearchEntriesDriftTest {
    @Test
    fun `every Settings row title of the TV app is in the search list`() {
        assertEquals(emptyList<String>(), missingTitles("tv", SettingsApp.TV))
    }

    @Test
    fun `every Settings row title of the phone app is in the search list`() {
        assertEquals(emptyList<String>(), missingTitles("mobile", SettingsApp.PHONE))
    }

    @Test
    fun `the scan finds the rows it should`() {
        // A scan that finds nothing (a moved folder, a renamed row) would pass for no reason.
        val tvTitles = rowTitles("tv").flatMap { it.names }
        assertTrue("night_audio_title" in tvTitles)
        assertTrue("settings_doh_title" in tvTitles)
        val phoneTitles = rowTitles("mobile").flatMap { it.names }
        assertTrue("night_audio_title" in phoneTitles)
        assertTrue("profile_nerd_title" in phoneTitles)
    }

    private fun missingTitles(
        module: String,
        app: SettingsApp,
    ): List<String> {
        val names = SettingsTestFiles.stringNames
        val listed = settingsSearchEntries.filter { app in it.apps }.map { names.getValue(it.titleRes) }.toSet()
        return rowTitles(module)
            .filter { row -> row.names.none { it in listed || it in NOT_SETTINGS } }
            .map { "${it.file}: ${it.names.joinToString(" | ")}" }
    }

    private data class RowTitle(
        val file: String,
        val names: List<String>,
    )

    /** The string names of each row call's title in [module]'s `feature/settings/` files. */
    private fun rowTitles(module: String): List<RowTitle> {
        val folder = File(SettingsTestFiles.root, "$module/src/main/java/org/njarasoa/fijerena/feature/settings")
        return folder
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                val source = file.readText()
                ROW_CALL
                    .findAll(source)
                    .filterNot { source.substring(0, it.range.first).trimEnd().endsWith("fun") }
                    .mapNotNull { call -> titleArgument(arguments(source, call.range.last + 1)) }
                    .map { argument -> STRING_NAME.findAll(argument).map { it.groupValues[1] }.toList() }
                    .filter { it.isNotEmpty() }
                    .map { RowTitle(file.relativeTo(folder).path, it) }
            }.toList()
    }

    /** The text between the parenthesis at [start] and the one that closes it. */
    private fun arguments(
        source: String,
        start: Int,
    ): String {
        var depth = 1
        var index = start
        var inString = false
        while (index < source.length && depth > 0) {
            val char = source[index]
            when {
                inString && char == '\\' -> index++
                char == '"' -> inString = !inString
                !inString && char in "([{" -> depth++
                !inString && char in ")]}" -> depth--
            }
            index++
        }
        return source.substring(start, index - 1)
    }

    /** The value of the `title =` or `label =` argument in [arguments], or null. */
    private fun titleArgument(arguments: String): String? =
        splitTopLevel(arguments).firstNotNullOfOrNull { TITLE_ARGUMENT.matchEntire(it)?.groupValues?.get(1) }

    /** [arguments] cut at each comma outside brackets and strings. */
    private fun splitTopLevel(arguments: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var inString = false
        var from = 0
        arguments.forEachIndexed { index, char ->
            when {
                char == '"' && arguments.getOrNull(index - 1) != '\\' -> {
                    inString = !inString
                }

                inString -> {
                    Unit
                }

                char in "([{" -> {
                    depth++
                }

                char in ")]}" -> {
                    depth--
                }

                char == ',' && depth == 0 -> {
                    parts += arguments.substring(from, index).trim()
                    from = index + 1
                }
            }
        }
        parts += arguments.substring(from).trim()
        return parts
    }

    private companion object {
        val ROW_CALLS = listOf("SettingsRow", "TvSwitchRow", "SettingsListRow", "CinemaSwitchRow")
        val ROW_CALL = Regex("(?<![\\w.])(${ROW_CALLS.joinToString("|")})\\s*\\(")
        val TITLE_ARGUMENT = Regex("(?:title|label)\\s*=\\s*(.*)", RegexOption.DOT_MATCHES_ALL)
        val STRING_NAME = Regex("R\\.string\\.(\\w+)")

        /** Row titles that are not settings: lines that show a state, rows inside a list or a page. */
        val NOT_SETTINGS =
            setOf(
                // About Fijerena's information rows.
                "settings_about_version_format",
                "app_copyright",
                "sports_attribution_title",
                "tmdb_attribution_title",
                // Profiles: the reminder to set a PIN, a profile's own row.
                "settings_pin_nudge_title",
                "settings_profiles_active_marker",
                // Shown only while the child lock is on (`SwitchLock.ON`, off in code).
                "profile_child_set_pin",
                // Rows inside a Parental Controls list and on its Check a Source page.
                "parental_list_reset",
                "parental_entry_matches_none",
                "parental_no_sources",
                "parental_check_none",
                "common_loading",
                "provider_live_tv_label",
            )
    }
}
