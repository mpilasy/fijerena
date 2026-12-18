package org.njarasoa.fijerena.core.network

/**
 * Shared filter for OS, NAS, and hidden entries skipped during SMB and Local folder scans.
 */
object IgnoredMediaEntries {
    private val SYSTEM_FOLDERS =
        setOf(
            "system volume information",
            "lost+found",
            "__macosx",
        )

    /**
     * Returns true when a folder should be skipped during scanning:
     * - any folder whose name starts with a special character other than `_` (skips `.`, `#recycle`,
     *   `#snapshot`, `@eaDir`, `@Recycle`, `@tmp`, `$RECYCLE.BIN`, etc.)
     * - named OS/system folders (`System Volume Information`, `lost+found`, `__MACOSX`).
     */
    fun isIgnoredFolder(name: String?): Boolean {
        val first = name?.firstOrNull()
        return first == null ||
            (!first.isLetterOrDigit() && first != '_') ||
            name.lowercase() in SYSTEM_FOLDERS
    }

    /**
     * Returns true when a file should be skipped during scanning (hidden dotfiles and macOS `._*`
     * AppleDouble resource-fork files). Normal video filenames such as `[Group] Film.mkv` are kept.
     */
    fun isIgnoredFile(name: String?): Boolean = name.isNullOrEmpty() || name.startsWith(".")
}
