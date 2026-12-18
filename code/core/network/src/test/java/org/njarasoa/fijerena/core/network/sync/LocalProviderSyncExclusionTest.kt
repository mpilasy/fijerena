package org.njarasoa.fijerena.core.network.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.profile.ProfileDao
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.ProviderDao
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.provider.SettingsSyncDao
import org.njarasoa.fijerena.core.network.provider.SettingsVersionEntity
import org.njarasoa.fijerena.core.network.tmdb.TmdbKeyStore
import org.njarasoa.fijerena.core.network.xtream.db.SyncVersionDao
import org.njarasoa.fijerena.core.network.xtream.db.SyncVersionEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase

/** Local sources are device-only and must never leave this device or be applied from Live Sync. */
class LocalProviderSyncExclusionTest {
    private val sync = mockk<SettingsSyncDao>(relaxed = true)
    private val providerDao = mockk<ProviderDao>(relaxed = true)
    private val profiles = mockk<ProfileDao>(relaxed = true)
    private val settingsDb = mockk<SettingsDatabase>(relaxed = true)
    private val syncVersionDao = mockk<SyncVersionDao>(relaxed = true)
    private val xtreamDb = mockk<XtreamDatabase>(relaxed = true)

    private val localProvider =
        ProviderEntity(
            id = 11L,
            name = "Phone Videos",
            url = "",
            username = "",
            type = "LOCAL",
            config = """{"rootPaths":["content://tree/videos"]}""",
            providerKey = "local-key",
        )
    private val smbProvider =
        ProviderEntity(
            id = 12L,
            name = "Home NAS",
            url = "smb://192.168.1.10/media",
            username = "nas",
            type = "SMB",
            config = """{"host":"192.168.1.10","share":"media"}""",
            providerKey = "smb-key",
        )

    private val prefsFiles = mutableMapOf<String, SharedPreferences>()
    private val context =
        mockk<Context>(relaxed = true).also { ctx ->
            every { ctx.applicationContext } returns ctx
            every { ctx.getSharedPreferences(any(), any()) } answers { prefsFiles.getOrPut(firstArg()) { FakeSharedPreferences() } }
        }

    @Before
    fun setup() {
        every { settingsDb.settingsSyncDao() } returns sync
        every { settingsDb.providerDao() } returns providerDao
        every { settingsDb.profileDao() } returns profiles
        every { xtreamDb.syncVersionDao() } returns syncVersionDao
        mockkObject(SettingsDatabase.Companion, XtreamDatabase.Companion)
        every { SettingsDatabase.getInstance(any()) } returns settingsDb
        every { XtreamDatabase.getInstance(any()) } returns xtreamDb
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { any<RoomDatabase>().withTransaction(any<suspend () -> Any?>()) } coAnswers {
            @Suppress("UNCHECKED_CAST")
            (args[1] as suspend () -> Any?).invoke()
        }
        coEvery { sync.get(any(), any(), any()) } returns null
        coEvery { sync.getTombstone(any(), any()) } returns null
        coEvery { sync.providerByKey(localProvider.providerKey) } returns localProvider
        coEvery { sync.providerById(localProvider.id) } returns localProvider
        coEvery { sync.providerByKey(smbProvider.providerKey) } returns smbProvider
        coEvery { sync.providerById(smbProvider.id) } returns smbProvider
        coEvery { providerDao.getAllProvidersList() } returns listOf(localProvider, smbProvider)
        coEvery { profiles.exists(ProfileEntity.DEFAULT_ID) } returns true
        coEvery { profiles.getAll() } returns listOf(ProfileEntity(ProfileEntity.DEFAULT_ID, "Default", 1L, 0))
        mockkConstructor(TmdbKeyStore::class)
        every { anyConstructed<TmdbKeyStore>().hasValue() } returns false
        mockkConstructor(ProviderRepository::class)
        coEvery { anyConstructed<ProviderRepository>().getPassword(any()) } returns ""
        coEvery { anyConstructed<ProviderRepository>().getExtraPasswords(any()) } returns emptyMap()
        coEvery { anyConstructed<ProviderRepository>().getJellyfinSessionToSync(any()) } returns null
        coEvery { anyConstructed<ProviderRepository>().applyRemoteProvider(any(), any()) } returns 99L
        coEvery { anyConstructed<ProviderRepository>().applyRemoteCategoryFilters(any(), any(), any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `LocalRecords drops pending LOCAL provider, filters, profile source, and watch rows while keeping SMB`() =
        runBlocking {
            val profileSettingKey = AppSettings.profileSourceSettingKey(localProvider.providerKey)
            AppSettings(context).setProfileSourceKeys(ProfileEntity.DEFAULT_ID, setOf(localProvider.providerKey, smbProvider.providerKey))

            coEvery { sync.getPending(any()) } returns
                listOf(
                    SettingsVersionEntity(SyncKind.PROVIDER, SyncKind.SHARED, localProvider.providerKey, hlc = 1L, pending = true),
                    SettingsVersionEntity(
                        SyncKind.CATEGORY_FILTERS,
                        ProfileEntity.DEFAULT_ID,
                        localProvider.providerKey,
                        hlc = 2L,
                        pending = true,
                    ),
                    SettingsVersionEntity(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, profileSettingKey, hlc = 3L, pending = true),
                    SettingsVersionEntity(SyncKind.PROVIDER, SyncKind.SHARED, smbProvider.providerKey, hlc = 4L, pending = true),
                )
            coEvery { syncVersionDao.getPending(any()) } returns
                listOf(
                    SyncVersionEntity(
                        localProvider.id,
                        ProfileEntity.DEFAULT_ID,
                        SyncKind.WATCH,
                        "local_file_1",
                        "MOVIES",
                        hlc = 5L,
                        pending = true,
                    ),
                    SyncVersionEntity(
                        localProvider.id,
                        ProfileEntity.DEFAULT_ID,
                        SyncKind.FAVORITE_STREAM,
                        "local_file_1",
                        "MOVIES",
                        hlc = 6L,
                        pending = true,
                    ),
                )

            val outgoing = LocalRecords(context).pending(limit = 20)

            assertEquals(1, outgoing.size)
            val onlyKey = outgoing.single().record.key
            assertEquals(smbProvider.providerKey, onlyKey.providerKey)
            coVerify { sync.deleteVersion(SyncKind.PROVIDER, SyncKind.SHARED, localProvider.providerKey) }
            coVerify { sync.deleteVersion(SyncKind.CATEGORY_FILTERS, ProfileEntity.DEFAULT_ID, localProvider.providerKey) }
            coVerify { sync.deleteVersion(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, profileSettingKey) }
            coVerify {
                syncVersionDao.deleteVersion(localProvider.id, ProfileEntity.DEFAULT_ID, SyncKind.WATCH, "local_file_1", "MOVIES")
            }
            coVerify {
                syncVersionDao.deleteVersion(localProvider.id, ProfileEntity.DEFAULT_ID, SyncKind.FAVORITE_STREAM, "local_file_1", "MOVIES")
            }
        }

    @Test
    fun `LocalRecords drops a profile source setting whose provider row is gone`() =
        runBlocking {
            // A deleted Local source whose queue row was written again late: its row is gone, so its key
            // cannot be told from a synced source's, and it must not reach the server.
            val goneKey = AppSettings.profileSourceSettingKey("deleted-local-key")
            coEvery { sync.providerByKey("deleted-local-key") } returns null
            coEvery { sync.getPending(any()) } returns
                listOf(SettingsVersionEntity(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, goneKey, hlc = 1L, pending = true))
            coEvery { syncVersionDao.getPending(any()) } returns emptyList()

            val outgoing = LocalRecords(context).pending(limit = 20)

            assertEquals(0, outgoing.size)
            coVerify { sync.deleteVersion(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, goneKey) }
        }

    @Test
    fun `LocalRecords seedEverything skips LOCAL profile source keys`() =
        runBlocking {
            AppSettings(context).setProfileSourceKeys(ProfileEntity.DEFAULT_ID, setOf(localProvider.providerKey, smbProvider.providerKey))

            LocalRecords(context).seedEverything()

            coVerify(exactly = 0) {
                sync.seed(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, AppSettings.profileSourceSettingKey(localProvider.providerKey), any())
            }
            coVerify {
                sync.seed(SyncKind.SETTING, ProfileEntity.DEFAULT_ID, AppSettings.profileSourceSettingKey(smbProvider.providerKey), any())
            }
        }

    @Test
    fun `SyncApplier skips incoming LOCAL provider, filters, profile source setting, and user data`() =
        runBlocking {
            val localProviderRecord =
                SyncRecord(
                    SyncKey(SyncKind.SHARED, "remote-local-key", SyncKind.PROVIDER),
                    hlc = 10L,
                    payload = SyncPayloads.encode(SyncPayloads.Provider("Other Phone", "", "", "LOCAL", "", "{}", "")),
                )
            val localFiltersRecord =
                SyncRecord(
                    SyncKey(ProfileEntity.DEFAULT_ID, localProvider.providerKey, SyncKind.CATEGORY_FILTERS),
                    hlc = 11L,
                    payload = "{}",
                )
            val localProfileSourceRecord =
                SyncRecord(
                    SyncKey(ProfileEntity.DEFAULT_ID, "", SyncKind.SETTING, AppSettings.profileSourceSettingKey(localProvider.providerKey)),
                    hlc = 12L,
                    payload = SyncPayloads.encode(SyncPayloads.Setting(JsonPrimitive(true))),
                )
            val localWatchRecord =
                SyncRecord(
                    SyncKey(ProfileEntity.DEFAULT_ID, localProvider.providerKey, SyncKind.WATCH, "local_file_1", "MOVIES"),
                    hlc = 13L,
                    payload = "{}",
                )

            val result =
                SyncApplier(context, thisDeviceId = { "this-device" }, playingSessionId = { null })
                    .apply(listOf(localProviderRecord, localFiltersRecord, localProfileSourceRecord, localWatchRecord))

            assertEquals(0, result.applied)
            assertEquals(4, result.skipped)
            assertTrue(result.providerChangedIds.isEmpty())
            assertTrue(result.userDataChangedProviderIds.isEmpty())
            coVerify(exactly = 0) { anyConstructed<ProviderRepository>().applyRemoteProvider(any(), any()) }
            coVerify(exactly = 0) { anyConstructed<ProviderRepository>().applyRemoteCategoryFilters(any(), any(), any()) }
        }

    @Test
    fun `SyncApplier skips incoming remote delete for a LOCAL provider`() =
        runBlocking {
            val localDeleteRecord =
                SyncRecord(
                    SyncKey(SyncKind.SHARED, localProvider.providerKey, SyncKind.PROVIDER),
                    hlc = 20L,
                    payload = "",
                    deleted = true,
                )

            val result =
                SyncApplier(context, thisDeviceId = { "this-device" }, playingSessionId = { null })
                    .apply(listOf(localDeleteRecord))

            assertEquals(0, result.applied)
            assertEquals(1, result.skipped)
            assertTrue(result.providerChangedIds.isEmpty())
            coVerify(exactly = 0) { anyConstructed<ProviderRepository>().deleteProvider(any(), any()) }
        }
}
