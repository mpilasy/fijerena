package org.njarasoa.fijerena.core.ui.speedtest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThroughputSamplerTest {
    // Samples every 250 ms of a download at [bytesPerSecond(t)] for [durationMs].
    private fun sampler(
        durationMs: Long,
        bytesPerSecond: (Long) -> Long,
    ): ThroughputSampler {
        val s = ThroughputSampler()
        var total = 0L
        s.add(0, 0)
        var t = 250L
        while (t <= durationMs) {
            total += bytesPerSecond(t) / 4
            s.add(t, total)
            t += 250
        }
        return s
    }

    @Test
    fun steadyDownload_allRatesEqual() {
        val r = sampler(10_000) { 1_250_000 }.result() // 10 Mbps
        assertEquals(10_000_000, r.averageBps)
        assertEquals(10_000_000, r.slowestBps)
        assertEquals(10_000_000, r.fastestBps)
    }

    @Test
    fun slowFirstSecond_isLeftOutOfTheSlowest() {
        // TCP speeding up: 1 Mbps in the first second, then 20 Mbps.
        val r = sampler(10_000) { t -> if (t <= 1_000) 125_000 else 2_500_000 }.result()
        assertEquals(20_000_000, r.slowestBps)
    }

    @Test
    fun dipInTheMiddle_isTheSlowest() {
        val r = sampler(10_000) { t -> if (t in 5_001..6_000) 250_000 else 2_500_000 }.result()
        assertEquals(2_000_000, r.slowestBps)
        assertEquals(20_000_000, r.fastestBps)
        assertTrue(r.averageBps in 2_000_001 until 20_000_000)
    }

    @Test
    fun downloadShorterThanAWindow_hasItsAverageOnly() {
        val s = ThroughputSampler()
        s.add(0, 0)
        s.add(500, 500_000)
        val r = s.result()
        assertEquals(8_000_000, r.averageBps)
        assertEquals(8_000_000, r.slowestBps)
        assertEquals(8_000_000, r.fastestBps)
    }

    @Test
    fun noData_isZero() {
        assertEquals(ThroughputSampler.Rates(0, 0, 0), ThroughputSampler().result())
    }

    @Test
    fun currentBps_isTheLastSecond() {
        val s = sampler(4_000) { t -> if (t <= 3_000) 125_000 else 1_250_000 }
        assertEquals(10_000_000, s.currentBps())
    }

    @Test
    fun verdict_thresholds() {
        assertEquals(SpeedVerdict.GOOD_FOR_4K, SpeedVerdict.of(20_000_000))
        assertEquals(SpeedVerdict.HD_ONLY, SpeedVerdict.of(19_999_999))
        assertEquals(SpeedVerdict.HD_ONLY, SpeedVerdict.of(8_000_000))
        assertEquals(SpeedVerdict.TOO_SLOW_FOR_HD, SpeedVerdict.of(7_999_999))
    }
}
