package org.njarasoa.fijerena.core.network.sync

import android.content.Context
import androidx.room.withTransaction
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.ServerTrackChoices
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinItemIds
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinLocalIds
import org.njarasoa.fijerena.core.network.provider.CategoryFiltersSerializer
import org.njarasoa.fijerena.core.network.provider.CategoryFiltersStore
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.provider.SettingsVersionEntity
import org.njarasoa.fijerena.core.network.provider.isDeviceOnlyKey
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteKind
import org.njarasoa.fijerena.core.network.xtream.db.FollowedSportEntity
import org.njarasoa.fijerena.core.network.xtream.db.SyncVersionEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.manager.AutoXmltvSources

/**
 * Turns this device's pending versions into [SyncRecord]s to send, reading the current row, value
 * or tombstone of each key; and, on linking, queues everything that already exists. See the live
 * sync plan → Flow.
 */
class LocalRecords(
    private val context: Context,
) {
    private val settingsDb = SettingsDatabase.getInstance(context)
    private val xtreamDb = XtreamDatabase.getInstance(context)
    private val sync = settingsDb.settingsSyncDao()
    private val providers = ProviderRepository(context)

    /**
     * A record ready to send, with what to mark sent once the server has it. [userData]: its
     * version lives in `xtream_v2.db`, not `providers.db` — see [markAllSent].
     */
    data class Outgoing(
        val record: SyncRecord,
        val userData: Boolean = false,
        val markSent: suspend () -> Unit,
    )

    /**
     * Marks [sent] as sent, one transaction per database instead of one commit per record: a
     * first link queues every watch row, favourite and Wanted title, and a commit each was slow on
     * a TV's flash storage.
     */
    suspend fun markAllSent(sent: List<Outgoing>) {
        val (userData, settings) = sent.partition { it.userData }
        if (settings.isNotEmpty()) settingsDb.withTransaction { settings.forEach { it.markSent() } }
        if (userData.isNotEmpty()) xtreamDb.withTransaction { userData.forEach { it.markSent() } }
    }

    /**
     * The next batch of pending changes, oldest first, `providers.db` before `xtream_v2.db` so a
     * provider reaches the server before its favourites. Versions with nothing left to send (the
     * item vanished without a tombstone, it is a favourite or watch row of a Jellyfin provider, or
     * it is a per-profile Jellyfin login an older build queued) are cleared here.
     */

    /** How many records wait to be pushed, in both databases. */
    suspend fun pendingCount(): Int = sync.countPending() + xtreamDb.syncVersionDao().countPending()

    suspend fun pending(limit: Int): List<Outgoing> {
        val out = mutableListOf<Outgoing>()
        for (version in sync.getPending(limit)) {
            val record = settingsRecord(version)
            if (record == null) {
                sync.deleteVersion(version.kind, version.profileId, version.itemKey)
            } else {
                out += Outgoing(record) { sync.markSent(version.kind, version.profileId, version.itemKey, version.hlc) }
            }
        }
        if (out.size >= limit) return out
        val versions = xtreamDb.syncVersionDao()
        // One lookup per provider for the batch, not one per record.
        val providersById = HashMap<Long, ProviderEntity?>()
        for (version in versions.getPending(limit - out.size)) {
            val provider =
                if (version.kind == SyncKind.WANTED || version.kind == SyncKind.FOLLOWED_SPORT) {
                    null
                } else {
                    providersById.getOrPut(version.providerId) { sync.providerById(version.providerId) }
                }
            val record = userDataRecord(version, provider)
            if (record == null) {
                versions.deleteVersion(version.providerId, version.profileId, version.kind, version.itemId, version.contentType)
            } else {
                out +=
                    Outgoing(record, userData = true) {
                        versions.markSent(
                            version.providerId,
                            version.profileId,
                            version.kind,
                            version.itemId,
                            version.contentType,
                            version.hlc,
                        )
                    }
            }
        }
        return out
    }

    /**
     * Linking: queue every item that exists locally, each at its own last-change time (so that,
     * against another device's copy, the newer really wins), unless it already has a version —
     * received in the pull that precedes this, or changed since Phase 4.
     */
    suspend fun seedEverything() {
        with(xtreamDb.syncVersionDao()) {
            seedWatch()
            seedFavorites()
            seedWanted()
            seedFollowedSports()
            seedTombstones()
        }
        sync.seedProviders()
        sync.seedProfiles()
        sync.seedEpgSources()
        sync.seedTombstones()
        val now = System.currentTimeMillis()
        val filters = CategoryFiltersStore(context)
        val profiles = settingsDb.profileDao().getAll().map { it.id }
        val allProviders = settingsDb.providerDao().getAllProvidersList()
        val syncedProviders = allProviders.filterNot { MediaProviderFactory.isDeviceOnly(it.type) }
        val deviceOnlyKeys = allProviders.filter { MediaProviderFactory.isDeviceOnly(it.type) }.mapTo(HashSet()) { it.providerKey }
        for (provider in syncedProviders) {
            for (profile in profiles) {
                if (filters.has(provider.id, profile)) sync.seed(SyncKind.CATEGORY_FILTERS, profile, provider.providerKey, now)
            }
        }
        // Each Jellyfin track choice, at the time it was made (see ServerTrackChoices).
        val versions = xtreamDb.syncVersionDao()
        for (provider in allProviders.filter { it.type == "JELLYFIN" }) {
            for (profile in profiles) {
                val prefs = context.getSharedPreferences(ServerTrackChoices.prefsName(provider.id, profile), Context.MODE_PRIVATE)
                for ((key, value) in prefs.all) {
                    val (localId, slot) = ServerTrackChoices.versionOf(key) ?: continue
                    val at = ServerTrackChoices.decode(value as? String)?.updatedAt?.takeIf { it > 0 } ?: now
                    versions.seed(provider.id, profile, SyncKind.TRACK_CHOICE, localId, slot, at)
                }
            }
        }
        val settings = AppSettings(context)
        // Each profile's synced sources, one record per source it has on or off (see PROFILE_SOURCE_SETTING_PREFIX).
        val providerKeys = syncedProviders.map { it.providerKey }
        for (profile in profiles) {
            val on = settings.profileSourceKeys(profile) ?: continue
            (on + providerKeys)
                .filterNot { it in deviceOnlyKeys }
                .forEach { sync.seed(SyncKind.SETTING, profile, AppSettings.profileSourceSettingKey(it), now) }
        }
        // Each device name given here or received.
        settings.deviceNames().keys.forEach { sync.seed(SyncKind.SETTING, SyncKind.SHARED, AppSettings.deviceNameSettingKey(it), now) }
        // Each device build reported here or received (the device builds plan).
        settings.deviceBuilds().keys.forEach { sync.seed(SyncKind.SETTING, SyncKind.SHARED, AppSettings.deviceBuildSettingKey(it), now) }
        // Each device's last use reported here or received (the background sync ping plan).
        settings.deviceActivities().keys.forEach {
            sync.seed(
                SyncKind.SETTING,
                SyncKind.SHARED,
                AppSettings.deviceActivitySettingKey(it),
                now,
            )
        }
        // Each device report sent here or received (the device diagnostics sync plan).
        settings.deviceReports().keys.forEach { sync.seed(SyncKind.SETTING, SyncKind.SHARED, AppSettings.deviceReportSettingKey(it), now) }
        for (key in AppSettings.SYNCED_SETTING_KEYS) {
            if (key in AppSettings.PER_PROFILE_SETTING_KEYS) {
                profiles.filter { settings.syncedSetting(key, it) != null }.forEach { sync.seed(SyncKind.SETTING, it, key, now) }
            } else if (settings.syncedSetting(key, SyncKind.SHARED) != null) {
                sync.seed(SyncKind.SETTING, SyncKind.SHARED, key, now)
            }
        }
    }

    private suspend fun settingsRecord(v: SettingsVersionEntity): SyncRecord? =
        when (v.kind) {
            SyncKind.PROVIDER -> {
                val key = SyncKey(SyncKind.SHARED, v.itemKey, SyncKind.PROVIDER)
                val entity = sync.providerByKey(v.itemKey)
                when {
                    entity == null -> {
                        SyncRecord(key, v.hlc, deleted = true)
                    }

                    MediaProviderFactory.isDeviceOnly(entity.type) -> {
                        null
                    }

                    else -> {
                        SyncRecord(
                            key,
                            v.hlc,
                            payload =
                                SyncPayloads.encode(
                                    SyncPayloads.Provider.of(
                                        entity,
                                        providers.getPassword(entity.id),
                                        providers.getExtraPasswords(entity),
                                        providers.getJellyfinSessionToSync(entity),
                                    ),
                                ),
                        )
                    }
                }
            }

            SyncKind.PROFILE -> {
                val key = SyncKey(SyncKind.SHARED, "", SyncKind.PROFILE, v.itemKey)
                val profile = settingsDb.profileDao().getAll().firstOrNull { it.id == v.itemKey }
                if (profile ==
                    null
                ) {
                    SyncRecord(key, v.hlc, deleted = true)
                } else {
                    SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.Profile.of(profile)))
                }
            }

            SyncKind.EPG_SOURCE -> {
                val key = SyncKey(SyncKind.SHARED, "", SyncKind.EPG_SOURCE, v.itemKey)
                val source = sync.sourceByKey(v.itemKey)
                // The media sources that read the guide, the first link first.
                val providerKeys = source?.let { sync.linkedProviderKeys(it.id) }.orEmpty()
                when {
                    // Another key of a guide that exists: the guide goes under its own key. A
                    // deletion here would make older builds delete their copy for that source.
                    source == null && settingsDb.epgSourceDao().getAlias(v.itemKey) != null -> {
                        null
                    }

                    source == null -> {
                        SyncRecord(key, v.hlc, deleted = true)
                    }

                    providerKeys.isEmpty() -> {
                        null
                    }

                    // An automatic Xtream guide source goes with its login, as older builds store it.
                    else -> {
                        val sent = source.copy(url = AutoXmltvSources.syncUrl(providers, source))
                        SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.EpgSource.of(sent, providerKeys)))
                    }
                }
            }

            SyncKind.CATEGORY_FILTERS -> {
                val entity = sync.providerByKey(v.itemKey)
                if (entity == null || MediaProviderFactory.isDeviceOnly(entity.type)) {
                    null
                } else {
                    val filters = CategoryFiltersStore(context).get(entity.id, v.profileId)
                    SyncRecord(
                        SyncKey(v.profileId, v.itemKey, SyncKind.CATEGORY_FILTERS),
                        v.hlc,
                        payload = SyncPayloads.json.encodeToString(CategoryFiltersSerializer, filters),
                    )
                }
            }

            SyncKind.SETTING -> {
                // A source switch of a device-only source never leaves the device. One whose source row
                // is gone is dropped too: it may be a deleted Local source that a late write queued again.
                val unsyncedSource =
                    v.itemKey.startsWith(AppSettings.PROFILE_SOURCE_SETTING_PREFIX) &&
                        sync
                            .providerByKey(v.itemKey.removePrefix(AppSettings.PROFILE_SOURCE_SETTING_PREFIX))
                            .let { it == null || MediaProviderFactory.isDeviceOnly(it.type) }
                val value = if (unsyncedSource) null else AppSettings(context).syncedSetting(v.itemKey, v.profileId)
                value?.let {
                    SyncRecord(
                        SyncKey(v.profileId, "", SyncKind.SETTING, v.itemKey),
                        v.hlc,
                        payload = SyncPayloads.encode(SyncPayloads.Setting(it)),
                    )
                }
            }

            else -> {
                null
            }
        }

    private suspend fun userDataRecord(
        v: SyncVersionEntity,
        provider: ProviderEntity?,
    ): SyncRecord? {
        if (v.kind == SyncKind.WANTED) return wantedRecord(v)
        if (v.kind == SyncKind.FOLLOWED_SPORT) return followedSportRecord(v)
        provider ?: return null
        if (v.kind == SyncKind.TRACK_CHOICE) return trackChoiceRecord(v, provider)
        // Jellyfin keeps favourites and history itself; device-only sources never sync.
        if (provider.type == "JELLYFIN" || MediaProviderFactory.isDeviceOnly(provider.type)) return null
        val key = SyncKey(v.profileId, provider.providerKey, v.kind, v.itemId, v.contentType)
        return when (v.kind) {
            SyncKind.WATCH -> {
                val row = xtreamDb.watchStateDao().getItem(v.providerId, v.profileId, v.itemId, v.contentType) ?: return null
                SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.Watch.of(row)))
            }

            SyncKind.FAVORITE_STREAM, SyncKind.FAVORITE_CATEGORY -> {
                val favoriteKind = if (v.kind == SyncKind.FAVORITE_CATEGORY) FavoriteKind.CATEGORY else FavoriteKind.STREAM
                val row = xtreamDb.favoriteStateDao().get(v.providerId, v.profileId, v.itemId, v.contentType, favoriteKind)
                if (row ==
                    null
                ) {
                    SyncRecord(key, v.hlc, deleted = true)
                } else {
                    SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.Favorite.of(row)))
                }
            }

            SyncKind.WATCH_CLEAR -> {
                SyncRecord(key, v.hlc)
            }

            else -> {
                null
            }
        }
    }

    /**
     * A Jellyfin track choice, read from the profile's preferences, under the item's server id
     * (the version has the local id). Null (the version is dropped) for another source, a choice
     * that is gone, or a local id with no server id.
     */
    private suspend fun trackChoiceRecord(
        v: SyncVersionEntity,
        provider: ProviderEntity,
    ): SyncRecord? {
        if (provider.type != "JELLYFIN") return null
        val prefsKey = ServerTrackChoices.prefsKey(v.itemId, v.contentType) ?: return null
        val kind = ServerTrackChoices.itemKind(v.contentType) ?: return null
        val prefs = context.getSharedPreferences(ServerTrackChoices.prefsName(provider.id, v.profileId), Context.MODE_PRIVATE)
        val choice = ServerTrackChoices.decode(prefs.getString(prefsKey, null)) ?: return null
        val serverId =
            JellyfinItemIds(provider.id, xtreamDb.jellyfinCatalogueDao())
                .serverId(v.itemId, kind)
                ?.takeIf { JellyfinItemIds.isServerId(it) } ?: return null
        val key = SyncKey(v.profileId, provider.providerKey, SyncKind.TRACK_CHOICE, JellyfinLocalIds.normalize(serverId), v.contentType)
        val payload = SyncPayloads.TrackChoice(choice.audio, choice.subtitle, choice.updatedAt)
        return SyncRecord(key, v.hlc, payload = SyncPayloads.encode(payload))
    }

    /** A Wanted title: no provider, so its key's provider slot stays empty. */
    private suspend fun wantedRecord(v: SyncVersionEntity): SyncRecord {
        val key = SyncKey(v.profileId, "", SyncKind.WANTED, v.itemId, v.contentType)
        val row = xtreamDb.wantedTitleDao().get(v.profileId, v.contentType, v.itemId)
        return if (row == null) {
            SyncRecord(key, v.hlc, deleted = true)
        } else {
            SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.Wanted.of(row)))
        }
    }

    /**
     * A followed team or league: no provider, so its key's provider slot stays empty. Null (the
     * version is dropped) when its content type is not `<kind>:<source>`.
     */
    private suspend fun followedSportRecord(v: SyncVersionEntity): SyncRecord? {
        val (kind, source) = FollowedSportEntity.parseSyncContentType(v.contentType) ?: return null
        val key = SyncKey(v.profileId, "", SyncKind.FOLLOWED_SPORT, v.itemId, v.contentType)
        val row = xtreamDb.followedSportDao().get(v.profileId, kind, source, v.itemId)
        return if (row == null) {
            SyncRecord(key, v.hlc, deleted = true)
        } else {
            SyncRecord(key, v.hlc, payload = SyncPayloads.encode(SyncPayloads.FollowedSport.of(row)))
        }
    }
}
