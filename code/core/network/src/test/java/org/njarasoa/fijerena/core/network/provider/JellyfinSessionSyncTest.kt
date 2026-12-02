package org.njarasoa.fijerena.core.network.provider

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.provider.ProviderRepository.Companion.jellyfinSessionToSync
import org.njarasoa.fijerena.core.network.provider.ProviderRepository.Companion.takesSyncedSession
import org.njarasoa.fijerena.core.network.sync.SettingsSyncQueue
import org.njarasoa.fijerena.core.network.sync.SyncPayloads

/**
 * A Jellyfin source signed in with Quick Connect has no password, so live sync sends its session
 * (token, user id, device id) with the source. A source with a password never sends it. A device
 * uses a session that sync sent unless it has its own; a newer login replaces it.
 */
class JellyfinSessionSyncTest {
    private val prefsFiles = mutableMapOf<String, SharedPreferences>()
    private val context = mockk<Context>(relaxed = true)
    private val dao = mockk<ProviderDao>(relaxed = true)
    private val sync = mockk<SettingsSyncDao>(relaxed = true)
    private val settingsDb = mockk<SettingsDatabase>(relaxed = true)
    private var row: ProviderEntity? = null

    private val shared = SyncPayloads.JellyfinSession("token-from-phone", "00000000000000000000000000000a01", "phone-device-id")

    @Before
    fun setup() {
        every { context.getSharedPreferences(any(), any()) } answers { prefsFiles.getOrPut(firstArg()) { FakeSharedPreferences() } }
        every { context.applicationContext } returns context
        every { settingsDb.providerDao() } returns dao
        every { settingsDb.settingsSyncDao() } returns sync
        mockkObject(SettingsDatabase.Companion)
        every { SettingsDatabase.getInstance(any()) } returns settingsDb
        coEvery { sync.providerByKey(KEY) } answers { row }
        coEvery { dao.insertProvider(any()) } answers {
            row = firstArg<ProviderEntity>().copy(id = ID)
            ID
        }
        coEvery { dao.updateProvider(any()) } answers { row = firstArg() }
        coEvery { dao.getProviderById(ID) } answers { row }
        mockkObject(SettingsSyncQueue)
        every { SettingsSyncQueue.provider(any(), any()) } just runs
        // The credentials file as plain prefs: the JVM has no Android Keystore.
        mockkStatic(EncryptedSharedPreferences::class)
        every {
            EncryptedSharedPreferences.create(any<Context>(), any(), any<MasterKey>(), any(), any())
        } answers { prefsFiles.getOrPut(secondArg()) { FakeSharedPreferences() } }
    }

    @After
    fun tearDown() {
        unmockkAll()
        RefusedLogins.forget(ID)
    }

    private fun record(
        password: String? = null,
        session: SyncPayloads.JellyfinSession? = shared,
        username: String = "household",
    ) = SyncPayloads.Provider("Jellyfin", "http://jf.example.com", username, "JELLYFIN", "", "{}", password, null, session)

    private val ProviderRepository.sessionToSync get() = getJellyfinSessionToSync(row!!)

    // --- The payload ---

    /** [SyncPayloads.Provider] as an older version declared it (no session field). */
    @Serializable
    private data class OlderProvider(
        val name: String,
        val url: String,
        val username: String,
        val type: String,
        val config: String,
        val providerSettings: String,
        val password: String? = null,
    )

    @Test
    fun `the payload round trips the session`() {
        val encoded = SyncPayloads.json.encodeToString(SyncPayloads.Provider.serializer(), record())
        assertEquals(shared, SyncPayloads.json.decodeFromString(SyncPayloads.Provider.serializer(), encoded).jellyfinSession)
    }

    @Test
    fun `an older version reads a payload with a session, and its payload has none`() {
        val encoded = SyncPayloads.json.encodeToString(SyncPayloads.Provider.serializer(), record())
        assertEquals("household", SyncPayloads.json.decodeFromString(OlderProvider.serializer(), encoded).username)

        val older =
            SyncPayloads.json.decodeFromString(
                SyncPayloads.Provider.serializer(),
                """{"name":"N","url":"http://jf.example.com","username":"u","type":"JELLYFIN","config":"","providerSettings":"{}"}""",
            )
        assertNull(older.jellyfinSession)
        assertNull(older.password)
    }

    // --- What is sent ---

    @Test
    fun `only a Jellyfin source with no password sends its session`() {
        val token = "token-a"
        val user = "user-a"
        assertEquals(SyncPayloads.JellyfinSession(token, user, "dev"), jellyfinSessionToSync("JELLYFIN", null, token, user, "dev"))
        assertEquals(SyncPayloads.JellyfinSession(token, user, "dev"), jellyfinSessionToSync("JELLYFIN", "", token, user, "dev"))
        assertNull(jellyfinSessionToSync("JELLYFIN", "pass", token, user, "dev"))
        assertNull(jellyfinSessionToSync("XTREAM", null, token, user, "dev"))
        assertNull(jellyfinSessionToSync("JELLYFIN", null, null, user, "dev"))
        assertNull(jellyfinSessionToSync("JELLYFIN", null, token, null, "dev"))
    }

    @Test
    fun `a Quick Connect sign-in here is sent with this device's id and queued for sync`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record(session = null))

            repository.saveJellyfinSession(ID, "own-token", "own-user")

            assertEquals(SyncPayloads.JellyfinSession("own-token", "own-user", "fijerena-$ID"), repository.sessionToSync)
            verify { SettingsSyncQueue.provider(any(), ID) }
        }

    @Test
    fun `a source with a password sends no session`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record(password = "pass", session = null))
            repository.saveJellyfinSession(ID, "own-token", "own-user")

            assertNull(repository.sessionToSync)
            verify(exactly = 0) { SettingsSyncQueue.provider(any(), any()) }
        }

    // --- What is received ---

    @Test
    fun `a device with no session takes the synced one, with the original device id`() =
        runBlocking {
            val repository = ProviderRepository(context)

            repository.applyRemoteProvider(KEY, record())

            assertEquals(shared, repository.sessionToSync)
            assertTrue(repository.hasLogin(row!!))
        }

    @Test
    fun `a device with its own session keeps it`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record(session = null))
            repository.saveJellyfinSession(ID, "own-token", "own-user")

            repository.applyRemoteProvider(KEY, record())

            assertEquals(SyncPayloads.JellyfinSession("own-token", "own-user", "fijerena-$ID"), repository.sessionToSync)
        }

    @Test
    fun `a newer synced session replaces the older synced one`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record())
            val newer = SyncPayloads.JellyfinSession("token-from-tv", "00000000000000000000000000000a01", "tv-device-id")

            repository.applyRemoteProvider(KEY, record(session = newer))

            assertEquals(newer, repository.sessionToSync)
        }

    @Test
    fun `a Quick Connect sign-in on this device replaces the synced session`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record())

            repository.saveQuickConnectLogin(ID, "household", "own-token", "own-user")

            assertEquals(SyncPayloads.JellyfinSession("own-token", "own-user", "fijerena-$ID"), repository.sessionToSync)
        }

    @Test
    fun `a newer login with a password replaces the synced session`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record())

            repository.applyRemoteProvider(KEY, record(password = "new-pass", session = null))

            assertEquals("new-pass", repository.getPassword(ID))
            assertNull(repository.sessionToSync)
            // The password goes, so nothing of the synced session is left.
            repository.saveSourceLogins(ID, SourceLogins(ProviderRepository.Login("household", ""), emptyList()))
            assertNull(repository.sessionToSync)
        }

    @Test
    fun `a newer user drops the session and takes the one sent with it`() =
        runBlocking {
            val repository = ProviderRepository(context)
            repository.applyRemoteProvider(KEY, record(session = null))
            repository.saveJellyfinSession(ID, "own-token", "own-user")

            val other = SyncPayloads.JellyfinSession("token-other", "00000000000000000000000000000a02", "phone-device-id")
            repository.applyRemoteProvider(KEY, record(username = "other", session = other))

            assertEquals(other, repository.sessionToSync)
        }

    @Test
    fun `a session in a record with a password is not taken`() =
        runBlocking {
            val repository = ProviderRepository(context)

            repository.applyRemoteProvider(KEY, record(password = "pass"))
            repository.saveSourceLogins(ID, SourceLogins(ProviderRepository.Login("household", ""), emptyList()))

            assertNull(repository.sessionToSync)
        }

    @Test
    fun `the rule for taking a synced session`() {
        assertTrue(takesSyncedSession(shared, localToken = null, localSessionSynced = false))
        assertFalse(takesSyncedSession(shared, localToken = "own-token", localSessionSynced = false))
        assertTrue(takesSyncedSession(shared, localToken = "older-synced", localSessionSynced = true))
        assertFalse(takesSyncedSession(shared, localToken = shared.token, localSessionSynced = true))
    }

    private companion object {
        const val ID = 7L
        const val KEY = "jf-key"
    }
}
