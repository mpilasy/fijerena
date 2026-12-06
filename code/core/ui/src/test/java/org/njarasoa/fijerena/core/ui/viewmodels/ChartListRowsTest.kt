package org.njarasoa.fijerena.core.ui.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.tmdb.TmdbChart

/** The chart lists of Movies and TV Shows (tmdb charts plan, CH-D2): one virtual list for each chart. */
class ChartListRowsTest {
    @Test
    fun `each chart has its own list id`() {
        val ids = TmdbChart.entries.map { CategoryViewModel.chartCategoryId(it) }

        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { CategoryViewModel.isChartCategory(it) })
    }

    @Test
    fun `a chart list is a virtual list that mixes sources`() {
        val id = CategoryViewModel.chartCategoryId(TmdbChart.TOP_RATED_MOVIES)

        assertTrue(CategoryViewModel.isVirtualId(id))
        assertTrue(CategoryViewModel.mixesSources(id))
    }

    @Test
    fun `an ordinary category is not a chart list`() {
        assertFalse(CategoryViewModel.isChartCategory("42"))
        assertFalse(CategoryViewModel.isChartCategory(null))
        assertFalse(CategoryViewModel.isVirtualId("42"))
        assertTrue(CategoryViewModel.isVirtualId(CategoryViewModel.RECENT_CATEGORY_ID))
    }
}
