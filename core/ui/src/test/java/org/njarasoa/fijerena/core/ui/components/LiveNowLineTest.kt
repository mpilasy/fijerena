package org.njarasoa.fijerena.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.njarasoa.fijerena.core.player.model.EpgProgram

/** The time left on a live channel row's Now line (browse polish plan, Phase 1). */
class LiveNowLineTest {
    // 10:00 to 11:00, in epoch seconds.
    private val start = 1_764_583_200L
    private val programme = EpgProgram(id = "p", title = "The Core", start = "$start", end = "${start + 3_600}")

    @Test
    fun `at the start, the whole programme is left`() {
        assertEquals("1h 0m", programmeTimeLeft(programme, start))
    }

    @Test
    fun `in the middle, the minutes left`() {
        assertEquals("25m", programmeTimeLeft(programme, start + 35 * 60))
    }

    @Test
    fun `part of a minute counts as a whole minute`() {
        assertEquals("4m", programmeTimeLeft(programme, start + 56 * 60 + 30))
    }

    @Test
    fun `the last minute shows one minute, not seconds`() {
        assertEquals("1m", programmeTimeLeft(programme, start + 3_600 - 59))
        assertEquals("1m", programmeTimeLeft(programme, start + 3_600 - 1))
    }

    @Test
    fun `an ended programme has no time left`() {
        assertNull(programmeTimeLeft(programme, start + 3_600))
        assertNull(programmeTimeLeft(programme, start + 7_200))
    }

    @Test
    fun `a programme with no end time has no time left`() {
        assertNull(programmeTimeLeft(programme.copy(end = ""), start))
    }
}
