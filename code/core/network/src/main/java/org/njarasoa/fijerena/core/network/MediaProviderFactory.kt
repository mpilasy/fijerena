@file:Suppress("DEPRECATION")

package org.njarasoa.fijerena.core.network

import android.content.Context
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.network.chapters.ChapterService
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinMediaProvider
import org.njarasoa.fijerena.core.network.local.LocalMediaProvider
import org.njarasoa.fijerena.core.network.local.parseLocalSourceConfig
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.remote.RemoteM3uMediaProvider
import org.njarasoa.fijerena.core.network.smb.SmbClient
import org.njarasoa.fijerena.core.network.smb.SmbMediaProvider
import org.njarasoa.fijerena.core.network.smb.parseSmbSourceConfig
import org.njarasoa.fijerena.core.network.tmdb.TmdbApiService
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Picks the [MediaProvider] implementation for a provider entity's type, and caches instances by
 * id, so every screen reuses one authenticated provider (no session conflicts, Jellyfin above all).
 */
object MediaProviderFactory {
    private val json = Json { ignoreUnknownKeys = true }

    // One instance per provider, so no two auth sessions cancel each other. ConcurrentHashMap:
    // create() runs from workers, IO dispatchers and composables while trimMemory()/clearCache()
    // change it from other threads.
    private val providerCache = ConcurrentHashMap<Long, MediaProvider>()

    // Disconnects of evicted providers run here, off the caller's thread.
    private val disconnectScope = AppScopes.create("MediaProviderFactory.disconnect", kotlinx.coroutines.Dispatchers.IO)

    /**
     * Reuses the cached instance, so no second auth session starts.
     *
     * @param password The decrypted password from ProviderRepository
     */
    fun create(
        entity: ProviderEntity,
        context: Context,
        password: String,
    ): MediaProvider =
        // computeIfAbsent runs one caller's block per id. With get, build and putIfAbsent, two
        // callers could each build a provider with a real session, and one would be discarded.
        providerCache.computeIfAbsent(entity.id) {
            when (entity.type) {
                "XTREAM" -> createXtream(entity, context, password)
                "JELLYFIN" -> createJellyfin(entity, password, context)
                "SMB" -> createSmb(entity, password, context)
                "LOCAL" -> createLocal(entity, context)
                "REMOTE_M3U" -> createRemoteM3u(entity, context)
                else -> createXtream(entity, context, password)
            }
        }

    /**
     * Whether a provider carries live TV channels, so an XMLTV guide can attach to it: Jellyfin and
     * SMB serve on-demand media only, and a local folder has channels only with an M3U playlist.
     *
     * From type and config alone (no credentials, network or instance), so safe for every row of a
     * list. Keep it in line with each provider's `supportedContentTypes` and with [create].
     *
     * Not `capabilities.supportsEpg`, which means a *native* EPG (Xtream's get_short_epg): a
     * REMOTE_M3U provider has none but needs an external XMLTV source.
     */
    fun hasLiveTv(entity: ProviderEntity): Boolean =
        when (entity.type) {
            "XTREAM", "REMOTE_M3U" -> true
            "LOCAL" -> parseLocalSourceConfig(entity.config).m3uPath != null
            "JELLYFIN", "SMB" -> false
            else -> true // unknown types fall back to Xtream in create()
        }

    /**
     * Whether a provider of [type] copies its catalogue into `xtream_v2.db` with a catalogue sync:
     * Xtream, and Jellyfin's films and shows (the Jellyfin merge plan, Phase 1). The sync, Sync Now
     * and the sync status use it. Not a gate of the merged lists: that is [hasLocalCatalogue].
     */
    fun syncsCatalogue(type: String): Boolean = type == "XTREAM" || type == "JELLYFIN"

    /**
     * Whether a provider keeps its film and show catalogue on the device (`LocalCatalogue`), so its
     * titles can go into the merged lists, Search and the TMDB features: Xtream, and Jellyfin's
     * films and shows (the Jellyfin merge plan, Phase 2). From type alone, like [hasLiveTv].
     */
    fun hasLocalCatalogue(entity: ProviderEntity): Boolean = entity.type == "XTREAM" || entity.type == "JELLYFIN"

    /**
     * Whether a provider of [type] is bound to the device that created it and must stay out of
     * Live Sync and portable settings exports: Local sources point to device-specific folders and
     * SAF URI grants that cannot work on another device. The SQL in `SettingsSyncTriggers` and
     * `SettingsSyncDao` repeats the `'LOCAL'` literal: change it there too.
     */
    fun isDeviceOnly(type: String): Boolean = type == "LOCAL"

    /** Returns the currently cached provider for [providerId], or null if none is loaded yet. */
    fun getCached(providerId: Long): MediaProvider? = providerCache[providerId]

    fun clearCache(providerId: Long) {
        val removed = providerCache.remove(providerId)
        EpgChannelMatcher.clearCache()
        if (removed != null) {
            disconnectScope.launch {
                try {
                    removed.disconnect()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Told the id of each provider whose settings or login changed in the app ([providerChanged]).
     * `AppContainer` sets it to drop its cached `MediaRepository` along with the provider, which
     * would otherwise keep the old, disconnected instance and reconnect it with the old login. See the
     * next level rock solid resilience plan → R-06 step 2.
     */
    @Volatile
    var providerChangedListener: ((Long) -> Unit)? = null

    /** A provider's settings or login changed: [clearCache], then tell [providerChangedListener]. */
    fun providerChanged(providerId: Long) {
        clearCache(providerId)
        providerChangedListener?.invoke(providerId)
    }

    fun clearAllCaches() {
        val removed = providerCache.values.toList()
        providerCache.clear()
        EpgChannelMatcher.clearCache()
        if (removed.isNotEmpty()) {
            disconnectScope.launch {
                removed.forEach { provider ->
                    try {
                        provider.disconnect()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    /**
     * Tells every cached provider to drop its in-memory detail/search caches, without evicting
     * the provider instances themselves (that would force a re-auth). Called on system memory
     * pressure — see [org.njarasoa.fijerena.core.ui.FijerenaApplication.onTrimMemory].
     *
     * Also drops EpgChannelMatcher's cached lookup maps (30-60MB for large providers) — it has
     * no other eviction hook, so it would stay pinned for the life of the process.
     */
    fun trimMemory() {
        providerCache.values.forEach { it.trimMemory() }
        EpgChannelMatcher.clearCache()
    }

    private fun createXtream(
        entity: ProviderEntity,
        context: Context,
        password: String,
    ): MediaProvider {
        val accountManager = AccountManager(context.applicationContext, entity.id)
        val providerSettings = parseProviderSettings(entity.providerSettings)

        // Store credentials so XtreamRepository.restoreSession() can find them
        accountManager.storeBasicCredentials(entity.url, entity.username, password)

        val xtreamRepository =
            XtreamRepository(
                accountManager,
                context.applicationContext,
                entity.id,
                providerSettings,
            )
        return XtreamMediaProvider(entity.id, xtreamRepository, TmdbApiService.getInstance(context.applicationContext))
    }

    private fun createJellyfin(
        entity: ProviderEntity,
        password: String,
        context: Context,
    ): MediaProvider {
        val deviceId = jellyfinDeviceId(context, entity.id)

        // Not for id 0, the source form's test login: with a session kept from an earlier test, the
        // test signed in without sending the password, and a wrong one was saved.
        val prefs = if (entity.id > 0) getJellyfinSessionPrefs(context, entity.id) else null
        val savedToken = prefs?.getString("jellyfin_token", null)
        val savedUserId = prefs?.getString("jellyfin_user_id", null)
        // Only for a session that live sync sent: the device id of the device that signed in.
        val savedDeviceId = prefs?.getString("jellyfin_device_id", null)

        val appSettings = AppSettings(context.applicationContext)
        return JellyfinMediaProvider(
            providerId = entity.id,
            serverUrl = entity.url.trimEnd('/'),
            username = entity.username,
            password = password,
            deviceId = deviceId,
            savedToken = savedToken,
            savedUserId = savedUserId,
            savedDeviceId = savedDeviceId,
            // The password as stored now: a screen that keeps this instance after Edit Source saved
            // a new password signs in with the new one.
            latestPassword =
                if (entity.id > 0) {
                    {
                        org.njarasoa.fijerena.core.network.provider
                            .ProviderRepository(context.applicationContext)
                            .getPassword(entity.id)
                    }
                } else {
                    null
                },
            onSessionSaved = { token, userId ->
                prefs
                    ?.edit()
                    ?.putString("jellyfin_token", token)
                    ?.putString("jellyfin_user_id", userId)
                    // This device's own session now.
                    ?.remove("jellyfin_device_id")
                    ?.apply()
            },
            onSessionCleared = {
                prefs
                    ?.edit()
                    ?.remove("jellyfin_token")
                    ?.remove("jellyfin_user_id")
                    ?.remove("jellyfin_device_id")
                    ?.apply()
            },
            database =
                org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
                    .getInstance(context.applicationContext),
            childRules = {
                if (appSettings.isChildProfile(appSettings.activeProfileId)) appSettings.parentalRules() else null
            },
            tmdb = TmdbApiService.getInstance(context.applicationContext),
        )
    }

    /** The device id that this device sends to a Jellyfin server: Android's `ANDROID_ID`. */
    fun jellyfinDeviceId(
        context: Context,
        providerId: Long,
    ): String =
        Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID,
        ) ?: "fijerena-$providerId"

    // Jetpack Security Crypto is deprecated as of its first stable release (1.1.0). Still the
    // credential store; replacing it is tracked in docs/plans/20260828_secret-store-migration-plan.md.
    @Suppress("DEPRECATION")
    private fun getJellyfinSessionPrefs(
        context: Context,
        providerId: Long,
    ): android.content.SharedPreferences? {
        // The source's session: every profile shares its one Jellyfin login.
        val fileName =
            org.njarasoa.fijerena.core.network.provider.ProviderRepository
                .credsFileName(providerId, org.njarasoa.fijerena.core.network.profile.ProfileEntity.DEFAULT_ID)
        val prefs =
            try {
                val masterKey =
                    MasterKey
                        .Builder(context)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()
                EncryptedSharedPreferences.create(
                    context,
                    fileName,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (e: Exception) {
                // cancellation-ok: non-suspend
                CredentialStoreHealth.markLost(context, fileName, e)
                context.deleteSharedPreferences(fileName)
                null
            }
        return prefs
    }

    private fun createSmb(
        entity: ProviderEntity,
        password: String,
        context: Context,
    ): MediaProvider {
        val config = parseSmbSourceConfig(entity.config)
        val chapterService = ChapterService(File(context.applicationContext.cacheDir, "chapters_${entity.id}.json"))

        val smbClient =
            SmbClient(
                host = config.host,
                shareName = config.smbShareName,
                domain = config.domain,
                username = entity.username.ifEmpty { null },
                password = password.ifEmpty { null },
                basePath = config.smbBasePath,
            )
        return SmbMediaProvider(entity.id, smbClient, chapterService = chapterService)
    }

    private fun createLocal(
        entity: ProviderEntity,
        context: Context,
    ): MediaProvider =
        LocalMediaProvider(
            providerId = entity.id,
            context = context.applicationContext,
            config = parseLocalSourceConfig(entity.config),
        )

    private fun createRemoteM3u(
        entity: ProviderEntity,
        context: Context,
    ): MediaProvider =
        RemoteM3uMediaProvider(
            providerId = entity.id,
            m3uUrl = entity.url,
            context = context.applicationContext,
        )

    private fun parseProviderSettings(settingsJson: String): ProviderSettings {
        if (settingsJson.isBlank() || settingsJson == "{}") return ProviderSettings.DEFAULT
        return try {
            json.decodeFromString<ProviderSettings>(settingsJson)
        } catch (_: Exception) {
            // cancellation-ok: non-suspend
            ProviderSettings.DEFAULT
        }
    }
}
