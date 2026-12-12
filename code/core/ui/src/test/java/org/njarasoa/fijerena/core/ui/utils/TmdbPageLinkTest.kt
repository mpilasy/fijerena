package org.njarasoa.fijerena.core.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbPageLinkTest {
    @Test
    fun `a film links to its movie page`() {
        assertEquals(
            TmdbPageLink("https://www.themoviedb.org/movie/1011985", "themoviedb.org/movie/1011985"),
            TmdbPageLink.of("1011985", isShow = false),
        )
    }

    @Test
    fun `a show links to its tv page`() {
        assertEquals("https://www.themoviedb.org/tv/1399", TmdbPageLink.of("1399", isShow = true)?.url)
    }

    @Test
    fun `no id or a broken id gives no link`() {
        assertNull(TmdbPageLink.of(null, isShow = false))
        assertNull(TmdbPageLink.of("", isShow = false))
        assertNull(TmdbPageLink.of("tt0441773", isShow = false))
        assertNull(TmdbPageLink.of("0", isShow = false))
    }
}
