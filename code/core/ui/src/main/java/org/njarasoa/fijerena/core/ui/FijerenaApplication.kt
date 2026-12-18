package org.njarasoa.fijerena.core.ui

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.StrictMode
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.svg.SvgDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.AccountManager
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.FavoriteCategoryRowCleanup
import org.njarasoa.fijerena.core.network.profile.ProfileRepository
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.ProvidersDbGuard
import org.njarasoa.fijerena.core.network.sync.BackgroundPing
import org.njarasoa.fijerena.core.network.sync.pruneSyncTombstones
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.network.xmltv.EpgFileManager
import org.njarasoa.fijerena.core.network.xmltv.EpgForegroundRefresh
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
import org.njarasoa.fijerena.core.network.xtream.ProviderSyncManager
import org.njarasoa.fijerena.core.network.xtream.ProviderSyncRunner
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.config.AdaptiveLoadControl
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.diagnostics.ConnectionLog
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import org.njarasoa.fijerena.core.player.diagnostics.SafeMode
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.network.NetworkModule
import org.njarasoa.fijerena.core.player.network.NetworkMonitor
import org.njarasoa.fijerena.core.player.service.PlaybackServiceLocale
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.image.ImageCache
import org.njarasoa.fijerena.core.ui.image.MaxImageSizeInterceptor
import org.njarasoa.fijerena.core.ui.newepisodes.NewEpisodesStore
import org.njarasoa.fijerena.core.ui.sync.NowPlayingPublisher
import org.njarasoa.fijerena.core.ui.sync.RemoteStopFallback
import org.njarasoa.fijerena.core.ui.sync.SyncManager
import org.njarasoa.fijerena.core.ui.utils.LocaleManager

class FijerenaApplication :
    Application(),
    SingletonImageLoader.Factory {
    // The application context in the app's chosen language too, not only the activities: text
    // looked up through it (ViewModels, services) otherwise stays in the phone's language.
    override fun attachBaseContext(base: Context) {
        launchBase = base
        super.attachBaseContext(LocaleManager.wrap(base))
    }

    private var launchBase: Context? = null

    @Volatile
    private var languageResources: Pair<String, Resources>? = null

    // The application's Resources in the app language in use, not only the one at launch: otherwise,
    // after a change in Settings, the application context's text, dates and numbers stay in the
    // launch language. One Resources per language, made from the launch context as at launch.
    override fun getResources(): Resources {
        val base = launchBase
        val language = LocaleManager.currentLanguage
        if (base == null || language == null) return super.getResources()
        languageResources?.let { (lang, res) -> if (lang == language) return res }
        val res = LocaleManager.localized(base, language).resources
        languageResources = language to res
        return res
    }

    override fun onCreate() {
        super.onCreate()
        // First, so anything that goes wrong from here on — startup included — is recorded.
        // Settings → Diagnostics (Admin) shows it.
        CrashLog.install(this)
        ConnectionLog.install(this)
        // Locks PIN-protected profiles again after a while in the background.
        org.njarasoa.fijerena.core.ui.components.PinSession
            .install(this)
        // Before anything can start the playback service, which builds its error messages in the
        // app's language only through this.
        PlaybackServiceLocale.wrap = LocaleManager::wrap
        // Reads the device's video decoders off the main thread: the Jellyfin device profile offers only the
        // codecs and Dolby Vision profiles this device decodes. Until it is done, every codec is offered.
        Thread({
            org.njarasoa.fijerena.core.player.device.DeviceDetector
                .detect(this)
        }, "device-detect").start()
        // Lets the player move a refused stream to another of its source's logins (shared logins).
        org.njarasoa.fijerena.core.network.xtream.XtreamLoginPicker
            .install(this)
        // Lets Media3 open smb:// video and sidecar subtitle URIs without coupling core:player to core:network.
        org.njarasoa.fijerena.core.network.smb.SmbDataSourceFactory
            .install(this)
        // Next, before anything that could be what keeps crashing: counts this launch and decides
        // whether it starts in safe mode — see SafeMode.
        SafeMode.init(this)
        // Before anything opens providers.db: one written by a newer build can't be opened at all —
        // see ProvidersDbGuard.
        ProvidersDbGuard.check(this)
        // Debug only: log main-thread disk/DB access with a stack trace, to find UI-thread jank and ANRs.
        // Network work on the main thread stops the app, as Android's default policy does in release:
        // this policy replaces the default one, so it must keep that rule.
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy
                    .Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectCustomSlowCalls()
                    .detectNetwork()
                    .penaltyLog()
                    .penaltyDeathOnNetwork()
                    .build(),
            )
        }
        // Initialize network module for robust DNS resolution
        NetworkModule.init(this)
        // The network type, before the first live channel address: Auto picks its format by it.
        NetworkMonitor.init(this)
        // A Nerd's custom User-Agent (This Device), before the first call: background work and
        // the first screen may call at once.
        AppSettings(this).applyUserAgent()
        // DNS over HTTPS (This Device), before the first call for the same reason.
        AppSettings(this).applyDns()
        // A remote Stop no player screen took (playback with nothing on screen to obey it).
        RemoteStopFallback.start(this)
        // Safe mode (the last launches kept crashing): none of the startup work below, any of which
        // may be the cause. The safe-mode screen's Continue restarts the process to run it.
        // Nor with a providers.db from a newer build, which every one of those steps would open.
        if (!SafeMode.isActive && !ProvidersDbGuard.isBlocked) startBackgroundWork()
    }

    @OptIn(UnstableApi::class)
    private fun startBackgroundWork() {
        EpgFileManager.getInstance(this).initialize()
        // While the app is open, a guide that runs out soon is refreshed: the periodic work can
        // wait for an idle device. The first check comes 30 s after the app opens, and defers while
        // playback is active so bulk ingestion does not spike CPU or native RAM mid-stream.
        EpgForegroundRefresh.install(this, isPlaybackActive = ::isPlaybackActive)
        ProviderSyncManager.getInstance(this).initialize()
        // Live sync between devices, while the app is in use — a no-op until this device is linked.
        SyncManager.getInstance(this).start()
        // The catalogue and guide jobs end with one push-only call (the background sync ping plan).
        BackgroundPing.handler = { SyncManager.getInstance(this).pingOnce() }
        // What this device plays, for the group's devices lists — sends nothing until turned on.
        NowPlayingPublisher.getInstance(this).start()
        // One-time moves of each provider's category filters and the install-wide dev-mode flag to
        // every profile, and the install-wide search history to the default profile — see
        // ProviderRepository.migrateCategoryFiltersToProfiles().
        // AppScopes, not a bare CoroutineScope(Dispatchers.IO): an uncaught exception there would
        // reach the thread's uncaught-exception handler and crash the process on cold boot.
        val startupScope = AppScopes.create("FijerenaApplication.startup", Dispatchers.IO)
        // In order, each step guarded on its own: none needs an earlier one, and a failing step
        // (say pruneSyncTombstones) must not skip the rest, credential warm-up included. See
        // the next level rock solid resilience plan → R-24.
        startupScope.launch {
            startupStep("migrateCategoryFiltersToProfiles") {
                ProviderRepository(this@FijerenaApplication).migrateCategoryFiltersToProfiles()
            }
            startupStep("migrateLegacyProfileSettings") {
                ProfileRepository(this@FijerenaApplication).migrateLegacyProfileSettings()
            }
            // After the step above, which keeps an Admin: one Jellyfin login per source, from
            // the per-profile ones older builds kept — see ProviderRepository.moveJellyfinLoginsToSources().
            startupStep("moveJellyfinLoginsToSources") {
                ProviderRepository(this@FijerenaApplication).moveJellyfinLoginsToSources()
            }
            // Live sync keeps deletions for 90 days — see SyncKind.TOMBSTONE_RETENTION_MS.
            startupStep("pruneSyncTombstones") { pruneSyncTombstones(this@FijerenaApplication) }
            // Build the encrypted credential store off the main thread, before the nav host's
            // session-restore effect asks for it from the main dispatcher.
            startupStep("warmUpCredentials") { AccountManager(this@FijerenaApplication).warmUp() }
            // Drop the EPG sources the app used to create for itself — see
            // EpgIndexer.purgeXtreamApiSources().
            startupStep("purgeXtreamApiSources") {
                EpgIndexer.getInstance(this@FijerenaApplication).purgeXtreamApiSources()
            }
            // Drop the guide rows of guide sources no longer configured, such as the copies one
            // guide source per URL merged — see EpgIndexer.purgeOrphanedSources().
            startupStep("purgeOrphanedGuideSources") {
                EpgIndexer.getInstance(this@FijerenaApplication).purgeOrphanedSources()
            }
            // Once per install: drop the bogus stream favourites the Favourite categories list
            // used to save — see FavoriteCategoryRowCleanup.
            startupStep("FavoriteCategoryRowCleanup") {
                FavoriteCategoryRowCleanup.runOnce(
                    AppSettings(this@FijerenaApplication),
                    XtreamDatabase.getInstance(this@FijerenaApplication).favoriteStateDao(),
                ) { AppContainer.getInstance(this@FijerenaApplication).reloadAfterRemoteChange(it) }
            }
        }
        // The Wanted list and the gone favourites, worked out at start and again after each
        // catalogue sync (the wanted titles plan → Matching). Its own
        // coroutine: it runs as long as the process.
        startupScope.launch {
            ProviderSyncRunner.catalogueUpdates.collect { WantedTitles.getInstance(this@FijerenaApplication).refresh() }
        }
        // The New Episodes state, worked out at start and after each change of what it reads
        // (the new episode alerts plan). Its own coroutine: it runs as long as the process.
        startupScope.launch {
            NewEpisodesStore.getInstance(this@FijerenaApplication).followChanges()
        }
        // Its own coroutine, so nothing above can skip it: finishes a provider deletion the app was
        // killed in the middle of. See the next level rock solid resilience plan → R-03.
        startupScope.launch {
            ProviderRepository(this@FijerenaApplication).sweepOrphanedCatalogData(onlyIfPending = true)
        }
        // Its own coroutine: the game reminders' alarms set again (a restore or a lost alarm), then
        // the new games of the teams whose games are all reminded, read from the network when their
        // cached schedule is old. See the sports teams plan → Reminders.
        startupScope.launch {
            startupStep("GameReminders.onAppStart") {
                org.njarasoa.fijerena.core.network.sports.GameReminders
                    .getInstance(this@FijerenaApplication)
                    .onAppStart()
            }
        }
        // A film or an episode uses neither the guide nor the sports pages: their lookups (tens of MB
        // for a large source) go when one starts, and build again when a screen needs them. A 1.4 GB
        // low-end stick froze with them kept for hours.
        startupScope.launch {
            StreamingPlaybackService.nowPlaying
                .map { playing -> playing?.takeUnless { it.isLive }?.sessionId }
                .distinctUntilChanged()
                .filterNotNull()
                .collect {
                    Log.i("FijerenaApplication", "Film started: dropping the guide and sports lookups")
                    AppContainer.getInstance(this@FijerenaApplication).dropGuideAndSportsCaches()
                }
        }
        // Its own coroutine, so it is done before the first film starts: the player service checks
        // FFmpeg on the main thread, and the first check loads the native library from disk. See
        // the next level rock solid resilience plan → R-28.
        startupScope.launch {
            startupStep("StreamingPlaybackService.warmUp") { StreamingPlaybackService.warmUp() }
        }
    }

    /** One startup step: a failure is logged and recorded in [CrashLog], and the next step still runs. */
    private suspend fun startupStep(
        name: String,
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FijerenaApplication", "Startup step $name failed", e)
            CrashLog.record("FijerenaApplication.startup $name", e)
        }
    }

    // A day of browsing a large catalogue grows the poster memory cache and the providers'
    // detail/search caches (see XtreamMediaProvider), and nothing else shrinks them. RUNNING_LOW is
    // the first level that means real system pressure (MODERATE only means "not foreground"), and
    // every higher level implies it.
    //
    // The OkHttp connection pool is shared with the player's streaming DataSource, so it is evicted
    // only once the app has left the foreground (UI_HIDDEN+) and nothing plays (background/PiP audio
    // uses it).
    //
    // TRIM_MEMORY_RUNNING_LOW is deprecated from API 34 (not delivered to apps that target it). The
    // TV boxes mostly run older versions, where it is the only mid-session pressure signal; on newer
    // versions the caches are cleared later, at UI_HIDDEN.
    private val trimScope by lazy { AppScopes.create("FijerenaApplication.trim", Dispatchers.IO) }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            Log.i("FijerenaApplication", "onTrimMemory(level=$level): clearing image, provider, guide and sports caches")
            SingletonImageLoader.get(this).memoryCache?.clear()
            AppContainer.getInstance(this).trimMemory()
            AdaptiveLoadControl.onLowMemory()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && !isPlaybackActive()) {
            Log.i("FijerenaApplication", "onTrimMemory(level=$level): evicting idle connection pool")
            // Off the main thread: closing a pooled TLS socket writes to the network, and Android
            // kills a non-debuggable app for network work on the main thread (the debug build's
            // StrictMode policy only logs disk access, so it hid this).
            trimScope.launch { NetworkModule.evictConnectionPool() }
        }
    }

    @OptIn(UnstableApi::class)
    private fun isPlaybackActive(): Boolean {
        val state = StreamingPlaybackService.getInstance()?.playbackState?.value
        return state is PlaybackState.Playing || state is PlaybackState.Buffering
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val lowRam = ImageCache.isLowRamDevice(this)
        val memoryLimitBytes = ImageCache.maxMemoryBytes(Runtime.getRuntime().maxMemory(), lowRam)
        return ImageLoader
            .Builder(context)
            .components {
                // Reuse the shared OkHttpClient for image loading to prevent memory leaks and OOM
                add(OkHttpNetworkFetcherFactory(NetworkModule.okHttpClient))
                // TMDB logos are sometimes SVG (Silo's top English one).
                add(SvgDecoder.Factory())
                // TV: nothing decoded past 1080p — a 4K TV box laid images out at 3840 px.
                if (packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) add(MaxImageSizeInterceptor())
            }.coroutineContext(Dispatchers.IO)
            // Opaque poster art needs no alpha channel; RGB_565 halves bitmap RAM while transparent
            // PNG logos and SVGs still decode as ARGB_8888 automatically.
            .allowRgb565(true)
            // Posters rarely change and a large catalogue has thousands, so a large disk cache saves
            // refetching them on scroll back or a reopened detail screen. The memory cache stays
            // tightly capped even with largeHeap enabled; onTrimMemory() sweeps it under pressure.
            .memoryCache { MemoryCache.Builder().maxSizeBytes(memoryLimitBytes).build() }
            // The disk cache's limit follows the storage's size (ImageCache.maxBytes): a fixed 512 MB
            // took a large part of a small TV's free space. Coil builds it at its first use.
            .diskCache {
                DiskCache
                    .Builder()
                    .directory(cacheDir.resolve(ImageCache.DIRECTORY))
                    .maxSizeBytes(ImageCache.maxBytes(cacheDir))
                    .cleanupCoroutineContext(Dispatchers.IO)
                    .build()
            }.build()
    }
}
