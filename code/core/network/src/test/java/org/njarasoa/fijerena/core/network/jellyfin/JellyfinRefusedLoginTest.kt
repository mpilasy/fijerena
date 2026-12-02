package org.njarasoa.fijerena.core.network.jellyfin

import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.njarasoa.fijerena.core.network.provider.RefusedLogins
import org.njarasoa.fijerena.core.player.domain.ContentType

/** A refused password (401) goes to [RefusedLogins] for the pop-up; Not Now holds it until a sign-in. */
class JellyfinRefusedLoginTest {
    private val api = mockk<JellyfinApiService>(relaxed = true)
    private var clockMs = 1_000_000L

    private fun provider(id: Long) =
        JellyfinMediaProvider(
            providerId = id,
            serverUrl = "http://localhost",
            username = "user",
            password = "pass",
            deviceId = "device",
            injectedApi = api,
            now = { clockMs },
        )

    private fun refusal(status: HttpStatusCode): JellyfinLoginRejectedException {
        val cause = mockk<ClientRequestException>()
        every { cause.response.status } returns status
        return JellyfinLoginRejectedException("refused", cause)
    }

    @After
    fun tearDown() {
        listOf(0L, 7L).forEach(RefusedLogins::forget)
    }

    @Test
    fun `a 401 reports the source, a sign-in clears it`() =
        runTest {
            every { api.isAuthenticated() } returns false
            coEvery { api.authenticate(any(), any()) } returns Result.failure(refusal(HttpStatusCode.Unauthorized))
            provider(7L).connect()
            assertEquals(7L, RefusedLogins.first.first())

            coEvery { api.authenticate(any(), any()) } returns Result.success(mockk(relaxed = true))
            provider(7L).connect()
            assertNull(RefusedLogins.first.first())
        }

    @Test
    fun `a 403 or the source form's test login does not report`() =
        runTest {
            every { api.isAuthenticated() } returns false
            coEvery { api.authenticate(any(), any()) } returns Result.failure(refusal(HttpStatusCode.Forbidden))
            provider(7L).connect()
            coEvery { api.authenticate(any(), any()) } returns Result.failure(refusal(HttpStatusCode.Unauthorized))
            provider(0L).connect()
            assertNull(RefusedLogins.first.first())
        }

    @Test
    fun `a screen that keeps the provider signs in with the password saved since`() =
        runTest {
            var stored = "old"
            val provider =
                JellyfinMediaProvider(
                    providerId = 7L,
                    serverUrl = "http://localhost",
                    username = "user",
                    password = "old",
                    deviceId = "device",
                    latestPassword = { stored },
                    injectedApi = api,
                    now = { clockMs },
                )
            every { api.isAuthenticated() } returns false
            coEvery { api.authenticate("user", "old") } returns Result.failure(refusal(HttpStatusCode.Unauthorized))
            coEvery { api.authenticate("user", "new") } returns Result.success(mockk(relaxed = true))
            assertTrue(provider.connect().isFailure)

            // Within the refused login's wait: the same password is not sent again, a new one is.
            stored = "new"
            assertTrue(provider.connect().isSuccess)
            coVerify(exactly = 1) { api.authenticate("user", "new") }
        }

    private fun sharedSessionProvider(
        password: String,
        savedDeviceId: String? = "phone-device-id",
        onSessionCleared: () -> Unit = {},
    ) = JellyfinMediaProvider(
        providerId = 7L,
        serverUrl = "http://localhost",
        username = "user",
        password = password,
        deviceId = "device",
        savedToken = "shared-token",
        savedUserId = "00000000000000000000000000000a01",
        onSessionCleared = onSessionCleared,
        injectedApi = api,
        now = { clockMs },
        savedDeviceId = savedDeviceId,
    )

    private fun refusedToken() {
        val refused = mockk<ClientRequestException>()
        every { refused.response.status } returns HttpStatusCode.Unauthorized
        var signedIn = true
        every { api.isAuthenticated() } answers { signedIn }
        every { api.disconnect() } answers { signedIn = false }
        every { api.getAccessToken() } returns "shared-token"
        coEvery { api.getLibraries() } returns Result.failure(refused)
    }

    @Test
    fun `a refused synced Quick Connect session reports the source and sends no sign-in`() =
        runTest {
            refusedToken()
            var cleared = false

            val result = sharedSessionProvider(password = "", onSessionCleared = { cleared = true }).getCategories(ContentType.MOVIES)

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.cause is JellyfinLoginRejectedException)
            assertEquals(7L, RefusedLogins.first.first())
            coVerify(exactly = 0) { api.authenticate(any(), any()) }
            // Kept: the next start finds it refused again, and sends no sign-in either.
            assertTrue(!cleared)
        }

    @Test
    fun `a refused synced session signs in with the password when there is one`() =
        runTest {
            refusedToken()
            coEvery { api.authenticate("user", "pass") } returns Result.failure(refusal(HttpStatusCode.Unauthorized))

            sharedSessionProvider(password = "pass").getCategories(ContentType.MOVIES)

            coVerify(exactly = 1) { api.authenticate("user", "pass") }
        }

    @Test
    fun `a refused own session with no password still tries a sign-in`() =
        runTest {
            refusedToken()
            coEvery { api.authenticate(any(), any()) } returns Result.failure(refusal(HttpStatusCode.Unauthorized))

            sharedSessionProvider(password = "", savedDeviceId = null).getCategories(ContentType.MOVIES)

            coVerify(exactly = 1) { api.authenticate("user", "") }
        }

    @Test
    fun `Not Now holds the source until its login changes`() =
        runTest {
            RefusedLogins.report(7L)
            RefusedLogins.dismiss(7L)
            RefusedLogins.report(7L)
            assertNull(RefusedLogins.first.first())

            RefusedLogins.forget(7L)
            RefusedLogins.report(7L)
            assertEquals(7L, RefusedLogins.first.first())
        }
}
