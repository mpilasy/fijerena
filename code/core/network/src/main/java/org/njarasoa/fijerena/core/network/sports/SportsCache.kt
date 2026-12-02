package org.njarasoa.fijerena.core.network.sports

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The sports answers read, one set of files per request under [dir] (`cacheDir/sports`; the sports
 * teams plan → Cache). Same pattern as `TmdbChartPages` and `TmdbPeople`, in three layers:
 *
 * - In memory: the parsed answers of the last [MEMO_KEYS] requests, each with its fetch time. A
 *   second read in the same process reads no file and parses nothing.
 * - `<key>.parsed`: the parsed answer as JSON, only for a caller that gives its serializer. The
 *   first line is the app build that wrote it and the fetch time. Another app build ignores it and
 *   parses the raw answer again, so a parser change in a new app version is used at once.
 * - `<key>.raw`: the raw answer. The first line is the fetch time (epoch ms), the lines after it are
 *   the answer as the source sent it. The raw answer is kept, so a parser change needs no new
 *   file format.
 *
 * A file of the old format (`<key>.json`: a JSON wrapper around the raw answer) is read once and
 * written again in the new format.
 *
 * Parse and JSON work runs on at most 2 threads ([PARSE]), so sports work cannot take every core;
 * file work runs on [Dispatchers.IO].
 *
 * A fresh answer is used without a call. A call that fails, or whose answer does not parse, falls
 * back to the stored answer, however old it is; with no stored answer the failure goes to the
 * caller.
 */
class SportsCache(
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
    appBuild: () -> String = { "0" },
) {
    // The old file format.
    @Serializable
    private data class Stored(
        val fetchedAtMs: Long,
        val body: String,
    )

    private class Entry<T>(
        val fetchedAtMs: Long,
        val value: T,
    )

    private class Raw(
        val fetchedAtMs: Long,
        val body: String,
        val old: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true }

    // Read on Dispatchers.IO only: it can ask the package manager.
    private val build by lazy(appBuild)

    // An answer stored before this time is out of date, whatever its age ([expireAll]).
    @Volatile private var expiredBeforeMs = 0L

    // One lock per request, so two screens asking the same thing make one call.
    private val locks = ConcurrentHashMap<String, Mutex>()

    // The parsed answers in memory, the most recently used last. Guarded by itself.
    private val memo =
        object : LinkedHashMap<String, Entry<*>>(MEMO_KEYS, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<*>>?) = size > MEMO_KEYS
        }

    /**
     * The answer to the request [key], parsed with [parse]: the stored one while it is younger than
     * [maxAgeMs] of it, else [fetch]'s, stored. With a [serializer], the parsed answer is also
     * stored, so the next app start does not parse it again. See the class kdoc for a failed call.
     */
    suspend fun <T> get(
        key: String,
        parse: (String) -> T,
        maxAgeMs: (T) -> Long,
        serializer: KSerializer<T>? = null,
        fetch: suspend () -> String,
    ): T =
        locks.getOrPut(key) { Mutex() }.withLock {
            val stored = recall<T>(key) ?: read(key, parse, serializer)?.also { remember(key, it) }
            if (stored != null &&
                stored.fetchedAtMs > expiredBeforeMs &&
                now() - stored.fetchedAtMs in 0 until maxAgeMs(stored.value)
            ) {
                return@withLock stored.value
            }
            try {
                val body = fetch()
                val fetched = Entry(now(), withContext(PARSE) { parse(body) })
                remember(key, fetched)
                write(key, body, fetched, serializer)
                fetched.value
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (stored == null) throw e
                Log.w(TAG, "Sports $key: ${e.message}; the stored answer is used")
                stored.value
            }
        }

    /**
     * Makes every stored answer out of date: the next [get] of each calls again. A stored answer
     * is still used when that call fails.
     */
    fun expireAll() {
        expiredBeforeMs = now()
    }

    /** Forgets every stored answer. */
    suspend fun clear() {
        synchronized(memo) { memo.clear() }
        withContext(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } }
    }

    @Suppress("UNCHECKED_CAST") // A key is always read with the same parse, so its value has one type.
    private fun <T> recall(key: String): Entry<T>? = synchronized(memo) { memo[key] } as Entry<T>?

    private fun remember(
        key: String,
        entry: Entry<*>,
    ) {
        synchronized(memo) { memo[key] = entry }
    }

    /** The stored answer: the parsed copy of this app build, else the raw answer parsed again. */
    private suspend fun <T> read(
        key: String,
        parse: (String) -> T,
        serializer: KSerializer<T>?,
    ): Entry<T>? {
        if (serializer != null) readParsed(key, serializer)?.let { return it }
        val raw = readRaw(key) ?: return null
        val value = withContext(PARSE) { parseOrNull(key, raw.body, parse) } ?: return null
        val entry = Entry<T>(raw.fetchedAtMs, value)
        when {
            raw.old -> write(key, raw.body, entry, serializer)
            serializer != null -> store(key) { writeParsed(key, entry, serializer) }
        }
        return entry
    }

    private fun <T> parseOrNull(
        key: String,
        body: String,
        parse: (String) -> T,
    ): T? =
        try {
            parse(body)
        } catch (e: Exception) {
            // cancellation-ok: parse is not a suspend call
            Log.w(TAG, "Sports $key: the stored answer does not parse", e)
            null
        }

    private suspend fun <T> readParsed(
        key: String,
        serializer: KSerializer<T>,
    ): Entry<T>? =
        try {
            // The fetch time and the JSON, when the copy is of this app build.
            val stored =
                withContext(Dispatchers.IO) {
                    val (head, text) = file(key, PARSED).takeIf { it.exists() }?.let(::readHeaded) ?: return@withContext null
                    val parts = head.split(' ')
                    val fetchedAtMs = parts.getOrNull(1)?.toLongOrNull()
                    if (parts.size == 2 && parts[0] == build && fetchedAtMs != null) fetchedAtMs to text else null
                }
            stored?.let { (fetchedAtMs, text) -> Entry(fetchedAtMs, withContext(PARSE) { json.decodeFromString(serializer, text) }) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sports $key: the parsed copy is unreadable; the raw answer is parsed", e)
            null
        }

    private suspend fun readRaw(key: String): Raw? =
        try {
            val raw =
                withContext(Dispatchers.IO) {
                    file(key, RAW).takeIf { it.exists() }?.let(::readHeaded)
                }
            if (raw != null) {
                Raw(raw.first.toLong(), raw.second, old = false)
            } else {
                withContext(Dispatchers.IO) { file(key, OLD).takeIf { it.exists() }?.readText() }
                    ?.let { text -> withContext(PARSE) { json.decodeFromString<Stored>(text) } }
                    ?.let { Raw(it.fetchedAtMs, it.body, old = true) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sports $key unreadable; read again", e)
            null
        }

    /** Stores [body] and, with a [serializer], the parsed copy; removes a file of the old format. */
    private suspend fun <T> write(
        key: String,
        body: String,
        entry: Entry<T>,
        serializer: KSerializer<T>?,
    ) = store(key) {
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            // First, so a parsed copy never stays next to a newer raw answer.
            file(key, PARSED).delete()
            writeHeaded(file(key, RAW), entry.fetchedAtMs.toString(), body)
            file(key, OLD).delete()
        }
        if (serializer != null) writeParsed(key, entry, serializer)
    }

    private suspend fun <T> writeParsed(
        key: String,
        entry: Entry<T>,
        serializer: KSerializer<T>,
    ) {
        val text = withContext(PARSE) { json.encodeToString(serializer, entry.value) }
        withContext(Dispatchers.IO) { writeHeaded(file(key, PARSED), "$build ${entry.fetchedAtMs}", text) }
    }

    private suspend inline fun store(
        key: String,
        block: () -> Unit,
    ) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next read parses the raw answer again, or calls the source again.
            Log.w(TAG, "Sports $key not stored", e)
        }
    }

    private fun file(
        key: String,
        extension: String,
    ) = File(dir, key.replace(UNSAFE, "_") + extension)

    // The first line, then the rest.
    private fun readHeaded(file: File): Pair<String, String> = file.bufferedReader().use { (it.readLine() ?: "") to it.readText() }

    private fun writeHeaded(
        file: File,
        head: String,
        body: String,
    ) = file.bufferedWriter().use {
        it.write(head)
        it.write("\n")
        it.write(body)
    }

    companion object {
        private const val TAG = "SportsCache"
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
        private const val RAW = ".raw"
        private const val PARSED = ".parsed"
        private const val OLD = ".json"

        /**
         * The requests kept in memory. Home asks for about 3 per followed team (its schedule, the
         * NHL's or MLB's, a scoreboard while a game is on) and 8 per followed league (a scoreboard
         * per day). One that is not kept is read from its parsed copy.
         */
        const val MEMO_KEYS = 64
        private const val LOAD_FACTOR = 0.75f

        // Parse and JSON work: at most 2 threads, for every cache.
        private val PARSE: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2)

        const val HOUR_MS = 60 * 60 * 1000L
        const val DAY_MS = 24 * HOUR_MS

        /** A team schedule or a league's games: 6 hours. */
        const val SCHEDULE_MAX_AGE_MS = 6 * HOUR_MS

        /** As [SCHEDULE_MAX_AGE_MS] with a game in the next 2 days: 1 hour (TV is often named late). */
        const val SCHEDULE_SOON_MAX_AGE_MS = HOUR_MS

        /** As [SCHEDULE_MAX_AGE_MS] with a game on (started, not ended): 2 minutes, for its score and clock. */
        const val SCHEDULE_LIVE_MAX_AGE_MS = 2 * 60 * 1000L

        /** League and team lists: 7 days. */
        const val LIST_MAX_AGE_MS = 7 * DAY_MS

        /**
         * How long [games] stay fresh at [nowMs]: [SCHEDULE_LIVE_MAX_AGE_MS] when one that has not
         * ended has started (in the last 3 hours, or the source says it is on);
         * [SCHEDULE_SOON_MAX_AGE_MS] when one starts in the next 2 days; else [SCHEDULE_MAX_AGE_MS].
         */
        fun scheduleMaxAgeMs(
            games: List<SportsGame>,
            nowMs: Long,
        ): Long {
            val nowSec = nowMs / 1000
            val on =
                games.any { game ->
                    game.state == GameState.LIVE ||
                        (game.state == GameState.SCHEDULED && nowSec - game.startEpochSec in 0..SOON_PAST_SEC)
                }
            if (on) return SCHEDULE_LIVE_MAX_AGE_MS
            val soon =
                games.any { game ->
                    game.state != GameState.FINISHED &&
                        game.state != GameState.CANCELLED &&
                        game.startEpochSec - nowSec in -SOON_PAST_SEC..SOON_AHEAD_SEC
                }
            return if (soon) SCHEDULE_SOON_MAX_AGE_MS else SCHEDULE_MAX_AGE_MS
        }

        private const val SOON_AHEAD_SEC = 2 * 24 * 60 * 60L

        // A game that started up to 3 hours ago may still be on.
        private const val SOON_PAST_SEC = 3 * 60 * 60L
    }
}
