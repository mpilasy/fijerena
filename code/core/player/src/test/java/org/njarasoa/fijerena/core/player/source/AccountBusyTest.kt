package org.njarasoa.fijerena.core.player.source

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AccountBusyTest {
    @Test
    fun `connection-limit statuses are account busy, others are not`() {
        listOf(456, 458, 460, 511).forEach { assertTrue("$it", AccountBusy.isAccountBusy(it)) }
        listOf(null, 401, 403, 404, 500, 503).forEach { assertFalse("$it", AccountBusy.isAccountBusy(it)) }
    }

    @Test
    fun `refusals keep waiting until the provider's linger has surely passed, then give up`() {
        val wait = AccountBusyWait()
        var now = 1_000L
        while (now - 1_000L < AccountBusy.MAX_WAIT_MS) {
            assertEquals(AccountBusyWait.Decision.RetryLater, wait.next(now))
            now += AccountBusy.RETRY_INTERVAL_MS
        }
        assertEquals(AccountBusyWait.Decision.GiveUp, wait.next(now))
        // Giving up ends that wait: Retry starts a new one.
        assertEquals(AccountBusyWait.Decision.RetryLater, wait.next(now + 1))
    }

    @Test
    fun `a refusal long after the last one starts a new wait`() {
        val wait = AccountBusyWait()
        wait.next(0L)
        wait.next(AccountBusy.MAX_WAIT_MS - 1)
        // Played in between, then refused again much later: not counted against the old wait.
        val later = AccountBusy.MAX_WAIT_MS + AccountBusy.RETRY_INTERVAL_MS * 4
        assertEquals(AccountBusyWait.Decision.RetryLater, wait.next(later))
    }

    @Test
    fun `reset starts over`() {
        val wait = AccountBusyWait()
        wait.next(0L)
        wait.reset()
        assertEquals(AccountBusyWait.Decision.RetryLater, wait.next(AccountBusy.MAX_WAIT_MS * 2))
    }

    @Test
    fun `the loader does not retry an account-busy refusal itself, but retries other errors`() {
        val policy = AdaptiveLoadErrorPolicy()
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(errorInfo(httpError(460))))
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(errorInfo(httpError(511))))
        assertNotEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(errorInfo(httpError(503))))
        assertNotEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(errorInfo(IOException("reset"))))
    }

    @Test
    fun `the all logins message only when the panel answered that the others are full`() {
        assertEquals(AccountBusy.Message.ALL_LOGINS, AccountBusy.message(logins = 2, othersFull = true))
        assertEquals(AccountBusy.Message.REFUSED, AccountBusy.message(logins = 2, othersFull = false))
        assertEquals(AccountBusy.Message.ACCOUNT, AccountBusy.message(logins = 1, othersFull = false))
        assertEquals(AccountBusy.Message.ACCOUNT, AccountBusy.message(logins = 1, othersFull = true))
    }

    @Test
    fun `a 403 or 405 with two logins switches once, then stops when both refused`() {
        listOf(403, 405).forEach { code ->
            val refusal = LoginRefusal()
            // The first login refused: the other one is asked and played.
            assertEquals(LoginRefusal.Step.ASK, refusal.next(code, logins = 2, login = "main", served = false))
            assertEquals(OTHER, refusal.accept(OTHER, "two"))
            assertFalse(refusal.refusedEvery(logins = 2))
            // The other login refused too: every login refused, so stop. No ask, no retry loop.
            assertEquals(LoginRefusal.Step.STOP, refusal.next(code, logins = 2, login = "two", served = false))
            assertTrue(refusal.refusedEvery(logins = 2))
            assertNull(refusal.accept(REFUSED, "main"))
            // A further refusal of either login stops too.
            assertEquals(LoginRefusal.Step.STOP, refusal.next(code, logins = 2, login = "main", served = false))
        }
    }

    @Test
    fun `a 403 or 405 after the first frame keeps the usual error handling once every login refused`() {
        val refusal = LoginRefusal()
        // A stream that played, then was refused, still tries the other login once.
        assertEquals(LoginRefusal.Step.ASK, refusal.next(403, logins = 2, login = "main", served = true))
        assertEquals(LoginRefusal.Step.USUAL, refusal.next(403, logins = 2, login = "two", served = true))
        // The usual retry on the same login, refused again before its first frame: stop.
        assertEquals(LoginRefusal.Step.STOP, refusal.next(403, logins = 2, login = "two", served = false))
    }

    @Test
    fun `a 403 or 405 with one login stops before the first frame, and retries after it`() {
        val refusal = LoginRefusal()
        assertEquals(LoginRefusal.Step.STOP, refusal.next(403, logins = 1, login = "main", served = false))
        assertEquals(LoginRefusal.Step.STOP, refusal.next(405, logins = 1, login = null, served = false))
        assertFalse(refusal.refusedEvery(logins = 1))
        // A stream that played and then was refused (an expired HLS token) reconnects as before.
        assertEquals(LoginRefusal.Step.USUAL, refusal.next(403, logins = 1, login = "main", served = true))
    }

    @Test
    fun `another code is not a login refusal`() {
        val refusal = LoginRefusal()
        assertEquals(LoginRefusal.Step.USUAL, refusal.next(404, logins = 2, login = "main", served = false))
        assertEquals(LoginRefusal.Step.USUAL, refusal.next(460, logins = 2, login = "main", served = false))
        assertEquals(LoginRefusal.Step.USUAL, refusal.next(500, logins = 1, login = "main", served = false))
    }

    @Test
    fun `a new playback may try every login again`() {
        val refusal = LoginRefusal()
        assertEquals(LoginRefusal.Step.ASK, refusal.next(405, logins = 2, login = "main", served = false))
        assertEquals(LoginRefusal.Step.STOP, refusal.next(405, logins = 2, login = "two", served = false))
        refusal.reset()
        assertFalse(refusal.refusedEvery(logins = 2))
        assertEquals(LoginRefusal.Step.ASK, refusal.next(405, logins = 2, login = "main", served = false))
    }

    @Test
    fun `another login's URL is played at once`() {
        assertEquals(
            LoginSwitch.Decision.Switch(OTHER),
            LoginSwitch.decide(OTHER, "s1", "s1", REFUSED, REFUSED, released = false),
        )
    }

    @Test
    fun `no other login hands over to the wait on the refused URL`() {
        assertEquals(LoginSwitch.Decision.Wait, LoginSwitch.decide(null, "s1", "s1", REFUSED, REFUSED, released = false))
    }

    @Test
    fun `an answer for a playback that is gone is dropped`() {
        // A new playStream (or Stop) started while the other login was looked up.
        assertEquals(LoginSwitch.Decision.Drop, LoginSwitch.decide(OTHER, "s1", "s2", REFUSED, REFUSED, released = false))
        assertEquals(LoginSwitch.Decision.Drop, LoginSwitch.decide(null, "s1", "s2", REFUSED, REFUSED, released = false))
        // The player was released.
        assertEquals(LoginSwitch.Decision.Drop, LoginSwitch.decide(OTHER, "s1", "s1", REFUSED, REFUSED, released = true))
        // Something else already moved the stream to another URL.
        assertEquals(LoginSwitch.Decision.Drop, LoginSwitch.decide(OTHER, "s1", "s1", REFUSED, OTHER, released = false))
    }

    private fun httpError(code: Int) =
        HttpDataSource.InvalidResponseCodeException(
            code,
            null,
            null,
            emptyMap(),
            DataSpec(mockk<Uri>(relaxed = true)),
            ByteArray(0),
        )

    private fun errorInfo(exception: IOException) =
        LoadErrorHandlingPolicy.LoadErrorInfo(
            mockk<LoadEventInfo>(relaxed = true),
            MediaLoadData(C.DATA_TYPE_MEDIA),
            exception,
            1,
        )

    private companion object {
        const val REFUSED = "http://panel.test/movie/user/pass/7.mkv"
        const val OTHER = "http://panel.test/movie/user2/pass2/7.mkv"
    }
}
