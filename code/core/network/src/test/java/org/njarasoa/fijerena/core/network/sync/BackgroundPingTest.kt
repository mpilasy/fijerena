package org.njarasoa.fijerena.core.network.sync

import androidx.work.ListenableWorker.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** The ping that ends a catalogue or guide job runs after a success only, and never changes the job's result. */
class BackgroundPingTest {
    private var pings = 0

    @After
    fun tearDown() {
        BackgroundPing.handler = null
    }

    @Test
    fun `a success pings once and stays a success`() =
        runTest {
            BackgroundPing.handler = { pings++ }

            assertEquals(Result.success(), BackgroundPing.after(Result.success()))
            assertEquals(1, pings)
        }

    @Test
    fun `a retry or a failure does not ping`() =
        runTest {
            BackgroundPing.handler = { pings++ }

            assertEquals(Result.retry(), BackgroundPing.after(Result.retry()))
            assertEquals(Result.failure(), BackgroundPing.after(Result.failure()))
            assertEquals(0, pings)
        }

    @Test
    fun `an error in the ping leaves the result as it was`() =
        runTest {
            BackgroundPing.handler = { throw IOException("no route") }

            assertEquals(Result.success(), BackgroundPing.after(Result.success()))
        }

    @Test
    fun `no handler is no ping`() =
        runTest {
            assertEquals(Result.success(), BackgroundPing.after(Result.success()))
        }

    @Test
    fun `a cancelled job is not hidden`() =
        runTest {
            BackgroundPing.handler = { throw CancellationException("stopped") }

            try {
                BackgroundPing.after(Result.success())
                fail("the cancellation was swallowed")
            } catch (e: CancellationException) {
                assertEquals("stopped", e.message)
            }
        }
}
