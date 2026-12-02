package org.njarasoa.fijerena.core.network.xtream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.provider.ProviderRepository.Login
import org.njarasoa.fijerena.core.network.xtream.XtreamLoginPicker.Candidate

/** See the shared logins plan → Phase 2. */
class XtreamLoginPickerTest {
    private val main = Login("main", "a")
    private val two = Login("two", "b")
    private val three = Login("three", "c")

    private fun status(
        activeCons: Int? = 0,
        max: Int? = 1,
        active: Boolean = true,
    ) = XtreamLoginCheck.Status(active, if (active) "Active" else "Expired", null, activeCons, max)

    private fun pick(
        vararg candidates: Candidate,
        mine: String? = null,
        lastUsed: String? = null,
        busy: Set<String> = emptySet(),
    ) = XtreamLoginPicker.choose(candidates.toList(), mine, lastUsed, busy)

    @Test
    fun `takes the first free login, main first`() {
        assertEquals(main, pick(Candidate(main, status()), Candidate(two, status())))
    }

    @Test
    fun `skips a full login`() {
        assertEquals(two, pick(Candidate(main, status(activeCons = 1)), Candidate(two, status())))
    }

    @Test
    fun `skips an expired or banned login`() {
        assertEquals(two, pick(Candidate(main, status(active = false)), Candidate(two, status())))
    }

    @Test
    fun `skips a login whose check failed or timed out`() {
        assertEquals(two, pick(Candidate(main, null), Candidate(two, status())))
    }

    @Test
    fun `prefers the login this device used last`() {
        assertEquals(three, pick(Candidate(main, status()), Candidate(two, status()), Candidate(three, status()), lastUsed = "three"))
    }

    @Test
    fun `the login this device plays on now counts as free while only its own stream is open`() {
        val playing = pick(Candidate(main, status()), Candidate(two, status(activeCons = 1)), mine = "two")
        assertEquals(two, playing)
    }

    @Test
    fun `the login this device plays on is full when another device holds a stream too`() {
        assertEquals(main, pick(Candidate(main, status()), Candidate(two, status(activeCons = 2, max = 1)), mine = "two"))
    }

    @Test
    fun `unknown connection counts count as free`() {
        assertEquals(main, pick(Candidate(main, status(activeCons = null, max = null))))
    }

    @Test
    fun `none free gives none`() {
        assertNull(pick(Candidate(main, status(activeCons = 1)), Candidate(two, status(activeCons = 1))))
    }

    @Test
    fun `a login refused lately comes after every other free one`() {
        assertEquals(two, pick(Candidate(main, status()), Candidate(two, status()), busy = setOf("main")))
    }

    @Test
    fun `a login refused lately is still taken when it is the only free one`() {
        assertEquals(main, pick(Candidate(main, status()), Candidate(two, status(activeCons = 1)), busy = setOf("main")))
    }

    @Test
    fun `a new playback with no free login guesses an unanswered login that wasn't refused lately`() {
        val candidates = listOf(Candidate(main, null), Candidate(two, null))
        assertNull(XtreamLoginPicker.choose(candidates, null, null, setOf("main")))
        assertEquals(two, XtreamLoginPicker.guess(candidates, null, setOf("main")))
        assertEquals(two, XtreamLoginPicker.guess(candidates, "two"))
        assertEquals(main, XtreamLoginPicker.guess(candidates, null))
        assertNull(XtreamLoginPicker.guess(candidates, null, setOf("main", "two")))
    }

    @Test
    fun `after a refusal a login the panel answered free beats one it didn't answer for`() {
        val refusal = XtreamLoginPicker.afterRefusal(listOf(Candidate(two, null), Candidate(three, status())), refused = "main")
        assertEquals(three, refusal.login)
    }

    @Test
    fun `after a refusal with no free login an unanswered one is tried`() {
        // The provider's 404 page instead of the status, as after an internet address change.
        val refusal =
            XtreamLoginPicker.afterRefusal(
                listOf(Candidate(main, null), Candidate(two, status(activeCons = 1)), Candidate(three, null)),
                refused = "main",
            )
        assertEquals(three, refusal.login)
        assertFalse(refusal.othersFull)
    }

    @Test
    fun `after a refusal the refused, busy, inactive and full logins are never taken`() {
        val refusal =
            XtreamLoginPicker.afterRefusal(
                listOf(
                    Candidate(main, null),
                    Candidate(two, status(active = false)),
                    Candidate(three, status(activeCons = 1)),
                    Candidate(Login("four", "d"), null),
                ),
                refused = "main",
                busy = setOf("four"),
            )
        assertNull(refusal.login)
    }

    @Test
    fun `the others are full only when the panel answered so for every other login asked`() {
        val full = XtreamLoginPicker.afterRefusal(listOf(Candidate(two, status(activeCons = 1))), refused = "main")
        assertNull(full.login)
        assertTrue(full.othersFull)
        // No other login asked: every other one was refused lately on this device.
        assertFalse(XtreamLoginPicker.afterRefusal(emptyList(), refused = "main").othersFull)
        assertFalse(XtreamLoginPicker.afterRefusal(listOf(Candidate(two, null)), refused = "main", busy = setOf("two")).othersFull)
        // A login the panel answered as not active isn't streaming on another device.
        assertFalse(XtreamLoginPicker.afterRefusal(listOf(Candidate(two, status(active = false))), refused = "main").othersFull)
    }
}
