package org.njarasoa.fijerena.core.ui.di

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.MediaRepository
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.sports.SportsChannels
import org.njarasoa.fijerena.core.network.tmdb.TmdbPeople
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesStore

/** Dependency injection container: singleton repositories, so state stays consistent across the app. */
class AppContainer(
    private val context: Context,
) {
    val providerRepository: ProviderRepository by lazy {
        ProviderRepository(context.applicationContext)
    }

    /**
     * Cache for MediaRepository instances per provider ID. Internal for AppContainerProviderChangeTest.
     */
    internal val mediaRepositories = mutableMapOf<Long, MediaRepository>()
    private val mutex = Mutex()

    // Runs the evictions MediaProviderFactory.providerChanged asks for, which can't wait on [mutex].
    private val scope = AppScopes.create("AppContainer", Dispatchers.IO)

    private val _externalSwitches = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * The profile in use was deleted on another device, and live sync moved this device to
     * another (or kept a child profile with no other child in use, [askWhoIsWatching]): the nav
     * hosts drop every screen, playback included, and ask who is watching — TV's profile picker,
     * the phone's profile menu.
     */
    val externalSwitches: SharedFlow<Unit> = _externalSwitches.asSharedFlow()

    private val _sourceDeletions = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Another device deleted a source the profile in use had: the nav hosts rebuild the back stack
     * from home as for [externalSwitches], but only once nothing plays — a stream doesn't need its
     * source's settings, so what is on screen keeps playing.
     */
    val sourceDeletions: SharedFlow<Unit> = _sourceDeletions.asSharedFlow()

    init {
        MediaProviderFactory.providerChangedListener = { providerId -> scope.launch { onProvidersChanged(setOf(providerId)) } }
    }

    /**
     * Provides a MediaRepository instance for the source [providerId]. Every caller names a real
     * source: there is no device or current source to fall back to (multi-source plan, Phase 6).
     */
    suspend fun getMediaRepository(providerId: Long): MediaRepository =
        // Everything below touches disk (Room lookups, SharedPreferences loads, an OkHttp/Ktor client
        // build). Callers reach this from LaunchedEffect on Main; without IO about 500 ms lands on the UI
        // thread at startup (measured with StrictMode on a TV box).
        withContext(Dispatchers.IO) {
            val repo = cachedOrNewRepository(providerId)

            // Auto-restore session if not connected outside the global mutex so slow/failing
            // network calls for one provider don't block other repository operations.
            if (!repo.isConnected()) connectLogged(repo)

            repo
        }

    /**
     * [getMediaRepository] for a caller that reads only what is stored on the device (the merged
     * Recent, favourites and Continue Watching of the profile's other sources, multi-source plan
     * Phase 4): the session is restored in the background, so a source that is slow or offline
     * doesn't hold the lists up.
     */
    suspend fun getStoredDataRepository(providerId: Long): MediaRepository =
        withContext(Dispatchers.IO) {
            val repo = cachedOrNewRepository(providerId)
            if (!repo.isConnected()) scope.launch { connectLogged(repo) }
            repo
        }

    private suspend fun connectLogged(repo: MediaRepository) {
        try {
            repo.connect()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("AppContainer", "Auto-connect failed for provider ${repo.getProviderId()}", e)
        }
    }

    private suspend fun cachedOrNewRepository(providerId: Long): MediaRepository {
        val repo =
            mutex.withLock {
                val activeProfileId = AppSettings(context.applicationContext).activeProfileId
                val cached = mediaRepositories[providerId]
                if (cached != null && cached.getProfileId() == activeProfileId) {
                    cached
                } else {
                    if (cached != null) {
                        mediaRepositories.remove(providerId)
                        closeRepositorySafely(cached, "profile mismatch for provider $providerId")
                    }
                    val settings = providerRepository.getProviderSettings(providerId)
                    val newRepo = MediaRepository(context.applicationContext, providerId, activeProfileId, settings)

                    val entity = providerRepository.getProviderById(providerId)

                    if (entity != null) {
                        // The source's login, the same for every profile.
                        val login = providerRepository.getLogin(entity)
                        val provider =
                            MediaProviderFactory.create(
                                entity.copy(username = login.username),
                                context.applicationContext,
                                login.password,
                            )
                        newRepo.setProvider(provider)
                        // Only cache once we actually have a backing provider — otherwise a
                        // provider-less repo (a source deleted meanwhile) would stay cached.
                        mediaRepositories[providerId] = newRepo
                    }
                    newRepo
                }
            }
        return repo
    }

    private fun closeRepositorySafely(
        repo: MediaRepository,
        reason: String,
    ) {
        try {
            repo.close()
        } catch (e: Exception) {
            // cancellation-ok: non-suspend
            android.util.Log.w("AppContainer", "Error closing MediaRepository during $reason", e)
        }
    }

    private fun clearMediaRepositories(reason: String) {
        mediaRepositories.values.forEach { repo -> closeRepositorySafely(repo, reason) }
        mediaRepositories.clear()
    }

    /**
     * Waits for the writes each cached repository still has in its queue (watch progress,
     * favourites, Recent): Restart App calls it before the process ends.
     */
    suspend fun awaitPendingWrites() {
        val repos = mutex.withLock { mediaRepositories.values.toList() }
        repos.forEach { it.awaitPendingWrites() }
    }

    /**
     * Clears all cached repositories and providers.
     * Call this when switching providers or on logout to ensure fresh state.
     */
    suspend fun clearAllCaches() {
        mutex.withLock {
            clearMediaRepositories("clearAllCaches")
            MediaProviderFactory.clearAllCaches()
        }
    }

    /**
     * Makes [profileId] the profile this device uses. Every cached MediaRepository belongs to the
     * previous profile (see its `profileId`), so all are closed and dropped; the next
     * getMediaRepository() builds one for the new profile. Provider sessions stay: every source has
     * one login for the whole household. Xtream providers whose category filters differ between the
     * two profiles get their hidden-category flags recomputed. The lists reload over the new
     * profile's own sources (multi-source plan, Phase 6). Callers must also drop any screen still
     * holding a repository: the nav hosts rebuild the back stack from home.
     *
     * Runs non-cancellably and writes `activeProfileId` last, after caches are cleared and category
     * filters are updated, so a screen pop or observer reaction cannot abort the switch with stale
     * repositories still cached under the new profile id.
     */
    suspend fun switchProfile(profileId: String) {
        withContext(Dispatchers.IO + NonCancellable) {
            val started = android.os.SystemClock.elapsedRealtime()
            mutex.withLock {
                val locked = android.os.SystemClock.elapsedRealtime()
                val appSettings = AppSettings(context.applicationContext)
                val previousProfileId = appSettings.activeProfileId
                clearMediaRepositories("profile switch")
                WantedTitles.getInstance(context).clear()
                NewEpisodesStore.getInstance(context).clear()
                val cleared = android.os.SystemClock.elapsedRealtime()
                providerRepository.applyCategoryFiltersForSwitch(previousProfileId, profileId)
                appSettings.activeProfileId = profileId
                val done = android.os.SystemClock.elapsedRealtime()
                android.util.Log.i(
                    "ProfileSwitch",
                    "to $profileId: ${done - started} ms (lock wait ${locked - started}, teardown ${cleared - locked}, filters ${done - cleared})",
                )
            }
        }
        // The new profile's Wanted list and gone favourites; in the background, so the switch doesn't wait.
        scope.launch { WantedTitles.getInstance(context).refresh() }
        scope.launch { NewEpisodesStore.getInstance(context).refresh() }
    }

    /** [switchProfile], for a switch the UI didn't ask for: announces it on [externalSwitches]. */
    suspend fun switchProfileExternally(profileId: String) {
        switchProfile(profileId)
        _externalSwitches.emit(Unit)
        // After the screens' own switch: a restart for the new profile's language must not come first.
        org.njarasoa.fijerena.core.ui.utils.LocaleManager
            .refresh(context.applicationContext)
    }

    /**
     * The child profile in use was deleted on another device and no other child is left: the
     * profile does not change, but the nav hosts ask who is watching ([externalSwitches]), where
     * leaving the child asks an Admin's PIN (the child lock).
     */
    suspend fun askWhoIsWatching() {
        _externalSwitches.emit(Unit)
    }

    /**
     * Another device deleted a source the profile in use had: announced on [sourceDeletions] so no
     * screen stays on it. Its cached repository is already dropped ([onProvidersChanged]); the other
     * sources' stay. See the next level rock solid resilience plan → R-06 step 3.
     */
    suspend fun providerDeletedExternally() {
        _sourceDeletions.emit(Unit)
    }

    /**
     * Changes received from another device rewrote favourites or history of [providerIds]: every
     * cached repository of theirs refills its in-memory views and re-publishes its Recent lists.
     * See `SyncApplier.Result.userDataChangedProviderIds`.
     */
    suspend fun reloadAfterRemoteChange(providerIds: Set<Long>) {
        val repos = mutex.withLock { mediaRepositories.filterKeys { it in providerIds }.values.toList() }
        withContext(Dispatchers.IO) { repos.forEach { it.reloadAfterRemoteChange() } }
    }

    /**
     * The settings, URL or login of [providerIds] changed, here or on another device: their cached
     * MediaRepository and the factory's provider go together, under [mutex], so the next
     * getMediaRepository() builds both from the new values. A screen that holds the old repository
     * keeps it until it asks again; playback keeps its stream URL. See the next level rock solid
     * resilience plan → R-06 step 2.
     */
    suspend fun onProvidersChanged(providerIds: Set<Long>) {
        mutex.withLock {
            providerIds.forEach { providerId ->
                val repo = mediaRepositories.remove(providerId)
                try {
                    repo?.close()
                } catch (e: Exception) {
                    // cancellation-ok: non-suspend
                    android.util.Log.w("AppContainer", "Error closing MediaRepository during eviction for provider $providerId", e)
                }
                MediaProviderFactory.clearCache(providerId)
            }
        }
    }

    /**
     * Drops in-memory detail/search caches held by every live provider, without evicting the
     * provider instances or repositories themselves (that would force a re-auth/reconnect).
     * Called on system memory pressure — see [org.njarasoa.fijerena.core.ui.FijerenaApplication.onTrimMemory].
     */
    fun trimMemory() {
        MediaProviderFactory.trimMemory()
        dropGuideAndSportsCaches()
        scope.launch { TmdbPeople.instanceOrNull()?.dropMemory() }
    }

    /**
     * Drops the lookups of the guide and the sports pages: tens of MB each for a large source, and
     * no screen of a film uses them. Each builds again when a screen needs it. Called by
     * [trimMemory] and when a film or an episode starts (see FijerenaApplication).
     */
    fun dropGuideAndSportsCaches() {
        EpgChannelMatcher.clearCache()
        SportsChannels.drop()
        scope.launch {
            mutex.withLock { mediaRepositories.values.forEach { it.dropGuideChannelMaps() } }
            org.njarasoa.fijerena.core.network.BundledSqlite
                .releaseMemory()
        }
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
    }
}
