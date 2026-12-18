package org.njarasoa.fijerena.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search ignores case and accents, in the query and in the text. */
class SearchUtilsAccentsTest {
    @Test
    fun `a query without accents finds a name with accents`() {
        assertTrue(SearchUtils.matchesQuery("École Maternelle", "ecole"))
        assertTrue(SearchUtils.matchesQuery("Amélie", "amelie"))
    }

    @Test
    fun `a query with accents finds a name without accents`() {
        assertTrue(SearchUtils.matchesQuery("Ecole Maternelle", "école"))
    }

    @Test
    fun `an excluded word ignores accents too`() {
        assertFalse(SearchUtils.matchesQuery("Les Misérables", "les -miserables"))
        assertTrue(SearchUtils.matchesQuery("Les Parapluies", "les -miserables"))
    }

    @Test
    fun `fold drops accents and case`() {
        assertEquals("ecole eteint", SearchUtils.fold("École Éteint"))
        assertEquals("plain text", SearchUtils.fold("plain text"))
    }
}
