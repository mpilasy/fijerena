package org.njarasoa.fijerena.core.ui.settings

import org.njarasoa.fijerena.core.ui.R
import java.io.File

/** Files of the project for the Settings search tests, read as text. */
internal object SettingsTestFiles {
    /** The project's root folder: the first folder up from the test's folder with settings.gradle.kts. */
    val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
    }

    /** The name of each string resource id of core:ui. */
    val stringNames: Map<Int, String> by lazy {
        R.string::class.java.fields.associate { it.getInt(null) to it.name }
    }

    /** The texts of core:ui's strings in [folder] ("values", "values-fr"), by resource id. */
    fun strings(folder: String): Map<Int, String> {
        val file = File(root, "core/ui/src/main/res/$folder/strings.xml")
        val byName =
            STRING_TAG
                .findAll(file.readText())
                .associate { it.groupValues[1] to unescape(it.groupValues[2]) }
        return stringNames.mapNotNull { (id, name) -> byName[name]?.let { id to it } }.toMap()
    }

    private fun unescape(value: String): String =
        value
            .replace("\\'", "'")
            .replace("\\\"", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

    private val STRING_TAG = Regex("<string name=\"(\\w+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
}
