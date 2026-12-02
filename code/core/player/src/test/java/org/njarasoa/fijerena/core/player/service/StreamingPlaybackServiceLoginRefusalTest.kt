package org.njarasoa.fijerena.core.player.service

import android.os.Handler
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.MediaSession
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.njarasoa.fijerena.core.player.R
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.source.AlternateLogin
import org.njarasoa.fijerena.core.player.source.StreamingMediaSourceFactory
import java.io.IOException

/**
 * A stream refused with HTTP 403 or 405 ([StreamingPlaybackService.handleLoginRefused]), behind a
 * fake player, source factory, main-thread handler and [AlternateLogin]. Every login refused before
 * the first frame stops with a message and no retry loop; another login that plays keeps playing;
 * a manual retry (a new playStream) starts again with every login.
 */
@androidx.media3.common.util.UnstableApi
class StreamingPlaybackServiceLoginRefusalTest {
    private val player = mockk<ExoPlayer>(relaxed = true)
    private val sourceFactory = mockk<StreamingMediaSourceFactory>()
    private val handler = mockk<Handler>(relaxed = true)

    /** Runnables posted to the main handler with a delay: the automatic retries. */
    private val retries = mutableListOf<Runnable>()
    private val sources = mutableListOf<MediaSource>()
    private val asked = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var service: StreamingPlaybackService

    private val film = PlayerMetadata(title = "Film", streamUrl = MAIN, isLive = false)

    /** Two logins: each refusal answers with the other login, as the picker does. */
    private val twoLogins =
        object : AlternateLogin {
            override suspend fun next(refusedUri: String): AlternateLogin.Answer {
                asked += refusedUri
                return AlternateLogin.Answer(if (refusedUri == MAIN) TWO else MAIN, othersFull = false)
            }

            override fun loginCount(uri: String): Int = 2
        }

    companion object {
        private const val MAIN = "http://panel.test/movie/main/pw1/1.mkv"
        private const val TWO = "http://panel.test/movie/two/pw2/1.mkv"
        private val error = IOException("Response code: 405")

        // Media3 1.9's ExoPlayer reads Build.DEVICE when its class loads, and the unit tests'
        // android.jar leaves it null.
        @JvmStatic
        @BeforeClass
        fun stubEmulatorCheck() {
            mockkStatic(Util::class)
            every { Util.isRunningOnEmulator() } returns false
        }

        @JvmStatic
        @AfterClass
        fun unstubEmulatorCheck() {
            unmockkStatic(Util::class)
        }
    }

    @Before
    fun setup() {
        every { handler.postDelayed(any(), any()) } answers {
            retries += firstArg<Runnable>()
            true
        }
        every { player.playWhenReady } returns true
        every { sourceFactory.createMediaSource(any(), any(), any(), any(), any(), any()) } answers {
            mockk<MediaSource>().also { sources += it }
        }
        val session = mockk<MediaSession>()
        every { session.player } returns player
        service = spyk(StreamingPlaybackService())
        service.mediaSession = session
        service.mediaSourceFactory = sourceFactory
        service.mainHandler = handler
        service.serviceScope = scope
        every { service.getString(R.string.player_error_refused_every_login) } returns "every login"
        every { service.getString(R.string.player_error_refused_stream) } returns "refused"
    }

    @After
    fun teardown() {
        AlternateLogin.installed = null
        scope.cancel()
    }

    /** The answer from the other login has arrived. */
    private fun settle() =
        runBlocking {
            scope.coroutineContext.job.children
                .toList()
                .joinAll()
        }

    private fun refuse(
        code: Int,
        served: Boolean = false,
    ): Boolean = service.handleLoginRefused(code, "HTTP $code", error, served).also { settle() }

    @Test
    fun `both logins refused stops with the message and no retry loop`() {
        listOf(403, 405).forEach { code ->
            AlternateLogin.installed = twoLogins
            service.playStream(film)
            asked.clear()

            assertTrue(refuse(code))
            assertEquals(TWO, service.currentMetadata.value.streamUrl)
            assertTrue(refuse(code))

            // The second refusal asks no login again: every login has refused.
            assertEquals(listOf(MAIN), asked)
            assertEquals(PlaybackState.Error("every login", error), service.playbackState.value)
            assertTrue("no automatic retry", retries.isEmpty())
        }
    }

    @Test
    fun `one refusal, then the other login plays`() {
        AlternateLogin.installed = twoLogins
        service.playStream(film)
        val before = sources.size

        assertTrue(refuse(405))

        assertEquals(TWO, service.currentMetadata.value.streamUrl)
        assertEquals(before + 1, sources.size)
        verify { player.setMediaSource(sources.last()) }
        assertEquals(PlaybackState.Buffering, service.playbackState.value)
        assertTrue(retries.isEmpty())
    }

    @Test
    fun `a manual retry tries every login again`() {
        AlternateLogin.installed = twoLogins
        service.playStream(film)
        refuse(405)
        refuse(405)
        assertTrue(service.playbackState.value is PlaybackState.Error)

        // Retry plays the stream again: a new playback, so the first refusal asks the other login.
        service.playStream(film)
        asked.clear()
        assertTrue(refuse(405))

        assertEquals(listOf(MAIN), asked)
        assertEquals(TWO, service.currentMetadata.value.streamUrl)
        assertEquals(PlaybackState.Buffering, service.playbackState.value)
    }

    @Test
    fun `one login refused before the first frame stops at once`() {
        service.playStream(film)

        assertTrue(refuse(403))

        assertEquals(PlaybackState.Error("refused", error), service.playbackState.value)
        assertTrue(retries.isEmpty())
    }

    @Test
    fun `one login refused after the first frame gets the usual retry`() {
        service.playStream(film)

        assertFalse(refuse(403, served = true))
    }

    @Test
    fun `another code is left to the usual error handling`() {
        AlternateLogin.installed = twoLogins
        service.playStream(film)

        assertFalse(refuse(404))
        assertTrue(asked.isEmpty())
    }
}
