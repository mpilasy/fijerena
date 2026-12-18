package org.njarasoa.fijerena.core.network

/**
 * Shared filter for OS, NAS, and hidden entries skipped during SMB and Local folder scans.
 */
object IgnoredMediaEntries {
    // Names that start with a letter or `_`, so the symbol rule below does not catch them.
    private val JUNK_FOLDERS = setOf("system volume information", "lost+found", "__macosx")

    /**
     * Returns true when a folder should be skipped during scanning:
     * - a folder whose name starts with a character that is not a letter, a digit or `_` (this covers
     *   `.thumbnails`, `#recycle`, `#snapshot`, `@eaDir`, `@Recycle`, `@tmp` and `$RECYCLE.BIN`)
     * - named OS/NAS folders (`System Volume Information`, `lost+found`, `__MACOSX`), in any letter case.
     * User folders such as `[Kids]` or `(2019) Films` are skipped too, by decision of 2026-12-18.
     */
    fun isIgnoredFolder(name: String?): Boolean {
        val first = name?.firstOrNull()
        return first == null || (!first.isLetterOrDigit() && first != '_') || name.lowercase() in JUNK_FOLDERS
    }

    /**
     * Returns true when a file should be skipped during scanning (hidden dotfiles and macOS `._*`
     * AppleDouble resource-fork files). Normal video filenames such as `[Group] Film.mkv` are kept.
     */
    fun isIgnoredFile(name: String?): Boolean = name.isNullOrEmpty() || name.startsWith(".")
}
