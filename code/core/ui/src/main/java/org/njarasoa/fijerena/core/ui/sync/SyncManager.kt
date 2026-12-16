package org.njarasoa.fijerena.core.ui.sync

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.room.InvalidationTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.sync.DeviceBuild
import org.njarasoa.fijerena.core.network.sync.DeviceReport
import org.njarasoa.fijerena.core.network.sync.DeviceReportBuilder
import org.njarasoa.fijerena.core.network.sync.MoveBlock
import org.njarasoa.fijerena.core.network.sync.MoveState
import org.njarasoa.fijerena.core.network.sync.OldServerState
import org.njarasoa.fijerena.core.network.sync.ServerClock
import org.njarasoa.fijerena.core.network.sync.SyncAccountStore
import org.njarasoa.fijerena.core.network.sync.SyncApi
import org.njarasoa.fijerena.core.network.sync.SyncApiException
import org.njarasoa.fijerena.core.network.sync.SyncEngine
import org.njarasoa.fijerena.core.network.sync.SyncProgress
import org.njarasoa.fijerena.core.network.sync.SyncServerMove
import org.njarasoa.fijerena.core.network.sync.SyncWire
import org.njarasoa.fijerena.core.network.wanted.WantedTitles
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import org.njarasoa.fijerena.core.player.diagnostics.Redact
import org.njarasoa.fijerena.core.player.model.NowPlayingSnapshot
import org.njarasoa.fijerena.core.player.network.NetworkAccess
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.di.AppContainer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs live sync while the app is in use — see the live sync plan → Flow.
 *
 * - **Foreground**: a WebSocket to the server; its `{"head": n}` messages trigger a pull. A text
 *   `ping` every 30 s keeps reverse proxies from dropping the idle connection (the server answers
 *   without waking up).
 * - **Local changes**: any write to either `sync_version` table schedules a push a few seconds
 *   later, so a burst (a batch of favourites) goes in one request. Watch progress saved while
 *   something plays (every 10 s) is pushed at most once a minute instead, and promptly once
 *   playback pauses or stops.
 * - **Start and stop**: a full pass when the app comes to the foreground (catch-up) and when it
 *   leaves it (flush what is pending). No background pull: a closed app catches up when opened.
 * - **Background ping** ([pingOnce]): the one exception, and push-only. A catalogue or guide job that
 *   wakes the app ends with one call that sends what is pending (the build, the last use) and pulls
 *   nothing, at most every 3 hours (the background sync ping plan).
 * - Failures retry with backoff while in the foreground. A refused token (revoked) stops retrying.
 */
class SyncManager internal constructor(
    private val app: Application,
    // Parameters, internal, only so SyncManagerSocketTest can run the socket lifecycle on a test
    // dispatcher against a fake socket factory ([SyncApi.openSocket]); the app uses the defaults.
    private val scope: CoroutineScope = AppScopes.create("SyncManager", Dispatchers.IO),
    private val store: SyncAccountStore = SyncAccountStore(app),
    private val engine: SyncEngine = SyncEngine(app, store = store),
    private val api: SyncApi = SyncApi(),
    private val nowPlaying: StateFlow<NowPlayingSnapshot?> = playerNowPlaying(),
    private val pendingPush: suspend () -> PendingPush = { pendingPushIn(app) },
    private val mover: SyncServerMove = SyncServerMove(app, api, store),
    private val awaitNetwork: suspend () -> Unit = { NetworkAccess.awaitOpen(app) },
    /** Records that a person used this device (device id, wall-clock time); a parameter only for tests. */
    private val recordActivity: (String, Long) -> Unit = { deviceId, at -> AppSettings(app).reportDeviceActivity(deviceId, at) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** What a push would send: nothing, only watch progress, or anything else (perhaps with progress). */
    internal enum class PendingPush { NONE, WATCH_ONLY, OTHER }

    private val startedActivities = AtomicInteger(0)

    /** What the sync settings screen shows. */
    data class Status(
        val linked: Boolean = false,
        val serverUrl: String? = null,
        val syncing: Boolean = false,
        val lastSyncAt: Long = 0,
        val lastError: String? = null,
        /** How far the pass is, once it has run for [PROGRESS_AFTER_MS]; null otherwise (the sync progress plan). */
        val progress: SyncProgress? = null,
        /** The socket to the server is open: other devices' changes arrive at once. */
        val connected: Boolean = false,
        /** While the socket is down in the foreground: when it tries again (wall clock); null otherwise. */
        val reconnectAt: Long? = null,
        /** The group moved to this address, and this device is not in the move record; null otherwise. */
        val movedAway: String? = null,
        /** True after the server confirmed this device was removed from the group and sync turned off. */
        val removedFromGroup: Boolean = false,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _move = MutableStateFlow<MoveState>(MoveState.Idle)

    /** How far a move started on this device is (the sync server move plan → App interface). */
    val move: StateFlow<MoveState> = _move.asStateFlow()

    private val _oldServer = MutableStateFlow<String?>(null)

    /** The old address while the new server holds the old-server record; null otherwise. */
    val oldServer: StateFlow<String?> = _oldServer.asStateFlow()

    private var moveJob: Job? = null

    private fun refreshStatus(syncing: Boolean = false) {
        val link = store.link
        _oldServer.value = store.previousServer?.serverUrl
        _status.update {
            it.copy(
                linked = link != null,
                serverUrl = link?.serverUrl,
                syncing = syncing,
                lastSyncAt = store.lastSyncAt,
                lastError = store.lastError?.let(Redact::text),
                movedAway = store.movedAway,
                removedFromGroup = it.removedFromGroup && link == null,
                connected = if (link != null) it.connected else false,
                reconnectAt = if (link != null) it.reconnectAt else null,
                progress = if (syncing) it.progress else null,
            )
        }
    }

    // The running pass's start and its latest progress: shown only once the pass has run for
    // PROGRESS_AFTER_MS, so a quick pass never flashes a bar.
    @Volatile private var passStartedAt = 0L

    @Volatile private var latestProgress: SyncProgress? = null

    private fun onProgress(progress: SyncProgress) {
        latestProgress = progress
        if (System.currentTimeMillis() - passStartedAt >= PROGRESS_AFTER_MS) publishProgress()
    }

    private fun publishProgress() {
        val progress = latestProgress ?: return
        _status.update { if (it.syncing) it.copy(progress = progress) else it }
    }

    @Volatile private var foreground = false

    @Volatile private var socket: WebSocket? = null
    private var socketJob: Job? = null

    /** A pass waiting for its delay; replaced by each new request. Never the pass that is running. */
    private var scheduled: Job? = null
    private val passRunning = AtomicBoolean(false)

    /** Something asked for a pass while one was running: run another when it ends. */
    @Volatile private var passAgain = false

    /** The deleted child profile this device was asked to leave ([SyncEngine.Listener.onActiveProfileDeleted]). */
    @Volatile private var askedForDeletedChild: String? = null
    private var retryDelayMs = INITIAL_RETRY_MS

    private val listener =
        object : SyncEngine.Listener {
            override fun onUserDataChanged(providerIds: Set<Long>) {
                scope.launch { AppContainer.getInstance(app).reloadAfterRemoteChange(providerIds) }
                // A favourite received from another device may be one whose item is gone here.
                scope.launch { WantedTitles.getInstance(app).refresh() }
            }

            override fun onProgress(progress: SyncProgress) = this@SyncManager.onProgress(progress)

            override fun onWantedChanged() {
                scope.launch { WantedTitles.getInstance(app).refresh() }
            }

            override fun onProvidersChanged(providerIds: Set<Long>) {
                // A password, URL, login or filter changed on another device: the next screen to ask gets a
                // repository built with it (the next level rock solid resilience plan → R-06 step 2).
                scope.launch { AppContainer.getInstance(app).onProvidersChanged(providerIds) }
            }

            override fun onProviderDeleted() {
                // A source of the profile in use deleted on another device: send the screens home,
                // as a profile switch does (once nothing plays).
                scope.launch { AppContainer.getInstance(app).providerDeletedExternally() }
            }

            override fun onActiveProfileDeleted() {
                scope.launch {
                    // Another device deleted the profile this one is using: move to another, then
                    // sync again so the deletion can land.
                    val settings = AppSettings(app)
                    val active = settings.activeProfileId
                    val others =
                        SettingsDatabase
                            .getInstance(app)
                            .profileDao()
                            .getAll()
                            .filter { it.id != active }
                    val leavingChild = settings.isChildProfile(active)
                    // A child goes only to another child, so the child lock stays on.
                    val other = if (leavingChild) others.firstOrNull { settings.isChildProfile(it.id) } else others.firstOrNull()
                    when {
                        other != null -> {
                            Log.i(TAG, "Active profile deleted on another device; switching to ${other.id}")
                            AppContainer.getInstance(app).switchProfileExternally(other.id)
                            requestSync(0)
                        }

                        // No other child: the device stays on this one and asks who is watching,
                        // where the child lock applies. The deletion lands after the next switch.
                        // Asked once, not at each sync that brings the deletion again.
                        leavingChild && others.isNotEmpty() && askedForDeletedChild != active -> {
                            Log.i(TAG, "Active child profile deleted on another device; asking who is watching")
                            askedForDeletedChild = active
                            AppContainer.getInstance(app).askWhoIsWatching()
                        }
                    }
                }
            }
        }

    fun start() {
        // The store is encrypted prefs: read it off the main thread.
        scope.launch {
            refreshStatus()
            reportBuild()
            // A move that stopped part way (the app was closed or crashed) continues on its own.
            mover.unfinished?.let { startMove(it.serverUrl, null) }
        }
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    if (startedActivities.incrementAndGet() == 1) onForeground()
                }

                override fun onActivityStopped(activity: Activity) {
                    if (startedActivities.decrementAndGet() == 0) onBackground()
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
        scope.launch {
            val observer =
                object : InvalidationTracker.Observer(arrayOf("sync_version")) {
                    override fun onInvalidated(tables: Set<String>) = onLocalChange()
                }
            SettingsDatabase.getInstance(app).invalidationTracker.addObserver(observer)
            XtreamDatabase.getInstance(app).invalidationTracker.addObserver(observer)
        }
        watchPlayback()
    }

    /** This device's app build for its group, when linked and only on a change (the device builds plan). */
    private fun reportBuild() {
        val deviceId = store.link?.deviceId?.takeIf { it.isNotEmpty() } ?: return
        try {
            AppSettings(app).reportDeviceBuild(deviceId, DeviceBuild.current(app))
        } catch (e: Exception) {
            // cancellation-ok: plain code with no suspension point
            Log.w(TAG, "Couldn't report this device's build", e)
        }
    }

    @Volatile private var lastActivityAt = 0L

    /**
     * That a person uses this device now, for its group (the background sync ping plan): when the app
     * comes to the foreground, leaves it, and while something plays. Never from a job that only woke
     * the process. The write queues a record; the foreground pass sends it.
     */
    private fun reportActivity() {
        val deviceId = store.link?.deviceId?.takeIf { it.isNotEmpty() } ?: return
        val now = clock()
        lastActivityAt = now
        try {
            recordActivity(deviceId, now)
        } catch (e: Exception) {
            // cancellation-ok: plain code with no suspension point
            Log.w(TAG, "Couldn't record this device's activity", e)
        }
    }

    /** [reportActivity] while something plays: at most once every [ACTIVITY_PLAYING_INTERVAL_MS]. */
    private fun reportActivityWhilePlaying() {
        if (clock() - lastActivityAt >= ACTIVITY_PLAYING_INTERVAL_MS) reportActivity()
    }

    /**
     * This device's report for its group, when linked (the device diagnostics sync plan): the
     * summary of its logs, or an empty report while Share Logs with My Sync Group is off, so that
     * its old entries do not stay on the other devices. Recorded only when it changed or after
     * 24 h ([AppSettings.reportDeviceReport]); the push goes with the next pass. Synchronized: the
     * first start and the first return to the foreground come at the same time.
     */
    @Synchronized
    private fun reportLogs() {
        val deviceId = store.link?.deviceId?.takeIf { it.isNotEmpty() }
        if (deviceId != null) {
            try {
                val settings = AppSettings(app)
                val now = System.currentTimeMillis()
                val report =
                    if (settings.shareLogsWithGroup) {
                        DeviceReportBuilder.build(app, now, settings.diagnosticsClearedAt)
                    } else {
                        DeviceReport(sentAt = now)
                    }
                settings.reportDeviceReport(deviceId, report)
            } catch (e: Exception) {
                // cancellation-ok: plain code with no suspension point
                Log.w(TAG, "Couldn't report this device's logs", e)
            }
        }
    }

    /** Share Logs with My Sync Group changed: the report (or the empty one) goes now. */
    fun reportLogsNow() {
        scope.launch { reportLogs() }
    }

    /**
     * Playback paused, stopped or ended: progress held back while it played goes now. The last
     * position save can land before or after this; either way it is pushed within the debounce.
     */
    internal fun watchPlayback() {
        scope.launch {
            var wasPlaying = false
            nowPlaying
                .map { it.isPlaying() }
                .distinctUntilChanged()
                .collect { playing ->
                    if (!playing) {
                        // The use ends here: its last time is now, not the last 5-minute write, so the
                        // contact that follows is not shown as a later "Last seen".
                        if (wasPlaying && foreground) reportActivity()
                        onLocalChange()
                    }
                    wasPlaying = playing
                }
        }
    }

    /**
     * One push-only call for the catalogue and EPG jobs (the background sync ping plan): what is
     * pending goes to the server, or a device list is asked for when nothing is, so the server
     * sees this device either way. It pulls and applies nothing. Nothing happens while the app is in
     * the foreground (its own pass does this), when this device is not linked, within
     * [PING_EVERY_MS] of the last ping, or when the engine holds back (a move, no first pass yet).
     * It stops after [PING_TIMEOUT_MS], and never throws: the job that calls it goes on. True when
     * the server was reached.
     */
    suspend fun pingOnce(): Boolean {
        if (foreground || !engine.isLinked) return false
        val last = store.lastPingAt
        val now = clock()
        // A clock set back counts as an old ping, so the ping is not blocked until the clock catches up.
        if (last in 1..now && now - last < PING_EVERY_MS) return false
        val link = store.link ?: return false
        return try {
            val reached =
                withTimeoutOrNull(PING_TIMEOUT_MS) {
                    when (engine.pushPendingOnly()) {
                        null -> {
                            false
                        }

                        0 -> {
                            api.devices(link.serverUrl, link.deviceToken)
                            true
                        }

                        else -> {
                            true
                        }
                    }
                } == true
            if (reached) {
                store.lastPingAt = now
                Log.i(TAG, "Background ping reached the server")
            }
            reached
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is SyncApiException && e.revoked) {
                handleRevoked(link.deviceToken)
            } else if (e is SyncApiException && e.status == 401) {
                store.lastError = e.message?.let(Redact::text)
            }
            Log.w(TAG, "Background ping failed: ${e.message}")
            false
        }
    }

    /** Linked or unlinked just now (settings, or the debug receiver): reconnect accordingly. */
    fun onLinkChanged() {
        scope.launch {
            refreshStatus()
            reportBuild()
            reportLogs()
        }
        closeSocket()
        if (foreground && engine.isLinked) {
            openSocket()
            requestSync(0)
        }
    }

    /**
     * Step 0: why Move to Another Server is disabled; null when it is not. Throws
     * [SyncApiException] when the server does not answer.
     */
    suspend fun moveBlock(): MoveBlock? = mover.moveBlock()

    /**
     * Step 1: asks [url] whether it can take the group. Throws [SyncApiException], with the status
     * [SyncApiException.INCOMPATIBLE] when it is not a compatible server, has no `move` feature or
     * is the server in use. [SyncWire.Info.setupSecretRequired] tells the dialog to ask for the
     * setup secret.
     */
    suspend fun checkMoveTarget(url: String): SyncWire.Info = mover.checkTarget(url)

    /**
     * Moves the group to [url] (steps 1 to 8), and [move] shows how far it is. When a move started
     * here stopped, this continues it, with its own address. No sync pass runs until the switch;
     * then the socket connects to the new server and a pass runs. Does nothing while a move runs.
     */
    fun startMove(
        url: String,
        setupSecret: String?,
    ) {
        synchronized(this) {
            if (moveJob?.isActive == true) return
            moveJob =
                scope.launch {
                    closeSocket()
                    try {
                        // A move that Cancel Move stopped shows no more states: Cancel Move shows its own.
                        engine.exclusive { mover.run(url, setupSecret) { if (isActive) _move.value = it } }
                        ServerClock.forget()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // A call that ends after Cancel Move stopped the move: Cancel Move continues.
                        ensureActive()
                        Log.w(TAG, "Move to another server stopped: ${e.message}")
                        CrashLog.note("live sync move stopped", "${e.javaClass.simpleName}: ${e.message}")
                        val canCancel = mover.unfinished?.cancellable ?: true
                        _move.value = MoveState.Failed(Redact.text(e.message ?: e.javaClass.simpleName), canCancel)
                    }
                    onLinkChanged()
                }
        }
    }

    /**
     * Cancel Move (SM-Q8 (b)): stops the move started here, running or stopped, and drops it
     * ([SyncServerMove.cancel]). Allowed only while [move] says `canCancel`: before step 5 writes the
     * move record, so no other device knows the move; otherwise this does nothing. [move] shows
     * [MoveState.Stage.CANCELLING], then [MoveState.Idle], and sync goes on with the old server. A
     * call that is in progress stops when it ends (at most the HTTP call timeout).
     */
    fun cancelMove() {
        synchronized(this) {
            val state = _move.value
            val allowed = (state is MoveState.Running && state.canCancel) || (state is MoveState.Failed && state.canCancel)
            if (!allowed) return
            // Stopped at once, so that the move shows no more states after this one.
            val running = moveJob?.also { it.cancel() }
            _move.value = MoveState.Running(MoveState.Stage.CANCELLING)
            moveJob =
                scope.launch {
                    running?.join()
                    try {
                        engine.exclusive { mover.cancel() }
                        _move.value = MoveState.Idle
                    } catch (e: IllegalStateException) {
                        // The move reached step 5 before it stopped: it must finish. Move continues it.
                        Log.w(TAG, "Cancel move refused: ${e.message}")
                        _move.value = MoveState.Failed(Redact.text(e.message.orEmpty()), canCancel = false)
                    }
                    onLinkChanged()
                }
        }
    }

    /** Asks the old server how far the move is: for an open Live Sync screen only. */
    suspend fun oldServerState(): OldServerState = mover.oldServerState()

    /** Purge Old Server: deletes the group from the old server, then the old-server record. */
    suspend fun purgeOldServer() {
        try {
            mover.purgeOldServer()
        } finally {
            refreshStatus()
        }
    }

    /** Forget Old Server: deletes the old-server record and purges nothing. */
    suspend fun forgetOldServer() {
        try {
            mover.forgetOldServer()
        } finally {
            refreshStatus()
        }
    }

    /**
     * A sync pass as soon as possible — or after [delayMs], merging with any request still waiting.
     * A pass already running is never cancelled (its own writes count as local changes); it runs
     * once more when it ends instead.
     */
    fun requestSync(delayMs: Long = 0) {
        if (!engine.isLinked) return
        synchronized(this) {
            scheduled?.cancel()
            scheduled =
                scope.launch {
                    delay(delayMs)
                    // Its own job, so that cancelling the next schedule can't reach it.
                    scope.launch { runPasses() }
                }
        }
    }

    /** Full Resync: a pass now that pulls everything from the server again ([SyncEngine.startOver]). */
    fun resyncAll() {
        if (!engine.isLinked) return
        scope.launch {
            engine.startOver()
            requestSync(0)
        }
    }

    /**
     * One pass now, waited for — a last push before unlinking. Best effort: a failure is only
     * logged, since nothing must stop the device leaving.
     */
    suspend fun flush() {
        try {
            engine.syncNow(listener)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Last sync pass failed: ${e.message}")
        }
    }

    /**
     * The request flag is read again after the running flag is cleared: a request that comes
     * between the last pass and the clear, and finds a pass still running, is not lost.
     */
    private suspend fun runPasses() {
        passAgain = true
        while (passAgain && passRunning.compareAndSet(false, true)) {
            try {
                passAgain = false
                runSync()
            } finally {
                passRunning.set(false)
            }
        }
    }

    private suspend fun runSync() {
        passStartedAt = System.currentTimeMillis()
        latestProgress = null
        refreshStatus(syncing = true)
        val showProgress =
            scope.launch {
                delay(PROGRESS_AFTER_MS)
                publishProgress()
            }
        val token = store.link?.deviceToken
        try {
            readServerClock()
            val outcome = engine.syncNow(listener) ?: return
            retryDelayMs = INITIAL_RETRY_MS
            if (outcome.serverSwitched) {
                // The group moved and this device followed: connect to the new server.
                Log.i(TAG, "Followed the sync group to ${store.link?.serverUrl}")
                ServerClock.forget()
                onLinkChanged()
            }
            if (outcome.pulled + outcome.pushed >
                0
            ) {
                Log.i(TAG, "Synced: pulled ${outcome.pulled}, pushed ${outcome.pushed}, waiting ${outcome.deferred}")
            }
        } catch (e: SyncApiException) {
            Log.w(TAG, "Sync failed: ${e.message}")
            if (e.revoked && token != null) {
                handleRevoked(token)
            } else {
                CrashLog.note("live sync failed", "HTTP ${e.status}: ${e.message}")
                if (e.status == 401) closeSocket() else retryLater()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not only logged: shown on the settings screen and retried, or sync silently stops
            // until the app next comes to the foreground. See
            // the rock solid stability resilience plan → F-23.
            Log.e(TAG, "Sync pass crashed", e)
            CrashLog.record("live sync failed", e)
            // Masked before it is stored: a raw message can hold a URL with a login and a password.
            store.lastError = Redact.text("${e.javaClass.simpleName}: ${e.message}")
            retryLater()
        } finally {
            showProgress.cancel()
            refreshStatus()
        }
    }

    /** Before the pull, so that a play request in this pass is judged on the server's clock. */
    private suspend fun readServerClock() {
        if (ServerClock.isKnown) return
        val link = store.link ?: return
        try {
            val askedAt = ServerClock.elapsed()
            val devices = api.devices(link.serverUrl, link.deviceToken)
            ServerClock.update(devices, link.deviceId, askedAt, ServerClock.elapsed())
        } catch (e: SyncApiException) {
            if (e.revoked) throw e
            // The pass goes on, and the next one asks again.
            Log.w(TAG, "Server clock not read: ${e.message}")
        }
    }

    private fun retryLater() {
        if (foreground) {
            val wait = retryDelayMs
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
            requestSync(wait)
        }
    }

    internal fun onForeground() {
        foreground = true
        ServerClock.forget()
        if (engine.isLinked) {
            // Each return to the foreground: a crash killed the process, so it goes out now. No
            // background send (the device diagnostics sync plan).
            scope.launch { reportLogs() }
            scope.launch { reportActivity() }
            // Just after the device wakes, Android still blocks the app's network for about a
            // second: the socket and the pass wait for it to open (10 s at most), or they fail
            // with "Unable to resolve host" and record an error.
            scope.launch {
                awaitNetwork()
                if (foreground) {
                    openSocket()
                    requestSync(0)
                }
            }
        }
    }

    internal fun onBackground() {
        foreground = false
        closeSocket()
        // The last use goes out with the flush, while the process is still alive.
        scope.launch {
            reportActivity()
            requestSync(0)
        }
    }

    /**
     * Watch progress written during playback is held for up to a minute: a push for each 10 s save
     * makes every other linked device pull and reload its Recent rows. Anything else goes after the
     * usual debounce. See the next level rock solid resilience plan → R-18.
     */
    internal fun onLocalChange() {
        if (!foreground || !engine.isLinked) return
        scope.launch {
            val pending = pendingPush()
            if (nowPlaying.value.isPlaying()) reportActivityWhilePlaying()
            if (pending == PendingPush.WATCH_ONLY && nowPlaying.value.isPlaying()) {
                requestSyncUnlessScheduled(WATCH_PUSH_INTERVAL_MS)
            } else if (pending != PendingPush.NONE) {
                requestSync(PUSH_DEBOUNCE_MS)
            }
        }
    }

    /**
     * A pass after [delayMs] unless one is already waiting, which carries this change too.
     * [requestSync] would put a waiting pass back each time, so saves every 10 s would never push.
     */
    private fun requestSyncUnlessScheduled(delayMs: Long) {
        synchronized(this) {
            if (scheduled?.isActive != true) requestSync(delayMs)
        }
    }

    private fun NowPlayingSnapshot?.isPlaying(): Boolean = this?.paused == false

    /**
     * Socket lifecycle runs on several threads (main for foreground/background, OkHttp's for its
     * callbacks, IO for the reconnect delay): every read-modify-write of [socket], [socketJob] and
     * [socketRetryDelayMs] holds this lock, so two sockets can never be open at once.
     */
    private val socketLock = Any()

    /** True while [leaveSyncGroup] is self-revoking and unlinking this device. */
    private val leaving = AtomicBoolean(false)

    /** Runs [block] while intentionally leaving, so revocation checks ignore self-revoke responses. */
    internal suspend fun <T> whileLeaving(block: suspend () -> T): T {
        leaving.set(true)
        try {
            return block()
        } finally {
            leaving.set(false)
        }
    }

    /** Clears the one-time removed-from-group notice flag once shown. */
    fun acknowledgeRemoved() {
        _status.update { it.copy(removedFromGroup = false) }
    }

    /**
     * The server confirmed [refusedToken] was revoked: unlink, clear live-sync state, and raise the
     * one-time notice flag. Ignores self-revocations during leave or a server move and stale passes.
     */
    private fun handleRevoked(refusedToken: String) {
        val link = store.link
        if (!leaving.get() && store.moveFollow == null && link != null && link.deviceToken == refusedToken) {
            store.unlink()
            clearSyncSessionState()
            Log.w(TAG, "This device was removed from the sync group; turning live sync off")
            CrashLog.note("live sync removed", "This device was removed from the sync group; live sync turned off")
            onLinkChanged()
            refreshStatus()
            _status.update { it.copy(removedFromGroup = true) }
        }
    }

    /**
     * Reconnect delay, apart from [retryDelayMs]: when the HTTP API works but the WebSocket does not
     * (a reverse proxy that does not upgrade), each pass succeeds and resets the shared delay, so the
     * socket would retry every 5 s forever. Doubles per failed attempt; resets only once a socket
     * opens. See the rock solid stability resilience plan → F-12.
     */
    private var socketRetryDelayMs = INITIAL_RETRY_MS

    // Guarded by socketLock: whether the socket is open, the reconnect waiting, and the pull that
    // runs every POLL_WHILE_DISCONNECTED_MS while the socket is down (the sync progress plan, SP-D6).
    private var socketOpen = false
    private var reconnectJob: Job? = null
    private var pollJob: Job? = null

    private fun setConnection(
        connected: Boolean,
        reconnectAt: Long?,
    ) = _status.update { it.copy(connected = connected, reconnectAt = reconnectAt) }

    /**
     * While the socket is down in the foreground, a pass every [POLL_WHILE_DISCONNECTED_MS], so other
     * devices' changes arrive before the reconnect (up to 5 minutes later). Stops once the socket
     * opens or the app leaves.
     */
    private fun pollWhileDisconnected() {
        synchronized(socketLock) {
            if (pollJob?.isActive == true) return
            pollJob =
                scope.launch {
                    while (true) {
                        delay(POLL_WHILE_DISCONNECTED_MS)
                        if (synchronized(socketLock) { !foreground || socketOpen }) break
                        requestSync(0)
                    }
                }
        }
    }

    /** Reconnect now (the Live Sync page's button), not after the waiting delay; a pass too. */
    fun reconnectNow() {
        if (!foreground || !engine.isLinked) return
        synchronized(socketLock) {
            reconnectJob?.cancel()
            reconnectJob = null
            socketRetryDelayMs = INITIAL_RETRY_MS
        }
        setConnection(connected = false, reconnectAt = null)
        openSocket()
        requestSync(0)
    }

    private fun openSocket() {
        val link = store.link ?: return
        synchronized(socketLock) {
            // Read in the lock: onBackground clears it before closeSocket takes the lock, so a
            // late reconnect cannot leave a socket open in the background.
            if (foreground && socket == null) {
                socket = api.openSocket(link.serverUrl, link.deviceToken, socketListener)
            }
        }
    }

    private val socketListener =
        object : WebSocketListener() {
            override fun onOpen(
                webSocket: WebSocket,
                response: Response,
            ) {
                synchronized(socketLock) {
                    if (socket === webSocket) {
                        socketRetryDelayMs = INITIAL_RETRY_MS
                        socketOpen = true
                        pollJob?.cancel()
                        pollJob = null
                        setConnection(connected = true, reconnectAt = null)
                        socketJob?.cancel()
                        // A text ping, not only OkHttp's protocol pings: the server answers it
                        // without waking up and keeps its time as this device's "last seen".
                        socketJob =
                            scope.launch {
                                while (isActive) {
                                    delay(PING_INTERVAL_MS)
                                    webSocket.send("ping")
                                }
                            }
                    }
                }
            }

            override fun onMessage(
                webSocket: WebSocket,
                text: String,
            ) {
                if (text == "pong") return
                // The server sends its head as soon as a socket opens, so this is also what
                // catches up on anything announced while disconnected.
                val head = SyncWire.parseHead(text) ?: return
                if (head > store.cursor) requestSync(0)
            }

            override fun onClosed(
                webSocket: WebSocket,
                code: Int,
                reason: String,
            ) = onSocketGone(webSocket, code)

            override fun onFailure(
                webSocket: WebSocket,
                t: Throwable,
                response: Response?,
            ) {
                Log.w(TAG, "Sync socket failed: ${t.message}")
                onSocketGone(webSocket, response?.code ?: 0)
            }
        }

    private fun onSocketGone(
        webSocket: WebSocket,
        code: Int,
    ) {
        val wait =
            synchronized(socketLock) {
                if (socket !== webSocket) return
                socket = null
                socketOpen = false
                socketJob?.cancel()
                socketJob = null
                socketRetryDelayMs.also { socketRetryDelayMs = (it * 2).coerceAtMost(MAX_RETRY_MS) }
            }
        // Revoked (4001) or refused (401): don't hammer the server. On a foreground 4001, run one
        // normal sync pass so HTTP 401 {revoked: true} is the single revocation signal.
        if (!foreground || code == REVOKED || code == 401) {
            setConnection(connected = false, reconnectAt = null)
            if (foreground && code == REVOKED && !leaving.get()) requestSync(0)
            return
        }
        setConnection(connected = false, reconnectAt = System.currentTimeMillis() + wait)
        synchronized(socketLock) {
            reconnectJob =
                scope.launch {
                    delay(wait)
                    if (foreground) openSocket()
                }
        }
        pollWhileDisconnected()
    }

    private fun closeSocket() {
        synchronized(socketLock) {
            socketJob?.cancel()
            socketJob = null
            socket?.close(1000, "background")
            socket = null
            socketOpen = false
            reconnectJob?.cancel()
            reconnectJob = null
            pollJob?.cancel()
            pollJob = null
            socketRetryDelayMs = INITIAL_RETRY_MS
        }
        setConnection(connected = false, reconnectAt = null)
    }

    companion object {
        private const val TAG = "SyncManager"
        private const val PUSH_DEBOUNCE_MS = 3_000L
        private const val PROGRESS_AFTER_MS = 1_000L

        /** How often a pass runs while the socket is down in the foreground (SP-D6). */
        internal const val POLL_WHILE_DISCONNECTED_MS = 60_000L
        private const val WATCH_PUSH_INTERVAL_MS = 60_000L

        /** A use of the device recorded while something plays: at most this often. */
        private const val ACTIVITY_PLAYING_INTERVAL_MS = 5 * 60_000L

        /** The background ping goes at most this often, however many jobs run. */
        internal const val PING_EVERY_MS = 3 * 60 * 60_000L
        internal const val PING_TIMEOUT_MS = 10_000L
        private const val PING_INTERVAL_MS = 30_000L
        private const val INITIAL_RETRY_MS = 5_000L
        private const val MAX_RETRY_MS = 5 * 60_000L
        private const val REVOKED = 4001

        @Volatile private var instance: SyncManager? = null

        private suspend fun pendingPushIn(app: Application): PendingPush {
            val versions = XtreamDatabase.getInstance(app).syncVersionDao()
            val beyondWatch = SettingsDatabase.getInstance(app).settingsSyncDao().hasPending() || versions.hasPendingBeyondWatch()
            return when {
                beyondWatch -> PendingPush.OTHER
                versions.hasPending() -> PendingPush.WATCH_ONLY
                else -> PendingPush.NONE
            }
        }

        fun getInstance(app: Application): SyncManager =
            instance ?: synchronized(this) {
                instance ?: SyncManager(app).also { instance = it }
            }
    }
}

/** What this device plays, from the player service (a Media3 class: hence the opt-in). */
@androidx.annotation.OptIn(UnstableApi::class)
private fun playerNowPlaying(): StateFlow<NowPlayingSnapshot?> = StreamingPlaybackService.nowPlaying
