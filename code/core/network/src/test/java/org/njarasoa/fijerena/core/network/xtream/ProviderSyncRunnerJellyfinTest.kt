package org.njarasoa.fijerena.core.network.xtream

import android.content.Context
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.R
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinLoginRejectedException
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinMediaProvider
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xtream.db.CatalogSearchIndex
import java.net.ConnectException

/**
 * The sync runner with a Jellyfin source (the Jellyfin merge plan → Phase 1): it runs the catalogue
 * sync and keeps its delta, a refused login fails for good, a network failure is retried and
 * transient, and a Quick Connect source (no password) syncs with its saved session.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProviderSyncRunnerJellyfinTest {
    private val context =
        mockk<Context>(relaxed = true).also {
            every { it.getString(R.string.error_unauthorized) } returns "LOGIN FAILED"
            every { it.getString(R.string.error_network) } returns "NETWORK ERROR"
        }
    private val provider = ProviderEntity(id = 8, name = "home", url = "http://example.invalid:8096", username = "u", type = "JELLYFIN")
    private val media = mockk<JellyfinMediaProvider>()

    @Before
    fun setUp() {
        mockkObject(MediaProviderFactory)
        mockkObject(CatalogSearchIndex)
        coEvery { CatalogSearchIndex.compact(any()) } returns Unit
        every { MediaProviderFactory.create(provider, context, any()) } returns media
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun aJellyfinSourceRunsTheCatalogueSyncWithAnEmptyPassword() =
        runTest {
            coEvery { media.syncCatalogue(context, provider) } returns SyncDelta(inserted = 3)

            val outcome = ProviderSyncRunner.syncProvider(context, provider, "")

            assertEquals(ProviderSyncRunner.Outcome.Success(SyncDelta(inserted = 3)), outcome)
            coVerify(exactly = 1) { CatalogSearchIndex.compact(context) }
        }

    @Test
    fun aRefusedLoginIsPermanent() =
        runTest {
            val response = mockk<HttpResponse>(relaxed = true).also { every { it.status } returns HttpStatusCode.Unauthorized }
            coEvery { media.syncCatalogue(context, provider) } throws
                JellyfinLoginRejectedException("Invalid username or password", ClientRequestException(response, "refused"))

            val outcome = ProviderSyncRunner.syncProvider(context, provider, "")

            assertTrue("$outcome", outcome is ProviderSyncRunner.Outcome.Permanent)
            coVerify(exactly = 1) { media.syncCatalogue(context, provider) }
        }

    @Test
    fun aNetworkFailureIsRetriedThenTransient() =
        runTest {
            coEvery { media.syncCatalogue(context, provider) } throws ConnectException("Failed to connect to /10.0.2.2:8096")

            val outcome = ProviderSyncRunner.syncProvider(context, provider, "")

            assertTrue("$outcome", outcome is ProviderSyncRunner.Outcome.Transient)
            assertTrue(
                "$outcome",
                (outcome as ProviderSyncRunner.Outcome.Transient).error.message(context, false).contains("NETWORK ERROR"),
            )
            coVerify(exactly = 3) { media.syncCatalogue(context, provider) }
        }

    @Test
    fun aQuickConnectSourceSyncsAndAnXtreamSourceNeedsItsPassword() {
        val repository = mockk<ProviderRepository>()
        every { repository.getLogin(provider) } returns ProviderRepository.Login("u", "")
        val xtream = provider.copy(id = 9, type = "XTREAM")
        every { repository.getPassword(9) } returns null
        val smb = provider.copy(id = 10, type = "SMB")

        assertEquals("", ProviderSyncRunner.syncPassword(provider, repository))
        assertNull(ProviderSyncRunner.syncPassword(xtream, repository))
        assertNull(ProviderSyncRunner.syncPassword(smb, repository))
        assertTrue(MediaProviderFactory.syncsCatalogue("JELLYFIN"))
        assertTrue(MediaProviderFactory.syncsCatalogue("XTREAM"))
        assertTrue(!MediaProviderFactory.syncsCatalogue("REMOTE_M3U"))
    }
}
