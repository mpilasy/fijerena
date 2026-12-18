package org.njarasoa.fijerena.core.player.config

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator
import org.njarasoa.fijerena.core.player.network.NetworkMonitor
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min

/**
 * A delegating [LoadControl] that swaps the inner [DefaultLoadControl] when the network type or
 * the content type changes, sharing a single [DefaultAllocator] across swaps to avoid memory churn.
 */
@OptIn(UnstableApi::class)
class AdaptiveLoadControl(
    private var contentType: PlayerConfigFactory.ContentType,
    private val cellularLiveMultiplier: Float = 1.0f,
    private val cellularVodMultiplier: Float = 1.0f,
    // From NetworkBufferProfile.vodTargetBufferBytes(largeMemoryClass, totalRamBytes) — the device-scaled cap.
    private val vodTargetBufferBytes: Int = NetworkBufferProfile.VOD_TARGET_BUFFER_BYTES,
    private val liveTargetBufferBytes: Int = NetworkBufferProfile.LIVE_TARGET_BUFFER_BYTES,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) : LoadControl {
    private val sharedAllocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)

    // Written on Main only.
    private var networkType: NetworkType = NetworkMonitor.currentNetworkType

    // DefaultLoadControl keeps per-player state that onPrepared() sets up and that
    // shouldContinueLoading()/shouldStartPlayback()/onTracksSelected() read (checkNotNull). A
    // freshly built delegate has no such state, so its first use before onPrepared() throws a
    // NullPointerException. The cached calls below bring a new delegate up to the same state.
    // Read and written on the playback thread only.
    private var lastPreparedPlayerId: PlayerId? = null
    private var lastTracksSelected: TracksSelectedCall? = null

    // A swap has two threads: Main builds the new delegate and puts it here; the playback thread
    // takes it in install(), replays the cached calls on it, and only then uses it. So the
    // playback thread never uses a delegate that has not had onPrepared().
    private val pending = AtomicReference<Delegate?>(null)

    // The delegate in use. Written on the playback thread only (after construction); volatile for
    // the reads on Main in startThresholdMs().
    @Volatile
    private var current: Delegate = buildDelegate(networkType, contentType)

    // True when the byte cap stopped loading. Loading starts again below the minimum buffer, as in
    // DefaultLoadControl. Playback thread only.
    private var stoppedBySize = false

    // Film stalls in this load that playback came back from. Each one doubles the wait after the
    // next stall, so a line that cannot keep up stops less often for longer, not often for short.
    // Written on the playback thread; volatile for the read on Main in startThresholdMs().
    @Volatile
    private var recoveredStalls = 0

    // When playback last came back from a film stall, and whether a stall is being waited out now.
    // Playback thread only.
    private var lastRecoveryMs = 0L
    private var waitingOutStall = false

    /**
     * Video, ms, the player holds before it plays: at a start or after a seek, or after a stall
     * ([rebuffering]). For the Nerd's buffering line; the size cap can start playback sooner.
     * Uses the newest delegate, also when the playback thread has not installed it yet.
     */
    fun startThresholdMs(rebuffering: Boolean): Int {
        val delegate = pending.get() ?: current
        return if (rebuffering) rebufferWaitMs(delegate) else delegate.durations.playbackMs
    }

    private fun rebufferWaitMs(delegate: Delegate): Int =
        if (delegate.isVod) {
            escalatedRebufferMs(delegate.durations.rebufferMs, recoveredStalls)
        } else {
            delegate.durations.rebufferMs
        }

    fun updateForNetwork(networkType: NetworkType) {
        this.networkType = networkType
        pending.set(buildDelegate(networkType, contentType))
    }

    fun updateContentType(contentType: PlayerConfigFactory.ContentType) {
        this.contentType = contentType
        pending.set(buildDelegate(networkType, contentType))
    }

    /**
     * Installs a pending delegate. Call it on the playback thread before each use of the delegate's
     * per-player state. With [replay], it first gives the new delegate the cached onPrepared and
     * onTracksSelected calls (Media3 asserts that onPrepared runs on the playback thread).
     */
    private fun install(replay: Boolean = true) {
        val next = pending.getAndSet(null) ?: return
        if (replay) {
            lastPreparedPlayerId?.let { next.control.onPrepared(it) }
            lastTracksSelected?.let { (parameters, trackGroups, trackSelections) ->
                next.control.onTracksSelected(parameters, trackGroups, trackSelections)
            }
        }
        stoppedBySize = false
        current = next
    }

    private data class TracksSelectedCall(
        val parameters: LoadControl.Parameters,
        val trackGroups: TrackGroupArray,
        val trackSelections: Array<out ExoTrackSelection?>,
    )

    private class Delegate(
        val control: DefaultLoadControl,
        val durations: BufferDurations,
        val targetBufferBytes: Int,
        val prioritizeTimeOverSize: Boolean,
        val isVod: Boolean,
    )

    private fun buildDelegate(
        networkType: NetworkType,
        contentType: PlayerConfigFactory.ContentType,
    ): Delegate {
        // WIFI and UNKNOWN both use the WiFi profile, as NetworkMonitor's own default
        // (currentNetworkType starts as WIFI; UNKNOWN only follows an explicit network loss).
        // Written per branch, not as an `else`, so the mapping stays clear.
        val durations =
            when (networkType) {
                NetworkType.CELLULAR -> {
                    when (contentType) {
                        PlayerConfigFactory.ContentType.LIVE_TV -> {
                            BufferDurations(
                                NetworkBufferProfile.getCellularLiveMinBuffer(cellularLiveMultiplier),
                                NetworkBufferProfile.getCellularLiveMaxBuffer(cellularLiveMultiplier),
                                NetworkBufferProfile.getCellularLivePlayback(cellularLiveMultiplier),
                                NetworkBufferProfile.getCellularLiveRebuffer(cellularLiveMultiplier),
                                NetworkBufferProfile.CELLULAR_LIVE_BACK_BUFFER_MS,
                            )
                        }

                        PlayerConfigFactory.ContentType.VOD -> {
                            BufferDurations(
                                NetworkBufferProfile.getCellularVodMinBuffer(cellularVodMultiplier),
                                NetworkBufferProfile.getCellularVodMaxBuffer(cellularVodMultiplier),
                                NetworkBufferProfile.getCellularVodPlayback(cellularVodMultiplier),
                                NetworkBufferProfile.getCellularVodRebuffer(cellularVodMultiplier),
                                NetworkBufferProfile.CELLULAR_VOD_BACK_BUFFER_MS,
                            )
                        }
                    }
                }

                NetworkType.WIFI, NetworkType.UNKNOWN -> {
                    when (contentType) {
                        PlayerConfigFactory.ContentType.LIVE_TV -> {
                            BufferDurations(
                                NetworkBufferProfile.WIFI_LIVE_MIN_BUFFER_MS,
                                NetworkBufferProfile.WIFI_LIVE_MAX_BUFFER_MS,
                                NetworkBufferProfile.WIFI_LIVE_PLAYBACK_MS,
                                NetworkBufferProfile.WIFI_LIVE_REBUFFER_MS,
                                NetworkBufferProfile.WIFI_LIVE_BACK_BUFFER_MS,
                            )
                        }

                        PlayerConfigFactory.ContentType.VOD -> {
                            BufferDurations(
                                NetworkBufferProfile.WIFI_VOD_MIN_BUFFER_MS,
                                NetworkBufferProfile.WIFI_VOD_MAX_BUFFER_MS,
                                NetworkBufferProfile.WIFI_VOD_PLAYBACK_MS,
                                NetworkBufferProfile.WIFI_VOD_REBUFFER_MS,
                                NetworkBufferProfile.WIFI_VOD_BACK_BUFFER_MS,
                            )
                        }
                    }
                }
            }

        val targetBufferBytes =
            when (contentType) {
                PlayerConfigFactory.ContentType.LIVE_TV -> liveTargetBufferBytes
                PlayerConfigFactory.ContentType.VOD -> vodTargetBufferBytes
            }

        // VOD puts the size cap before the time target (see
        // NetworkBufferProfile.VOD_TARGET_BUFFER_BYTES's KDoc) to bound native memory on
        // high-bitrate 4K VOD. LIVE_TV needs the opposite: a smooth live handover depends on its
        // time targets (15-50 s by network), but the small byte cap cut buffering short on
        // high-bitrate streams (16 MB fills in ~3-5 s at 25-40 Mbps 4K), which stalled again and
        // again until recovery ran out. Time first for LIVE_TV only, with the larger cap below.
        val prioritizeTimeOverSize = contentType == PlayerConfigFactory.ContentType.LIVE_TV

        val control =
            DefaultLoadControl
                .Builder()
                .setAllocator(sharedAllocator)
                .setBufferDurationsMs(durations.minBufferMs, durations.maxBufferMs, durations.playbackMs, durations.rebufferMs)
                .setTargetBufferBytes(targetBufferBytes)
                .setBackBuffer(durations.backBufferMs, true)
                .setPrioritizeTimeOverSizeThresholds(prioritizeTimeOverSize)
                .build()
        return Delegate(
            control,
            durations,
            targetBufferBytes,
            prioritizeTimeOverSize,
            isVod = contentType == PlayerConfigFactory.ContentType.VOD,
        )
    }

    private data class BufferDurations(
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val playbackMs: Int,
        val rebufferMs: Int,
        val backBufferMs: Int,
    )

    // Media3 never calls the deprecated methods; they forward to the delegate in use.
    @Suppress("DEPRECATION")
    @Deprecated("Use onPrepared(PlayerId) instead")
    override fun onPrepared() {
        current.control.onPrepared()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Use onStopped(PlayerId) instead")
    override fun onStopped() {
        current.control.onStopped()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Use onReleased(PlayerId) instead")
    override fun onReleased() {
        current.control.onReleased()
    }

    override fun onPrepared(playerId: PlayerId) {
        // No replay: this call prepares the new delegate, and Media3 calls onTracksSelected next.
        install(replay = false)
        stoppedBySize = false
        // A new film starts with the normal buffer again (the memory guard lasts one load).
        lowMemory = false
        recoveredStalls = 0
        waitingOutStall = false
        lastPreparedPlayerId = playerId
        current.control.onPrepared(playerId)
    }

    override fun onStopped(playerId: PlayerId) {
        // Install first, so that the delegate in use holds the player and resets the allocator.
        install()
        // A stopped player has no state in the delegate, so a later swap must not replay it.
        lastPreparedPlayerId = null
        lastTracksSelected = null
        current.control.onStopped(playerId)
    }

    override fun onReleased(playerId: PlayerId) {
        install()
        // This also stops pinning the released player's TrackGroupArray/ExoTrackSelection objects.
        lastPreparedPlayerId = null
        lastTracksSelected = null
        current.control.onReleased(playerId)
    }

    // The allocator every delegate is built with: one pool for the player across swaps. Media3
    // calls this once, on the app thread, when it builds the player.
    override fun getAllocator(playerId: PlayerId): Allocator = sharedAllocator

    // The back buffer calls read only the delegate's settings, not its per-player state, and
    // Media3 makes one of them on the app thread, so they do not install.
    @Suppress("DEPRECATION")
    @Deprecated("Use getBackBufferDurationUs(PlayerId) instead")
    override fun getBackBufferDurationUs(): Long = current.control.backBufferDurationUs

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = current.control.getBackBufferDurationUs(playerId)

    @Suppress("DEPRECATION")
    @Deprecated("Use retainBackBufferFromKeyframe(PlayerId) instead")
    override fun retainBackBufferFromKeyframe(): Boolean = current.control.retainBackBufferFromKeyframe()

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = current.control.retainBackBufferFromKeyframe(playerId)

    // The byte cap. DefaultLoadControl counts a player's bytes only through the allocator that its
    // own getAllocator(playerId) gives. We give the shared allocator instead (Media3 takes the
    // allocator once, so a delegate's own allocator would stay with the first delegate after a
    // swap), so the delegate's count stays 0 and its cap never trips. We apply the cap here with
    // the shared allocator's total: for our one player it is the same number, and it survives a
    // swap. These are DefaultLoadControl's size rules; the delegate applies the time rules.
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        install()
        val delegate = current
        val loading = delegate.control.shouldContinueLoading(parameters)
        val sizeReached = sizeReached(delegate)
        var minBufferUs = Util.msToUs(delegate.durations.minBufferMs.toLong())
        if (parameters.playbackSpeed > 1) {
            minBufferUs =
                min(
                    Util.getMediaDurationForPlayoutDuration(minBufferUs, parameters.playbackSpeed),
                    Util.msToUs(delegate.durations.maxBufferMs.toLong()),
                )
        }
        minBufferUs = max(minBufferUs, MIN_BUFFER_FLOOR_US)
        if (parameters.bufferedDurationUs < minBufferUs) {
            stoppedBySize = sizeReached && !delegate.prioritizeTimeOverSize
        } else if (sizeReached) {
            stoppedBySize = true
        }
        if (stopsForLowMemory(lowMemory, parameters.bufferedDurationUs, minBufferUs)) return false
        return loading && !stoppedBySize
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        install()
        val delegate = current
        val sizeStart = !delegate.prioritizeTimeOverSize && sizeReached(delegate)
        if (!(parameters.rebuffering && delegate.isVod)) {
            return delegate.control.shouldStartPlayback(parameters) || sizeStart
        }
        // A film after a stall: the delegate's rule, with the wait made longer by earlier stalls.
        // A stall that comes long after the last one starts again from the base wait: one Wi-Fi dip
        // must not keep the long wait for the rest of the film.
        if (!waitingOutStall) {
            waitingOutStall = true
            if (nowMs() - lastRecoveryMs >= STALL_MEMORY_MS) recoveredStalls = 0
        }
        val bufferedUs = Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed)
        val start = bufferedUs >= Util.msToUs(rebufferWaitMs(delegate).toLong()) || sizeStart
        if (start) {
            recoveredStalls++
            lastRecoveryMs = nowMs()
            waitingOutStall = false
        }
        return start
    }

    private fun sizeReached(delegate: Delegate): Boolean = sharedAllocator.totalBytesAllocated >= delegate.targetBufferBytes

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) {
        install()
        lastTracksSelected = TracksSelectedCall(parameters, trackGroups, trackSelections)
        current.control.onTracksSelected(parameters, trackGroups, trackSelections)
    }

    companion object {
        // DefaultLoadControl's floor, so that playback cannot get stuck on a tiny minimum buffer.
        private const val MIN_BUFFER_FLOOR_US = 500_000L

        // The longest wait after a film stall, ms. Product X's mpv waits 1 s every time; a slow
        // line then stops every few seconds.
        internal const val MAX_VOD_REBUFFER_MS = 6_000

        /** The wait after a film stall: [baseMs], doubled for each earlier stall, at most [MAX_VOD_REBUFFER_MS]. */
        internal fun escalatedRebufferMs(
            baseMs: Int,
            recoveredStalls: Int,
        ): Int {
            if (recoveredStalls <= 0) return baseMs
            val doubled = baseMs.toLong() shl min(recoveredStalls, MAX_DOUBLINGS)
            return min(doubled, MAX_VOD_REBUFFER_MS.toLong()).toInt().coerceAtLeast(baseMs)
        }

        private const val MAX_DOUBLINGS = 8

        // A film that played this long, ms, since its last stall waits the base time again.
        internal const val STALL_MEMORY_MS = 120_000L

        @Volatile
        private var lowMemory = false

        /**
         * Android asked for memory back (`onTrimMemory`, RUNNING_LOW or worse). From now until the
         * next load, the player reads ahead no further than the minimum buffer. ExoPlayer cannot
         * give back what it holds, so this stops the buffer growing into an out-of-memory kill.
         * Product X does the same for mpv (its cache drops to 24 MiB until the next load).
         */
        fun onLowMemory() {
            lowMemory = true
        }

        internal fun stopsForLowMemory(
            low: Boolean,
            bufferedUs: Long,
            minBufferUs: Long,
        ): Boolean = low && bufferedUs >= minBufferUs
    }
}
