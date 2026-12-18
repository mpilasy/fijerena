package org.njarasoa.fijerena.core.network.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalSourceConfigTest {
    @Test
    fun `JSON array config preserves paths containing commas and optional m3uPath`() {
        val paths =
            listOf(
                "content://com.android.externalstorage.documents/tree/primary%3AMovies%2C%202026",
                "file:///storage/emulated/0/Videos, HD",
            )
        val m3u = "content://com.android.externalstorage.documents/document/primary%3Achannels.m3u"

        val encoded = localSourceConfig(paths, m3u)
        val parsed = parseLocalSourceConfig(encoded)

        assertEquals(paths, parsed.rootPaths)
        assertEquals(m3u, parsed.m3uPath)
    }

    @Test
    fun `legacy comma-separated rootPaths string still parses`() {
        val legacy = """{"rootPaths":"file:///a,file:///b","m3uPath":""}"""

        val parsed = parseLocalSourceConfig(legacy)

        assertEquals(listOf("file:///a", "file:///b"), parsed.rootPaths)
        assertNull(parsed.m3uPath)
    }

    @Test
    fun `JSON null paths are not turned into the text null`() {
        val parsed = parseLocalSourceConfig("""{"rootPaths":null,"m3uPath":null}""")
        assertEquals(emptyList<String>(), parsed.rootPaths)
        assertNull(parsed.m3uPath)

        val inArray = parseLocalSourceConfig("""{"rootPaths":[null,"file:///a"]}""")
        assertEquals(listOf("file:///a"), inArray.rootPaths)
    }
}
