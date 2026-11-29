package org.njarasoa.fijerena.core.network.sports

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SportsCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var clock = 1_000_000L
    private val cache by lazy { SportsCache(folder.root, now = { clock }) }

    private suspend fun read(fetch: suspend () -> String): String = cache.get("key", { it }, { 1000L }, fetch = fetch)

    private var parses = 0
    private var fetches = 0

    // A list answer with its serializer: "a,b" is ["a", "b"].
    private suspend fun readList(
        target: SportsCache,
        answer: String = "a,b",
    ): List<String> =
        target.get(
            "list",
            {
                parses++
                it.split(',')
            },
            { 1000L },
            ListSerializer(String.serializer()),
        ) {
            fetches++
            answer
        }

    private fun newCache(build: String = "1") = SportsCache(folder.root, now = { clock }, appBuild = { build })

    private fun deleteFiles() = folder.root.listFiles()!!.forEach { it.delete() }

    @Test
    fun `a second read in the same process reads no file and parses nothing`() =
        runTest {
            val one = newCache()
            assertEquals(listOf("a", "b"), readList(one))
            deleteFiles()
            clock += 500
            assertEquals(listOf("a", "b"), readList(one))
            assertEquals(1, parses)
            assertEquals(1, fetches)
        }

    @Test
    fun `the parsed copy is used by the same app build and ignored by another`() =
        runTest {
            readList(newCache("1"))
            assertTrue(File(folder.root, "list.raw").exists())
            assertTrue(File(folder.root, "list.parsed").exists())
            clock += 500
            assertEquals(listOf("a", "b"), readList(newCache("1")))
            assertEquals(1, parses)
            assertEquals(listOf("a", "b"), readList(newCache("2")))
            assertEquals(2, parses)
            assertEquals(1, fetches)
            // Build 2 wrote its own copy: build 2 parses no more.
            assertEquals(listOf("a", "b"), readList(newCache("2")))
            assertEquals(2, parses)
        }

    @Test
    fun `an unreadable parsed copy falls back to the raw answer`() =
        runTest {
            readList(newCache())
            File(folder.root, "list.parsed").writeText("1 ${clock}\nnot json")
            assertEquals(listOf("a", "b"), readList(newCache()))
            assertEquals(2, parses)
            assertEquals(1, fetches)
        }

    @Test
    fun `a stale answer of a new process is fetched again, and kept when the call fails`() =
        runTest {
            readList(newCache())
            clock += 5000
            assertEquals(listOf("c"), readList(newCache(), answer = "c"))
            assertEquals(2, fetches)
            clock += 5000
            val failing = newCache()
            assertEquals(
                listOf("c"),
                failing.get("list", { it.split(',') }, { 1000L }, ListSerializer(String.serializer())) { throw IOException("down") },
            )
        }

    @Test
    fun `clear forgets the answers in memory and in files`() =
        runTest {
            val one = newCache()
            readList(one)
            one.clear()
            assertEquals(0, folder.root.listFiles()!!.size)
            assertEquals(listOf("c"), readList(one, answer = "c"))
            assertEquals(2, fetches)
        }

    @Test(expected = IOException::class)
    fun `after clear a failed call fails`() =
        runTest {
            read { "a" }
            cache.clear()
            read { throw IOException("down") }
        }

    @Test
    fun `a file of the old format is read once and written again in the new format`() =
        runTest {
            val old = File(folder.root, "list.json")
            old.writeText(
                buildJsonObject {
                    put("fetchedAtMs", clock)
                    put("body", "x,y")
                }.toString(),
            )
            clock += 500
            assertEquals(listOf("x", "y"), readList(newCache()))
            assertEquals(0, fetches)
            assertFalse(old.exists())
            assertEquals(listOf("x", "y"), readList(newCache()))
            assertEquals(1, parses)
            // Its fetch time is kept: it is out of date at the same time as before.
            clock += 600
            assertEquals(listOf("z"), readList(newCache(), answer = "z"))
            assertEquals(1, fetches)
        }

    @Test
    fun `an old format file is the fallback when the call fails`() =
        runTest {
            File(folder.root, "key.json").writeText(
                buildJsonObject {
                    put("fetchedAtMs", clock - 10_000)
                    put("body", "old")
                }.toString(),
            )
            assertEquals("old", read { throw IOException("down") })
        }

    @Test
    fun `the parsed copy of real answers gives the same games`() {
        val json = Json { ignoreUnknownKeys = true }
        val games = ListSerializer(SportsGame.serializer())
        for ((name, parse) in REAL_ANSWERS) {
            val body = sportsFixture(name)
            val parsed = parse(body)
            assertTrue(name, parsed.isNotEmpty())
            assertEquals(name, parsed, json.decodeFromString(games, json.encodeToString(games, parsed)))
        }
    }

    /**
     * Not a check: the cost of one read of each way, printed. Before: the old file (decode the
     * wrapper, then parse the raw answer). After: the parsed copy (decode it).
     */
    @Test
    fun `measure the cost of a read before and after`() {
        val json = Json { ignoreUnknownKeys = true }
        val games = ListSerializer(SportsGame.serializer())
        val rounds = 200
        for ((name, parse) in REAL_ANSWERS) {
            val body = sportsFixture(name)
            val wrapper =
                buildJsonObject {
                    put("fetchedAtMs", 1L)
                    put("body", body)
                }.toString()
            val copy = json.encodeToString(games, parse(body))
            val wrapperNs = nsPerRun(rounds) { json.decodeFromString<OldStored>(wrapper) }
            val parseNs = nsPerRun(rounds) { parse(body) }
            val copyNs = nsPerRun(rounds) { json.decodeFromString(games, copy) }
            println(
                "$name: ${body.length / 1024} KB raw, ${copy.length / 1024} KB parsed copy; " +
                    "before ${(wrapperNs + parseNs) / 1000} us (wrapper ${wrapperNs / 1000}, parse ${parseNs / 1000}), " +
                    "after ${copyNs / 1000} us",
            )
        }
    }

    @Test
    fun `an expired answer is read again, and still used when that call fails`() =
        runTest {
            assertEquals("a", read { "a" })
            clock += 10
            cache.expireAll()
            clock += 10
            assertEquals("b", read { "b" })
            assertEquals("b", read { "c" })
            clock += 10
            cache.expireAll()
            clock += 10
            assertEquals("b", read { throw java.io.IOException("offline") })
        }

    @Test
    fun `a fresh answer is used without a call, an old one is read again`() =
        runTest {
            var calls = 0
            assertEquals(
                "a",
                read {
                    calls++
                    "a"
                },
            )
            clock += 500
            assertEquals(
                "a",
                read {
                    calls++
                    "b"
                },
            )
            assertEquals(1, calls)
            clock += 1000
            assertEquals(
                "b",
                read {
                    calls++
                    "b"
                },
            )
            assertEquals(2, calls)
        }

    @Test
    fun `a failed call or an answer that does not parse falls back to the stored one`() =
        runTest {
            read { "a" }
            clock += 5000
            assertEquals("a", read { throw IOException("down") })
            assertEquals(
                "a",
                cache.get("key", {
                    require(it != "bad")
                    it
                }, { 1000L }) { "bad" },
            )
        }

    @Test(expected = IOException::class)
    fun `a failed call with nothing stored fails`() =
        runTest {
            read { throw IOException("down") }
        }

    @Test
    fun `a schedule with a game in the next 2 days stays fresh 1 hour, else 6 hours`() {
        val nowMs = epoch("2026-11-01T12:00:00Z") * 1000
        val games = EspnParser.schedule(sportsFixture("espn_schedule_soccer_all.json"), "soccer", null)
        assertEquals(SportsCache.SCHEDULE_SOON_MAX_AGE_MS, SportsCache.scheduleMaxAgeMs(games, nowMs))
        assertEquals(SportsCache.SCHEDULE_MAX_AGE_MS, SportsCache.scheduleMaxAgeMs(games.drop(2), nowMs))
    }

    @Test
    fun `a schedule with a game on stays fresh 2 minutes`() {
        val nowMs = epoch("2026-11-01T12:00:00Z") * 1000
        val game = EspnParser.schedule(sportsFixture("espn_schedule_soccer_all.json"), "soccer", null).first()
        val started = game.copy(startEpochSec = nowMs / 1000 - 60 * 60)
        assertEquals(SportsCache.SCHEDULE_LIVE_MAX_AGE_MS, SportsCache.scheduleMaxAgeMs(listOf(started), nowMs))
        val on = game.copy(state = GameState.LIVE)
        assertEquals(SportsCache.SCHEDULE_LIVE_MAX_AGE_MS, SportsCache.scheduleMaxAgeMs(listOf(on), nowMs))
        val ended = started.copy(state = GameState.FINISHED)
        assertEquals(SportsCache.SCHEDULE_MAX_AGE_MS, SportsCache.scheduleMaxAgeMs(listOf(ended), nowMs))
    }

    // The old file format, as SportsCache wrote it.
    @Serializable
    private data class OldStored(
        val fetchedAtMs: Long,
        val body: String,
    )

    private fun nsPerRun(
        rounds: Int,
        block: () -> Unit,
    ): Long {
        repeat(rounds) { block() }
        val start = System.nanoTime()
        repeat(rounds) { block() }
        return (System.nanoTime() - start) / rounds
    }

    private companion object {
        // Saved real answers of a team schedule, a scoreboard and the NHL's and MLB's schedules.
        val REAL_ANSWERS: List<Pair<String, (String) -> List<SportsGame>>> =
            listOf(
                "espn_schedule_soccer_all.json" to { EspnParser.schedule(it, "soccer", null) },
                "espn_schedule_nhl.json" to { EspnParser.schedule(it, "hockey", "nhl") },
                "espn_schedule_nba_live.json" to { EspnParser.schedule(it, "basketball", "nba") },
                "espn_scoreboard_soccer.json" to { EspnParser.scoreboard(it, "soccer", "eng.1") },
                "espn_scoreboard_nhl.json" to { EspnParser.scoreboard(it, "hockey", "nhl") },
                "nhl_club_schedule.json" to NhlParser::clubSchedule,
                "mlb_schedule.json" to MlbParser::schedule,
            )
    }
}
