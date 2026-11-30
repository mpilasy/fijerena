package org.njarasoa.fijerena.core.network.snapshot

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.test.platform.app.InstrumentationRegistry
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndex
import org.njarasoa.fijerena.core.network.channelindex.ChannelIndexDatabase
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.sports.DbChannelSource
import org.njarasoa.fijerena.core.network.sports.EpgGuideLookup
import org.njarasoa.fijerena.core.network.sports.FollowedSports
import org.njarasoa.fijerena.core.network.sports.GameChannel
import org.njarasoa.fijerena.core.network.sports.GameChannelHow
import org.njarasoa.fijerena.core.network.sports.GameChannelMatcher
import org.njarasoa.fijerena.core.network.sports.GameState
import org.njarasoa.fijerena.core.network.sports.GuideLookup
import org.njarasoa.fijerena.core.network.sports.GuideProgramme
import org.njarasoa.fijerena.core.network.sports.KtorSportsTransport
import org.njarasoa.fijerena.core.network.sports.ListChannelSource
import org.njarasoa.fijerena.core.network.sports.SportsApi
import org.njarasoa.fijerena.core.network.sports.SportsCache
import org.njarasoa.fijerena.core.network.sports.SportsChannels
import org.njarasoa.fijerena.core.network.sports.SportsData
import org.njarasoa.fijerena.core.network.sports.SportsGame
import org.njarasoa.fijerena.core.network.sports.SportsTeam
import org.njarasoa.fijerena.core.network.sports.SportsTransport
import org.njarasoa.fijerena.core.network.sports.TeamNames
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer
import org.njarasoa.fijerena.core.network.xmltv.GuideScope
import org.njarasoa.fijerena.core.network.xmltv.XmltvEpgService
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDao
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

/**
 * A snapshot of the channel matching on real device data, for a regression check of a change to
 * the matching rules. It is not a normal test: it runs only when the environment variable
 * `MATCH_SNAPSHOT_DIR` is set, else it is skipped (CI never sets it).
 *
 * Environment variables:
 * - `MATCH_SNAPSHOT_DIR`: the output directory (made when it is missing).
 * - `MATCH_SNAPSHOT_DATA`: the directory with copies of `epg_index.db`, `xtream_v2.db` and
 *   `providers.db` (each with its `-wal` file, if there is one). The test copies them again and
 *   never writes to them.
 * - `MATCH_SNAPSHOT_GAMES` (optional): the games file (`games.json`, or a directory that holds
 *   it). When the file is there, the test reads the games from it and calls no network. When it is
 *   not there, the test gets the games from ESPN once and writes the file there.
 * - `MATCH_SNAPSHOT_PROVIDERS` (optional): the provider ids that the profile in use has, comma
 *   separated. Default: all providers of `providers.db`.
 *
 * Outputs: `channel_matches.tsv`, `games.json`, `game_channels.tsv`, `guide_resolve.tsv` and
 * `summary.txt`. Use `scripts/diff-match-snapshot.py` to compare two snapshots.
 *
 * The matching is the app's own code: [XmltvEpgService.matchGuideChannels] for the guide channel
 * of each live channel, and [GameChannelMatcher] on [DbChannelSource] (the channel index) with
 * [EpgGuideLookup] for the games. Only the level of each guide match is calculated here
 * ([guideLevels]), because the app does not give it; when it does not agree with the app's match,
 * the level is "?".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MatchSnapshotTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val json =
        Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    private var epgDb: EpgIndexDatabase? = null
    private var workDir: File? = null

    /** A game of the window, with the followed teams that it is a game of. */
    @Serializable
    data class SnapshotGame(
        val game: SportsGame,
        val followedTeams: List<String>,
    )

    /** The games file: the window and its games. */
    @Serializable
    data class GamesFile(
        val fetchedAtSec: Long,
        val windowFromSec: Long,
        val windowToSec: Long,
        val followedTeams: List<String>,
        val games: List<SnapshotGame>,
    )

    @After
    fun tearDown() {
        unmockkAll()
        epgDb?.close()
        workDir?.deleteRecursively()
    }

    @Test
    fun snapshot() {
        val outPath = System.getenv("MATCH_SNAPSHOT_DIR")
        assumeTrue("MATCH_SNAPSHOT_DIR is not set: no snapshot", !outPath.isNullOrBlank())
        val dataDir = File(requireNotNull(System.getenv("MATCH_SNAPSHOT_DATA")) { "Set MATCH_SNAPSHOT_DATA" })
        val out = File(outPath!!).apply { mkdirs() }
        val summary = StringBuilder()
        val started = System.currentTimeMillis()

        val work = File(out, ".work").apply { deleteRecursively() }.apply { mkdirs() }
        workDir = work
        val migrations = openDatabases(dataDir, work)
        val dao = epgDb!!.epgIndexDao()
        log(summary, "Databases ready in ${System.currentTimeMillis() - started} ms (guide index migrations known: $migrations)")

        runBlocking {
            setProfileSources()
            channelMatches(dao, out, summary)
            gameChannels(dao, out, work, summary)
        }
        log(summary, "Total time: ${(System.currentTimeMillis() - started) / 1000} s")
        File(out, "summary.txt").writeText(summary.toString())
    }

    // ---------------- Set-up ----------------

    /**
     * Copies the databases. `providers.db` and `xtream_v2.db` go to the places the app opens them
     * from, so the app's own `getInstance` (with its migrations) opens them. `epg_index.db` goes to
     * [work]: the app opens it with Requery, which does not load on the JVM, so it is opened here
     * with the framework SQLite and every migration that [EpgIndexDatabase] has. Returns the
     * versions of these migrations.
     */
    private fun openDatabases(
        dataDir: File,
        work: File,
    ): List<String> {
        for (name in listOf("providers.db", "xtream_v2.db")) copyDb(File(dataDir, name), context.getDatabasePath(name))
        val epgFile = File(work, "epg_index.db")
        copyDb(File(dataDir, "epg_index.db"), epgFile)
        val migrations =
            EpgIndexDatabase::class.java.declaredFields
                .filter { Migration::class.java.isAssignableFrom(it.type) }
                .map {
                    it.isAccessible = true
                    it.get(null) as Migration
                }
        val db =
            Room
                .databaseBuilder(context, EpgIndexDatabase::class.java, epgFile.absolutePath)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(*migrations.toTypedArray())
                .build()
        epgDb = db
        mockkObject(EpgIndexDatabase.Companion)
        every { EpgIndexDatabase.getInstance(any()) } returns db
        return migrations.map { "${it.startVersion}-${it.endVersion}" }.sorted()
    }

    private fun copyDb(
        from: File,
        to: File,
    ) {
        require(from.isFile) { "Missing $from" }
        to.parentFile?.mkdirs()
        for (suffix in listOf("-wal", "-shm", "-journal")) File(to.path + suffix).delete()
        from.copyTo(to, overwrite = true)
        val wal = File(from.path + "-wal")
        if (wal.isFile) wal.copyTo(File(to.path + "-wal"), overwrite = true)
    }

    /** The sources of the profile in use: `MATCH_SNAPSHOT_PROVIDERS`, else every provider. */
    private suspend fun setProfileSources() {
        val all = SettingsDatabase.getInstance(context).providerDao().getAllProvidersList()
        val wanted =
            System
                .getenv("MATCH_SNAPSHOT_PROVIDERS")
                ?.split(',')
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?.toSet()
        val keys = all.filter { wanted == null || it.id in wanted }.map { it.providerKey }.toSet()
        val settings = AppSettings(context)
        settings.setProfileSourceKeys(settings.activeProfileId, keys)
    }

    // ---------------- Guide channel of each live channel ----------------

    /**
     * `channel_matches.tsv`: the guide channel of every live channel of each Xtream source of the
     * profile that has an enabled guide source, as the app's channel list and guide match it.
     */
    private suspend fun channelMatches(
        dao: EpgIndexDao,
        out: File,
        summary: StringBuilder,
    ) {
        val t0 = System.currentTimeMillis()
        val settingsDb = SettingsDatabase.getInstance(context)
        val streams = XtreamDatabase.getInstance(context).streamDao()
        val providers = GuideScope.searchedProviders(ProviderRepository(context).profileSourcesList()).filter { it.type == "XTREAM" }
        val lines = ArrayList<String>()
        val levelCounts = sortedMapOf<String, Int>()
        for (provider in providers) {
            val sourceIds = settingsDb.epgSourceDao().getEnabledSourcesForProvider(provider.id).map { it.id }
            if (sourceIds.isEmpty()) {
                log(summary, "Provider ${provider.id}: no enabled guide source, left out")
                continue
            }
            val rows = withContext(Dispatchers.IO) { streams.getLiveChannelRows(provider.id) }
            // As the app's live channel items: the stream id, the name, the guide id (XtreamMapper).
            val items =
                rows.map { row ->
                    MediaItem(
                        id = row.streamId.toString(),
                        name = row.name,
                        mediaType = MediaType.LIVE_CHANNEL,
                        categoryId = row.categoryId,
                        providerData = row.epgChannelId?.let { mapOf("epgChannelId" to it) } ?: emptyMap(),
                    )
                }
            val matched = XmltvEpgService(context, provider.id).matchGuideChannels(items)
            val levels = guideLevels(dao, sourceIds, items)
            val sourcesOf = guideSourcesById(sourceIds)
            var withMatch = 0
            items.forEachIndexed { i, item ->
                val xmltvId = matched[item.id]
                val (levelMatch, level) = levels[i]
                val levelText =
                    when {
                        xmltvId == null -> ""
                        levelMatch == xmltvId -> level.toString()
                        else -> "?"
                    }
                if (xmltvId != null) withMatch++
                val key = if (xmltvId == null) "none" else "level $levelText"
                levelCounts[key] = (levelCounts[key] ?: 0) + 1
                lines +=
                    listOf(
                        provider.id.toString(),
                        item.id,
                        item.name,
                        item.providerData["epgChannelId"].orEmpty(),
                        xmltvId.orEmpty(),
                        xmltvId?.let { sourcesOf[it]?.joinToString(",") }.orEmpty(),
                        levelText,
                    ).joinToString("\t") { clean(it) }
            }
            log(
                summary,
                "Provider ${provider.id} (${provider.name}): ${items.size} live channels, $withMatch with a guide channel, " +
                    "guide sources $sourceIds",
            )
        }
        val sorted =
            lines.sortedWith(
                compareBy<String>({ it.substringBefore('\t').toLong() }, { it.split('\t')[1].toLong() }),
            )
        File(out, "channel_matches.tsv").writeText(
            (listOf("provider_id\tstream_id\tname\tepg_channel_id\tguide_xmltv_id\tguide_source_ids\tlevel") + sorted)
                .joinToString("\n", postfix = "\n"),
        )
        log(summary, "Guide matches: $levelCounts (${System.currentTimeMillis() - t0} ms)")
    }

    /**
     * The guide channel and the level (1 to 6) that finds it, for each of [items]: the levels of
     * [org.njarasoa.fijerena.core.network.xmltv.GuideChannelLookup] in the same order, with the
     * same DAO queries. Only to tell the level: the match itself comes from the app.
     */
    private suspend fun guideLevels(
        dao: EpgIndexDao,
        sourceIds: List<Long>,
        items: List<MediaItem>,
    ): List<Pair<String?, Int?>> {
        class Asked(
            item: MediaItem,
        ) {
            val guideId = item.providerData["epgChannelId"]?.takeIf { it.isNotBlank() }
            val name = item.name
            val normalized = ChannelNameNormalizer.normalize(item.name)
            val normalizedGuideId = guideId?.let { ChannelNameNormalizer.normalize(it) }?.takeIf { it.isNotEmpty() }
            var match: String? = null
            var level: Int? = null
            var done = false
        }
        val asked = items.map { Asked(it) }

        fun open() = asked.filter { !it.done }

        fun resolve(
            level: Int,
            find: (Asked) -> String?,
        ) {
            for (a in asked) {
                if (a.done) continue
                val found = find(a) ?: continue
                a.match = found
                a.level = level
                a.done = true
            }
        }

        suspend fun lastByKey(
            keys: List<String>,
            query: suspend (List<String>) -> List<org.njarasoa.fijerena.core.network.xmltv.epgindex.GuideChannelKeyRow>,
        ): Map<String, String> {
            val result = HashMap<String, String>()
            for (chunk in keys.distinct().chunked(CHUNK)) for (row in query(chunk)) result[row.matchKey] = row.xmltvId
            return result
        }

        val found = HashSet<String>()
        for (chunk in asked.mapNotNull { it.guideId }.distinct().chunked(CHUNK)) found += dao.findGuideIds(chunk, sourceIds)
        resolve(1) { a -> a.guideId?.takeIf { it in found } }

        val byIdLower = lastByKey(open().mapNotNull { it.guideId?.lowercase() }) { dao.findByIdLower(it, sourceIds) }
        resolve(2) { a -> a.guideId?.let { byIdLower[it.lowercase()] } }

        val byName =
            lastByKey(open().map { it.name }) { names ->
                dao.findByDisplayName(names, names.map { ChannelNameNormalizer.normalize(it) }.distinct(), sourceIds)
            }
        resolve(3) { a -> byName[a.name] }

        for (a in open()) if (a.normalized.isEmpty()) a.done = true

        val left = open()
        val byNormalized =
            lastByKey(left.map { it.normalized } + left.mapNotNull { it.normalizedGuideId }) { dao.findByNormalizedName(it, sourceIds) }
        resolve(4) { a -> byNormalized[a.normalized] }
        resolve(5) { a -> a.normalizedGuideId?.let { byNormalized[it] } }

        val candidates = dao.getContainsCandidates(sourceIds)
        for (a in open().filter { it.normalized.length >= CONTAINS_MIN_LENGTH }) {
            a.match = candidates.firstOrNull { c -> a.normalized.contains(c.matchKey) || c.matchKey.contains(a.normalized) }?.xmltvId
            if (a.match != null) a.level = 6
        }
        return asked.map { it.match to it.level }
    }

    /** Each guide id of [sourceIds] and the guide sources that have it. */
    private fun guideSourcesById(sourceIds: List<Long>): Map<String, List<Long>> {
        val result = HashMap<String, MutableList<Long>>()
        epgDb!!
            .openHelper.readableDatabase
            .query("SELECT xmltv_id, source_id FROM epg_channel WHERE source_id IN (${sourceIds.joinToString(",")}) ORDER BY source_id")
            .use { c ->
                while (c.moveToNext()) {
                    val sources = result.getOrPut(c.getString(0)) { ArrayList() }
                    if (c.getLong(1) !in sources) sources += c.getLong(1)
                }
            }
        return result
    }

    // ---------------- Games and their channels ----------------

    /**
     * `games.json` and `game_channels.tsv`: the followed teams' games of the next 7 days and the
     * channels the app finds for each, best first.
     */
    private suspend fun gameChannels(
        dao: EpgIndexDao,
        out: File,
        work: File,
        summary: StringBuilder,
    ) {
        val games = games(work, out, summary)
        val t0 = System.currentTimeMillis()

        // As SportsChannels.source and EpgGuideLookup.load: the profile's sources and guide sources.
        val scope = GuideScope.load(context)
        val timed = TimedGuide(EpgGuideLookup(dao, scope))
        val catalogue = XtreamDatabase.getInstance(context)
        val providerIds = scope.providers.map { it.id }
        val hidden =
            withContext(Dispatchers.IO) {
                scope.providers.associate { provider ->
                    provider.id to
                        catalogue
                            .categoryDao()
                            .getAllCategoriesIncludingExcluded(provider.id, XtreamCategoryEntity.TYPE_LIVE)
                            .filter { it.excluded }
                            .mapTo(HashSet()) { it.categoryId }
                }
            }
        // In memory, as the app parity check of the channel index plan does.
        val index = ChannelIndexDatabase(context, name = null)
        withContext(Dispatchers.IO) { providerIds.forEach { ChannelIndex.build(index, catalogue, it, "snapshot") } }
        val source = DbChannelSource(index, catalogue.streamDao(), providerIds, hidden)
        // The old way too, as the app's parity check: every channel read at once.
        val channels = SportsChannels.readAll(context)
        log(
            summary,
            "Game matching: providers $providerIds, guide sources ${scope.providerIdsBySourceId}, ${channels.size} live channels, " +
                "hidden categories ${hidden.mapValues { it.value.size }} (${System.currentTimeMillis() - t0} ms)",
        )

        val rows = ArrayList<String>()
        var noChannel = 0
        var parityDiffs = 0
        for (g in games.games) {
            val game = g.game
            val found = GameChannelMatcher(timed).match(game, source)
            val fromList = GameChannelMatcher(timed).match(game, channels)
            if (found != fromList) {
                parityDiffs++
                log(summary, "PARITY ${game.id}: index ${found.map { it.stream.streamId }} / list ${fromList.map { it.stream.streamId }}")
            }
            val head =
                listOf(
                    game.source.id + "/" + game.id,
                    Instant.ofEpochSecond(game.startEpochSec).toString(),
                    game.competition.id + " " + game.competition.name,
                    game.home.name,
                    game.away?.name.orEmpty(),
                    g.followedTeams.joinToString(", "),
                )
            if (found.isEmpty()) {
                noChannel++
                rows += (head + listOf("0", "none", "", "", "", "", "", "", "")).joinToString("\t") { clean(it) }
            }
            found.forEachIndexed { i, c -> rows += (head + channelColumns(i + 1, c)).joinToString("\t") { clean(it) } }
        }
        guideResolves(scope, source, ListChannelSource.of(channels), out, summary)
        index.close()
        File(out, "game_channels.tsv").writeText(
            (
                listOf(
                    "game_id\tkickoff_utc\tleague\thome\taway\tfollowed_teams\trank\treason\thow\tprovider_id\tstream_id\t" +
                        "channel_name\tchannel_epg_id\tprogramme\tbroadcaster",
                ) + rows
            ).joinToString("\n", postfix = "\n"),
        )
        log(
            summary,
            "Games: ${games.games.size}, with no channel: $noChannel, index/list differences: $parityDiffs, " +
                "slowest guide read ${timed.slowestMs} ms (the app gives up after 10000 ms) " +
                "(${System.currentTimeMillis() - t0} ms)",
        )
    }

    /**
     * `guide_resolve.tsv`: for every guide channel of the guide sources in [scope], the live channel
     * that a guide programme on it goes to (step 2 of [GameChannelMatcher], [DbChannelSource.resolve]),
     * for each source that reads the guide source. It does not depend on the dates of the games, so
     * it also covers the days the guide does not have yet. [list] is the old way, for the parity count.
     */
    private suspend fun guideResolves(
        scope: GuideScope,
        source: DbChannelSource,
        list: ListChannelSource,
        out: File,
        summary: StringBuilder,
    ) {
        val t0 = System.currentTimeMillis()
        val guideChannels = ArrayList<Triple<Long, String, String>>()
        epgDb!!
            .openHelper.readableDatabase
            .query(
                "SELECT source_id, xmltv_id, display_name FROM epg_channel " +
                    "WHERE source_id IN (${scope.sourceIds.joinToString(",")}) ORDER BY source_id, rowid",
            ).use { c -> while (c.moveToNext()) guideChannels += Triple(c.getLong(0), c.getString(1), c.getString(2)) }
        val rows = ArrayList<String>()
        var resolved = 0
        var parityDiffs = 0
        for ((sourceId, xmltvId, displayName) in guideChannels) {
            for (providerId in scope.providerIdsOf(sourceId)) {
                val programme = GuideProgramme(providerId, xmltvId, displayName, "", null, null, 0, 0)
                val channel = source.resolve(programme)
                val fromList = list.resolve(programme)
                if (channel != fromList) parityDiffs++
                if (channel != null) resolved++
                rows +=
                    listOf(
                        sourceId.toString(),
                        xmltvId,
                        displayName,
                        providerId.toString(),
                        channel?.streamId?.toString().orEmpty(),
                        channel?.name.orEmpty(),
                    ).joinToString("\t") { clean(it) }
            }
        }
        File(out, "guide_resolve.tsv").writeText(
            (listOf("guide_source_id\txmltv_id\tdisplay_name\tprovider_id\tstream_id\tchannel_name") + rows.sorted())
                .joinToString("\n", postfix = "\n"),
        )
        log(
            summary,
            "Guide channels to live channels: ${rows.size} asked, $resolved with a channel, index/list differences: $parityDiffs " +
                "(${System.currentTimeMillis() - t0} ms)",
        )
    }

    private fun channelColumns(
        rank: Int,
        c: GameChannel,
    ): List<String> =
        listOf(
            rank.toString(),
            when (c.how) {
                GameChannelHow.GUIDE_ON_BROADCASTER, GameChannelHow.GUIDE -> "in the guide"
                GameChannelHow.CHANNEL_NAME -> "event channel"
                GameChannelHow.BROADCASTER_CHANNEL -> "on ${c.broadcaster?.name ?: "broadcaster"}"
            },
            c.how.name,
            c.stream.providerId.toString(),
            c.stream.streamId.toString(),
            c.stream.name,
            c.stream.epgChannelId.orEmpty(),
            c.programme?.let { "${it.title} @ ${Instant.ofEpochSecond(it.startSec)} on ${it.channelId}" }.orEmpty(),
            c.broadcaster?.let { "${it.name} (${it.country ?: "-"})" }.orEmpty(),
        )

    /** The games: read from the games file when it is there, else got from ESPN once and written. */
    private suspend fun games(
        work: File,
        out: File,
        summary: StringBuilder,
    ): GamesFile {
        val given = System.getenv("MATCH_SNAPSHOT_GAMES")?.takeIf { it.isNotBlank() }?.let { File(it) }
        val file = given?.let { if (it.name.endsWith(".json")) it else File(it, "games.json") } ?: File(out, "games.json")
        val games =
            if (given != null && file.isFile) {
                log(summary, "Games read from $file")
                json.decodeFromString(GamesFile.serializer(), file.readText())
            } else {
                fetchGames(work, summary).also {
                    file.parentFile?.mkdirs()
                    file.writeText(json.encodeToString(GamesFile.serializer(), it))
                    log(summary, "Games got from ESPN, written to $file")
                }
            }
        if (file.canonicalFile != File(out, "games.json").canonicalFile) file.copyTo(File(out, "games.json"), overwrite = true)
        for (team in games.followedTeams) log(summary, "  $team: ${games.games.count { team in it.followedTeams }} games")
        return games
    }

    /**
     * The followed teams of every profile (each team once), their games of the next 7 days, as the
     * Sports section reads and merges them (SportsData.teamGames, then mergeFollowedGames in
     * core/ui). The HTTP calls go one at a time.
     */
    private suspend fun fetchGames(
        work: File,
        summary: StringBuilder,
    ): GamesFile {
        // NetworkModule.init is not called: its DNS through the Android network API does not work
        // under Robolectric, and without the context NetworkModule uses the system resolver.
        val http = KtorSportsTransport()
        val lock = Mutex()
        var calls = 0
        val transport =
            SportsTransport { url ->
                lock.withLock {
                    calls++
                    http.get(url)
                }
            }
        val data = SportsData(SportsApi(transport), SportsCache(File(work, "sports")))
        val catalogue = XtreamDatabase.getInstance(context)
        val follows = FollowedSports(catalogue)
        val teams = LinkedHashMap<String, SportsTeam>()
        for (profile in SettingsDatabase
            .getInstance(context)
            .profileDao()
            .getAll()
            .sortedBy { it.id }) {
            for (team in follows.get(profile.id).teams) teams.putIfAbsent("${team.source.id}:${team.id}", team)
        }
        val nowSec = System.currentTimeMillis() / 1000
        val toSec = nowSec + WINDOW_SEC
        val byTeam = teams.values.map { team -> label(team) to data.teamGames(team) }
        val kept = ArrayList<SnapshotGame>()
        byTeam
            .flatMap { (label, list) -> list.map { label to it } }
            .filter { (_, g) -> g.state != GameState.FINISHED && g.state != GameState.CANCELLED }
            .filter { (_, g) -> g.startEpochSec >= nowSec - GAME_ON_SEC && g.startEpochSec <= toSec }
            .sortedBy { (_, g) -> g.startEpochSec }
            .forEach { (label, game) ->
                val i = kept.indexOfFirst { it.game.key() == game.key() || TeamNames.sameGame(it.game, game) }
                if (i < 0) {
                    kept += SnapshotGame(game, listOf(label))
                } else if (label !in kept[i].followedTeams) {
                    kept[i] = kept[i].copy(followedTeams = kept[i].followedTeams + label)
                }
            }
        log(summary, "ESPN: $calls calls for ${teams.size} followed teams")
        return GamesFile(nowSec, nowSec - GAME_ON_SEC, toSec, teams.values.map { label(it) }, kept)
    }

    private fun SportsGame.key() = "${source.id}/$id"

    private fun label(team: SportsTeam) = "${team.name} [${team.id}]"

    /** [EpgGuideLookup] as it is, with the time of its slowest read: a read over 10 s gives nothing in the app. */
    private class TimedGuide(
        private val guide: GuideLookup,
    ) : GuideLookup {
        var slowestMs = 0L

        override suspend fun programmesOnChannels(
            epgChannelIds: Collection<String>,
            fromSec: Long,
            toSec: Long,
        ): List<GuideProgramme> = timed { guide.programmesOnChannels(epgChannelIds, fromSec, toSec) }

        override suspend fun searchTitles(
            terms: Collection<String>,
            fromSec: Long,
            toSec: Long,
        ): List<GuideProgramme> = timed { guide.searchTitles(terms, fromSec, toSec) }

        private suspend fun <T> timed(block: suspend () -> T): T {
            val t0 = System.currentTimeMillis()
            return block().also { slowestMs = maxOf(slowestMs, System.currentTimeMillis() - t0) }
        }
    }

    private fun log(
        summary: StringBuilder,
        line: String,
    ) {
        println("[snapshot] $line")
        summary.append(line).append('\n')
    }

    // A tab or a line break in a name would break the TSV row.
    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private companion object {
        const val CHUNK = 400
        const val CONTAINS_MIN_LENGTH = 4
        const val WINDOW_SEC = 7 * 24 * 60 * 60L
        const val GAME_ON_SEC = 3 * 60 * 60L
    }
}
