package org.njarasoa.fijerena.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IgnoredMediaEntriesTest {
    @Test
    fun `excludes hidden folders and named junk folders`() {
        assertTrue(IgnoredMediaEntries.isIgnoredFolder(".thumbnails"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder(".Trash-1000"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("#recycle"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("#snapshot"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("@eaDir"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("@Recycle"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("@tmp"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("\$RECYCLE.BIN"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder(""))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder(null))
    }

    @Test
    fun `excludes named OS system folders case-insensitively`() {
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("System Volume Information"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("SYSTEM VOLUME INFORMATION"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("lost+found"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("__MACOSX"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("__macosx"))
    }

    @Test
    fun `excludes folders that start with a symbol other than an underscore`() {
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("[Kids]"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("(2019) Collection"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("!New"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("#1 Hits"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("\$Pictures"))
        assertTrue(IgnoredMediaEntries.isIgnoredFolder("~Backup"))
    }

    @Test
    fun `keeps normal folders, digit-prefixed folders, unicode folders, and underscore folders`() {
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("4k"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("4k-demos"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("full-length"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("_archive"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("_Staging"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("Épisodes"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("Sample"))
        assertFalse(IgnoredMediaEntries.isIgnoredFolder("extrafanart"))
    }

    @Test
    fun `excludes hidden dotfiles and keeps normal filenames including bracketed ones`() {
        assertTrue(IgnoredMediaEntries.isIgnoredFile(".DS_Store"))
        assertTrue(IgnoredMediaEntries.isIgnoredFile("._Movie.mkv"))
        assertTrue(IgnoredMediaEntries.isIgnoredFile(".trashed-123-clip.mp4"))
        assertFalse(IgnoredMediaEntries.isIgnoredFile("[Group] Episode 01.mkv"))
        assertFalse(IgnoredMediaEntries.isIgnoredFile("(1999) Film.mp4"))
        assertFalse(IgnoredMediaEntries.isIgnoredFile("_clip.mp4"))
    }
}
