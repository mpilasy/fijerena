package org.njarasoa.fijerena.core.player.service

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.player.R
import org.njarasoa.fijerena.core.player.api.LiveStreamFormat
import org.njarasoa.fijerena.core.player.api.XtreamStreamUrl
import org.njarasoa.fijerena.core.player.audio.NightAudioProcessor
import org.njarasoa.fijerena.core.player.audio.NightAudioRenderersFactory
import org.njarasoa.fijerena.core.player.audio.NightAudioSetting
import org.njarasoa.fijerena.core.player.config.AdaptiveLoadControl
import org.njarasoa.fijerena.core.player.config.NetworkType
import org.njarasoa.fijerena.core.player.config.PlayerConfigFactory
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.diagnostics.ConnectionLog
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import org.njarasoa.fijerena.core.player.diagnostics.Redact
import org.njarasoa.fijerena.core.player.display.ContentFrameRate
import org.njarasoa.fijerena.core.player.display.RenderedFrameRate
import org.njarasoa.fijerena.core.player.model.BufferingInfo
import org.njarasoa.fijerena.core.player.model.DecoderInfo
import org.njarasoa.fijerena.core.player.model.EngineStream
import org.njarasoa.fijerena.core.player.model.NowPlayingSnapshot
import org.njarasoa.fijerena.core.player.model.PlaybackState
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.model.PositionSave
import org.njarasoa.fijerena.core.player.model.SlowConnection
import org.njarasoa.fijerena.core.player.model.audioTrackName
import org.njarasoa.fijerena.core.player.model.playingTitles
import org.njarasoa.fijerena.core.player.network.BufferingTracker
import org.njarasoa.fijerena.core.player.network.NetworkModule
import org.njarasoa.fijerena.core.player.network.NetworkMonitor
import org.njarasoa.fijerena.core.player.network.SlowConnectionDetector
import org.njarasoa.fijerena.core.player.network.StallWatchdog
import org.njarasoa.fijerena.core.player.network.ThroughputMeter
import org.njarasoa.fijerena.core.player.network.loadErrorLabel
import org.njarasoa.fijerena.core.player.source.AccountBusy
import org.njarasoa.fijerena.core.player.source.AccountBusyWait
import org.njarasoa.fijerena.core.player.source.AlternateLogin
import org.njarasoa.fijerena.core.player.source.LoginRefusal
import org.njarasoa.fijerena.core.player.source.LoginSwitch
import org.njarasoa.fijerena.core.player.source.ServerDown
import org.njarasoa.fijerena.core.player.source.StreamingMediaSourceFactory
import java.io.IOException
import java.util.UUID

/**
 * Thrown by [StreamingPlaybackService.awaitInstance] when the service was torn down while a caller
 * waited. Not a [kotlinx.coroutines.CancellationException] on purpose: it is a real playback
 * failure that the caller must handle (for example, show an error).
 */
class ServiceDestroyedException(
    message: String,
) : Exception(message)

@androidx.media3.common.util.UnstableApi
class StreamingPlaybackService : MediaSessionService() {
    // internal, not private (also mediaSourceFactory, mainHandler, performSeamlessRecycle and
    // handleStreamEndedOrError): StreamingPlaybackServiceRecoveryTest drives the retry/recycle
    // state machine directly with a fake player.
    internal var mediaSession: MediaSession? = null

    // internal for tests. Held while something plays. Released by pause, stop, teardown, and when
    // playback ends by itself (Ended, a final error), so the CPU does not stay awake with nothing
    // playing.
    internal var wakeLock: PowerManager.WakeLock? = null
    private var playerListener: PlayerListener? = null
    private var analyticsListener: PerformanceAnalyticsListener? = null

    // The one Night Audio processor, in the audio chain of whatever player this service builds.
    internal val nightAudioProcessor = NightAudioProcessor()
    private var nightAudioPrefs: SharedPreferences? = null

    // A field: SharedPreferences holds its listeners weakly. A change from either the player menu or
    // This Device takes effect at once, on the main thread.
    private val nightAudioListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == NightAudioSetting.KEY) setNightAudio(prefs.getBoolean(key, false))
        }
    internal var mediaSourceFactory: StreamingMediaSourceFactory? = null

    // Guards releasePlayerAndSession() against a second run on the same instance: stopAndRelease()
    // calls it, then onDestroy() calls it again. See releasePlayerAndSession()'s KDoc for why a
    // second run is harmful.
    private var isReleased = false

    // Set by pause() (the app's own pause button, and TV's onFocusLost) and cleared when playback
    // is requested again. The live-pause guard in onCreate() uses it to tell these apart from media
    // session pauses (PiP window, notification, Bluetooth), headphone unplug and audio-focus loss.
    private var pausedInApp = false

    private val _playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _currentMetadata = MutableStateFlow(PlayerMetadata())
    val currentMetadata: StateFlow<PlayerMetadata> = _currentMetadata.asStateFlow()

    // A random id per playStream() — see NowPlayingSnapshot.sessionId. Empty until the first one.
    private val playSessionId = MutableStateFlow("")

    private val _droppedFrames = MutableStateFlow(0L)
    val droppedFrames: StateFlow<Long> = _droppedFrames.asStateFlow()

    private val _totalFrames = MutableStateFlow(0L)
    val totalFrames: StateFlow<Long> = _totalFrames.asStateFlow()

    private val _streamRetryCount = MutableStateFlow(0)
    val streamRetryCount: StateFlow<Int> = _streamRetryCount.asStateFlow()

    private val _streamStartTimeMs = MutableStateFlow(0L)
    val streamStartTimeMs: StateFlow<Long> = _streamStartTimeMs.asStateFlow()

    private val _rebufferCount = MutableStateFlow(0)
    val rebufferCount: StateFlow<Int> = _rebufferCount.asStateFlow()

    // P4 (the playback capability errors plan): the slow-connection banner, and the 60 s limit on
    // buffering with no data.
    private val _slowConnection = MutableStateFlow<SlowConnection?>(null)
    val slowConnection: StateFlow<SlowConnection?> = _slowConnection.asStateFlow()
    private val slowConnectionDetector = SlowConnectionDetector()
    private val stallWatchdog = StallWatchdog()
    private val throughputMeter = ThroughputMeter()
    private val bufferingTracker = BufferingTracker()

    // Why the player is recovering (an error, a reconnect), for the wait's Diagnostics entry;
    // null once it plays again. Main thread.
    private var recoveryCause: String? = null

    private val _totalRebufferTimeMs = MutableStateFlow(0L)
    val totalRebufferTimeMs: StateFlow<Long> = _totalRebufferTimeMs.asStateFlow()

    private val _bandwidthEstimate = MutableStateFlow(0L)
    val bandwidthEstimate: StateFlow<Long> = _bandwidthEstimate.asStateFlow()

    private val _qualitySwitchCount = MutableStateFlow(0)
    val qualitySwitchCount: StateFlow<Int> = _qualitySwitchCount.asStateFlow()

    // The frames shown each second, counted on the playback thread by the frame metadata listener.
    private val _measuredFps = MutableStateFlow(0f)
    val measuredFps: StateFlow<Float> = _measuredFps.asStateFlow()
    private val renderedFrameRate = RenderedFrameRate()

    // The content's frame rate, for Stats and the match frame rate plan: the format's rate for VOD
    // when it is set, else the rate the frames show. Null while it is not known.
    private val contentFrameRateTracker = ContentFrameRate()
    val contentFrameRate: StateFlow<Float?> = contentFrameRateTracker.rate

    private val _measuredDroppedFps = MutableStateFlow(0f)
    val measuredDroppedFps: StateFlow<Float> = _measuredDroppedFps.asStateFlow()

    // Percentage of frames dropped over the last ~10 s. The cumulative rate averages a bad burst
    // away against a long clean run.
    private val _recentDropRate = MutableStateFlow(0f)
    val recentDropRate: StateFlow<Float> = _recentDropRate.asStateFlow()

    private val _streamHealthState =
        MutableStateFlow(
            org.njarasoa.fijerena.core.player.network
                .StreamHealthState(),
        )
    val streamHealthState: StateFlow<org.njarasoa.fijerena.core.player.network.StreamHealthState> = _streamHealthState.asStateFlow()

    private var retryCount = 0
    private var autoRetryAttempted = false
    private var lastErrorMessage: String? = null

    // The position to resume at on a VOD retry or reconnect, captured when a fault is first seen,
    // while the player's position is still valid. Live retries reconnect to the live edge and never
    // read this.
    private var pendingResumePositionMs: Long = 0L
    internal var mainHandler = Handler(Looper.getMainLooper())
    private var pendingRetry: Runnable? = null

    // A film paused this long gives its connection back (shown as still Paused there); the next
    // Play reopens it where it was (the Xtream stream release plan, Phase 5).
    private var freedWhilePaused: PlaybackState.Paused? = null

    // A retry that came due while paused: reopening the stream then would play it (and take an
    // Xtream connection) against the pause. The next Play runs it (the Xtream stream release plan,
    // Phase 2).
    private var heldRetry: Runnable? = null
    private val accountBusyWait = AccountBusyWait()
    private val loginRefusal = LoginRefusal()

    private var adaptiveLoadControl: AdaptiveLoadControl? = null
    private var bandwidthMeter: androidx.media3.exoplayer.upstream.DefaultBandwidthMeter? = null

    // The bandwidth meter, behind a note of what data arrives when (stallWatchdog, throughputMeter).
    private var dataTransferListener: androidx.media3.datasource.TransferListener? = null

    // Internal for the tests: the scope that asks another login after a refusal.
    internal var serviceScope: CoroutineScope? = null
    private var healthMonitor: org.njarasoa.fijerena.core.player.network.StreamHealthMonitor? = null
    private var lastHealthCheckPosition: Long = -1L

    // True from a new stream's start until its first frame is drawn. The full-screen surface keeps
    // the last frame through a same-stream wait or reconnect, but must not keep the previous
    // channel's frame under a new one: while this is true it shows black. Only a drawn frame clears
    // it.
    private val _newStreamStarting = MutableStateFlow(true)
    val newStreamStarting: StateFlow<Boolean> = _newStreamStarting.asStateFlow()

    // The encoding of the audio output now, for Stats: PCM or a bitstream. Null before the first track.
    private val _audioOutputEncoding = MutableStateFlow<Int?>(null)
    val audioOutputEncoding: StateFlow<Int?> = _audioOutputEncoding.asStateFlow()

    // The decoders the player opened for this stream, for Stats: name, and hardware or software.
    // The audio one stays null while a bitstream passes through to the receiver undecoded.
    private val _videoDecoder = MutableStateFlow<DecoderInfo?>(null)
    val videoDecoder: StateFlow<DecoderInfo?> = _videoDecoder.asStateFlow()
    private val _audioDecoder = MutableStateFlow<DecoderInfo?>(null)
    val audioDecoder: StateFlow<DecoderInfo?> = _audioDecoder.asStateFlow()

    private val _isRecycling = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isRecyclingFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _isRecycling.asStateFlow()

    private var recycleStartTimeMs: Long = 0L

    // A seek (mostly VOD scrubbing into an unbuffered region) looks like real degradation to the
    // health monitor. This grace window stops health-metric feeding right after a seek, so
    // scrubbing never causes a false recycle. Live streams do not seek.
    private var lastSeekTimeMs: Long = 0L

    private fun isWithinSeekGrace(): Boolean = (SystemClock.elapsedRealtime() - lastSeekTimeMs) < SEEK_HEALTH_GRACE_MS

    fun isRecycling(): Boolean = _isRecycling.value

    // During a recycle, non-Playing states are suppressed to keep it seamless. On a degraded
    // connection the gap can be long, so the suppression only holds this long before a real
    // Buffering state goes through.
    private fun isWithinSeamlessGrace(): Boolean =
        isRecycling() && (SystemClock.elapsedRealtime() - recycleStartTimeMs) < SEAMLESS_RECYCLE_GRACE_MS

    private fun setRecycling(recycling: Boolean) {
        _isRecycling.value = recycling
        if (recycling) {
            recycleStartTimeMs = SystemClock.elapsedRealtime()
        }
    }

    private val recycleHandler =
        Runnable {
            val metadata = _currentMetadata.value
            val player = getPlayer()
            if (player != null) {
                val currentPos = player.currentPosition
                Log.i(TAG, "Executing silent stream recycle at position: $currentPos (isLive=${metadata.isLive})")

                // 1. Evict the connection pool to bypass ISP/CDN shaping. Closing pooled
                // connections can block on socket I/O, so not on the main thread.
                serviceScope?.launch(Dispatchers.IO) {
                    org.njarasoa.fijerena.core.player.network.NetworkModule
                        .evictConnectionPool()
                }

                // 2. Restart the stream without clearing the screen.
                performSeamlessRecycle(metadata, currentPos)

                // 3. Reset the monitor for the new connection.
                healthMonitor?.reset()
            }
        }

    // Named so stop() can remove it: posted just before a stop, it ran after it and left the closed
    // stream in Error, which the auto-retry then reopened (the Xtream stream release plan, Phase
    // 1).
    internal val recoveryExhaustedHandler =
        Runnable {
            val isLive = _currentMetadata.value.isLive
            Log.w(TAG, "Recovery exhausted: giving up after repeated recycle attempts (isLive=$isLive).")
            stop()
            // The screen is still on this stream: it gets its one retry when the network is back.
            autoRetryAttempted = false
            val label =
                if (isLive) {
                    getString(
                        R.string.player_error_stream_type_live,
                    )
                } else {
                    getString(R.string.player_error_stream_type_video)
                }
            _playbackState.value =
                PlaybackState.Error(
                    getString(R.string.player_error_recovery_exhausted_format, label),
                )
        }

    internal fun performSeamlessRecycle(
        metadata: PlayerMetadata,
        currentPos: Long,
        playWhenReady: Boolean = true,
        releaseDecoders: Boolean = false,
    ) {
        val player =
            mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
                ?: run {
                    Log.w(TAG, "performSeamlessRecycle: no-op, mediaSession/player unavailable.")
                    return
                }

        // A hard retry scheduled for the same error must not fire later with a screen-clearing
        // setMediaSource() on top of this seamless swap.
        cancelPendingRetry()

        // A larger buffer requirement during the recycle, for a smooth handover.
        setRecycling(true)

        val mediaSource =
            mediaSourceFactory?.createMediaSource(
                streamUrl = metadata.streamUrl,
                headers = metadata.headers,
                isLive = metadata.isLive,
                onRetry = { _streamRetryCount.update { it + 1 } },
                transferListener = dataTransferListener,
                metadata = metadata,
            ) ?: run {
                Log.w(TAG, "performSeamlessRecycle: no-op, mediaSourceFactory unavailable or createMediaSource() returned null.")
                // setRecycling(true) above already fired. Without a reset here, isRecycling() stays
                // true until a later Playing state and the recycle grace hides every non-Playing
                // state meanwhile.
                setRecycling(false)
                return
            }

        if (releaseDecoders) {
            // The new source keeps the old decoder otherwise, and a decoder that passes a bitstream
            // through would go on doing it. The closed stream's socket closes now (Xtream counts it).
            player.stop()
            NetworkModule.streamCalls.cancelAll()
        }

        // No reset (stop, clear) keeps the current frame on screen while the new source prepares.
        // Live starts at the default position (the live point): the old position on a fresh live
        // MPEG-TS stream, which can't seek, made the player open it, then load it again from the
        // start while the first connection was still closing: two connections at once for about
        // 0.5 s, which a 1-connection account can refuse (the mobile data playback plan → Phase 3).
        if (metadata.isLive) {
            player.setMediaSource(mediaSource, C.TIME_UNSET)
        } else {
            player.setMediaSource(mediaSource, false)
        }
        player.prepare()
        player.playWhenReady = playWhenReady
    }

    // In the app's language, not the device's: the error messages are built here. A language
    // changed while the service is alive applies from its next start.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(PlaybackServiceLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        NetworkMonitor.init(this)
        mediaSourceFactory =
            StreamingMediaSourceFactory(this) { item, reason ->
                // The health check's reconnect: a fresh start at the live point, counted with its
                // other reconnects, so a server that keeps dropping ends in an error.
                mainHandler.post {
                    if (_currentMetadata.value.isLive && isStillPlaying(item)) {
                        healthMonitor?.updateMetrics(droppedFramesPerSecond = _measuredDroppedFps.value, stallReason = reason)
                    }
                }
            }

        healthMonitor =
            org.njarasoa.fijerena.core.player.network.StreamHealthMonitor(
                onStreamRecycleRequired = { reason ->
                    mainHandler.post {
                        val position = getPlayer()?.currentPosition ?: 0L
                        recoveryCause = "Reconnected: $reason"
                        recordStream("Stream reconnect on ${streamHost()}", "Health check: $reason\nAt ${formatPosition(position)}")
                    }
                    mainHandler.post(recycleHandler)
                },
                onRecoveryExhausted = {
                    mainHandler.post(recoveryExhaustedHandler)
                },
            )

        setUpPlayer()
    }

    /**
     * The app's own start (the app's player view model, `PlaybackViewModel` in `core:ui`,
     * sends an intent with no action) after [stopAndRelease]. Android can keep this service alive
     * after [stopSelf] (seen on a streaming stick), so [onCreate] does not run again. Set
     * the player up again here: without it, [onGetSession] returns null and the session rejects
     * every later controller until the app is force-stopped. Media button intents do not set it up.
     */
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (isReleased && intent?.action == null) {
            Log.i(TAG, "onStartCommand: service kept alive after release, setting the player up again.")
            isReleased = false
            setUpPlayer()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Creates the player and session and publishes this instance. [onCreate], or a start after [stopAndRelease]. */
    internal fun setUpPlayer() {
        initializePlayer()
        // Publish the instance only after initializePlayer(), so getInstance() / awaitInstance()
        // callers (PlaybackViewModel.playStream(), TvPlayerScreen's setContentType()) never get a
        // service whose mediaSession or adaptiveLoadControl is still null. Those callers no-op on
        // null without a log, so an early publish gave a black screen stuck in Idle with no trail.
        publishInstance()
        // The wake lock is not acquired here: the service can start long before any stream.
        // PlayerListener acquires it when playback goes active (onWakeLockRequired).
        observeNetworkChanges()
        serviceScope?.let(::publishNowPlaying)
    }

    /** Makes this instance the one [getInstance]/[awaitInstance] return. */
    internal fun publishInstance() {
        synchronized(instanceLock) {
            instance = this
            instanceReady.complete(this)
            _publishCount.update { it + 1 }
        }
    }

    /** Publishes a position (and a track choice) for the player screen to save — see [positionSaves]. */
    private fun savePosition(
        position: Long,
        duration: Long,
        isPaused: Boolean,
        audioIndex: Int? = null,
        subtitleIndex: Int? = null,
    ) {
        _positionSaves.tryEmit(PositionSave(position, duration, isPaused, audioIndex, subtitleIndex))
    }

    /** Feeds [nowPlaying] and [engineStream] from this instance's metadata and state until it is released. */
    private fun publishNowPlaying(scope: CoroutineScope) {
        scope.launch {
            combine(_currentMetadata, _playbackState, playSessionId) { metadata, state, session -> Triple(metadata, state, session) }
                .collect { (metadata, state, session) ->
                    _nowPlaying.update { NowPlayingSnapshot.of(metadata, state, it, session.ifEmpty { null }) }
                    _engineStream.value = EngineStream(metadata.streamUrl, state)
                }
        }
    }

    private fun observeNetworkChanges() {
        val scope = AppScopes.create("StreamingPlaybackService", Dispatchers.Main)
        serviceScope = scope
        scope.launch {
            _playbackState.collect { state ->
                recordWaitIfEnded(state)
                bufferingTracker.onStateChanged(
                    buffering = state is PlaybackState.Buffering,
                    playing = state is PlaybackState.Playing,
                    nowMs = SystemClock.elapsedRealtime(),
                    afterSeek = isWithinSeekGrace(),
                )
            }
        }
        scope.launch {
            healthMonitor?.state?.collect {
                _streamHealthState.value = it
            }
        }
        scope.launch {
            var previousNetworkType = NetworkMonitor.currentNetworkType
            NetworkMonitor.networkType.collect { networkType ->
                adaptiveLoadControl?.updateForNetwork(networkType)

                val connectivityRestored =
                    previousNetworkType == NetworkType.UNKNOWN && networkType != NetworkType.UNKNOWN
                previousNetworkType = networkType

                if (connectivityRestored && wantsRetryOnReconnect()) {
                    autoRetryAttempted = true
                    val metadata = _currentMetadata.value
                    val resumePosition = if (metadata.isLive) 0L else pendingResumePositionMs
                    Log.i(TAG, "Connectivity restored after recovery exhaustion — auto-retrying once (isLive=${metadata.isLive}).")
                    playStream(metadata, resumePosition)
                }
            }
        }
        startHealthMonitorLoop(scope)
        startPositionSaveLoop(scope)
    }

    /** A stream that failed while a screen still showed it: retried once when connectivity returns. */
    internal fun wantsRetryOnReconnect(): Boolean =
        !autoRetryAttempted && _currentMetadata.value.streamUrl.isNotEmpty() && _playbackState.value is PlaybackState.Error

    // Driven by the clock, unlike PlayerListener's save on state change: smooth playback fires no
    // events, so without this loop the resume position goes stale. This saves at least every
    // POSITION_SAVE_INTERVAL_MS.
    private fun startPositionSaveLoop(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                delay(POSITION_SAVE_INTERVAL_MS)
                val player = getPlayer() ?: continue
                if (player.isPlaying && player.playbackState == Player.STATE_READY) {
                    savePosition(player.currentPosition, player.duration, isPaused = false)
                    // Live sync's "now playing": the position as of now, not the last state change.
                    val position = player.currentPosition
                    val duration = player.duration.coerceAtLeast(0L)
                    _nowPlaying.update { snapshot ->
                        if (snapshot == null || snapshot.isLive) {
                            snapshot
                        } else {
                            snapshot.copy(positionMs = position, durationMs = duration, positionAtMs = System.currentTimeMillis())
                        }
                    }
                }
            }
        }
    }

    private fun startHealthMonitorLoop(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                delay(healthMonitor?.config?.evaluationIntervalMs ?: 5000L)
                val player = getPlayer()
                val metadata = _currentMetadata.value
                val now = SystemClock.elapsedRealtime()
                _slowConnection.value = slowConnectionDetector.onTick(now)
                val isBuffering = player?.playbackState == Player.STATE_BUFFERING && player.playWhenReady
                if (stallWatchdog.isStalled(isBuffering, now)) {
                    handleStall()
                    continue
                }
                if (player != null && metadata.streamUrl.isNotEmpty() && metadata.isLive && !isWithinSeekGrace()) {
                    val state = player.playbackState
                    if (state == Player.STATE_READY || state == Player.STATE_BUFFERING) {
                        val position = player.currentPosition
                        // A position that does not move while ExoPlayer says READY and playing is
                        // not caught by the buffered-margin check: bufferedPosition stalls with
                        // currentPosition, so the margin still looks healthy.
                        val isStalled =
                            state == Player.STATE_READY &&
                                player.isPlaying &&
                                lastHealthCheckPosition == position
                        lastHealthCheckPosition = position
                        // Buffering with no data: reconnect long before the watchdog gives up.
                        val quietMs = stallWatchdog.quietMs(now)
                        healthMonitor?.updateMetrics(
                            droppedFramesPerSecond = _measuredDroppedFps.value,
                            stallReason =
                                when {
                                    isStalled -> "the position stopped moving"
                                    isBuffering && quietMs >= StallWatchdog.QUIET_RECONNECT_MS -> "no data for ${quietMs / 1000} s"
                                    else -> null
                                },
                        )
                    }
                }
            }
        }
    }

    private fun initializePlayer(contentType: PlayerConfigFactory.ContentType = PlayerConfigFactory.ContentType.VOD) {
        val ffmpegAvailable = FfmpegLibrary.isAvailable()
        Log.i(TAG, "FFmpeg library available: $ffmpegAvailable")

        val renderersFactory =
            NightAudioRenderersFactory(this, nightAudioProcessor)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        observeNightAudioSetting()

        // Cellular buffers always use the profile's own sizes (1.0×). The multiplier setting is
        // gone (UX overhaul A-W5); a value saved by an older build must not apply.
        val activityManager = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val memoryInfo = android.app.ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val loadControl =
            AdaptiveLoadControl(
                contentType = contentType,
                vodTargetBufferBytes =
                    org.njarasoa.fijerena.core.player.config.NetworkBufferProfile.vodTargetBufferBytes(
                        activityManager.largeMemoryClass,
                        memoryInfo.totalMem,
                    ),
                liveTargetBufferBytes =
                    org.njarasoa.fijerena.core.player.config.NetworkBufferProfile.liveTargetBufferBytes(
                        memoryInfo.totalMem,
                    ),
            )
        adaptiveLoadControl = loadControl

        val bm =
            androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
                .getSingletonInstance(this)
        bandwidthMeter = bm
        dataTransferListener =
            DataArrivalTransferListener(bm) { bytes ->
                val now = SystemClock.elapsedRealtime()
                stallWatchdog.onData(now)
                throughputMeter.onBytes(now, bytes)
                bufferingTracker.onBytes(bytes)
            }

        val playerBuilder =
            androidx.media3.exoplayer.ExoPlayer
                .Builder(this)
                .setRenderersFactory(renderersFactory)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bm)
                .setTrackSelector(PlayerConfigFactory.createTrackSelector(this))
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                    true,
                    // Pause when headphones are unplugged (also a TV box remote's headphone
                    // jack), not play from the speaker. ExoPlayer's ACTION_AUDIO_BECOMING_NOISY
                    // handling is off by default.
                ).setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)

        val player = playerBuilder.build()
        // Called on the playback thread for each frame that is about to show.
        player.setVideoFrameMetadataListener { presentationTimeUs, _, format, _ ->
            contentFrameRateTracker.onFrame(presentationTimeUs, format.frameRate)
            renderedFrameRate.onFrame(SystemClock.elapsedRealtime())?.let { _measuredFps.value = it }
        }

        mediaSession = MediaSession.Builder(this, player).build()

        playerListener =
            PlayerListener(
                context = this,
                onStateChanged = { newState ->
                    val isRecycling = isRecycling()
                    Log.d(TAG, "onStateChanged: newState=$newState, isRecycling=$isRecycling")

                    if (newState is PlaybackState.Playing) {
                        retryCount = 0
                        // StreamHealthMonitor clears the recycle backoff itself once metrics stay
                        // healthy for sustainedDegradationWindowMs, NOT here. A Playing state
                        // follows every recycle, so a reset here would wipe recycleAttempts before
                        // it could escalate (see StreamHealthMonitor.updateMetrics()).
                        if (isRecycling) {
                            Log.i(TAG, "Successfully resumed after recycle. Resetting recycling flag.")
                            setRecycling(false)
                        }
                    }

                    // A paused film re-prepared for Night Audio ends its recycle paused, not playing.
                    if (newState is PlaybackState.Paused && isRecycling) {
                        setRecycling(false)
                    }

                    // Suppress any non-final state during a silent recycle. The player passes
                    // through Buffering / Paused / Idle with position data that is not valid yet;
                    // only Playing or a terminal Error may reach the UI. After
                    // SEAMLESS_RECYCLE_GRACE_MS the real state goes through, so a slow recovery
                    // shows a spinner, not a black screen.
                    if (isWithinSeamlessGrace() && newState !is PlaybackState.Playing && newState !is PlaybackState.Error) {
                        Log.d(TAG, "Suppressing $newState during silent recycle.")
                        return@PlayerListener
                    }

                    // A film freed while paused stays Paused on screen through the player's Idle.
                    _playbackState.value = freedWhilePaused?.takeIf { newState is PlaybackState.Idle } ?: newState
                },
                onWakeLockRequired = {
                    acquireWakeLock()
                },
                player = player,
                onPositionSave = ::savePosition,
                onStreamEndedOrError = { errorMessage, httpStatus ->
                    handleStreamEndedOrError(errorMessage, httpStatus)
                },
                onFinalError = ::handleFinalError,
                onAccountBusy = ::handleAccountBusy,
                onLoginRefused = ::handleLoginRefused,
                isCatchup = { _currentMetadata.value.catchupLabel != null },
                streamStartTimeMs = { _streamStartTimeMs.value },
                onFirstFrame = ::onFirstFrameRendered,
                onError = ::recordStreamError,
                onBehindLiveWindow = ::rejoinLiveEdge,
                onLiveHlsRefused = ::fallBackToTs,
                onCatchupRefused = ::fallBackToTimeshiftPhp,
            )
        player.addListener(playerListener!!)

        // Live TV has no use for a paused stream: resuming plays stale buffered content behind the
        // broadcast. Any pause the app did not ask for stops it instead.
        player.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    if (playWhenReady) {
                        pausedInApp = false
                        mainHandler.removeCallbacks(freePausedHandler)
                        // Posted: the retry calls back into the player, which is mid-callback here.
                        runHeldRetry()
                        return
                    }
                    if (!_currentMetadata.value.isLive) {
                        mainHandler.removeCallbacks(freePausedHandler)
                        mainHandler.postDelayed(freePausedHandler, PAUSED_RELEASE_MS)
                    }
                    val isExternalPause =
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                    if (isExternalPause && !pausedInApp && _currentMetadata.value.isLive) {
                        Log.i(TAG, "External pause on live stream (reason=$reason) — stopping instead.")
                        // Posted: stop() calls back into the player, which is mid-callback here.
                        mainHandler.post { if (mediaSession?.player?.playWhenReady == false) stop() }
                    }
                }
            },
        )

        analyticsListener =
            PerformanceAnalyticsListener(
                onMetricsUpdate = { dropped, total ->
                    _droppedFrames.value = dropped
                    _totalFrames.value = total
                },
                onRebuffer = { count, totalTimeMs ->
                    _rebufferCount.value = count
                    _totalRebufferTimeMs.value = totalTimeMs
                },
                onExhaustionRebuffer = {
                    val bitrate = (getPlayer() as? androidx.media3.exoplayer.ExoPlayer)?.videoFormat?.bitrate ?: Format.NO_VALUE
                    val now = SystemClock.elapsedRealtime()
                    val measured = throughputMeter.bitsPerSecond(now)
                    _slowConnection.value = slowConnectionDetector.onRebuffer(now, bitrate, measured)
                    Log.i(TAG, "Rebuffer: stream $bitrate bps, receiving $measured bps — slow connection: ${_slowConnection.value}")
                },
                onBandwidthUpdate = { bitrateEstimate ->
                    _bandwidthEstimate.value = bitrateEstimate
                },
                onQualitySwitch = { count ->
                    _qualitySwitchCount.value = count
                },
                onDroppedFpsUpdate = { droppedFps ->
                    _measuredDroppedFps.value = droppedFps
                },
                onRecentDropRateUpdate = { dropRatePercent ->
                    _recentDropRate.value = dropRatePercent
                },
            )
        player.addAnalyticsListener(analyticsListener!!)
        // The Nerd's buffering line's error count: ExoPlayer retries a failed load itself, so
        // these are the tries a wait went through, fatal or not.
        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onLoadError(
                    eventTime: AnalyticsListener.EventTime,
                    loadEventInfo: LoadEventInfo,
                    mediaLoadData: MediaLoadData,
                    error: IOException,
                    wasCanceled: Boolean,
                ) {
                    if (!wasCanceled) bufferingTracker.onLoadError(loadErrorLabel(error))
                }

                override fun onAudioTrackInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    audioTrackConfig: AudioSink.AudioTrackConfig,
                ) {
                    _audioOutputEncoding.value = audioTrackConfig.encoding
                }

                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    _videoDecoder.value = DecoderInfo.of(decoderName)
                }

                override fun onAudioDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    _audioDecoder.value = DecoderInfo.of(decoderName)
                }

                // Cleared when released, not at each new stream: a decoder can stay open across a
                // channel change, and then no new one is reported.
                override fun onVideoDecoderReleased(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                ) {
                    if (_videoDecoder.value?.name == decoderName) _videoDecoder.value = null
                }

                override fun onAudioDecoderReleased(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                ) {
                    if (_audioDecoder.value?.name == decoderName) _audioDecoder.value = null
                }

                // The video output, in release builds too: a Live TV preview on a TV box once got
                // sound but no picture until the app restarted (2026-11-21). The player's id is
                // Media3's own "ExoPlayerImpl Init <id>" and EmbeddedPlayerSurface's bind line.
                override fun onSurfaceSizeChanged(
                    eventTime: AnalyticsListener.EventTime,
                    width: Int,
                    height: Int,
                ) {
                    Log.i(TAG, "Video surface of player ${playerId(player)}: ${width}x$height")
                }

                override fun onRenderedFirstFrame(
                    eventTime: AnalyticsListener.EventTime,
                    output: Any,
                    renderTimeMs: Long,
                ) {
                    Log.i(TAG, "First frame of player ${playerId(player)} on $output")
                }
            },
        )
        // Debug builds log each track's codecs, format support and chosen decoder (logcat tag
        // "EventLogger"), to diagnose codec fallback such as Dolby Vision → HEVC.
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            player.addAnalyticsListener(EventLogger())
        }
    }

    /**
     * Patches the playing metadata in place, for example when the series / episode / TMDB-logo
     * lookup that [playStream] started resolves after the OSD shows. A no-op when [streamUrl] no
     * longer matches what plays (a stale result).
     */
    fun updateMetadata(
        streamUrl: String,
        update: (PlayerMetadata) -> PlayerMetadata,
    ) {
        val current = _currentMetadata.value
        // Same stream even after a refusal moved it to another login (shared logins).
        if (XtreamStreamUrl.sameStream(current.streamUrl, streamUrl)) {
            _currentMetadata.value = update(current)
        }
    }

    /** Night Audio on or off, without a player rebuild. The setting decides: see [observeNightAudioSetting]. */
    fun setNightAudio(on: Boolean) {
        if (nightAudioProcessor.isEnabled != on) {
            nightAudioProcessor.setEnabled(on)
            reprepareIfBitstream()
        }
    }

    /**
     * Audio the output takes as a bitstream cannot go through the processor (NA-D5). A switch during
     * it re-prepares the stream at its position, through the silent recycle path, so it does not
     * count as a stall, a retry or a new Recent entry. PCM output needs no re-prepare: the
     * processor's fade does all of it.
     */
    private fun reprepareIfBitstream() {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
        val format = player?.audioFormat
        val running = player?.playbackState == Player.STATE_READY || player?.playbackState == Player.STATE_BUFFERING
        if (player != null && format != null && running && outputTakesBitstream(player, format)) {
            Log.i(TAG, "Night Audio changed during a bitstream: re-preparing at ${player.currentPosition}.")
            performSeamlessRecycle(
                metadata = _currentMetadata.value,
                currentPos = player.currentPosition,
                playWhenReady = player.playWhenReady,
                releaseDecoders = true,
            )
            healthMonitor?.reset()
        }
    }

    /** Whether the audio output takes [format] as a bitstream. Main thread: it does not touch the sink. */
    internal fun outputTakesBitstream(
        player: androidx.media3.exoplayer.ExoPlayer,
        format: Format,
    ): Boolean =
        format.sampleMimeType != MimeTypes.AUDIO_RAW &&
            AudioCapabilities
                .getCapabilities(this, player.audioAttributes, null)
                .isPassthroughPlaybackSupported(format, player.audioAttributes)

    /** The compressor's gain now, in dB, for Stats; null while Night Audio is off. */
    fun nightAudioGainDb(): Float? = nightAudioProcessor.gainDb.takeIf { nightAudioProcessor.isEnabled }

    private fun observeNightAudioSetting() {
        val prefs = getSharedPreferences(NightAudioSetting.PREFS_NAME, Context.MODE_PRIVATE)
        nightAudioPrefs = prefs
        prefs.registerOnSharedPreferenceChangeListener(nightAudioListener)
        setNightAudio(prefs.getBoolean(NightAudioSetting.KEY, false))
    }

    fun setContentType(contentType: PlayerConfigFactory.ContentType) {
        adaptiveLoadControl?.updateContentType(contentType)
    }

    fun playStream(
        metadata: PlayerMetadata,
        startPositionMs: Long = 0L,
    ) {
        val player =
            mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
                ?: run {
                    Log.w(TAG, "playStream: no-op, mediaSession/player unavailable.")
                    return
                }
        cancelPendingRetry()
        playerListener?.resetErrorState()
        playerListener?.resetStartupTiming()
        retryCount = 0
        autoRetryAttempted = false
        accountBusyWait.reset()
        loginRefusal.reset()
        lastErrorMessage = null
        pendingResumePositionMs = 0L
        healthMonitor?.notifyStablePlayback()
        healthMonitor?.reset()
        // A new stream has no position history. Without this, the stall check in
        // startHealthMonitorLoop() compares its first position with the previous stream's, and a
        // match causes a false recycle.
        lastHealthCheckPosition = -1L
        _streamRetryCount.value = 0
        _rebufferCount.value = 0
        // The same stream again (a retry or a recovery restart) keeps the slow-connection state: the
        // connection has not changed, and clearing it flipped the banner and "Keeping up" back to Yes.
        resetNetworkWatch(keepSlowConnection = XtreamStreamUrl.sameStream(metadata.streamUrl, _currentMetadata.value.streamUrl))
        _totalRebufferTimeMs.value = 0L
        _bandwidthEstimate.value = 0L
        _qualitySwitchCount.value = 0
        analyticsListener?.reset()
        _audioOutputEncoding.value = null
        _streamStartTimeMs.value = SystemClock.elapsedRealtime()
        // A new playback: a remote Stop sent for the previous one must never stop this one.
        playSessionId.value = UUID.randomUUID().toString()
        if (!XtreamStreamUrl.sameStream(
                metadata.streamUrl,
                _currentMetadata.value.streamUrl,
            )
        ) {
            resetTrackChoices(player, metadata.preferredAudioLanguages)
        }
        _currentMetadata.value = metadata
        contentFrameRateTracker.newStream(metadata.isLive)
        _measuredFps.value = 0f

        // Fast-startup mode, and the buffer profile for the stream type.
        setRecycling(false)
        val expectedContentType =
            if (metadata.isLive) {
                PlayerConfigFactory.ContentType.LIVE_TV
            } else {
                PlayerConfigFactory.ContentType.VOD
            }
        adaptiveLoadControl?.updateContentType(expectedContentType)

        // DIAGNOSTIC (temporary): split startup latency into request-init -> first-byte ->
        // STATE_READY to tell a slow provider or DNS from a slow buffer gate. Remove once the 30 s
        // VOD startup is root-caused.
        val startupTiming = StartupTimingTransferListener(dataTransferListener, _streamStartTimeMs.value)

        val mediaSource =
            mediaSourceFactory?.createMediaSource(
                streamUrl = metadata.streamUrl,
                headers = metadata.headers,
                isLive = metadata.isLive,
                onRetry = { _streamRetryCount.update { it + 1 } },
                transferListener = startupTiming,
                metadata = metadata,
            ) ?: run {
                Log.w(TAG, "playStream: no-op, mediaSourceFactory unavailable or createMediaSource() returned null.")
                return
            }

        // Black until this stream draws a frame: the old one's last frame must not show under it.
        _newStreamStarting.value = true
        // Fully release the old renderer and decoder before the next stream. setMediaSource() alone
        // can reuse the renderer, and on the emulator's decoder the old codec session then sends
        // frames to the Surface after the new one starts (two channels overlap). stop() forces a
        // clean teardown.
        player.stop()
        // The outgoing stream's socket closes now, not at its read timeout (Xtream counts it).
        NetworkModule.streamCalls.cancelAll()
        player.setMediaSource(mediaSource)
        if (startPositionMs > 0) {
            player.seekTo(startPositionMs)
        }
        player.playWhenReady = true
        player.prepare()
    }

    /** Passes transfers to [delegate] (the bandwidth meter) and calls [onData] whenever bytes arrive. */
    private class DataArrivalTransferListener(
        private val delegate: androidx.media3.datasource.TransferListener,
        private val onData: (bytes: Int) -> Unit,
    ) : androidx.media3.datasource.TransferListener by delegate {
        override fun onBytesTransferred(
            source: androidx.media3.datasource.DataSource,
            dataSpec: androidx.media3.datasource.DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int,
        ) {
            delegate.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
            if (isNetwork && bytesTransferred > 0) onData(bytesTransferred)
        }
    }

    // DIAGNOSTIC (temporary): passes everything to the real bandwidth meter, and logs only the first
    // request sent and the first byte of a playStream() call, relative to startTimeMs.
    private class StartupTimingTransferListener(
        private val delegate: androidx.media3.datasource.TransferListener?,
        private val startTimeMs: Long,
    ) : androidx.media3.datasource.TransferListener {
        private var loggedInit = false
        private var loggedFirstByte = false

        override fun onTransferInitializing(
            source: androidx.media3.datasource.DataSource,
            dataSpec: androidx.media3.datasource.DataSpec,
            isNetwork: Boolean,
        ) {
            if (!loggedInit) {
                loggedInit = true
                val uri = Redact.text(dataSpec.uri.toString())
                Log.i(TAG, "StartupTiming: request initiated at +${SystemClock.elapsedRealtime() - startTimeMs}ms ($uri)")
            }
            delegate?.onTransferInitializing(source, dataSpec, isNetwork)
        }

        override fun onTransferStart(
            source: androidx.media3.datasource.DataSource,
            dataSpec: androidx.media3.datasource.DataSpec,
            isNetwork: Boolean,
        ) {
            if (!loggedFirstByte) {
                loggedFirstByte = true
                val uri = Redact.text(dataSpec.uri.toString())
                Log.i(TAG, "StartupTiming: first byte at +${SystemClock.elapsedRealtime() - startTimeMs}ms ($uri)")
            }
            delegate?.onTransferStart(source, dataSpec, isNetwork)
        }

        override fun onBytesTransferred(
            source: androidx.media3.datasource.DataSource,
            dataSpec: androidx.media3.datasource.DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int,
        ) {
            delegate?.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
        }

        override fun onTransferEnd(
            source: androidx.media3.datasource.DataSource,
            dataSpec: androidx.media3.datasource.DataSpec,
            isNetwork: Boolean,
        ) {
            delegate?.onTransferEnd(source, dataSpec, isNetwork)
        }
    }

    /** [serverDownStatus]: the attempt failed with a [ServerDown] status, said on screen through the retry. */
    private fun attemptStreamRetry(
        metadata: PlayerMetadata,
        serverDownStatus: Int? = null,
    ) {
        val maxRetries = if (metadata.isLive) MAX_LIVE_RETRIES else MAX_VOD_RETRIES
        if (retryCount >= maxRetries) {
            val detail =
                lastErrorMessage
                    ?: if (metadata.isLive) {
                        getString(
                            R.string.player_error_channel_offline,
                        )
                    } else {
                        getString(R.string.player_error_check_connection)
                    }
            val label =
                if (metadata.isLive) {
                    getString(
                        R.string.player_error_stream_type_live,
                    )
                } else {
                    getString(R.string.player_error_stream_type_video)
                }
            _playbackState.value =
                PlaybackState.Error(
                    resources.getQuantityString(R.plurals.player_error_retry_exhausted_format, maxRetries, label, maxRetries, detail),
                )
            releaseWakeLock()
            return
        }

        // No "recycle in progress, skip" guard: this only runs after the player reported an error
        // (or a live stream ended), so a recycle in flight is one that failed. A skip left
        // isRecycling stuck true, so no retry ran again (frozen frame, no spinner, no error). See
        // the rock solid stability resilience plan, F-01. A hard retry uses fast-startup settings.
        setRecycling(false)

        retryCount++
        _streamRetryCount.update { it + 1 }
        val baseDelay = if (metadata.isLive) LIVE_RETRY_BASE_DELAY_MS else VOD_RETRY_BASE_DELAY_MS
        val delayMs = baseDelay * retryCount
        Log.i(TAG, "Stream retry $retryCount/$maxRetries in ${delayMs}ms (isLive=${metadata.isLive})")

        // updatePlaybackState() already pushed the raw STATE_IDLE before onPlayerError ran, so the
        // screen would be blank for the whole retry delay. Show Buffering instead, or, when the
        // provider's server is down, say so: the message stays up through the attempt and only
        // playing replaces it.
        _playbackState.value =
            if (serverDownStatus != null) {
                PlaybackState.Error(getString(R.string.player_error_server_down_retrying_format, serverDownStatus))
            } else {
                PlaybackState.Buffering
            }

        // Captured now, not read inside the closure: a later fault can overwrite
        // pendingResumePositionMs before this retry fires.
        val resumePosition = pendingResumePositionMs

        val retryRunnable =
            Runnable {
                retryNowOrOnPlay {
                    if (serverDownStatus != null) playerListener?.holdErrorUntilReady() else playerListener?.resetErrorState()
                    reprepare(metadata, resumePosition)
                }
            }
        pendingRetry = retryRunnable
        mainHandler.postDelayed(retryRunnable, delayMs)
    }

    private fun reprepare(
        metadata: PlayerMetadata,
        resumePosition: Long,
    ) {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer ?: return
        healthMonitor?.reset()

        val mediaSource =
            mediaSourceFactory?.createMediaSource(
                streamUrl = metadata.streamUrl,
                headers = metadata.headers,
                isLive = metadata.isLive,
                onRetry = { _streamRetryCount.update { it + 1 } },
                transferListener = dataTransferListener,
                metadata = metadata,
            ) ?: return

        player.setMediaSource(mediaSource)
        // Live reconnects at the live edge; VOD must resume where it failed.
        if (!metadata.isLive && resumePosition > 0L) {
            player.seekTo(resumePosition)
        }
        player.playWhenReady = true
        player.prepare()
    }

    /**
     * The provider refused the stream because the account is streaming elsewhere ([AccountBusy]).
     * A source with several logins plays the same stream on a free one at once ([AlternateLogin]).
     * Otherwise retrying at once can't help, so the message stays up — saying playback starts by
     * itself — while the stream is tried again every [AccountBusy.RETRY_INTERVAL_MS], for longer
     * than the ~5 minutes some providers keep a stopped stream counted. Retry and Back work as usual.
     */
    private fun handleAccountBusy(httpStatus: Int) {
        val metadata = _currentMetadata.value
        cancelPendingRetry()
        pendingResumePositionMs = getPlayer()?.currentPosition?.coerceAtLeast(0L) ?: pendingResumePositionMs
        val alternate = AlternateLogin.installed
        val scope = serviceScope
        if (alternate == null || scope == null) {
            waitForAccount(metadata, httpStatus, othersFull = false)
            return
        }
        // Not over the busy message a wait already shows: only the first refusal's blank IDLE.
        if (_playbackState.value !is PlaybackState.Error) _playbackState.value = PlaybackState.Buffering
        val session = playSessionId.value
        val resumePosition = pendingResumePositionMs
        scope.launch {
            val answer =
                try {
                    withContext(Dispatchers.IO) { alternate.next(metadata.streamUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Another login failed: ${Redact.text(e.toString())}")
                    AlternateLogin.Answer(null, othersFull = false)
                }
            val current = _currentMetadata.value
            when (
                val decision =
                    LoginSwitch.decide(answer.url, session, playSessionId.value, metadata.streamUrl, current.streamUrl, isReleased)
            ) {
                LoginSwitch.Decision.Drop -> {
                    Unit
                }

                LoginSwitch.Decision.Wait -> {
                    waitForAccount(current, httpStatus, answer.othersFull)
                }

                is LoginSwitch.Decision.Switch -> {
                    Log.i(TAG, "Account busy (HTTP $httpStatus): playing on another login.")
                    // Later reconnects and position saves use the new login.
                    val switched = current.copy(streamUrl = decision.url)
                    _currentMetadata.value = switched
                    retryNowOrOnPlay {
                        _playbackState.value = PlaybackState.Buffering
                        playerListener?.resetErrorState()
                        reprepare(switched, resumePosition)
                    }
                }
            }
        }
    }

    /**
     * The provider refused the stream with 403 or 405 ([LoginRefusal]). A source with more than one
     * login plays the same stream on another login ([AlternateLogin]), each login at most once in
     * a playback. When the stream did not show its first frame ([served] false) and no other login
     * is left, playback stops with a message and Retry ([stopRefused]): trying the same login again
     * does not help. A stream that played gets the usual error handling with [message]. False when
     * the usual error handling applies. No [AccountBusyWait].
     */
    internal fun handleLoginRefused(
        httpStatus: Int,
        message: String,
        error: Exception?,
        served: Boolean,
    ): Boolean {
        val metadata = _currentMetadata.value
        val alternate = AlternateLogin.installed
        val scope = serviceScope
        val logins = alternate?.loginCount(metadata.streamUrl) ?: 1
        when (loginRefusal.next(httpStatus, logins, XtreamStreamUrl.username(metadata.streamUrl), served)) {
            LoginRefusal.Step.USUAL -> {
                return false
            }

            LoginRefusal.Step.STOP -> {
                stopRefused(httpStatus, logins, error)
                return true
            }

            LoginRefusal.Step.ASK -> {
                Unit
            }
        }
        if (alternate == null || scope == null) {
            if (served) return false
            stopRefused(httpStatus, logins, error)
            return true
        }
        cancelPendingRetry()
        pendingResumePositionMs = getPlayer()?.currentPosition?.coerceAtLeast(0L) ?: pendingResumePositionMs
        _playbackState.value = PlaybackState.Buffering
        val session = playSessionId.value
        val resumePosition = pendingResumePositionMs
        scope.launch {
            val answer =
                try {
                    withContext(Dispatchers.IO) { alternate.next(metadata.streamUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Another login failed: ${Redact.text(e.toString())}")
                    AlternateLogin.Answer(null, othersFull = false)
                }
            val nextUrl = loginRefusal.accept(answer.url, answer.url?.let(XtreamStreamUrl::username))
            val current = _currentMetadata.value
            when (
                val decision =
                    LoginSwitch.decide(nextUrl, session, playSessionId.value, metadata.streamUrl, current.streamUrl, isReleased)
            ) {
                LoginSwitch.Decision.Drop -> {
                    Unit
                }

                LoginSwitch.Decision.Wait -> {
                    if (served) handleStreamEndedOrError(message, httpStatus) else stopRefused(httpStatus, logins, error)
                }

                is LoginSwitch.Decision.Switch -> {
                    Log.i(TAG, "Refused (HTTP $httpStatus): playing on another login.")
                    val switched = current.copy(streamUrl = decision.url)
                    _currentMetadata.value = switched
                    retryNowOrOnPlay {
                        _playbackState.value = PlaybackState.Buffering
                        playerListener?.resetErrorState()
                        reprepare(switched, resumePosition)
                    }
                }
            }
        }
        return true
    }

    /**
     * A stream refused with 403 or 405 ([LoginRefusal]) and no other login to try: stops with the
     * message and Retry, and no automatic retry. [error] holds the raw HTTP status for a Nerd.
     */
    private fun stopRefused(
        httpStatus: Int,
        logins: Int,
        error: Exception?,
    ) {
        Log.w(TAG, "Refused (HTTP $httpStatus), no other login to try: not retrying.")
        val text =
            if (loginRefusal.refusedEvery(logins)) {
                getString(R.string.player_error_refused_every_login)
            } else {
                getString(R.string.player_error_refused_stream)
            }
        handleFinalError(text, error)
    }

    /**
     * No other login to play on: the message, and the refused stream tried again later (see
     * [handleAccountBusy]). [othersFull]: the panel answered that the other logins are full.
     */
    private fun waitForAccount(
        metadata: PlayerMetadata,
        httpStatus: Int,
        othersFull: Boolean,
    ) {
        val logins = AlternateLogin.installed?.loginCount(metadata.streamUrl) ?: 1
        val message = AccountBusy.message(logins, othersFull)
        if (accountBusyWait.next(SystemClock.elapsedRealtime()) == AccountBusyWait.Decision.GiveUp) {
            _playbackState.value =
                PlaybackState.Error(
                    when (message) {
                        AccountBusy.Message.ACCOUNT -> {
                            getString(R.string.player_error_account_busy_gave_up_format, httpStatus)
                        }

                        AccountBusy.Message.ALL_LOGINS -> {
                            getString(R.string.player_error_account_busy_all_logins_gave_up_format, logins, httpStatus)
                        }

                        AccountBusy.Message.REFUSED -> {
                            getString(R.string.player_error_account_busy_refused_gave_up_format, httpStatus)
                        }
                    },
                )
            releaseWakeLock()
            return
        }
        _playbackState.value =
            PlaybackState.Error(
                when (message) {
                    AccountBusy.Message.ACCOUNT -> {
                        getString(R.string.player_error_account_busy_waiting_format, httpStatus)
                    }

                    AccountBusy.Message.ALL_LOGINS -> {
                        getString(R.string.player_error_account_busy_all_logins_waiting_format, logins, httpStatus)
                    }

                    AccountBusy.Message.REFUSED -> {
                        getString(R.string.player_error_account_busy_refused_waiting_format, httpStatus)
                    }
                },
            )
        val resumePosition = pendingResumePositionMs
        val retryRunnable =
            Runnable {
                retryNowOrOnPlay {
                    // The message stays up through the attempt; only playing again replaces it.
                    playerListener?.holdErrorUntilReady()
                    reprepare(metadata, resumePosition)
                }
            }
        pendingRetry = retryRunnable
        mainHandler.postDelayed(retryRunnable, AccountBusy.RETRY_INTERVAL_MS)
    }

    private fun cancelPendingRetry() {
        pendingRetry?.let { mainHandler.removeCallbacks(it) }
        pendingRetry = null
        heldRetry = null
        mainHandler.removeCallbacks(freePausedHandler)
        freedWhilePaused = null
    }

    /** A film still paused [PAUSED_RELEASE_MS] after its pause: stopped, its Play held to reopen it there. */
    internal val freePausedHandler =
        Runnable {
            val player = getPlayer() ?: return@Runnable
            val state = player.playbackState
            if (player.playWhenReady || _currentMetadata.value.isLive) return@Runnable
            if (state != Player.STATE_READY && state != Player.STATE_BUFFERING) return@Runnable
            val paused = PlaybackState.Paused(position = player.currentPosition, duration = player.duration.coerceAtLeast(0L))
            Log.i(TAG, "Paused for ${PAUSED_RELEASE_MS / 60_000} min: stream stopped to free its connection.")
            freedWhilePaused = paused
            player.stop()
            NetworkModule.streamCalls.cancelAll()
            heldRetry =
                Runnable {
                    val position = getPlayer()?.currentPosition ?: paused.position
                    freedWhilePaused = null
                    reprepare(_currentMetadata.value, position)
                }
            _playbackState.value = paused
        }

    /** Runs [retry] now, or — paused — holds it, showing Paused, until the next Play ([runHeldRetry]). */
    private fun retryNowOrOnPlay(retry: Runnable) {
        val player = getPlayer()
        if (player == null || player.playWhenReady) {
            retry.run()
            return
        }
        Log.i(TAG, "Retry due while paused: held until Play.")
        heldRetry = retry
        _playbackState.value = PlaybackState.Paused(position = pendingResumePositionMs, duration = player.duration.coerceAtLeast(0L))
    }

    /** Play pressed (in the app or through the session): the retry held while paused runs now. */
    internal fun runHeldRetry() {
        val retry = heldRetry ?: return
        heldRetry = null
        pendingRetry = retry
        mainHandler.post(retry)
    }

    internal fun handleStreamEndedOrError(
        errorMessage: String?,
        httpStatus: Int? = null,
    ) {
        val metadata = _currentMetadata.value
        val endedEmpty = (getPlayer()?.duration ?: C.TIME_UNSET).let { it == C.TIME_UNSET || it <= 0L }
        if (errorMessage == null && metadata.catchupLabel != null && endedEmpty) {
            // A catch-up answer with nothing in it (panel-a: a channel without an archive answers
            // 200 with an empty body) is not a programme that ended.
            handleFinalError(getString(R.string.player_error_catchup_unavailable))
            return
        }
        if (errorMessage == null && !metadata.isLive) {
            // Natural end of VOD content: not a fault, never retried. Read the duration now:
            // finalizeSession runs after teardown, when it is 0.
            _playbackState.value = PlaybackState.Ended(getPlayer()?.duration?.coerceAtLeast(0L) ?: 0L)
            releaseWakeLock()
            return
        }
        lastErrorMessage = errorMessage
        pendingResumePositionMs = getPlayer()?.currentPosition?.coerceAtLeast(0L) ?: pendingResumePositionMs
        attemptStreamRetry(metadata, httpStatus?.takeIf(ServerDown::isServerDown))
    }

    /**
     * A fault no retry can fix — the device can't decode the stream: shown at once, never retried.
     * See the playback capability errors plan.
     */
    internal fun handleFinalError(
        message: String,
        exception: Exception? = null,
    ) {
        cancelPendingRetry()
        lastErrorMessage = message
        _playbackState.value = PlaybackState.Error(message, exception)
        releaseWakeLock()
        // Posted: this runs inside a player callback, and stop() calls back into the player.
        mainHandler.post { getPlayer()?.stop() }
    }

    /** Buffering with no data for [StallWatchdog.LIMIT_MS]: stop with Retry, no automatic retry. → P4. */
    private fun handleStall() {
        Log.w(TAG, "No data for ${StallWatchdog.LIMIT_MS} ms while buffering — giving up.")
        mainHandler.removeCallbacks(recycleHandler)
        setRecycling(false)
        healthMonitor?.reset()
        resetNetworkWatch()
        playerListener?.enterErrorState()
        handleFinalError(getString(R.string.player_error_connection_lost))
    }

    /** Bits per second received over the last 10 s (0: nothing arrived): Stats for Nerds' Speed. Any thread. */
    fun receivingBps(): Long = throughputMeter.bitsPerSecond(SystemClock.elapsedRealtime())

    /**
     * The wait in progress, for the Nerd's lines under "Buffering…"; null with no player.
     * Main thread (it reads the player).
     */
    fun bufferingInfo(): BufferingInfo? {
        val player = getPlayer() as? androidx.media3.exoplayer.ExoPlayer ?: return null
        val now = SystemClock.elapsedRealtime()
        return BufferingInfo(
            bufferedMs = player.totalBufferedDuration,
            neededMs = adaptiveLoadControl?.startThresholdMs(bufferingTracker.isRebuffering)?.toLong() ?: 0L,
            waitingMs = bufferingTracker.waitingMs(now),
            receivingBps = throughputMeter.bitsPerSecond(now),
            streamBps =
                player.videoFormat
                    ?.bitrate
                    ?.takeIf { it > 0 }
                    ?.toLong(),
            host = Uri.parse(_currentMetadata.value.streamUrl).host,
            errors = bufferingTracker.errorsThisWait(),
            lastError = bufferingTracker.lastErrorThisWait(),
            bytesReceived = bufferingTracker.bytesThisWait(),
        )
    }

    /**
     * A Diagnostics entry for a wait the user saw during playback, when [state] ends it: one that
     * began while playing (a stall), or while recovering from an error or a reconnect. Not the
     * wait at a start or after a seek. Read before [BufferingTracker.onStateChanged] clears it.
     */
    private fun recordWaitIfEnded(state: PlaybackState) {
        if (state is PlaybackState.Buffering) return
        val waitedMs = bufferingTracker.waitingMs(SystemClock.elapsedRealtime())
        val cause = recoveryCause
        if (waitedMs >= STREAM_WAIT_LOG_MS && (bufferingTracker.isRebuffering || cause != null)) {
            val errors = bufferingTracker.errorsThisWait()
            recordStream(
                "Stream waited %.1f s on %s".format(java.util.Locale.ROOT, waitedMs / 1000.0, streamHost()),
                listOfNotNull(
                    cause ?: "Stall during playback",
                    "Load errors: $errors" + (bufferingTracker.lastErrorThisWait()?.let { " (last: $it)" } ?: ""),
                    "Received: ${bufferingTracker.bytesThisWait() / 1024} KB",
                    if (state is PlaybackState.Playing) "Playing again" else "Then: ${state::class.simpleName}",
                ).joinToString("\n"),
            )
        }
        if (state is PlaybackState.Playing) recoveryCause = null
    }

    /** A live HLS stream fell behind the server's window: on from the live edge (Media3's recovery). */
    private fun rejoinLiveEdge() {
        val player = getPlayer() ?: return
        Log.w(TAG, "Behind the live window: playing on from the live edge.")
        recoveryCause = "Behind the live window: rejoined the live edge"
        _playbackState.value = PlaybackState.Buffering
        player.seekToDefaultPosition()
        player.prepare()
    }

    /**
     * Whether the player still plays [item], the stream of a live connection that dropped. A stop
     * (the viewer left the screen) or a new channel cuts the old connection, which reads as a drop:
     * its reconnect must not start the old stream again with no screen on it.
     */
    internal fun isStillPlaying(item: androidx.media3.common.MediaItem): Boolean {
        val player = getPlayer() ?: return false
        return player.playbackState != Player.STATE_IDLE && player.currentMediaItem == item
    }

    /**
     * The live HLS stream in use, refused before its first frame, as MPEG-TS. False when it is not
     * a live Xtream HLS stream. Swaps the URL as the login
     * switch in [handleAccountBusy] does.
     */
    internal fun fallBackToTs(): Boolean {
        val current = _currentMetadata.value
        if (!current.isLive) return false
        val tsUrl = LiveStreamFormat.tsFallbackFor(current.streamUrl) ?: return false
        Log.w(TAG, "Live HLS refused: trying the same channel as MPEG-TS.")
        recordStream("Stream format fallback on ${streamHost()}", "HLS refused before the first picture; trying MPEG-TS")
        val switched = current.copy(streamUrl = tsUrl)
        _currentMetadata.value = switched
        _playbackState.value = PlaybackState.Buffering
        reprepare(switched, 0L)
        return true
    }

    /**
     * The catch-up stream in use, refused before its first frame in its path form, in the query
     * form `…/streaming/timeshift.php?…` that some panels serve instead (the guide data plan,
     * Phase 2). False when it is not catch-up or is the query form already, so it is tried once.
     */
    internal fun fallBackToTimeshiftPhp(): Boolean {
        val current = _currentMetadata.value
        if (current.catchupLabel == null) return false
        val phpUrl = XtreamStreamUrl.timeshiftPhpFor(current.streamUrl) ?: return false
        Log.w(TAG, "Catch-up refused: trying the panel's timeshift.php form.")
        recordStream("Catch-up fallback on ${streamHost()}", "Catch-up path refused before the first picture; trying timeshift.php")
        val switched = current.copy(streamUrl = phpUrl)
        _currentMetadata.value = switched
        _playbackState.value = PlaybackState.Buffering
        reprepare(switched, 0L)
        return true
    }

    /** A Diagnostics entry for a player error, with its causes; the wait that follows names it. */
    private fun recordStreamError(error: PlaybackException) {
        recoveryCause = "Error: ${error.errorCodeName}"
        recordStream(
            "Stream error from ${streamHost()}",
            generateSequence(error as Throwable) { it.cause }
                .take(STREAM_ERROR_CAUSES)
                .joinToString("\n") { "${it::class.simpleName}: ${it.message}" }
                .let { "${error.errorCodeName}\n$it" },
        )
    }

    /** Writes a stream entry to [ConnectionLog] off the main thread; nothing without a stream. */
    private fun recordStream(
        what: String,
        detail: String,
    ) {
        val url = _currentMetadata.value.streamUrl
        if (url.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        serviceScope?.launch(Dispatchers.IO) { ConnectionLog.recordStream(what, url, detail, nowMs) }
    }

    private fun streamHost(): String =
        _currentMetadata.value.streamUrl.let { url -> runCatching { java.net.URI(url).host }.getOrNull() ?: url }

    private fun formatPosition(positionMs: Long): String =
        "%d:%02d".format(java.util.Locale.ROOT, positionMs / 60_000, positionMs / 1000 % 60)

    private fun resetNetworkWatch(keepSlowConnection: Boolean = false) {
        recoveryCause = null
        bufferingTracker.onNewStream()
        stallWatchdog.reset()
        throughputMeter.reset()
        if (!keepSlowConnection) {
            slowConnectionDetector.reset()
            _slowConnection.value = null
        }
    }

    /** The stream on screen drew a frame: from now on a wait or reconnect keeps its last frame. */
    internal fun onFirstFrameRendered() {
        _newStreamStarting.value = false
    }

    fun pause() {
        pausedInApp = true
        mediaSession?.player?.pause()
        releaseWakeLock()
    }

    fun resume() {
        mediaSession?.player?.play()
        acquireWakeLock()
    }

    /**
     * TV only: stop playback and fully tear down the player via [releasePlayerAndSession]. Called
     * directly, because [androidx.media3.session.MediaSessionService] does not reliably call
     * [onDestroy] after [stopSelf] (seen on device with zero binds). Unlike [stop], nothing
     * survives this call. TV has no background playback or PiP, and on a 512 MB heap the resident
     * native player resources caused GC pressure and multi-second UI freezes during browsing.
     * Mobile must use [stop] to keep PiP and background audio.
     */
    fun stopAndRelease() {
        releasePlayerAndSession()
        stopSelf()
    }

    fun stop() {
        cancelPendingRetry()
        // A pending autonomous recycle (StreamHealthMonitor) must not restart playback right after
        // a deliberate stop.
        mainHandler.removeCallbacks(recycleHandler)
        mainHandler.removeCallbacks(recoveryExhaustedHandler)
        // A stopped stream is nobody's: connectivity coming back must not reopen it. playStream() re-arms.
        autoRetryAttempted = true
        setRecycling(false)
        healthMonitor?.reset()
        resetNetworkWatch()
        mediaSession?.player?.stop()
        // After the stop, so the player drops the cancelled load rather than reporting it.
        NetworkModule.streamCalls.cancelAll()
        // Nothing may reopen a stopped stream from the session — a headset or car Play, the
        // shade's controls — with no screen, holding an Xtream connection: the app restarts
        // through playStream(), never this item (the Xtream stream release plan, Phase 4).
        mediaSession?.player?.clearMediaItems()
        _playbackState.value = PlaybackState.Idle
        // A stopped stream is not kept on screen: whatever plays next starts from black.
        _newStreamStarting.value = true
        // A stopped stream has no frame rate: the next player screen must not match its mode to it.
        contentFrameRateTracker.newStream(isLive = false)
        _measuredFps.value = 0f
        // A remote Stop sent for the playback just stopped must not reach the next one. Idle
        // publishes nothing, so the new id is not shown until something plays.
        playSessionId.value = UUID.randomUUID().toString()
        releaseWakeLock()
    }

    fun seekTo(position: Long) {
        lastSeekTimeMs = SystemClock.elapsedRealtime()
        contentFrameRateTracker.onSeek()
        mediaSession?.player?.seekTo(position)
        freedWhilePaused?.let { freed ->
            val moved = freed.copy(position = position)
            freedWhilePaused = moved
            _playbackState.value = moved
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        mediaSession?.player?.playbackParameters = androidx.media3.common.PlaybackParameters(speed)
    }

    fun getAudioTracks(): List<org.njarasoa.fijerena.core.player.model.AudioTrackInfo> {
        val p = mediaSession?.player ?: return emptyList()
        val tracks = p.currentTracks
        val audioTracks = mutableListOf<org.njarasoa.fijerena.core.player.model.AudioTrackInfo>()

        // What plays, by its names: a track label equal to one of them is the file's name, not the track's.
        val titles = playingTitles(p)
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type == androidx.media3.common.C.TRACK_TYPE_AUDIO) {
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    val isSelected = group.isTrackSelected(trackIndex)

                    audioTracks.add(
                        org.njarasoa.fijerena.core.player.model.AudioTrackInfo(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            language = format.language ?: getString(R.string.player_track_language_unknown),
                            // A label that only repeats the file's name gives way to language · codec · channels.
                            label =
                                audioTrackName(
                                    label = format.label,
                                    language = format.language,
                                    mimeType = format.sampleMimeType,
                                    codecs = format.codecs,
                                    channelCount = format.channelCount,
                                    titles = titles,
                                    mono = getString(R.string.player_audio_mono),
                                    stereo = getString(R.string.player_audio_stereo),
                                    fallback = getString(R.string.player_track_generic_label),
                                ),
                            channelCount = format.channelCount,
                            sampleRate = format.sampleRate,
                            bitrate = format.bitrate,
                            isSelected = isSelected,
                            languageCode = format.language,
                            roleFlags = format.roleFlags,
                            selectionFlags = format.selectionFlags,
                        ),
                    )
                }
            }
        }
        return audioTracks
    }

    /** Selects the audio track at [consolidatedIndex] of [getAudioTracks]; [persist] false: not saved as the item's choice. */
    fun selectAudioTrack(
        consolidatedIndex: Int,
        persist: Boolean = true,
    ) {
        val tracks = getAudioTracks()
        if (consolidatedIndex >= 0 && consolidatedIndex < tracks.size) {
            val track = tracks[consolidatedIndex]
            selectAudioTrack(track.groupIndex, track.trackIndex, persist)
        }
    }

    fun getSubtitleTracks(): List<org.njarasoa.fijerena.core.player.model.SubtitleTrackInfo> {
        val p = mediaSession?.player ?: return emptyList()
        val tracks = p.currentTracks
        val subtitleTracks = mutableListOf<org.njarasoa.fijerena.core.player.model.SubtitleTrackInfo>()

        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type == androidx.media3.common.C.TRACK_TYPE_TEXT) {
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    val isSelected = group.isTrackSelected(trackIndex)

                    subtitleTracks.add(
                        org.njarasoa.fijerena.core.player.model.SubtitleTrackInfo(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            language = format.language ?: getString(R.string.player_track_language_unknown),
                            label =
                                format.label ?: format.language
                                    ?: getString(R.string.player_track_subtitle_fallback_label_format, trackIndex + 1),
                            // Subtitles the player reads ahead come as its own cue format, with the
                            // file's format kept in codecs.
                            mimeType =
                                (
                                    if (format.sampleMimeType == androidx.media3.common.MimeTypes.APPLICATION_MEDIA3_CUES) {
                                        format.codecs
                                    } else {
                                        format.sampleMimeType
                                    }
                                ) ?: "unknown",
                            isSelected = isSelected,
                            languageCode = format.language,
                            roleFlags = format.roleFlags,
                            selectionFlags = format.selectionFlags,
                        ),
                    )
                }
            }
        }
        return subtitleTracks
    }

    /** Selects the subtitle track at [consolidatedIndex] of [getSubtitleTracks] (-1: off); [persist] false: not saved as the item's choice. */
    fun selectSubtitleTrack(
        consolidatedIndex: Int,
        persist: Boolean = true,
    ) {
        if (consolidatedIndex == -1) {
            disableSubtitles(persist)
        } else {
            getSubtitleTracks().getOrNull(consolidatedIndex)?.let { selectSubtitleTrack(it.groupIndex, it.trackIndex, persist) }
        }
    }

    fun selectAudioTrack(
        groupIndex: Int,
        trackIndex: Int,
        persist: Boolean = true,
    ) {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
        val trackSelector = player?.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
        val trackGroup =
            player
                ?.currentTracks
                ?.groups
                ?.getOrNull(groupIndex)
                ?.takeIf { trackIndex >= 0 && trackIndex < it.length }
        if (player != null && trackSelector != null && trackGroup != null) {
            val trackSelectionOverride =
                androidx.media3.common.TrackSelectionOverride(
                    trackGroup.mediaTrackGroup,
                    listOf(trackIndex),
                )

            trackSelector.parameters =
                trackSelector.parameters
                    .buildUpon()
                    .setOverrideForType(trackSelectionOverride)
                    .build()

            // Save the choice now. Persist the consolidated (flattened, cross-group) index, not the
            // in-group trackIndex: selectAudioTrack(consolidatedIndex) restores it, and that overload
            // indexes into getAudioTracks()'s flattened list. A pick of the profile's track languages
            // is not saved (persist false).
            if (persist) {
                val consolidatedIndex = getAudioTracks().indexOfFirst { it.groupIndex == groupIndex && it.trackIndex == trackIndex }
                savePosition(
                    player.currentPosition,
                    player.duration,
                    !player.isPlaying,
                    audioIndex = consolidatedIndex.takeIf { it >= 0 },
                )
            }
        }
    }

    fun selectSubtitleTrack(
        groupIndex: Int,
        trackIndex: Int,
        persist: Boolean = true,
    ) {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
        val trackSelector = player?.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
        val trackGroup =
            player
                ?.currentTracks
                ?.groups
                ?.getOrNull(groupIndex)
                ?.takeIf { trackIndex >= 0 && trackIndex < it.length }
        if (player != null && trackSelector != null && trackGroup != null) {
            val trackSelectionOverride =
                androidx.media3.common.TrackSelectionOverride(
                    trackGroup.mediaTrackGroup,
                    listOf(trackIndex),
                )

            trackSelector.parameters =
                trackSelector.parameters
                    .buildUpon()
                    // A prior disableSubtitles() ("Off", or a saved -1 restored at episode start)
                    // leaves TRACK_TYPE_TEXT disabled, and that flag wins over any override. Clear it,
                    // or picking a language does nothing.
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(trackSelectionOverride)
                    .build()

            // Save the choice now. Persist the consolidated index, not the in-group trackIndex:
            // selectSubtitleTrack(consolidatedIndex) restores it from getSubtitleTracks()'s flattened
            // list. A pick of the profile's track languages is not saved (persist false).
            if (persist) {
                val consolidatedIndex = getSubtitleTracks().indexOfFirst { it.groupIndex == groupIndex && it.trackIndex == trackIndex }
                savePosition(
                    player.currentPosition,
                    player.duration,
                    !player.isPlaying,
                    subtitleIndex = consolidatedIndex.takeIf { it >= 0 },
                )
            }
        }
    }

    /**
     * A new item starts on its own default tracks: the previous item's Subtitles Off and track
     * picks do not carry over. Its saved choice, if any, is restored after this. The same item
     * played again (Retry, a reconnect, a return from the screensaver) keeps the viewer's picks,
     * because those paths restore no saved choice. Media3 prefers [audioLanguages] (the profile's
     * track languages), else English, as before.
     */
    private fun resetTrackChoices(
        player: androidx.media3.exoplayer.ExoPlayer,
        audioLanguages: List<String>,
    ) {
        val trackSelector = player.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
        if (trackSelector != null) {
            trackSelector.parameters =
                trackSelector.parameters
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                    .clearOverrides()
                    .setPreferredAudioLanguages(
                        *audioLanguages.ifEmpty { listOf(PlayerConfigFactory.DEFAULT_AUDIO_LANGUAGE) }.toTypedArray(),
                    ).build()
        }
    }

    /** Subtitles off; [persist] false: not saved as the item's choice. */
    fun disableSubtitles(persist: Boolean = true) {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer
        val trackSelector = player?.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
        if (player != null && trackSelector != null) {
            trackSelector.parameters =
                trackSelector.parameters
                    .buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                    .build()

            // Save the choice now (-1 for disabled), unless the profile's track languages made it.
            if (persist) savePosition(player.currentPosition, player.duration, !player.isPlaying, subtitleIndex = -1)
        }
    }

    fun selectVideoQuality(
        groupIndex: Int,
        trackIndex: Int,
    ) {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer ?: return
        val trackSelector = player.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector ?: return

        val currentTracks = player.currentTracks
        if (groupIndex < 0 || groupIndex >= currentTracks.groups.size) return

        val trackGroup = currentTracks.groups[groupIndex]
        if (trackIndex < 0 || trackIndex >= trackGroup.length) return

        val trackSelectionOverride =
            androidx.media3.common.TrackSelectionOverride(
                trackGroup.mediaTrackGroup,
                listOf(trackIndex),
            )

        val parameters =
            trackSelector.parameters
                .buildUpon()
                .setOverrideForType(trackSelectionOverride)
                .build()

        trackSelector.parameters = parameters
    }

    fun enableAutoQuality() {
        val player = mediaSession?.player as? androidx.media3.exoplayer.ExoPlayer ?: return
        val trackSelector = player.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector ?: return

        val parameters =
            trackSelector.parameters
                .buildUpon()
                .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                .build()

        trackSelector.parameters = parameters
    }

    fun getPlayer(): androidx.media3.common.Player? = mediaSession?.player

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock =
                powerManager
                    .newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "StreamingPlayback:WakeLock",
                    ).apply {
                        setReferenceCounted(false)
                    }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
    }

    /**
     * The resource teardown (player, session, wake lock, scopes), out of [onDestroy] so
     * [stopAndRelease] can run it directly. [stopSelf] alone does not reliably trigger [onDestroy]
     * on a [androidx.media3.session.MediaSessionService]: its own session bookkeeping can keep the
     * service "needed" until the session is released (seen on device with zero binds). Calling this
     * directly frees the native decoder and renderer memory at once.
     *
     * Safe to call twice: [isReleased] makes the second call a no-op. A mediaSession null check
     * alone let a second call reach the companion `instance` / `instanceReady` update below and
     * fail a newer instance's deferred, which orphaned every later awaitInstance() caller. The
     * `instance === this` check there covers a different stale instance that races a newer one.
     */
    private fun releasePlayerAndSession() {
        if (isReleased) return
        isReleased = true
        // Each stage runs in its own try: a stage that throws (the native player.release(), say) is
        // recorded and the rest still run, so the wake lock, scope and singleton are never left
        // behind and teardown never crashes the app. See the next level rock solid resilience plan,
        // R-12.
        releaseStage("cancelRetries") {
            cancelPendingRetry()
            mainHandler.removeCallbacks(recycleHandler)
            mainHandler.removeCallbacks(recoveryExhaustedHandler)
            _playbackState.value = PlaybackState.Idle
            _newStreamStarting.value = true
        }
        releaseStage("nightAudioListener") {
            nightAudioPrefs?.unregisterOnSharedPreferenceChangeListener(nightAudioListener)
            nightAudioPrefs = null
        }
        val session = mediaSession
        releaseStage("finalSave") {
            session?.player?.let {
                if (it.isPlaying || it.playbackState == Player.STATE_READY) {
                    savePosition(it.currentPosition, it.duration, !it.isPlaying)
                }
            }
        }
        // mediaSession is assigned before playerListener / analyticsListener in initializePlayer(),
        // so a re-entrant release in that window sees a null listener: hence the ?.let on each.
        releaseStage("removeListeners") {
            session?.player?.let { player ->
                playerListener?.let { player.removeListener(it) }
                analyticsListener?.let { (player as? androidx.media3.exoplayer.ExoPlayer)?.removeAnalyticsListener(it) }
            }
        }
        releaseStage("releasePlayer") { session?.player?.release() }
        releaseStage("cancelStreamCalls") {
            NetworkModule.streamCalls.cancelAll()
        }
        releaseStage("releaseSession") { session?.release() }
        mediaSession = null
        releaseStage("releaseWakeLock") { releaseWakeLock() }
        wakeLock = null
        playerListener = null
        analyticsListener = null
        releaseStage("cancelScope") { serviceScope?.cancel() }
        serviceScope = null
        adaptiveLoadControl = null
        // NetworkMonitor is not released here: it is a process-wide singleton that EPG sync and
        // provider loading depend on. The publication step is synchronized on instanceLock, so a
        // concurrent awaitInstance() sees either the old instance and deferred or the reset ones,
        // never a mix.
        synchronized(instanceLock) {
            if (instance === this) {
                serviceStartRequested.set(false)
                instance = null
                // The collector feeding it died with serviceScope above, before it could see Idle.
                _nowPlaying.value = null
                _engineStream.value = EngineStream()
                // A caller suspended in awaitInstance() holds this deferred, not the field below,
                // so reassigning the field alone leaves it waiting for ever. completeExceptionally
                // is a no-op on a completed deferred. ServiceDestroyedException, not
                // CancellationException: see its KDoc.
                instanceReady.completeExceptionally(ServiceDestroyedException("StreamingPlaybackService destroyed"))
                // If Android recreates the service later in the same process (for example after
                // long standby), the next onCreate() needs a fresh deferred: complete() is a no-op
                // once completed, so awaitInstance() would return the destroyed instance for ever.
                instanceReady = kotlinx.coroutines.CompletableDeferred()
            }
            // else: a newer instance has published itself, and this stale teardown must not touch
            // it (see this function's KDoc).
        }
    }

    /** One step of [releasePlayerAndSession]: a failure is logged and recorded, never thrown. */
    private inline fun releaseStage(
        stage: String,
        block: () -> Unit,
    ) {
        try {
            block()
        } catch (e: Exception) {
            // cancellation-ok: not suspend code, runs on the main thread
            Log.e(TAG, "Teardown stage $stage failed", e)
            CrashLog.record("StreamingPlaybackService.release.$stage", e)
        }
    }

    override fun onDestroy() {
        releasePlayerAndSession()
        super.onDestroy()
    }

    private class PlayerListener(
        private val context: Context,
        private val onStateChanged: (PlaybackState) -> Unit,
        private val onWakeLockRequired: () -> Unit,
        private val player: Player,
        private val onPositionSave: ((Long, Long, Boolean, Int?, Int?) -> Unit)? = null,
        private val onStreamEndedOrError: (errorMessage: String?, httpStatus: Int?) -> Unit = { _, _ -> },
        private val onFinalError: (message: String, exception: Exception?) -> Unit = { _, _ -> },
        private val onAccountBusy: (httpStatus: Int) -> Unit = {},
        /**
         * A stream refused with 403 or 405: true when the service handles it (another login, or a
         * stop). The error holds the raw HTTP status; the flag is true after the first frame.
         */
        private val onLoginRefused: (httpStatus: Int, message: String, error: Exception, served: Boolean) -> Boolean =
            { _, _, _, _ -> false },
        private val isCatchup: () -> Boolean = { false },
        // DIAGNOSTIC (temporary): the clock time of playStream()'s start, so the first STATE_READY
        // can log prepare-to-ready latency.
        private val streamStartTimeMs: () -> Long = { 0L },
        private val onFirstFrame: () -> Unit = {},
        /** Every player error, before it is handled: for Diagnostics. */
        private val onError: (PlaybackException) -> Unit = {},
        /** A live HLS stream fell behind the server's window: play on from the live edge. */
        private val onBehindLiveWindow: () -> Unit = {},
        /** A live HLS stream the server can't serve: true when a fallback to MPEG-TS started. */
        private val onLiveHlsRefused: () -> Boolean = { false },
        /** Catch-up the server refused in its path form: true when the query form started. */
        private val onCatchupRefused: () -> Boolean = { false },
    ) : Player.Listener {
        private var isInErrorState = false
        private var errorHeldUntilReady = false
        private var renderedFirstFrame = false
        private val saveIntervalMs = POSITION_SAVE_INTERVAL_MS
        private var lastSavedPosition = -saveIntervalMs
        private var loggedFirstReady = false

        fun resetErrorState() {
            isInErrorState = false
            errorHeldUntilReady = false
            renderedFirstFrame = false
        }

        /** Holds an error the service set itself, so the player's IDLE after the stop doesn't replace it. */
        fun enterErrorState() {
            isInErrorState = true
            errorHeldUntilReady = false
        }

        /** Keeps the error on screen through a retry until the stream actually plays. */
        fun holdErrorUntilReady() {
            errorHeldUntilReady = true
        }

        // DIAGNOSTIC (temporary): rearm the STATE_READY timing log for the next stream.
        fun resetStartupTiming() {
            loggedFirstReady = false
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                if (!loggedFirstReady) {
                    loggedFirstReady = true
                    Log.i(TAG, "StartupTiming: STATE_READY at +${SystemClock.elapsedRealtime() - streamStartTimeMs()}ms")
                }
                val currentPosition = player.currentPosition
                val duration = player.duration
                val isPaused = !player.isPlaying

                // Save periodically while playing, and at once on a state change (pause included).
                if (kotlin.math.abs(currentPosition - lastSavedPosition) >= saveIntervalMs || isPaused) {
                    onPositionSave?.invoke(currentPosition, duration, isPaused, null, null)
                    lastSavedPosition = currentPosition
                }
            }

            updatePlaybackState()
        }

        override fun onPlayWhenReadyChanged(
            playWhenReady: Boolean,
            reason: Int,
        ) {
            super.onPlayWhenReadyChanged(playWhenReady, reason)
            if (playWhenReady) {
                onWakeLockRequired()
            }
            if (player.playbackState == Player.STATE_READY) {
                onPositionSave?.invoke(player.currentPosition, player.duration, !playWhenReady, null, null)
            }
            updatePlaybackState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                onWakeLockRequired()
            }
            if (player.playbackState == Player.STATE_READY) {
                onPositionSave?.invoke(player.currentPosition, player.duration, !isPlaying, null, null)
            }
            updatePlaybackState()
        }

        override fun onRenderedFirstFrame() {
            renderedFirstFrame = true
            onFirstFrame()
        }

        override fun onTracksChanged(tracks: Tracks) {
            val format = unplayableVideoFormat(tracks) ?: return
            Log.w(TAG, "No decoder for any video track (${format.codecs ?: format.sampleMimeType}) — stopping.")
            // Held like any error, so the player's IDLE after the stop doesn't replace it.
            isInErrorState = true
            errorHeldUntilReady = false
            onFinalError(context.getString(R.string.player_error_codec_unsupported_format, formatLabel(format)), null)
        }

        /** "Dolby Vision profile 5", or the codec and resolution ("HEVC 7680×4320"). */
        private fun formatLabel(format: Format): String =
            dolbyVisionProfile(format.codecs)?.let { context.getString(R.string.player_format_dolby_vision_profile, it) }
                ?: codecLabel(format)

        override fun onPlayerError(error: PlaybackException) {
            onError(error)
            // A connection slower than the stream: the player falls out of the HLS live window.
            // Media3's recovery is to play on from the live edge; no error, no retry count.
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                onBehindLiveWindow()
                return
            }
            isInErrorState = true
            errorHeldUntilReady = false
            val httpStatus =
                if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) extractHttpStatusCode(error) else null
            if (httpStatus != null && AccountBusy.isAccountBusy(httpStatus)) {
                onAccountBusy(httpStatus)
                return
            }
            // A live HLS stream the panel can't serve (no HLS, or broken HLS): the same channel as
            // MPEG-TS. See the mobile data playback plan → Phase 1.
            if (!renderedFirstFrame && isNotServed(error.errorCode, httpStatus) && onLiveHlsRefused()) {
                resetErrorState()
                return
            }
            // Catch-up the panel can't serve (outside the archive, a channel without one): no retry
            // will change that. See the catchup plan → "Facts measured".
            if (isCatchup() && !renderedFirstFrame && isNotServed(error.errorCode, httpStatus)) {
                // Some panels serve catch-up only in the query form: tried once before giving up.
                if (onCatchupRefused()) {
                    resetErrorState()
                    return
                }
                Log.w(TAG, "Catch-up unavailable (${error.errorCodeName}, HTTP $httpStatus) — not retrying.")
                onFinalError(context.getString(R.string.player_error_catchup_unavailable), error)
                return
            }
            val errorMessage = parsePlaybackError(error)
            if (httpStatus != null && onLoginRefused(httpStatus, errorMessage, httpCause(error), renderedFirstFrame)) return
            val formatSupport = (error as? ExoPlaybackException)?.rendererFormatSupport ?: C.FORMAT_HANDLED
            if (isFinalCodecError(error.errorCode, formatSupport, renderedFirstFrame)) {
                Log.w(TAG, "${error.errorCodeName} before the first frame, format support $formatSupport — not retrying.")
                onFinalError(errorMessage, error)
                return
            }
            onStreamEndedOrError(errorMessage, httpStatus)
        }

        private fun isNotServed(
            errorCode: Int,
            httpStatus: Int?,
        ): Boolean =
            (httpStatus != null && httpStatus in 400..499) ||
                errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED

        private fun parsePlaybackError(error: PlaybackException): String =
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                -> {
                    val format = (error as? ExoPlaybackException)?.rendererFormat
                    if (format != null) {
                        context.getString(R.string.player_error_codec_unsupported_format, formatLabel(format))
                    } else {
                        context.getString(R.string.player_error_format_unsupported)
                    }
                }

                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                -> {
                    context.getString(R.string.player_error_network_failed)
                }

                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                    val code = extractHttpStatusCode(error)
                    when (code) {
                        401 -> {
                            context.getString(R.string.player_error_http_401)
                        }

                        403 -> {
                            context.getString(R.string.player_error_http_403)
                        }

                        404 -> {
                            context.getString(R.string.player_error_http_404)
                        }

                        456, 458 -> {
                            context.getString(R.string.player_error_http_connection_limit_format, code)
                        }

                        502, 503, 504, in 520..527 -> {
                            context.getString(R.string.player_error_http_server_unavailable_format, code)
                        }

                        in 500..599 -> {
                            context.getString(R.string.player_error_http_server_error_format, code)
                        }

                        in 400..499 -> {
                            context.getString(R.string.player_error_http_access_denied_format, code)
                        }

                        else -> {
                            if (code !=
                                null
                            ) {
                                context.getString(R.string.player_error_http_unavailable_format, code)
                            } else {
                                context.getString(R.string.player_error_stream_unavailable)
                            }
                        }
                    }
                }

                PlaybackException.ERROR_CODE_TIMEOUT -> {
                    context.getString(R.string.player_error_playback_timeout)
                }

                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                -> {
                    context.getString(R.string.player_error_stream_not_found)
                }

                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                -> {
                    context.getString(R.string.player_error_invalid_stream_format)
                }

                else -> {
                    context.getString(R.string.player_error_generic_format, error.errorCodeName)
                }
            }

        /** The cause with the HTTP status ("Response code: 405"), for a Nerd's raw line; else [error]. */
        private fun httpCause(error: PlaybackException): Exception =
            generateSequence(error.cause) { it.cause }
                .filterIsInstance<Exception>()
                .firstOrNull { HTTP_STATUS_REGEX.containsMatchIn(it.message.orEmpty()) }
                ?: error

        private fun extractHttpStatusCode(error: PlaybackException): Int? {
            var cause: Throwable? = error.cause
            while (cause != null) {
                val match = HTTP_STATUS_REGEX.find(cause.message ?: "")
                if (match != null) return match.groupValues[1].toIntOrNull()
                cause = cause.cause
            }
            return null
        }

        companion object {
            // Compiled once, not on every error event.
            private val HTTP_STATUS_REGEX = Regex("Response code: (\\d{3})")
        }

        private fun updatePlaybackState() {
            if (isInErrorState) {
                if (!errorHeldUntilReady || player.playbackState != Player.STATE_READY) return
                isInErrorState = false
                errorHeldUntilReady = false
            }

            val state =
                when (player.playbackState) {
                    Player.STATE_IDLE -> {
                        PlaybackState.Idle
                    }

                    Player.STATE_BUFFERING -> {
                        PlaybackState.Buffering
                    }

                    Player.STATE_READY -> {
                        if (player.playWhenReady) {
                            PlaybackState.Playing(
                                position = player.currentPosition,
                                duration = player.duration.coerceAtLeast(0L),
                            )
                        } else {
                            PlaybackState.Paused(
                                position = player.currentPosition,
                                duration = player.duration.coerceAtLeast(0L),
                            )
                        }
                    }

                    Player.STATE_ENDED -> {
                        onStreamEndedOrError(null, null)
                        return
                    }

                    else -> {
                        PlaybackState.Idle
                    }
                }
            onStateChanged(state)
        }
    }

    private class PerformanceAnalyticsListener(
        private val onMetricsUpdate: (droppedFrames: Long, totalFrames: Long) -> Unit,
        private val onRebuffer: (count: Int, totalTimeMs: Long) -> Unit,
        private val onExhaustionRebuffer: (count: Int) -> Unit,
        private val onBandwidthUpdate: (bitrateEstimate: Long) -> Unit,
        private val onQualitySwitch: (count: Int) -> Unit,
        private val onDroppedFpsUpdate: (droppedFps: Float) -> Unit,
        private val onRecentDropRateUpdate: (dropRatePercent: Float) -> Unit,
    ) : androidx.media3.exoplayer.analytics.AnalyticsListener {
        private var droppedFrames = 0L
        private var totalFrames = 0L
        private var rebufferCount = 0
        private var exhaustionRebufferCount = 0
        private var totalRebufferTimeMs = 0L
        private var rebufferStartTimeMs = 0L
        private var wasPlaying = false
        private var seekPending = false
        private var qualitySwitchCount = 0
        private var lastVideoHeight = -1

        private var fpsLastTimeMs = 0L
        private var fpsLastFrameCount = 0L
        private var fpsLastDroppedFrameCount = 0L

        /** Per-second (rendered, dropped) samples, trimmed to the last [RECENT_WINDOW_SAMPLES]. */
        private val recentSamples = ArrayDeque<Pair<Long, Long>>()

        // playStream() zeroes the published counters on every channel switch, but this listener
        // lives for the whole service. Without a reset here, the next rebuffer publishes a stale
        // session-wide count in one jump and trips the exhaustion-toast threshold.
        fun reset() {
            droppedFrames = 0L
            totalFrames = 0L
            rebufferCount = 0
            exhaustionRebufferCount = 0
            totalRebufferTimeMs = 0L
            rebufferStartTimeMs = 0L
            wasPlaying = false
            seekPending = false
            qualitySwitchCount = 0
            lastVideoHeight = -1
            fpsLastTimeMs = 0L
            fpsLastFrameCount = 0L
            fpsLastDroppedFrameCount = 0L
            recentSamples.clear()
            onRecentDropRateUpdate(0f)
        }

        override fun onVideoFrameProcessingOffset(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            totalProcessingOffsetUs: Long,
            frameCount: Int,
        ) {
            totalFrames += frameCount
            val currentTime = SystemClock.elapsedRealtime()
            if (fpsLastTimeMs == 0L) {
                fpsLastTimeMs = currentTime
                fpsLastFrameCount = totalFrames
                fpsLastDroppedFrameCount = droppedFrames
            } else {
                val delta = currentTime - fpsLastTimeMs
                if (delta >= 1000) {
                    val frames = totalFrames - fpsLastFrameCount
                    val dropped = droppedFrames - fpsLastDroppedFrameCount
                    val droppedFps = (dropped * 1000f) / delta
                    onDroppedFpsUpdate(droppedFps)

                    recentSamples.addLast(frames to dropped)
                    while (recentSamples.size > RECENT_WINDOW_SAMPLES) recentSamples.removeFirst()
                    val windowFrames = recentSamples.sumOf { it.first }
                    val windowDropped = recentSamples.sumOf { it.second }
                    onRecentDropRateUpdate(
                        if (windowFrames > 0) (windowDropped * 100f) / windowFrames else 0f,
                    )

                    fpsLastTimeMs = currentTime
                    fpsLastFrameCount = totalFrames
                    fpsLastDroppedFrameCount = droppedFrames
                }
            }
        }

        override fun onDroppedVideoFrames(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long,
        ) {
            this.droppedFrames += droppedFrames
            onMetricsUpdate(this.droppedFrames, totalFrames)
        }

        override fun onPositionDiscontinuity(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                seekPending = true
            }
        }

        override fun onPlaybackStateChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            state: Int,
        ) {
            when (state) {
                Player.STATE_BUFFERING -> {
                    if (wasPlaying) {
                        rebufferCount++
                        rebufferStartTimeMs = SystemClock.elapsedRealtime()
                        if (!seekPending) {
                            exhaustionRebufferCount++
                            onExhaustionRebuffer(exhaustionRebufferCount)
                        }
                    }
                    seekPending = false
                }

                Player.STATE_READY -> {
                    seekPending = false
                    if (rebufferStartTimeMs > 0) {
                        totalRebufferTimeMs += SystemClock.elapsedRealtime() - rebufferStartTimeMs
                        rebufferStartTimeMs = 0L
                        onRebuffer(rebufferCount, totalRebufferTimeMs)
                    }
                    wasPlaying = true
                }

                Player.STATE_IDLE, Player.STATE_ENDED -> {
                    wasPlaying = false
                    seekPending = false
                    rebufferStartTimeMs = 0L
                }
            }

            // Feed the health monitor on every state change of a Live TV stream. Not for VOD, and
            // not right after a seek.
            val service = instance
            val player = service?.getPlayer()
            val isLive = service?._currentMetadata?.value?.isLive == true
            if (service != null && player != null && isLive && !service.isWithinSeekGrace()) {
                service.healthMonitor?.updateMetrics(
                    droppedFramesPerSecond = service._measuredDroppedFps.value,
                    stallReason = null, // the clock-driven health loop finds stalls
                )
            }
        }

        override fun onBandwidthEstimate(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long,
        ) {
            onBandwidthUpdate(bitrateEstimate)
        }

        override fun onDownstreamFormatChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
        ) {
            if (mediaLoadData.trackType == androidx.media3.common.C.TRACK_TYPE_VIDEO) {
                val newHeight = mediaLoadData.trackFormat?.height ?: return
                if (lastVideoHeight > 0 && newHeight != lastVideoHeight) {
                    qualitySwitchCount++
                    onQualitySwitch(qualitySwitchCount)
                }
                lastVideoHeight = newHeight
            }
        }

        private companion object {
            /** One sample per second, so this is a ~10s trailing window. */
            const val RECENT_WINDOW_SAMPLES = 10
        }
    }

    companion object {
        private const val TAG = "StreamingPlaybackService"
        private const val MAX_LIVE_RETRIES = 3
        private const val LIVE_RETRY_BASE_DELAY_MS = 2000L
        private const val MAX_VOD_RETRIES = 3
        private const val VOD_RETRY_BASE_DELAY_MS = 3000L
        private const val SEEK_HEALTH_GRACE_MS = 6000L

        /** A wait during playback shorter than this is not recorded in Diagnostics. */
        private const val STREAM_WAIT_LOG_MS = 1000L

        /** How many causes of a stream error its Diagnostics entry lists. */
        private const val STREAM_ERROR_CAUSES = 4

        /** How long a paused film keeps its connection: Xtream counts it as a stream meanwhile. */
        private const val PAUSED_RELEASE_MS = 5 * 60_000L
        private const val SEAMLESS_RECYCLE_GRACE_MS = 7000L
        private const val POSITION_SAVE_INTERVAL_MS = 10_000L
        private const val AWAIT_INSTANCE_TIMEOUT_MS = 10_000L
        private const val POSITION_SAVE_BUFFER = 16

        // Guards `instance` / `instanceReady` publication as one unit. Today every call site runs
        // on Main, which already serialises them, but nothing enforces that. A caller on another
        // dispatcher could capture the old `instanceReady` as teardown swaps it and fail with a
        // stale ServiceDestroyedException.
        private val instanceLock = Any()

        @Volatile
        private var instance: StreamingPlaybackService? = null

        @Volatile
        private var instanceReady = kotlinx.coroutines.CompletableDeferred<StreamingPlaybackService>()

        // Guards startService() against a second call for the same generation of the service. Owned
        // here, not by callers: getInstance() == null can mean "never started", "starting" (the
        // startService() -> onCreate() gap is tens to hundreds of ms) or "just died", and a caller
        // cannot tell them apart. Only this class knows when to release the claim: when
        // releasePlayerAndSession() tears the instance down.
        private val serviceStartRequested =
            java.util.concurrent.atomic
                .AtomicBoolean(false)

        fun getInstance(): StreamingPlaybackService? = instance

        private val _publishCount = MutableStateFlow(0)

        /**
         * Goes up each time a service publishes itself with a new player: a new instance (TV Home
         * and back, a new film) or a start after [stopAndRelease]. A screen that keeps the player,
         * its view or its states keys on it, or it stays with the player of the old instance.
         */
        val publishCount: StateFlow<Int> = _publishCount.asStateFlow()

        /**
         * Loads the FFmpeg native library, which [initializePlayer] checks on the main thread from
         * onCreate. Call it off the main thread at app start: loading reads disk, and later checks
         * are cached. See the next level rock solid resilience plan, R-28.
         */
        fun warmUp() {
            Log.i(TAG, "FFmpeg library warmed up: ${FfmpegLibrary.isAvailable()}")
        }

        private val _nowPlaying = MutableStateFlow<NowPlayingSnapshot?>(null)

        /**
         * What is playing on this device, null when nothing is — process-wide, so it outlives
         * service instances. Live sync's "now playing" publisher (core:ui) collects it: this
         * module can't depend on sync. See the live sync now playing plan.
         */
        val nowPlaying: StateFlow<NowPlayingSnapshot?> = _nowPlaying.asStateFlow()

        private val _engineStream = MutableStateFlow(EngineStream())

        /**
         * The stream the engine has now and its state — process-wide, so it outlives service
         * instances. The Live TV loader reads it to start its Recent delay only once the channel
         * shows a picture (UX audit fixes plan, UX-D3).
         */
        val engineStream: StateFlow<EngineStream> = _engineStream.asStateFlow()

        // No replay: a save nobody collects (no player screen on screen) is dropped, never handed
        // to the next screen. DROP_OLDEST so the main-thread tryEmit never fails or blocks.
        private val _positionSaves =
            MutableSharedFlow<PositionSave>(extraBufferCapacity = POSITION_SAVE_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        /**
         * Positions and track choices the playing session wants saved. Process-wide, so the player
         * screen keeps receiving them after the service is destroyed and started again (TV Home and
         * return, or the first playback after a cold start, when the screen composes before the
         * service exists). See the next level rock solid resilience plan, R-04.
         */
        val positionSaves: SharedFlow<PositionSave> = _positionSaves.asSharedFlow()

        /** Atomically claims the right to call startService(). Returns false if already claimed. */
        fun tryClaimStart(): Boolean = serviceStartRequested.compareAndSet(false, true)

        // Bounded, so a caller never suspends for ever if the service fails to start. The deferred
        // is read under instanceLock and awaited outside it (a lock cannot be held across a
        // suspension), so this never awaits a stale deferred caught in a teardown swap.
        suspend fun awaitInstance(): StreamingPlaybackService {
            val deferred = synchronized(instanceLock) { instanceReady }
            return kotlinx.coroutines.withTimeout(AWAIT_INSTANCE_TIMEOUT_MS) { deferred.await() }
        }

        /**
         * [awaitInstance], or null when the service did not come up in time or was torn down while
         * waiting. Composition-scoped effects must use this: a [ServiceDestroyedException] that
         * escapes a `LaunchedEffect` crashes the app. Real cancellation still propagates. See the
         * rock solid stability resilience plan, F-03.
         */
        suspend fun awaitInstanceOrNull(): StreamingPlaybackService? =
            try {
                awaitInstance()
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                null
            } catch (e: ServiceDestroyedException) {
                null
            }

        fun getPlaybackState(service: StreamingPlaybackService): StateFlow<PlaybackState> = service.playbackState

        fun getCurrentMetadata(service: StreamingPlaybackService): StateFlow<PlayerMetadata> = service.currentMetadata

        /** A player's id in logs: the one Media3 writes in its "ExoPlayerImpl Init/Release" lines. */
        fun playerId(player: Any?): String = player?.let { Integer.toHexString(System.identityHashCode(it)) } ?: "none"
    }
}
