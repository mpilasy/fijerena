package org.njarasoa.fijerena.core.network.xmltv

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/**
 * Compares [XmltvParser.parseTimestamp] (arithmetic) with the SimpleDateFormat code that it
 * replaced ([LegacyXmltvTime]), for many times in all the accepted forms and for text that is not
 * a time.
 */
class XmltvTimestampDifferentialTest {
    private val random = Random(20261130)

    private fun assertSame(
        ts: String,
        overrideHours: Int = 0,
    ) {
        assertEquals(
            "\"$ts\" override $overrideHours",
            LegacyXmltvTime.parse(ts, overrideHours),
            XmltvParser.parseTimestamp(ts, overrideHours),
        )
    }

    private fun pad(
        value: Int,
        width: Int,
    ) = value.toString().padStart(width, '0')

    /** A zone part in one of the forms that feeds write, for an offset in minutes. */
    private fun zoneText(minutes: Int): String {
        val sign = if (minutes < 0 || (minutes == 0 && random.nextBoolean())) "-" else "+"
        val hours = kotlin.math.abs(minutes) / 60
        val rest = kotlin.math.abs(minutes) % 60
        return when (random.nextInt(6)) {
            0 -> "$sign${pad(hours, 2)}${pad(rest, 2)}"
            1 -> "$sign${pad(hours, 2)}:${pad(rest, 2)}"
            2 -> "$sign$hours${pad(rest, 2)}"
            3 -> "$sign$hours:${pad(rest, 2)}"
            4 -> "$sign${pad(hours, 2)}"
            else -> "$sign$hours"
        }
    }

    private fun separator() = listOf("", " ", "  ", "\t", " \u00A0")[random.nextInt(5)]

    /** Digits of a correct date and time from 1970 to 2100, cut to 8 to 14 digits. */
    private fun realDigits(): String {
        val epoch = random.nextLong(0L, 4_133_980_800L)
        val time = java.time.LocalDateTime.ofEpochSecond(epoch, 0, java.time.ZoneOffset.UTC)
        val full =
            pad(time.year, 4) + pad(time.monthValue, 2) + pad(time.dayOfMonth, 2) +
                pad(time.hour, 2) + pad(time.minute, 2) + pad(time.second, 2)
        return full.substring(0, random.nextInt(8, 15))
    }

    /** Digits where each field is 00 to 99 and the year is 0000 to 9999 (lenient fields). */
    private fun anyDigits(): String {
        val full = pad(random.nextInt(10_000), 4) + (1..5).joinToString("") { pad(random.nextInt(100), 2) }
        return full.substring(0, random.nextInt(8, 15))
    }

    private val garbageAlphabet = "0123456789+-: \tZESTGMTx\u0661\uFF11"

    /** Text that is mostly not a correct zone part. */
    private fun garbageZone(): String {
        while (true) {
            val zone = (1..random.nextInt(1, 8)).map { garbageAlphabet[random.nextInt(garbageAlphabet.length)] }
            val text = zone.joinToString("")
            // A zone with 5 or more digits is UTC on Android, but the JVM TimeZone can read it
            // (see `a zone with 5 or more digits is UTC`): leave it out of the comparison.
            if (!Regex("""[+-]\d{5,}""").matches(text.trim().replace(":", ""))) return text
        }
    }

    @Test
    fun `random times in all forms give the same result`() {
        var count = 0
        repeat(500_000) {
            val digits = if (random.nextInt(4) == 0) anyDigits() else realDigits()
            val zone =
                when (random.nextInt(5)) {
                    0 -> ""
                    1 -> zoneText(random.nextInt(-14 * 60, 14 * 60 + 1))
                    2 -> zoneText(random.nextInt(-24 * 60, 24 * 60 + 1))
                    3 -> zoneText(15 * random.nextInt(-56, 57))
                    else -> garbageZone()
                }
            val lead = if (random.nextInt(10) == 0) " " else ""
            val trail = if (random.nextInt(10) == 0) " \n" else ""
            val ts = lead + digits + (if (zone.isEmpty()) "" else separator() + zone) + trail
            val overrideHours = if (random.nextInt(5) == 0) random.nextInt(-30, 31) else 0
            assertSame(ts, overrideHours)
            count++
        }
        assertEquals(500_000, count)
    }

    @Test
    fun `every day from 1575 to 1590 and from 1968 to 2101 gives the same result`() {
        for (year in (1575..1590) + (1968..2101)) {
            for (month in 0..13) {
                for (day in 0..32) {
                    assertSame(pad(year, 4) + pad(month, 2) + pad(day, 2))
                }
            }
        }
    }

    @Test
    fun `edge cases give the same result`() {
        val dates =
            (
                "20000229|20240229|21000229|19000229|20230229|20260230|20261131|" +
                    "19991231235959|20000101000000|19700101000000|19691231235959|" +
                    "21001231235959|20261231235960|20261231240000|20261231236000|" +
                    "20261231999999|20260000000000|20261300000000|20269999999999|" +
                    "00000101000000|00000000000000|99999999999999|15821004|15821005|" +
                    "15821014|15821015|15821231|15820000|15819999|" +
                    "\u0662\u0660\u0662\u0666\u0661\u0661\u0661\u0661|" +
                    "\uFF12\uFF10\uFF12\uFF16\uFF11\uFF11\uFF11\uFF11"
            ).split("|")
        val zones =
            (
                "|+0000|-0000|+00:00|+1400|-1400|+14:00|-14:00|+2359|-2359|+2400|-2400|" +
                    "+0060|+1|-9|+12|+123|-930|+1234|+0|0|+|-|Z|EST|UTC|GMT|+01 00|+:0100|" +
                    "+01::00|:+0100|+0100:|++0100|+\u0660\u0661\u0660\u0660|+01x| +0100|+1:0:0"
            ).split("|")
        for (date in dates) {
            for (zone in zones) {
                assertSame("$date $zone")
                assertSame("$date$zone")
                for (overrideHours in listOf(-24, -23, -14, -1, 1, 8, 14, 23, 24, 99, 100, Int.MIN_VALUE)) {
                    assertSame("$date $zone", overrideHours)
                }
            }
        }
    }

    @Test
    fun `text that is not a time gives the same result`() {
        val texts =
            (
                "| |\n|2026111|202611111800000|2026-11-11|not a time|+0100|x20261111|" +
                    " 2026111 +0100|20261111180000000000|\u00B2026111111"
            ).split("|")
        for (text in texts) assertSame(text)
    }

    @Test
    fun `a zone with 5 or more digits is UTC`() {
        // The Android TimeZone.getTimeZone("GMT+01234") gives GMT (the custom zone pattern takes
        // 1 to 4 digits); the JVM gives +12:34. The new code follows Android, where the app runs.
        val utc = XmltvParser.parseTimestamp("20261111180000", 0)
        assertEquals(utc, XmltvParser.parseTimestamp("20261111180000 +01234", 0))
        assertEquals(utc, XmltvParser.parseTimestamp("20261111180000 -000130", 0))
    }

    @Test
    fun `benchmark 400,000 times, old and new`() {
        val times =
            Array(400_000) {
                realDigits().padEnd(14, '0') + " " + zoneText(15 * random.nextInt(-48, 49))
            }
        var sink = 0L
        repeat(3) {
            for (ts in times) sink += LegacyXmltvTime.parse(ts, 0) + XmltvParser.parseTimestamp(ts, 0)
        }
        val oldStart = System.nanoTime()
        for (ts in times) sink += LegacyXmltvTime.parse(ts, 0)
        val oldMs = (System.nanoTime() - oldStart) / 1_000_000
        val newStart = System.nanoTime()
        for (ts in times) sink += XmltvParser.parseTimestamp(ts, 0)
        val newMs = (System.nanoTime() - newStart) / 1_000_000
        println("XMLTV time benchmark, 400,000 times: SimpleDateFormat $oldMs ms, arithmetic $newMs ms ($sink)")
    }
}

/** The SimpleDateFormat code that [XmltvParser.parseTimestamp] used before, as the reference. */
private object LegacyXmltvTime {
    private val dateFormatThreadLocal =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
        }

    private val timeZoneCache = java.util.concurrent.ConcurrentHashMap<String, TimeZone>()

    private fun splitTimestamp(ts: String): Pair<String, String>? {
        val trimmed = ts.trim()
        val digits = trimmed.takeWhile { it.isDigit() }
        return if (digits.length in 8..14) digits.padEnd(14, '0') to trimmed.substring(digits.length).trim() else null
    }

    fun parse(
        ts: String,
        timezoneOverrideHours: Int,
    ): Long =
        try {
            val (datePart, zone) = requireNotNull(splitTimestamp(ts)) { "Not an XMLTV time" }
            val tzPart = zone.ifEmpty { null }
            val format = dateFormatThreadLocal.get()!!
            val overrideHours = timezoneOverrideHours
            val tzKey = if (overrideHours != 0) "OVERRIDE_$overrideHours" else tzPart ?: "UTC"
            val timeZone =
                timeZoneCache.getOrPut(tzKey) {
                    if (overrideHours != 0) {
                        val sign = if (overrideHours >= 0) "+" else "-"
                        val absHours = kotlin.math.abs(overrideHours)
                        TimeZone.getTimeZone("GMT${sign}${"%02d".format(absHours)}00")
                    } else if (tzPart != null) {
                        val normalizedTz = tzPart.replace(":", "")
                        TimeZone.getTimeZone("GMT$normalizedTz")
                    } else {
                        TimeZone.getTimeZone("UTC")
                    }
                }
            format.timeZone = timeZone
            val date = format.parse(datePart)
            (date?.time ?: 0L) / 1000L
        } catch (e: Exception) {
            0L
        }
}
