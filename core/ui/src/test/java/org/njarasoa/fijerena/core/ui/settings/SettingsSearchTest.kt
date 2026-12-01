package org.njarasoa.fijerena.core.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.ui.R

/** Settings' search ([searchSettings]) on the real list and the real English and French strings. */
class SettingsSearchTest {
    private val english = SettingsTestFiles.strings("values")
    private val french = SettingsTestFiles.strings("values-fr")

    private val adminNerd = SettingsSearchGates(SettingsApp.TV, admin = true, nerd = true, conditions = SettingsCondition.entries.toSet())
    private val grownUp = SettingsSearchGates(SettingsApp.TV, admin = false, nerd = false)

    private fun titles(
        query: String,
        gates: SettingsSearchGates = adminNerd,
        strings: Map<Int, String> = english,
    ): List<String> = searchSettings(query, settingsSearchEntries, gates) { strings.getValue(it) }.map { strings.getValue(it.titleRes) }

    @Test
    fun `every entry has its title and description in English, French and Malagasy`() {
        val malagasy = SettingsTestFiles.strings("values-mg")
        settingsSearchEntries.forEach { entry ->
            listOf(english, french, malagasy).forEach { strings ->
                assertTrue(entry.titleRes in strings)
                entry.descriptionRes?.let { assertTrue(it in strings) }
            }
        }
    }

    @Test
    fun `a blank query finds nothing`() {
        assertEquals(emptyList<String>(), titles(""))
        assertEquals(emptyList<String>(), titles("   "))
    }

    @Test
    fun `the case does not count, and the result names the page`() {
        val found = searchSettings("NIGHT audio", settingsSearchEntries, adminNerd) { english.getValue(it) }
        assertEquals(listOf("Night Audio"), found.map { english.getValue(it.titleRes) })
        assertEquals(SettingsPage.THIS_DEVICE, found.single().page)
    }

    @Test
    fun `accents do not count, in the app language`() {
        // French titles have "Thème" with an accent.
        assertTrue(titles("theme", strings = french).isNotEmpty())
        assertTrue(titles("theme", strings = french).all { foldForSearch(it).contains("theme") })
        assertEquals("ecran eteint", foldForSearch("Écran  Éteint"))
    }

    @Test
    fun `every word must match, in any order`() {
        assertEquals(listOf("Night Audio"), titles("audio night"))
        assertEquals(emptyList<String>(), titles("night zebra"))
    }

    @Test
    fun `title matches come before description matches`() {
        val found = titles("clock")
        assertEquals("Show Clock", found.first())
        // This Device has the word in its description only.
        assertTrue("This Device" in found)
    }

    @Test
    fun `a grown-up who is not an Admin finds no Admin row`() {
        assertEquals(emptyList<String>(), titles("night audio", grownUp))
        assertEquals(emptyList<String>(), titles("manage sources", grownUp))
        assertTrue(searchSettings("a", settingsSearchEntries, grownUp) { english.getValue(it) }.none { it.adminOnly })
        // The profile's own rows and About are for everyone.
        assertEquals(listOf("Poster in the Background"), titles("poster", grownUp))
        assertEquals(listOf("Logs"), titles("logs", grownUp))
    }

    @Test
    fun `Nerd rows are for a Nerd only`() {
        val adminOnly = adminNerd.copy(nerd = false)
        assertEquals(listOf("Use Default User-Agent", "Custom User-Agent"), titles("user-agent"))
        assertEquals(emptyList<String>(), titles("user-agent", adminOnly))
    }

    @Test
    fun `a row with a condition shows only while it holds`() {
        val noConditions = adminNerd.copy(conditions = emptySet())
        assertTrue("Refresh Charts" in titles("refresh charts"))
        assertFalse("Refresh Charts" in titles("refresh charts", noConditions))
        assertTrue("Guide Sources" in titles("guide sources"))
        assertFalse("Guide Sources" in titles("guide sources", noConditions))
        assertFalse("Restore from Downloads" in titles("downloads", noConditions))
        assertTrue("Restore from Downloads" in titles("downloads"))
    }

    @Test
    fun `a row of one app is not found on the other`() {
        val phone = adminNerd.copy(app = SettingsApp.PHONE)
        assertEquals(listOf("Match Frame Rate"), titles("frame rate"))
        assertEquals(emptyList<String>(), titles("frame rate", phone))
        assertEquals(listOf("Night Audio"), titles("night audio", phone))
    }

    @Test
    fun `a row that opens a screen goes there, behind the PIN when the screen is Admin`() {
        val manage = settingsSearchEntries.single { it.titleRes == R.string.settings_provider_manage_button }
        assertEquals(SettingsPage.MANAGE_SOURCES, manage.target)
        assertTrue(manage.adminOnly)
        val logs = settingsSearchEntries.single { it.titleRes == R.string.settings_diagnostics_title }
        assertEquals(SettingsPage.LOGS, logs.target)
        assertFalse(logs.adminOnly)
    }
}
