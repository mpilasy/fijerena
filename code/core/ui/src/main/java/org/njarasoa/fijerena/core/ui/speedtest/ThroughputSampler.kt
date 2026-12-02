package org.njarasoa.fijerena.core.ui.speedtest

/**
 * Collects (time, total bytes) samples of one download and reports its rates in bits per second
 * (Device Info's internet speed test). Times are milliseconds from the first byte. Pure, for tests.
 */
class ThroughputSampler {
    private val times = ArrayList<Long>()
    private val totals = ArrayList<Long>()

    /** Records that [totalBytes] had arrived [timeMs] after the first byte. Times only grow. */
    fun add(
        timeMs: Long,
        totalBytes: Long,
    ) {
        times += timeMs
        totals += totalBytes
    }

    /** Bytes received so far. */
    val bytes: Long get() = totals.lastOrNull() ?: 0L

    /** Time from the first byte to the last sample. */
    val durationMs: Long get() = times.lastOrNull() ?: 0L

    /** The rate over the last [WINDOW_MS], for the progress line; the average until then. */
    fun currentBps(): Long {
        val end = times.lastIndex
        if (end < 1) return 0L
        val start = times.indexOfLast { it <= times[end] - WINDOW_MS }.takeIf { it >= 0 } ?: 0
        return rate(start, end)
    }

    /**
     * The average, slowest and fastest 1 s rates. Windows that start in the first second are left
     * out (TCP is still speeding up there), unless the download lasted under [MIN_SKIP_DURATION_MS].
     * A download shorter than one window has only its average.
     */
    fun result(): Rates {
        val end = times.lastIndex
        if (end < 1 || durationMs <= 0) return Rates(0L, 0L, 0L)
        val average = rate(0, end)
        val skipUntil = if (durationMs >= MIN_SKIP_DURATION_MS) WINDOW_MS else 0L
        var slowest = Long.MAX_VALUE
        var fastest = 0L
        var j = 0
        for (i in times.indices) {
            if (times[i] < skipUntil) continue
            if (j < i) j = i
            while (j <= end && times[j] - times[i] < WINDOW_MS) j++
            if (j > end) break
            val r = rate(i, j)
            if (r < slowest) slowest = r
            if (r > fastest) fastest = r
        }
        return if (fastest == 0L) Rates(average, average, average) else Rates(average, slowest, fastest)
    }

    private fun rate(
        from: Int,
        to: Int,
    ): Long {
        val ms = times[to] - times[from]
        if (ms <= 0) return 0L
        return (totals[to] - totals[from]) * 8 * 1000 / ms
    }

    /** Bits per second. */
    data class Rates(
        val averageBps: Long,
        val slowestBps: Long,
        val fastestBps: Long,
    )

    companion object {
        const val WINDOW_MS = 1_000L
        const val MIN_SKIP_DURATION_MS = 3_000L
    }
}

/** What a rate allows: 4K from 20 Mbps, HD from 8 Mbps (the speed test reads its slowest second). */
enum class SpeedVerdict {
    GOOD_FOR_4K,
    HD_ONLY,
    TOO_SLOW_FOR_HD,
    ;

    companion object {
        /** A 4K stream needs about this much, in bits per second. */
        const val UHD_BPS = 20_000_000L

        /** An HD stream needs about this much. */
        const val HD_BPS = 8_000_000L

        fun of(slowestBps: Long): SpeedVerdict =
            when {
                slowestBps >= UHD_BPS -> GOOD_FOR_4K
                slowestBps >= HD_BPS -> HD_ONLY
                else -> TOO_SLOW_FOR_HD
            }
    }
}
