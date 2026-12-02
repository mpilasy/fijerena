package org.njarasoa.fijerena.core.network.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.ServerTrackChoices
import org.njarasoa.fijerena.core.network.fixtures.FakeSharedPreferences
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinLocalIds
import org.njarasoa.fijerena.core.network.profile.ProfileDao
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.provider.SettingsSyncDao
import org.njarasoa.fijerena.core.network.provider.SettingsTombstoneEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSyncTriggers
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A Jellyfin audio and subtitle choice travels between the devices of a sync group
 * ([SyncKind.TRACK_CHOICE]): keyed by the item's server id, so that each device writes it under its
 * own local id; newest wins; it goes with its source; it is never a watch row. Against real
 * in-memory `xtream_v2.db`s, one per device, and one set of preferences per device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncTrackChoiceTest {
    private val sync = mockk<SettingsSyncDao>(relaxed = true)
    private val profiles = mockk<ProfileDao>(relaxed = true)
    private val settingsDb = mockk<SettingsDatabase>(relaxed = true)
    private lateinit var sender: XtreamDatabase
    private lateinit var receiver: XtreamDatabase

    private val senderPrefs = mutableMapOf<String, SharedPreferences>()
    private val receiverPrefs = mutableMapOf<String, SharedPreferences>()
    private var prefsFiles = receiverPrefs
    private val context =
        mockk<Context>(relaxed = true).also { context ->
            every { context.getSharedPreferences(any(), any()) } answers { prefsFiles.getOrPut(firstArg()) { FakeSharedPreferences() } }
        }

    private val senderSource =
        ProviderEntity(id = SENDER_P, name = "Home", url = "http://jf.invalid", username = "", type = "JELLYFIN", providerKey = KEY)
    private val receiverSource = senderSource.copy(id = RECEIVER_P)

    private fun database() =
        Room
            .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) = XtreamSyncTriggers.install(db)
                },
            ).build()

    @Before
    fun setup() {
        sender = database()
        receiver = database()
        every { settingsDb.settingsSyncDao() } returns sync
        every { settingsDb.profileDao() } returns profiles
        mockkObject(SettingsDatabase.Companion, XtreamDatabase.Companion)
        every { SettingsDatabase.getInstance(any()) } returns settingsDb
        every { XtreamDatabase.getInstance(any()) } returns receiver
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { any<RoomDatabase>().withTransaction(any<suspend () -> Any?>()) } coAnswers {
            @Suppress("UNCHECKED_CAST")
            (args[1] as suspend () -> Any?).invoke()
        }
        coEvery { sync.getPending(any()) } returns emptyList()
        coEvery { sync.getTombstone(any(), any()) } returns null
        coEvery { sync.providerById(SENDER_P) } returns senderSource
        coEvery { sync.providerByKey(KEY) } returns receiverSource
        coEvery { profiles.exists(ProfileEntity.DEFAULT_ID) } returns true

        // The sender has the film in its first slot; on the receiver another item holds that slot,
        // so the film took the next one: the two devices' local ids differ.
        catalogue(sender, SENDER_P, filmSlot = FILM_FIRST_SLOT)
        catalogue(receiver, RECEIVER_P, filmSlot = FILM_FIRST_SLOT + 1)
        receiver.streamDao().insertAll(listOf(film(RECEIVER_P, FILM_FIRST_SLOT, OTHER_FILM)))
    }

    @After
    fun tearDown() {
        unmockkAll()
        sender.close()
        receiver.close()
    }

    private fun catalogue(
        db: XtreamDatabase,
        providerId: Long,
        filmSlot: Int,
    ) {
        db.streamDao().insertAll(listOf(film(providerId, filmSlot, FILM)))
        db.seriesDao().insertAll(
            listOf(XtreamSeriesEntity(SHOW_SLOT, providerId, name = "Night Desk", categoryId = "lib", serverItemId = SHOW)),
        )
        db.episodeDao().insertAll(
            listOf(
                XtreamEpisodeEntity(
                    EPISODE_SLOT.toString(),
                    SHOW_SLOT,
                    providerId,
                    season = 1,
                    episodeNum = 1,
                    title = "Pilot",
                    containerExtension = "mkv",
                    serverItemId = EPISODE,
                ),
            ),
        )
    }

    private fun film(
        providerId: Long,
        localId: Int,
        serverId: String,
    ) = XtreamStreamEntity(
        streamId = localId,
        providerId = providerId,
        type = XtreamStreamEntity.TYPE_VOD,
        num = 0,
        name = "Film",
        streamType = "movie",
        categoryId = "lib",
        serverItemId = serverId,
    )

    private fun applier() = SyncApplier(context, thisDeviceId = { "this-device" }, playingSessionId = { null })

    private fun prefs(
        files: Map<String, SharedPreferences>,
        providerId: Long,
    ) = files.getValue(ServerTrackChoices.prefsName(providerId, ProfileEntity.DEFAULT_ID))

    /** The sender picks [audio] and [subtitle] for the film: the preference value and its sync version. */
    private suspend fun senderPicks(
        audio: Int?,
        subtitle: Int?,
        localId: String = FILM_FIRST_SLOT.toString(),
        slot: String = ContentType.MOVIES,
    ) {
        val prefsKey = ServerTrackChoices.prefsKey(localId, slot)!!
        senderPrefs
            .getOrPut(ServerTrackChoices.prefsName(SENDER_P, ProfileEntity.DEFAULT_ID)) { FakeSharedPreferences() }
            .edit(commit = true) { putString(prefsKey, ServerTrackChoices.encode(ServerTrackChoices.Choice(audio, subtitle, PICKED_AT))) }
        sender.syncVersionDao().queue(SENDER_P, ProfileEntity.DEFAULT_ID, SyncKind.TRACK_CHOICE, localId, slot)
    }

    /** This device's pending records, read from [sender] and its preferences. */
    private suspend fun sent(): List<SyncRecord> {
        every { XtreamDatabase.getInstance(any()) } returns sender
        prefsFiles = senderPrefs
        val records = LocalRecords(context).pending(100).map { it.record }
        every { XtreamDatabase.getInstance(any()) } returns receiver
        prefsFiles = receiverPrefs
        return records
    }

    private fun filmRecord(
        hlc: Long,
        audio: Int?,
        subtitle: Int?,
    ) = SyncRecord(
        SyncKey(ProfileEntity.DEFAULT_ID, KEY, SyncKind.TRACK_CHOICE, FILM, ContentType.MOVIES),
        hlc,
        payload = SyncPayloads.encode(SyncPayloads.TrackChoice(audio, subtitle, PICKED_AT)),
    )

    /** No track choice of the source's on the receiver, for any item. */
    private fun receiverHasNoChoice() =
        receiverPrefs[ServerTrackChoices.prefsName(RECEIVER_P, ProfileEntity.DEFAULT_ID)]
            ?.all
            ?.keys
            .orEmpty()
            .none { ServerTrackChoices.isKey(it) }

    private fun receiverChoice(localId: Int = FILM_FIRST_SLOT + 1) =
        ServerTrackChoices.decode(
            receiverPrefs[ServerTrackChoices.prefsName(RECEIVER_P, ProfileEntity.DEFAULT_ID)]
                ?.getString(ServerTrackChoices.itemKey(ContentType.MOVIES, localId.toString()), null),
        )

    @Test
    fun `the payload survives the round trip`() {
        val choice = SyncPayloads.TrackChoice(audioTrackIndex = 1, subtitleTrackIndex = -1, updatedAt = PICKED_AT)

        assertEquals(choice, SyncPayloads.decode<SyncPayloads.TrackChoice>(SyncPayloads.encode(choice)))
        // A choice of one type only keeps the other unset.
        val audioOnly = SyncPayloads.TrackChoice(audioTrackIndex = 2, updatedAt = PICKED_AT)
        assertNull(SyncPayloads.decode<SyncPayloads.TrackChoice>(SyncPayloads.encode(audioOnly)).subtitleTrackIndex)
    }

    @Test
    fun `a pick goes out under the item's server id and lands under the receiver's own local id`() =
        runBlocking {
            senderPicks(audio = 0, subtitle = 1)

            val records = sent()

            assertEquals(1, records.size)
            val record = records.single()
            assertEquals(SyncKey(ProfileEntity.DEFAULT_ID, KEY, SyncKind.TRACK_CHOICE, FILM, ContentType.MOVIES), record.key)
            assertEquals(SyncPayloads.TrackChoice(0, 1, PICKED_AT), SyncPayloads.decode<SyncPayloads.TrackChoice>(record.payload))

            assertEquals(1, applier().apply(records).applied)

            assertEquals(ServerTrackChoices.Choice(0, 1, PICKED_AT), receiverChoice())
            // Not under the sender's local id, which is another film here.
            assertNull(receiverChoice(FILM_FIRST_SLOT))
            val version =
                receiver.syncVersionDao().get(
                    RECEIVER_P,
                    ProfileEntity.DEFAULT_ID,
                    SyncKind.TRACK_CHOICE,
                    (FILM_FIRST_SLOT + 1).toString(),
                    ContentType.MOVIES,
                )
            assertEquals(record.hlc, version!!.hlc)
            assertEquals(false, version.pending)
        }

    @Test
    fun `an episode's choice and its show's fallback travel by their own server ids`() =
        runBlocking {
            senderPicks(audio = 1, subtitle = -1, localId = EPISODE_SLOT.toString(), slot = ContentType.TV_SHOWS)
            senderPicks(
                audio = 1,
                subtitle = -1,
                localId = SHOW_SLOT.toString(),
                slot = ServerTrackChoices.seriesSlot(ContentType.TV_SHOWS),
            )

            val records = sent()

            assertEquals(setOf(EPISODE, SHOW), records.map { it.key.itemId }.toSet())
            applier().apply(records)
            val prefs = prefs(receiverPrefs, RECEIVER_P)
            val choice = ServerTrackChoices.Choice(1, -1, PICKED_AT)
            assertEquals(
                choice,
                ServerTrackChoices.decode(prefs.getString(ServerTrackChoices.itemKey(ContentType.TV_SHOWS, EPISODE_SLOT.toString()), null)),
            )
            assertEquals(
                choice,
                ServerTrackChoices.decode(prefs.getString(ServerTrackChoices.seriesKey(ContentType.TV_SHOWS, SHOW_SLOT.toString()), null)),
            )
        }

    @Test
    fun `the newest choice wins`() =
        runBlocking {
            applier().apply(listOf(filmRecord(hlc = 50, audio = 2, subtitle = 1)))

            assertEquals(0, applier().apply(listOf(filmRecord(hlc = 40, audio = 0, subtitle = 0))).applied)
            assertEquals(ServerTrackChoices.Choice(2, 1, PICKED_AT), receiverChoice())

            assertEquals(1, applier().apply(listOf(filmRecord(hlc = 60, audio = 1, subtitle = -1))).applied)
            assertEquals(ServerTrackChoices.Choice(1, -1, PICKED_AT), receiverChoice())
        }

    @Test
    fun `a newer local pick is not overwritten by an older received one`() =
        runBlocking {
            receiver.syncVersionDao().queue(
                RECEIVER_P,
                ProfileEntity.DEFAULT_ID,
                SyncKind.TRACK_CHOICE,
                (FILM_FIRST_SLOT + 1).toString(),
                ContentType.MOVIES,
            )

            assertEquals(0, applier().apply(listOf(filmRecord(hlc = 1, audio = 0, subtitle = 0))).applied)
            assertNull(receiverChoice())
        }

    @Test
    fun `an item not in the receiver's catalogue yet takes the slot its row will take`() =
        runBlocking {
            val record = filmRecord(hlc = 10, audio = 1, subtitle = 0).let { it.copy(key = it.key.copy(itemId = NEW_FILM)) }

            assertEquals(1, applier().apply(listOf(record)).applied)

            assertEquals(ServerTrackChoices.Choice(1, 0, PICKED_AT), receiverChoice(JellyfinLocalIds.hash(NEW_FILM)))
        }

    @Test
    fun `an item not in the receiver's catalogue skips the slots other items hold`() =
        runBlocking {
            // OTHER_FILM and FILM hold the first two slots of a film with the same first slot.
            val record = filmRecord(hlc = 10, audio = 1, subtitle = 0).let { it.copy(key = it.key.copy(itemId = SAME_SLOT_FILM)) }

            assertEquals(1, applier().apply(listOf(record)).applied)

            assertEquals(ServerTrackChoices.Choice(1, 0, PICKED_AT), receiverChoice(FILM_FIRST_SLOT + 2))
            assertNull(receiverChoice(FILM_FIRST_SLOT))
            assertEquals(null, receiverChoice(FILM_FIRST_SLOT + 1))
        }

    @Test
    fun `a choice goes with its source`() =
        runBlocking {
            // The source was removed here: a record for it is skipped, never written.
            coEvery { sync.providerByKey(KEY) } returns null
            coEvery { sync.getTombstone(SyncKind.PROVIDER, KEY) } returns SettingsTombstoneEntity(SyncKind.PROVIDER, KEY, 5)

            assertEquals(0, applier().apply(listOf(filmRecord(hlc = 10, audio = 1, subtitle = 0))).applied)
            assertTrue(receiverHasNoChoice())

            // The record carries its source's and profile's tags: the server's cascade for a removed
            // source (or profile) deletes it with the others.
            val wire = SyncCodec.encode(filmRecord(hlc = 10, audio = 1, subtitle = 0), AccountKeyCrypto(AccountKeyCrypto.newAccountKey()))
            assertNotNull(wire.providerTag)
            assertNotNull(wire.profileTag)
        }

    @Test
    fun `a choice for a source not here yet waits for it`() =
        runBlocking {
            coEvery { sync.providerByKey(KEY) } returns null

            val result = applier().apply(listOf(filmRecord(hlc = 10, audio = 1, subtitle = 0)))

            assertEquals(1, result.deferred.size)
            assertTrue(receiverHasNoChoice())
        }

    @Test
    fun `nothing of a choice goes into watch_state, on either device`() =
        runBlocking {
            senderPicks(audio = 0, subtitle = 1)
            applier().apply(sent())

            for (db in listOf(sender, receiver)) {
                db.query("SELECT COUNT(*) FROM watch_state", null).use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(0, cursor.getInt(0))
                }
            }
        }

    @Test
    fun `a choice on a source that is not Jellyfin is neither sent nor applied`() =
        runBlocking {
            coEvery { sync.providerById(SENDER_P) } returns senderSource.copy(type = "XTREAM")
            coEvery { sync.providerByKey(KEY) } returns receiverSource.copy(type = "XTREAM")
            senderPicks(audio = 0, subtitle = 1)

            assertEquals(emptyList<SyncRecord>(), sent())
            assertEquals(0, applier().apply(listOf(filmRecord(hlc = 10, audio = 1, subtitle = 0))).applied)
            assertTrue(receiverHasNoChoice())
        }

    private companion object {
        const val SENDER_P = 3L
        const val RECEIVER_P = 9L
        const val KEY = "0b7e3c52-6a4f-4f0e-9d1c-2f5a8e9b1c3d"
        const val FILM = "5e6f7081000000000000000000000005"
        const val OTHER_FILM = "5e6f7081000000000000000000000099"
        const val SAME_SLOT_FILM = "5e6f7081000000000000000000000077"
        const val NEW_FILM = "1a2b3c4d000000000000000000000001"
        const val SHOW = "3c4d5e6f000000000000000000000003"
        const val EPISODE = "4d5e6f70000000000000000000000004"
        const val PICKED_AT = 1_800_000_000_000L
        val FILM_FIRST_SLOT = JellyfinLocalIds.hash(FILM)
        val SHOW_SLOT = JellyfinLocalIds.hash(SHOW)
        val EPISODE_SLOT = JellyfinLocalIds.hash(EPISODE)
    }
}
