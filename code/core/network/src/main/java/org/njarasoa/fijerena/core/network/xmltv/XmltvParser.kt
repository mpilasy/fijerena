package org.njarasoa.fijerena.core.network.xmltv

import android.util.Log
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgChannelEntity
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgProgrammeEntity
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.Locale

object XmltvParser {
    private const val TAG = "XmltvParser"

    /**
     * Default timezone offset override (hours) for the parse functions: when not 0, it replaces the
     * offset in the XMLTV data. Nothing sets it; the guide index passes each source's own offset.
     */
    @Volatile
    var timezoneOverrideHours: Int = 0

    /**
     * Parses XMLTV data, with optional filters for large files (500 MB+).
     *
     * @param channelFilter Called after all channels are parsed (before programmes).
     *   Receives the channel map, returns the set of XMLTV channel IDs to keep.
     *   Programmes for other channels are skipped without allocating objects.
     * @param timeWindowSeconds If provided, programmes outside this (start, end) epoch
     *   range are discarded. Typically ±24h from now.
     */
    fun parse(
        inputStream: InputStream,
        channelFilter: ((Map<String, XmltvChannel>) -> Set<String>)? = null,
        timeWindowSeconds: Pair<Long, Long>? = null,
    ): XmltvData {
        val channels = mutableMapOf<String, XmltvChannel>()
        val programmes = mutableMapOf<String, MutableList<XmltvProgramme>>()
        var wantedChannelIds: Set<String>? = null
        var filterResolved = channelFilter == null

        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        setRelaxed(parser)
        parser.setInput(inputStream, null)

        var skippedChannels = 0
        var skippedTime = 0

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> {
                        val channel = parseChannel(parser)
                        if (channel != null) {
                            channels[channel.id] = channel
                        }
                    }

                    "programme" -> {
                        // Resolve channel filter on first programme element
                        // (XMLTV DTD guarantees all <channel> come before <programme>)
                        if (!filterResolved) {
                            wantedChannelIds = channelFilter!!.invoke(channels)
                            filterResolved = true
                        }

                        // Read attributes from current START_TAG (does not advance parser)
                        val channelId = parser.getAttributeValue(null, "channel")

                        // Skip unwanted channels entirely (no object allocation)
                        if (wantedChannelIds != null && channelId != null && channelId !in wantedChannelIds) {
                            skipElement(parser)
                            skippedChannels++
                        } else {
                            // Time window pre-check on attributes before full child parse
                            val startStr = parser.getAttributeValue(null, "start")
                            val stopStr = parser.getAttributeValue(null, "stop")
                            val outsideWindow =
                                if (timeWindowSeconds != null && startStr != null && stopStr != null) {
                                    val startEpoch = parseTimestamp(startStr)
                                    val endEpoch = parseTimestamp(stopStr)
                                    endEpoch < timeWindowSeconds.first || startEpoch > timeWindowSeconds.second
                                } else {
                                    false
                                }

                            if (outsideWindow) {
                                skipElement(parser)
                                skippedTime++
                            } else {
                                val programme = parseProgramme(parser)
                                if (programme != null) {
                                    programmes
                                        .getOrPut(programme.channelId) { mutableListOf() }
                                        .add(programme)
                                }
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val kept = programmes.values.sumOf { it.size }

        return XmltvData(channels = channels, programmes = programmes)
    }

    /**
     * Relaxed mode, where the parser supports it (Android's KXml does): a bare "&" in a title, an
     * entity the feed does not define ("&nbsp;") or an end tag that does not match no longer stops
     * the whole guide. Feeds have all three. A parser without the feature parses as before.
     */
    fun setRelaxed(parser: XmlPullParser) {
        try {
            parser.setFeature(RELAXED_FEATURE, true)
        } catch (e: XmlPullParserException) {
            Log.d(TAG, "The XML parser has no relaxed mode: ${e.message}")
        }
    }

    private const val RELAXED_FEATURE = "http://xmlpull.org/v1/doc/features.html#relaxed"

    /** Skip the current element and all its children without allocating strings. */
    private fun skipElement(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
    }

    private fun parseChannel(parser: XmlPullParser): XmltvChannel? {
        val id = parser.getAttributeValue(null, "id") ?: return null
        var displayName: String? = null
        var iconUrl: String? = null

        var depth = 1
        while (depth > 0) {
            val event = parser.next()
            when (event) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "display-name" -> {
                            if (displayName == null) {
                                displayName = parser.nextText()
                                depth-- // nextText() consumes the end tag
                            }
                        }

                        "icon" -> {
                            if (iconUrl == null) {
                                iconUrl = parser.getAttributeValue(null, "src")
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    depth--
                }

                XmlPullParser.END_DOCUMENT -> {
                    break
                }
            }
        }

        return XmltvChannel(
            id = id,
            displayName = displayName ?: id,
            iconUrl = iconUrl,
        )
    }

    /**
     * The length of a programme without `stop` (the XMLTV DTD lets a feed leave it out). The guide
     * index then ends it at the next start on its channel (`EpgIndexer.clipOverlaps`), so only the
     * last programme of a channel keeps this length. Long enough for a film or a match.
     */
    const val NO_STOP_LENGTH_SECONDS = 4 * 60 * 60L

    /** Max characters to keep from any single text field (title, desc, category). */
    private const val MAX_TEXT_LENGTH = 2000

    private fun safeNextText(parser: XmlPullParser): String =
        try {
            val text = parser.nextText()
            if (text.length > MAX_TEXT_LENGTH) text.substring(0, MAX_TEXT_LENGTH) else text
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read text element", e)
            ""
        }

    /**
     * A <programme>, or null without `start`, `channel` or a title, or with a time it cannot read.
     * Without `stop` (the XMLTV DTD lets a feed leave it out) it lasts [NO_STOP_LENGTH_SECONDS].
     */
    private fun parseProgramme(
        parser: XmlPullParser,
        timezoneOverrideHours: Int = this.timezoneOverrideHours,
    ): XmltvProgramme? {
        val channelId = parser.getAttributeValue(null, "channel")
        val startEpoch = parser.getAttributeValue(null, "start")?.let { parseTimestamp(it, timezoneOverrideHours) } ?: 0L
        val endEpoch =
            parser.getAttributeValue(null, "stop")?.let { parseTimestamp(it, timezoneOverrideHours) }
                ?: (startEpoch + NO_STOP_LENGTH_SECONDS)

        var title: String? = null
        var description: String? = null
        var category: String? = null

        var depth = 1
        var event = XmlPullParser.START_TAG
        while (depth > 0 && event != XmlPullParser.END_DOCUMENT) {
            event = parser.next()
            when (event) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "title" -> {
                            if (title == null) {
                                title = safeNextText(parser)
                                depth--
                            }
                        }

                        "desc" -> {
                            if (description == null) {
                                description = safeNextText(parser)
                                depth--
                            }
                        }

                        "category" -> {
                            if (category == null) {
                                category = safeNextText(parser)
                                depth--
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    depth--
                }
            }
        }

        val readTitle = title
        return if (channelId != null && readTitle != null && startEpoch != 0L && endEpoch != 0L) {
            XmltvProgramme(
                channelId = channelId,
                startEpoch = startEpoch,
                endEpoch = endEpoch,
                title = readTitle,
                description = description,
                category = category,
            )
        } else {
            null
        }
    }

    /**
     * Parse a <channel> element and return a Room entity for indexing.
     * Reuses the same parsing logic as [parseChannel].
     */
    fun parseChannelForIndex(
        parser: XmlPullParser,
        sourceId: Long = 0,
    ): EpgChannelEntity? {
        val channel = parseChannel(parser) ?: return null
        return EpgChannelEntity(
            xmltvId = channel.id,
            displayName = channel.displayName,
            iconUrl = channel.iconUrl,
            sourceId = sourceId,
        )
    }

    /**
     * Parse a <programme> element and return a Room entity for indexing.
     * Reuses the same parsing logic as [parseProgramme].
     */
    fun parseProgrammeForIndex(
        parser: XmlPullParser,
        sourceId: Long = 0,
        timezoneOverrideHours: Int = this.timezoneOverrideHours,
    ): EpgProgrammeEntity? {
        val programme = parseProgramme(parser, timezoneOverrideHours) ?: return null
        return EpgProgrammeEntity(
            channelId = programme.channelId,
            title = programme.title,
            titleLowercase = programme.title.lowercase(Locale.ROOT),
            description = programme.description,
            category = programme.category,
            startEpoch = programme.startEpoch,
            endEpoch = programme.endEpoch,
            sourceId = sourceId,
        )
    }

    /**
     * The UTC offset, in minutes, of an XMLTV time's zone part ("+0800", "-05:30"): 0 for a time
     * with no zone part (read as UTC), null for a zone part it cannot read.
     */
    fun zoneMinutes(zone: String): Int? {
        if (zone.isEmpty()) return 0
        val match = zoneRegex.matchEntire(zone) ?: return null
        val (sign, hours, minutes) = match.destructured
        val total = hours.toInt() * 60 + minutes.toInt()
        return if (sign == "-") -total else total
    }

    private val zoneRegex = Regex("""([+-])(\d{2}):?(\d{2})""")

    /**
     * An XMLTV time split into its digits, padded to 14, and its zone part ("" when it has none).
     * XMLTV lets a feed leave out digits from the right ("202611111800" has no seconds), and some
     * feeds put no space before the zone ("20261111180000+0300"). Null without a full date (fewer
     * than 8 digits) or with more than 14 digits.
     */
    fun splitTimestamp(ts: String): Pair<String, String>? {
        val trimmed = ts.trim()
        val digits = trimmed.takeWhile { it.isDigit() }
        return if (digits.length in 8..14) digits.padEnd(14, '0') to trimmed.substring(digits.length).trim() else null
    }

    /**
     * Reads an XMLTV time as Unix epoch seconds. It uses only arithmetic (no Date, Calendar or
     * formatter, and no allocation), because one guide refresh reads about 800,000 times. The
     * results are the same as the results of the SimpleDateFormat code that it replaces.
     *
     * Accepted forms:
     * - Whitespace before and after the time is ignored.
     * - 8 to 14 digits at the start: YYYYMMDD[hh[mm[ss]]]. Missing digits on the right are 0, so
     *   9, 11 and 13 digits are also read. Digits of other scripts (Character.isDigit) are digits.
     * - The fields are lenient (each field is 00 to 99): a value out of range moves into the next
     *   field. Month 13 is January of the next year, month 00 is December of the year before, day
     *   00 is the last day of the month before, February 30 is in March, hour 24 is the next day,
     *   minute 60 and second 60 are the next hour and the next minute.
     * - Dates before 15 October 1582 use the Julian calendar, as java.util.GregorianCalendar does.
     * - An optional zone part after the digits, with or without whitespace before it: a sign and
     *   1 to 4 ASCII digits (H, HH, HMM or HHMM). All colons are ignored, so "+01:00" is "+0100".
     * - A zone part that it cannot read is UTC, not an error: hours more than 23, minutes more
     *   than 59, 5 or more digits, other characters ("EST", "Z", "+01 00"). No zone part is UTC.
     * - [timezoneOverrideHours] not 0 replaces the zone part: from -23 to 23 it is that offset in
     *   hours, other values are UTC.
     *
     * Returns 0 without 8 to 14 digits at the start.
     */
    fun parseTimestamp(
        ts: String,
        timezoneOverrideHours: Int = this.timezoneOverrideHours,
    ): Long {
        var start = 0
        var end = ts.length
        while (start < end && ts[start].isWhitespace()) start++
        while (end > start && ts[end - 1].isWhitespace()) end--
        var digitsEnd = start
        while (digitsEnd < end && ts[digitsEnd].isDigit()) digitsEnd++
        if (digitsEnd - start !in 8..14) {
            Log.w(TAG, "Failed to parse XMLTV timestamp: $ts")
            return 0L
        }

        val year = field(ts, start, 4, digitsEnd)
        val month = field(ts, start + 4, 2, digitsEnd)
        val day = field(ts, start + 6, 2, digitsEnd)
        val hour = field(ts, start + 8, 2, digitsEnd)
        val minute = field(ts, start + 10, 2, digitsEnd)
        val second = field(ts, start + 12, 2, digitsEnd)

        // Lenient month: month 00 is December of the year before, month 13 is January after.
        val monthIndex = month - 1
        val normalYear = year + Math.floorDiv(monthIndex, 12)
        val normalMonth = Math.floorMod(monthIndex, 12) + 1
        // Lenient time of day: up to 99:99:99, which is more than 4 days.
        val timeSeconds = hour * SECONDS_PER_HOUR + minute * SECONDS_PER_MINUTE + second
        val dayCarry = day - 1 + timeSeconds / SECONDS_PER_DAY

        // GregorianCalendar uses the year field as written to select the calendar: Julian for a
        // year before 1582, Gregorian from the cutover on.
        val gregorianDay = gregorianEpochDay(normalYear, normalMonth) + dayCarry
        val epochDay =
            if (year >= CUTOVER_YEAR && gregorianDay >= CUTOVER_EPOCH_DAY) {
                gregorianDay
            } else {
                julianEpochDay(normalYear, normalMonth) + dayCarry
            }
        val localSeconds = epochDay * SECONDS_PER_DAY + timeSeconds % SECONDS_PER_DAY
        return localSeconds - zoneOffsetSeconds(ts, digitsEnd, end, timezoneOverrideHours)
    }

    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3_600
    private const val SECONDS_PER_DAY = 86_400
    private const val MAX_ZONE_HOURS = 23
    private const val MAX_ZONE_MINUTES = 59
    private const val MAX_ZONE_DIGITS = 4
    private const val CUTOVER_YEAR = 1582

    /** The epoch day of 15 October 1582, the first Gregorian day of GregorianCalendar. */
    private const val CUTOVER_EPOCH_DAY = -141_427L

    /** The value of [count] digits from [from]; a digit at or after [digitsEnd] is 0. */
    private fun field(
        ts: String,
        from: Int,
        count: Int,
        digitsEnd: Int,
    ): Int {
        var value = 0
        for (i in from until from + count) {
            value = value * 10 + if (i < digitsEnd) Character.digit(ts[i], 10) else 0
        }
        return value
    }

    /**
     * The epoch day of the first day of [month] in [year] (proleptic Gregorian calendar, year 0
     * is 1 BC). This is the days-from-civil algorithm of Howard Hinnant.
     */
    private fun gregorianEpochDay(
        year: Int,
        month: Int,
    ): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = Math.floorDiv(y, 400L)
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * ((month + 9) % 12) + 2) / 5
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097 + dayOfEra - 719_468
    }

    /** The epoch day of the first day of [month] in [year] (proleptic Julian calendar). */
    private fun julianEpochDay(
        year: Int,
        month: Int,
    ): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val cycle = Math.floorDiv(y, 4L)
        val yearOfCycle = y - cycle * 4
        val dayOfYear = (153 * ((month + 9) % 12) + 2) / 5
        return cycle * 1_461 + yearOfCycle * 365 + dayOfYear - 719_470
    }

    /**
     * The offset in seconds of the zone part from [from] to [end] of [ts], or of [overrideHours]
     * when it is not 0. These are the rules of the Android TimeZone.getTimeZone("GMT" + zone)
     * that the code used before (see [parseTimestamp]).
     */
    private fun zoneOffsetSeconds(
        ts: String,
        from: Int,
        end: Int,
        overrideHours: Int,
    ): Int {
        if (overrideHours != 0) {
            return if (overrideHours in -MAX_ZONE_HOURS..MAX_ZONE_HOURS) overrideHours * SECONDS_PER_HOUR else 0
        }
        var start = from
        while (start < end && ts[start].isWhitespace()) start++
        var sign = 0
        var digits = 0
        var value = 0
        for (i in start until end) {
            val c = ts[i]
            if (c == ':') continue
            if (sign == 0) {
                sign =
                    when (c) {
                        '+' -> 1
                        '-' -> -1
                        else -> return 0
                    }
            } else if (c in '0'..'9' && digits < MAX_ZONE_DIGITS) {
                value = value * 10 + (c - '0')
                digits++
            } else {
                return 0
            }
        }
        if (digits == 0) return 0
        val hours = if (digits <= 2) value else value / 100
        val minutes = if (digits <= 2) 0 else value % 100
        if (hours > MAX_ZONE_HOURS || minutes > MAX_ZONE_MINUTES) return 0
        return sign * (hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE)
    }
}
