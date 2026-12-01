package org.njarasoa.fijerena.core.ui.components

import android.content.res.Resources
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.viewmodels.SourceStatus
import java.util.Locale

class SourceCountsLineTest {
    // The English plurals, without the one/other split: these tests use counts above 1.
    private val words =
        mapOf(
            R.plurals.browse_channel_count to "channels",
            R.plurals.browse_film_count to "films",
            R.plurals.browse_show_count to "shows",
        )

    private val resources =
        mockk<Resources> {
            every { getQuantityString(any(), any(), any()) } answers {
                val number = (args[2] as? Array<*>)?.first() ?: args[2]
                "$number ${words.getValue(firstArg())}"
            }
        }

    private fun line(
        channels: Int,
        films: Int,
        shows: Int,
    ) = sourceCountsLine(
        resources,
        SourceStatus(type = "Xtream IPTV", channels = channels, films = films, shows = shows),
        Locale.UK,
    )

    @Test
    fun allThreeKindsWithGroupedNumbers() {
        assertEquals("3,006 channels · 3,008 films · 447 shows", line(3_006, 3_008, 447))
    }

    @Test
    fun aKindWithZeroIsLeftOut() {
        assertEquals("3,006 channels · 447 shows", line(3_006, 0, 447))
    }

    @Test
    fun noLineWhenAllAreZero() {
        assertNull(line(0, 0, 0))
    }
}
