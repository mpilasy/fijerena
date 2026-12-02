package org.njarasoa.fijerena.core.ui.speedtest

import android.content.res.Resources
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.njarasoa.fijerena.core.ui.R

/** The speed test's result line says the connection that the test ran on. */
class SpeedTestResultLineTest {
    // The English strings (values/strings.xml) that the line uses.
    private val english =
        mapOf(
            R.string.speed_test_result_format to "Download: %1\$s, enough for %2\$s.",
            R.string.speed_test_result_on_format to "Download: %1\$s %2\$s, enough for %3\$s.",
            R.string.speed_test_on_ethernet to "on Ethernet",
            R.string.speed_test_on_wifi to "on Wi-Fi",
            R.string.speed_test_on_cellular to "on mobile data",
            R.string.speed_test_on_bluetooth to "on Bluetooth",
            R.string.speed_test_on_vpn to "over a VPN",
            R.string.speed_test_on_other to "on another connection",
            R.string.speed_enough_4k to "4K",
            R.string.speed_enough_hd to "HD",
            R.string.speed_enough_sd to "SD only",
        )

    private val resources =
        mockk<Resources> {
            every { getString(any()) } answers { english.getValue(firstArg()) }
            every { getString(any(), *anyVararg()) } answers {
                english.getValue(firstArg()).format(*(args[1] as Array<*>))
            }
        }

    private fun line(
        connection: Int?,
        bps: Long = 177_300_000,
    ): String =
        resultLine(
            resources,
            InternetSpeedTest.Result(ThroughputSampler.Rates(bps, bps, bps), 50L * 1024 * 1024, 2_400, 40, connection),
        )

    @Test
    fun `each connection type is named in the line`() {
        val expected =
            mapOf(
                R.string.device_info_transport_cellular to "Download: 177.3 Mbps on mobile data, enough for 4K.",
                R.string.device_info_transport_wifi to "Download: 177.3 Mbps on Wi-Fi, enough for 4K.",
                R.string.device_info_transport_ethernet to "Download: 177.3 Mbps on Ethernet, enough for 4K.",
                R.string.device_info_transport_vpn to "Download: 177.3 Mbps over a VPN, enough for 4K.",
                R.string.device_info_transport_bluetooth to "Download: 177.3 Mbps on Bluetooth, enough for 4K.",
                R.string.device_info_transport_other to "Download: 177.3 Mbps on another connection, enough for 4K.",
            )
        expected.forEach { (connection, text) -> assertEquals(text, line(connection)) }
    }

    @Test
    fun `an unknown connection leaves it out`() {
        assertEquals("Download: 177.3 Mbps, enough for 4K.", line(null))
        assertEquals("Download: 177.3 Mbps, enough for 4K.", line(R.string.device_info_not_connected))
    }

    @Test
    fun `the verdict stays after the connection`() {
        assertEquals("Download: 5.0 Mbps on mobile data, enough for SD only.", line(R.string.device_info_transport_cellular, 5_000_000))
    }
}
