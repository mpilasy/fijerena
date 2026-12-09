package org.njarasoa.fijerena.core.network.jellyfin

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.njarasoa.fijerena.core.player.config.NetworkType
import org.njarasoa.fijerena.core.player.network.NetworkMonitor

/** The highest bitrate the app lets Jellyfin send, and the limit when the line was not measured. */
const val JELLYFIN_MAX_BITRATE = 140_000_000L

/** The lowest limit: below it, Jellyfin's transcode looks too poor. */
internal const val JELLYFIN_MIN_BITRATE = 1_500_000L

/** One read of Jellyfin's speed test: the bytes read and the time from the request to the last byte. */
data class BitrateSample(
    val bytes: Long,
    val elapsedMs: Long,
) {
    val bitsPerSecond: Long get() = bytes * BITS_PER_BYTE * MS_PER_S / elapsedMs.coerceAtLeast(1)

    private companion object {
        const val BITS_PER_BYTE = 8
        const val MS_PER_S = 1_000
    }
}

/**
 * The MaxStreamingBitrate for a measured line: 70% of [bitsPerSecond], between [JELLYFIN_MIN_BITRATE]
 * and [JELLYFIN_MAX_BITRATE]. Unmeasured (null): [JELLYFIN_MAX_BITRATE], as before the test existed.
 */
internal fun jellyfinBitrateLimit(bitsPerSecond: Long?): Long =
    if (bitsPerSecond == null) {
        JELLYFIN_MAX_BITRATE
    } else {
        (bitsPerSecond * LIMIT_PERCENT / 100).coerceIn(JELLYFIN_MIN_BITRATE, JELLYFIN_MAX_BITRATE)
    }

private const val LIMIT_PERCENT = 70

/**
 * The bitrate limit of one Jellyfin source, from its speed test (`/Playback/BitrateTest`), as the
 * official Jellyfin clients do. A first read of 500 KB; when that takes less than a second, a second
 * read of 3 MB, which measures a fast line better. Each read stops after [READ_DEADLINE_MS]: the bytes
 * read until then still measure a slow line. The limit is kept for [CACHE_MS] on the same network
 * type, so the next film or a resume does not test again. A failed test gives [JELLYFIN_MAX_BITRATE]
 * and is not kept.
 *
 * A short read ends before the connection reaches full speed: on a wired TV the 3 MB read (the server
 * sends 4 MB) measured 95 Mbps and the 4K HDR film was transcoded. So when the second read also takes
 * less than a second, and not on mobile data, a third read of 10 MB (16 MB sent) for at most
 * [THIRD_READ_DEADLINE_MS] sets the limit.
 */
internal class JellyfinBitrateEstimator(
    private val test: suspend (sizeBytes: Int, deadlineMs: Long) -> BitrateSample?,
    private val networkType: () -> NetworkType = { NetworkMonitor.networkType.value },
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private class Kept(
        val type: NetworkType,
        val atMs: Long,
        val limit: Long,
    )

    private val mutex = Mutex()
    private var kept: Kept? = null

    suspend fun limit(): Long =
        mutex.withLock {
            val type = networkType()
            kept?.takeIf { it.type == type && nowMs() - it.atMs < CACHE_MS }?.let { return it.limit }
            val measured = measure(type)
            val limit = jellyfinBitrateLimit(measured)
            Log.i(TAG, "Line ${measured?.let { it / BPS_PER_MBPS } ?: "not measured"} Mbps ($type), limit ${limit / BPS_PER_MBPS} Mbps")
            kept = if (measured != null) Kept(type, nowMs(), limit) else null
            limit
        }

    private suspend fun measure(type: NetworkType): Long? {
        val first = test(FIRST_BYTES, READ_DEADLINE_MS) ?: return null
        if (first.elapsedMs >= NEXT_READ_BELOW_MS) return first.bitsPerSecond
        val second = test(SECOND_BYTES, READ_DEADLINE_MS) ?: return first.bitsPerSecond
        if (second.elapsedMs >= NEXT_READ_BELOW_MS || type == NetworkType.CELLULAR) return second.bitsPerSecond
        return (test(THIRD_BYTES, THIRD_READ_DEADLINE_MS) ?: second).bitsPerSecond
    }

    companion object {
        const val FIRST_BYTES = 500_000
        const val SECOND_BYTES = 3_000_000
        const val THIRD_BYTES = 10_000_000
        const val READ_DEADLINE_MS = 2_000L
        const val THIRD_READ_DEADLINE_MS = 1_000L
        const val NEXT_READ_BELOW_MS = 1_000L
        const val CACHE_MS = 10 * 60_000L
        private const val TAG = "JellyfinBitrate"
        private const val BPS_PER_MBPS = 1_000_000
    }
}
