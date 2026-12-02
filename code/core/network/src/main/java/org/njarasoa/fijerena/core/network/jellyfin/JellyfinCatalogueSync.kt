package org.njarasoa.fijerena.core.network.jellyfin

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.normalizeTmdbId
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xtream.CatalogPart
import org.njarasoa.fijerena.core.network.xtream.CatalogSyncProgress
import org.njarasoa.fijerena.core.network.xtream.ProgressThrottle
import org.njarasoa.fijerena.core.network.xtream.SyncDelta
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix
import org.njarasoa.fijerena.core.network.xtream.db.JellyfinSlotRow
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamSeriesEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.network.xtream.manager.XtreamCategoryExclusionSync
import org.njarasoa.fijerena.core.player.domain.TitleFacts
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Locale

/** What the catalogue sync asks a Jellyfin server. A failure throws. */
interface JellyfinCatalogueSource {
    /** The user's libraries (`/Users/{id}/Views`). */
    suspend fun libraries(): List<JellyfinItem>

    /** One page of items; see [JellyfinApiService.getItemsPage]. */
    suspend fun itemsPage(
        parentId: String?,
        type: String,
        startIndex: Int,
        limit: Int,
        fields: String?,
        minDateLastSaved: String? = null,
        ids: String? = null,
    ): JellyfinItemsPage
}

/**
 * Copies a Jellyfin source's films, shows and every episode into the shared catalogue tables
 * (`xtream_streams` VOD, `xtream_series`, `xtream_episodes`, libraries in `xtream_categories`), each
 * row with its local integer id ([JellyfinLocalIds]) and the Jellyfin id in `serverItemId`. See the
 * Jellyfin merge plan → Phase 1.
 *
 * Each sync:
 * 1. reads the libraries: movies → films, tvshows → shows, mixed → both; the other kinds are left out;
 * 2. the id pass: the ids of every film, show and episode, per library in name order; an item in two
 *    libraries goes in the first;
 * 3. the content pass: every item (a full sync), else only the items changed since the last
 *    finished sync (`MinDateLastSaved`, the watermark minus [WATERMARK_MARGIN_MS]), in pages of
 *    [PAGE_SIZE]; a row that did not change is not written again;
 * 4. the removal pass: deletes the rows the id pass did not find, moves rows to their library, and
 *    fetches the items the id pass found with no row (a page that shifted, a new library);
 * 5. recomputes the hidden categories, then keeps the watermark. A sync that throws keeps nothing,
 *    so the next one starts from the last finished one.
 *
 * A server that lists no item while the source has rows deletes nothing (a server that is
 * starting, a library that does not load). The user's state never comes (`EnableUserData=false`).
 */
class JellyfinCatalogueSync(
    private val providerId: Long,
    serverUrl: String,
    private val loginKey: String,
    private val source: JellyfinCatalogueSource,
    database: XtreamDatabase,
    private val prefs: SharedPreferences,
    private val categoryFilters: suspend () -> CategoryFilters,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val serverUrl = serverUrl.trimEnd('/')
    private val dao = database.jellyfinCatalogueDao()
    private val categoryDao = database.categoryDao()
    private val streamDao = database.streamDao()
    private val seriesDao = database.seriesDao()
    private val episodeDao = database.episodeDao()

    // The server's clock at the first answer of this sync: the next watermark.
    private var serverDateMs: Long? = null
    private var inserted = 0
    private var updated = 0
    private var deleted = 0
    private var films = 0
    private var shows = 0
    private val filmsThrottle = ProgressThrottle()
    private val showsThrottle = ProgressThrottle()

    // The image addresses of every item this sync reads, for each kind's common start
    // (CatalogueImagePrefix); offered after a full sync only, which reads every item.
    private val posterSample = CatalogueImagePrefix.Sample()
    private val coverSample = CatalogueImagePrefix.Sample()
    private val backdropSample = CatalogueImagePrefix.Sample()

    private class Library(
        val id: String,
        val name: String,
        val films: Boolean,
        val shows: Boolean,
    )

    /** Runs one sync; returns the rows added, rewritten and deleted. */
    suspend fun run(): SyncDelta =
        withContext(Dispatchers.IO) {
            try {
                sync()
            } finally {
                CatalogSyncProgress.done(providerId, CatalogPart.FILMS)
                CatalogSyncProgress.done(providerId, CatalogPart.SHOWS)
            }
        }

    private suspend fun sync(): SyncDelta {
        val startMs = now()
        val watermark = prefs.getLong(KEY_WATERMARK, 0L).takeIf { it > 0L }
        val full =
            watermark == null ||
                prefs.getString(KEY_LOGIN, null) != loginKey ||
                prefs.getInt(KEY_MAPPING, 0) != MAPPING_VERSION ||
                startMs - prefs.getLong(KEY_FULL_AT, 0L) >= FULL_SYNC_INTERVAL_MS
        val minDate = if (full || watermark == null) null else Instant.ofEpochMilli(watermark - WATERMARK_MARGIN_MS).toString()

        val libraries =
            source
                .libraries()
                .mapNotNull { library ->
                    when (library.collectionType?.lowercase(Locale.ROOT)) {
                        "movies" -> Library(library.id, library.name, films = true, shows = false)
                        "tvshows" -> Library(library.id, library.name, films = false, shows = true)
                        null, "", "mixed" -> Library(library.id, library.name, films = true, shows = true)
                        else -> null
                    }
                }.sortedWith(compareBy<Library, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id })
        val filmLibraries = libraries.filter { it.films }
        val showLibraries = libraries.filter { it.shows }

        // The id pass. Library ids are shared strings, so the maps hold one string per item.
        val filmIds = HashMap<String, String>()
        val showIds = HashMap<String, String>()
        val episodeIds = HashSet<String>()
        for (library in filmLibraries) {
            forEachPage(library.id, TYPE_MOVIE, null, ID_PAGE_SIZE) { items -> items.forEach { filmIds.putIfAbsent(key(it), library.id) } }
        }
        for (library in showLibraries) {
            forEachPage(library.id, TYPE_SERIES, null, ID_PAGE_SIZE) { items -> items.forEach { showIds.putIfAbsent(key(it), library.id) } }
        }
        for (library in showLibraries) {
            forEachPage(library.id, TYPE_EPISODE, null, ID_PAGE_SIZE) { items -> items.forEach { episodeIds += key(it) } }
        }
        val serverEmpty = filmIds.isEmpty() && showIds.isEmpty() && episodeIds.isEmpty()
        val keepRows = serverEmpty && dao.countRows(providerId) > 0
        if (keepRows) Log.w(TAG, "Source $providerId: the server lists no item, nothing deleted")

        writeLibraries(filmLibraries, XtreamCategoryEntity.TYPE_VOD, deleteOthers = !keepRows)
        writeLibraries(showLibraries, XtreamCategoryEntity.TYPE_SERIES, deleteOthers = !keepRows)

        // The content pass. Items listed after the id pass have no entry: kept in late* so the
        // removal pass does not delete them.
        val lateFilms = HashSet<String>()
        val lateShows = HashSet<String>()
        val lateEpisodes = HashSet<String>()
        for (library in filmLibraries) {
            forEachPage(library.id, TYPE_MOVIE, CONTENT_FIELDS, PAGE_SIZE, minDate) { items ->
                writeFilms(items) { id -> filmIds[id] ?: library.id.also { lateFilms += id } }
            }
        }
        for (library in showLibraries) {
            forEachPage(library.id, TYPE_SERIES, CONTENT_FIELDS, PAGE_SIZE, minDate) { items ->
                writeShows(items) { id -> showIds[id] ?: library.id.also { lateShows += id } }
            }
        }
        for (library in showLibraries) {
            forEachPage(library.id, TYPE_EPISODE, CONTENT_FIELDS, PAGE_SIZE, minDate) { items ->
                items.forEach { if (key(it) !in episodeIds) lateEpisodes += key(it) }
                writeEpisodes(items)
            }
        }

        // The removal pass. Each match leaves its map, so what stays in a map has no row yet.
        if (!keepRows) {
            sweepFilms(filmIds, lateFilms)
            sweepShows(showIds, lateShows)
            sweepEpisodes(episodeIds, lateEpisodes)
            fetchMissing(TYPE_MOVIE, filmIds.keys) { items -> writeFilms(items) { id -> filmIds.getValue(id) } }
            fetchMissing(TYPE_SERIES, showIds.keys) { items -> writeShows(items) { id -> showIds.getValue(id) } }
            fetchMissing(TYPE_EPISODE, episodeIds) { items -> writeEpisodes(items) }
        }

        XtreamCategoryExclusionSync.recompute(categoryDao, streamDao, seriesDao, providerId, categoryFilters())
        if (full) {
            streamDao.offerImagePrefix(providerId, XtreamStreamEntity.TYPE_VOD, posterSample)
            seriesDao.offerImagePrefix(providerId, CatalogueImagePrefix.KIND_COVER, coverSample)
            seriesDao.offerImagePrefix(providerId, CatalogueImagePrefix.KIND_BACKDROP, backdropSample)
        }

        prefs.edit(commit = true) {
            putLong(KEY_WATERMARK, serverDateMs ?: startMs)
            putString(KEY_LOGIN, loginKey)
            putInt(KEY_MAPPING, MAPPING_VERSION)
            if (full) putLong(KEY_FULL_AT, startMs)
        }
        Log.i(TAG, "Source $providerId: ${if (full) "full" else "changes"} sync, +$inserted ~$updated -$deleted")
        return SyncDelta(inserted = inserted, updated = updated, deleted = deleted)
    }

    /** Calls [block] with each page of [type] under [parentId], until a page comes short. */
    private suspend fun forEachPage(
        parentId: String?,
        type: String,
        fields: String?,
        pageSize: Int,
        minDate: String? = null,
        ids: String? = null,
        block: (List<JellyfinItem>) -> Unit,
    ) {
        var start = 0
        while (true) {
            val page = source.itemsPage(parentId, type, start, pageSize, fields, minDate, ids)
            if (serverDateMs == null) serverDateMs = page.serverDateMs
            if (page.items.isNotEmpty()) block(page.items)
            start += page.items.size
            if (page.items.size < pageSize || start >= page.totalRecordCount) return
        }
    }

    /** Fetches [ids] (missing rows) by id, [MISSING_PAGE_SIZE] at a time. */
    private suspend fun fetchMissing(
        type: String,
        ids: Collection<String>,
        block: (List<JellyfinItem>) -> Unit,
    ) {
        ids.toList().chunked(MISSING_PAGE_SIZE).forEach { chunk ->
            forEachPage(null, type, CONTENT_FIELDS, MISSING_PAGE_SIZE, ids = chunk.joinToString(",")) { items ->
                // Only the asked ones: a server that does not filter by id lists everything.
                val wanted = chunk.toHashSet()
                block(items.filter { key(it) in wanted })
            }
        }
    }

    private fun writeLibraries(
        libraries: List<Library>,
        type: String,
        deleteOthers: Boolean,
    ) {
        categoryDao.insertAll(
            libraries.map { library ->
                XtreamCategoryEntity(
                    categoryId = library.id,
                    providerId = providerId,
                    categoryName = library.name,
                    type = type,
                    contentHash = XtreamCategoryEntity.computeHash(library.id, providerId, library.name, 0, type),
                )
            },
        )
        if (!deleteOthers) return
        val keep = libraries.map { it.id }.toSet()
        val gone = categoryDao.getCategoryIds(providerId, type).filter { it !in keep }
        gone.chunked(BATCH).forEach { categoryDao.deleteByIds(providerId, type, it) }
    }

    /** The slots of [ids] with the rows now in them ([read] by primary key), and their content hashes. */
    private class PageSlots(
        val slots: Map<String, JellyfinLocalIds.Slot>,
        val hashes: Map<Int, Int>,
    )

    private fun pageSlots(
        ids: List<String>,
        read: (List<Int>) -> List<JellyfinSlotRow>,
    ): PageSlots {
        val candidates = ids.flatMap { JellyfinLocalIds.slots(it).asList() }.distinct()
        val rows = candidates.chunked(BATCH).flatMap(read)
        val slots = JellyfinLocalIds.resolve(ids, rows.associate { it.localId to it.serverItemId })
        return PageSlots(slots, rows.associate { it.localId to it.contentHash })
    }

    private fun episodeSlotRows(candidates: List<Int>): List<JellyfinSlotRow> =
        dao.episodeSlots(providerId, candidates.map { it.toString() }).mapNotNull { row ->
            row.id.toIntOrNull()?.let { JellyfinSlotRow(it, row.serverItemId, row.contentHash) }
        }

    /** True when [row] goes to the database: a new slot, or a row whose content changed. */
    private fun counted(
        slot: JellyfinLocalIds.Slot,
        storedHash: Int?,
        hash: Int,
    ): Boolean =
        when {
            !slot.existed -> true.also { inserted++ }
            storedHash != hash -> true.also { updated++ }
            else -> false
        }

    private fun writeFilms(
        items: List<JellyfinItem>,
        category: (String) -> String,
    ) {
        val unique = items.distinctBy { key(it) }
        val page = pageSlots(unique.map { key(it) }) { dao.streamSlots(providerId, XtreamStreamEntity.TYPE_VOD, it) }
        val rows =
            unique.mapNotNull { item ->
                val id = key(item)
                val slot = page.slots[id] ?: return@mapNotNull null.also { noSlot(id) }
                val row = filmRow(item, id, slot.localId, category(id))
                posterSample.add(row.streamIcon)
                val hashed = row.copy(contentHash = row.copy(contentHash = 0).hashCode())
                hashed.takeIf { counted(slot, page.hashes[slot.localId], it.contentHash) }
            }
        if (rows.isNotEmpty()) streamDao.insertAll(rows)
        films += unique.size
        if (filmsThrottle.ready()) CatalogSyncProgress.report(providerId, CatalogPart.FILMS, films)
    }

    private fun writeShows(
        items: List<JellyfinItem>,
        category: (String) -> String,
    ) {
        val unique = items.distinctBy { key(it) }
        val page = pageSlots(unique.map { key(it) }) { dao.seriesSlots(providerId, it) }
        val rows =
            unique.mapNotNull { item ->
                val id = key(item)
                val slot = page.slots[id] ?: return@mapNotNull null.also { noSlot(id) }
                val row = showRow(item, id, slot.localId, category(id))
                coverSample.add(row.cover)
                backdropSample.add(row.backdropPath)
                val hashed = row.copy(contentHash = row.copy(contentHash = 0).hashCode())
                hashed.takeIf { counted(slot, page.hashes[slot.localId], it.contentHash) }
            }
        if (rows.isNotEmpty()) seriesDao.insertAll(rows)
        reportShows(unique.size)
    }

    /** Episodes, each under its show's local id; an episode whose show has no row is left out. */
    private fun writeEpisodes(items: List<JellyfinItem>) {
        val unique = items.distinctBy { key(it) }
        val showKeys = unique.mapNotNull { it.seriesId?.let(JellyfinLocalIds::normalize) }.distinct()
        val showSlots = pageSlots(showKeys) { dao.seriesSlots(providerId, it) }
        val page = pageSlots(unique.map { key(it) }, ::episodeSlotRows)
        val rows =
            unique.mapNotNull { item ->
                val showId =
                    item.seriesId
                        ?.let(JellyfinLocalIds::normalize)
                        ?.let { showSlots.slots[it] }
                        ?.takeIf { it.existed }
                        ?.localId ?: return@mapNotNull null
                val id = key(item)
                val slot = page.slots[id] ?: return@mapNotNull null.also { noSlot(id) }
                val row = episodeRow(item, id, slot.localId, showId)
                val hashed = row.copy(contentHash = row.copy(contentHash = 0).hashCode())
                hashed.takeIf { counted(slot, page.hashes[slot.localId], it.contentHash) }
            }
        if (rows.isNotEmpty()) episodeDao.insertAll(rows)
        reportShows(unique.size)
    }

    private fun reportShows(count: Int) {
        shows += count
        if (showsThrottle.ready()) CatalogSyncProgress.report(providerId, CatalogPart.SHOWS, shows)
    }

    private fun noSlot(id: String) = Log.w(TAG, "Source $providerId: no free local id for $id, left out")

    private fun sweepFilms(
        ids: HashMap<String, String>,
        late: Set<String>,
    ) {
        var after = 0
        while (true) {
            val rows = dao.streamsAfter(providerId, XtreamStreamEntity.TYPE_VOD, after, BATCH)
            if (rows.isEmpty()) return
            val gone = mutableListOf<Int>()
            val moves = mutableMapOf<String, MutableList<Int>>()
            for (row in rows) {
                val library = row.serverItemId?.let { ids.remove(it) }
                when {
                    library == null -> if (row.serverItemId !in late) gone += row.localId
                    library != row.categoryId -> moves.getOrPut(library) { mutableListOf() } += row.localId
                }
            }
            if (gone.isNotEmpty()) streamDao.deleteByIds(providerId, XtreamStreamEntity.TYPE_VOD, gone)
            moves.forEach { (library, moved) -> dao.moveStreams(providerId, XtreamStreamEntity.TYPE_VOD, moved, library) }
            deleted += gone.size
            after = rows.last().localId
        }
    }

    private fun sweepShows(
        ids: HashMap<String, String>,
        late: Set<String>,
    ) {
        var after = 0
        while (true) {
            val rows = dao.seriesAfter(providerId, after, BATCH)
            if (rows.isEmpty()) return
            val gone = mutableListOf<Int>()
            val moves = mutableMapOf<String, MutableList<Int>>()
            for (row in rows) {
                val library = row.serverItemId?.let { ids.remove(it) }
                when {
                    library == null -> if (row.serverItemId !in late) gone += row.localId
                    library != row.categoryId -> moves.getOrPut(library) { mutableListOf() } += row.localId
                }
            }
            if (gone.isNotEmpty()) dao.deleteSeries(providerId, gone)
            moves.forEach { (library, moved) -> dao.moveSeries(providerId, moved, library) }
            deleted += gone.size
            after = rows.last().localId
        }
    }

    private fun sweepEpisodes(
        ids: HashSet<String>,
        late: Set<String>,
    ) {
        var after = ""
        while (true) {
            val rows = dao.episodesAfter(providerId, after, BATCH)
            if (rows.isEmpty()) return
            val gone = rows.filter { row -> row.serverItemId.let { it == null || (!ids.remove(it) && it !in late) } }.map { it.id }
            if (gone.isNotEmpty()) dao.deleteEpisodes(providerId, gone)
            deleted += gone.size
            after = rows.last().id
        }
    }

    private fun filmRow(
        item: JellyfinItem,
        id: String,
        localId: Int,
        categoryId: String,
    ) = XtreamStreamEntity(
        streamId = localId,
        providerId = providerId,
        type = XtreamStreamEntity.TYPE_VOD,
        num = 0,
        name = item.name,
        streamType = "movie",
        streamIcon = primaryImage(item),
        added = item.dateCreated?.let(::epochSeconds)?.toString(),
        categoryId = categoryId,
        description = item.overview,
        genre = genres(item),
        releaseDate = releaseDate(item),
        rating = rating(item),
        duration = item.runTimeTicks?.let(::clock),
        contentRating = item.officialRating,
        tmdbId = tmdbId(item),
        containerExtension = item.container?.substringBefore(',')?.ifBlank { null },
        facts = facts(item),
        serverItemId = id,
    )

    private fun showRow(
        item: JellyfinItem,
        id: String,
        localId: Int,
        categoryId: String,
    ) = XtreamSeriesEntity(
        seriesId = localId,
        providerId = providerId,
        name = item.name,
        cover = primaryImage(item),
        plot = item.overview,
        genre = genres(item),
        releaseDate = releaseDate(item),
        lastModified = item.dateLastMediaAdded?.let(::epochSeconds)?.toString(),
        rating = rating(item),
        rating5based = item.communityRating?.let { it / 2.0 },
        categoryId = categoryId,
        backdropPath =
            item.backdropImageTags.firstOrNull()?.let { tag ->
                "$serverUrl/Items/${item.id}/Images/Backdrop/0?maxWidth=1280&tag=$tag"
            },
        contentRating = item.officialRating,
        tmdbId = tmdbId(item),
        facts = facts(item),
        serverItemId = id,
    )

    private fun episodeRow(
        item: JellyfinItem,
        id: String,
        localId: Int,
        showId: Int,
    ) = XtreamEpisodeEntity(
        id = localId.toString(),
        seriesId = showId,
        providerId = providerId,
        season = item.parentIndexNumber,
        episodeNum = item.indexNumber ?: 0,
        title = item.name,
        containerExtension = item.container?.substringBefore(',').orEmpty(),
        overview = item.overview,
        airDate = item.premiereDate?.take(DATE_LENGTH),
        duration = item.runTimeTicks?.let(::clock),
        durationSecs = item.runTimeTicks?.let { (it / TICKS_PER_SECOND).toInt() },
        rating = rating(item),
        movieImage = primaryImage(item),
        tmdbId = tmdbId(item),
        serverItemId = id,
    )

    // No api_key: Jellyfin serves images without a login, and a token in a stored URL would leak.
    private fun primaryImage(item: JellyfinItem): String? =
        item.imageTags["Primary"]?.let { tag -> "$serverUrl/Items/${item.id}/Images/Primary?maxHeight=400&tag=$tag" }

    private fun genres(item: JellyfinItem): String? = item.genres.joinToString(", ").ifEmpty { null }

    private fun releaseDate(item: JellyfinItem): String? = item.premiereDate?.take(DATE_LENGTH) ?: item.productionYear?.toString()

    private fun rating(item: JellyfinItem): String? = item.communityRating?.let { String.format(Locale.US, "%.1f", it) }

    private fun facts(item: JellyfinItem): String? =
        TitleFacts(
            countries = item.productionLocations.filter { it.isNotBlank() },
            originalTitle = item.originalTitle?.takeIf { it.isNotBlank() },
            studios = item.studios.map { it.name }.filter { it.isNotBlank() },
            tagline = item.taglines.firstOrNull { it.isNotBlank() },
            status = item.status?.takeIf { it.isNotBlank() },
        ).takeIf { it != TitleFacts() }?.toJson()

    companion object {
        private const val TAG = "JellyfinCatalogueSync"

        /** Raise it when the rows a sync writes change: the next sync is then a full one. */
        const val MAPPING_VERSION = 1

        const val PAGE_SIZE = 300
        const val ID_PAGE_SIZE = 1000
        const val MISSING_PAGE_SIZE = 100
        const val FULL_SYNC_INTERVAL_MS = 7 * 24 * 3600 * 1000L
        const val WATERMARK_MARGIN_MS = 60_000L

        internal const val KEY_WATERMARK = "jellyfin_sync_watermark_ms"
        internal const val KEY_FULL_AT = "jellyfin_full_sync_at_ms"
        internal const val KEY_LOGIN = "jellyfin_sync_login"
        internal const val KEY_MAPPING = "jellyfin_sync_mapping"

        internal const val TYPE_MOVIE = "Movie"
        internal const val TYPE_SERIES = "Series"
        internal const val TYPE_EPISODE = "Episode"

        /** Valid `ItemFields` names only: PremiereDate, Container and the image tags come without asking. */
        internal const val CONTENT_FIELDS =
            "ProviderIds,Overview,Genres,DateCreated,DateLastSaved,DateLastMediaAdded,OriginalTitle,ProductionLocations,Taglines,Studios"

        private const val BATCH = 900
        private const val DATE_LENGTH = 10
        private const val TICKS_PER_SECOND = 10_000_000L

        private fun key(item: JellyfinItem): String = JellyfinLocalIds.normalize(item.id)

        /** The TMDB id in any case of the key ("Tmdb", "tmdb"). */
        internal fun tmdbId(item: JellyfinItem): String? =
            item.providerIds.entries
                .firstOrNull { it.key.equals("Tmdb", ignoreCase = true) }
                ?.value
                .normalizeTmdbId()

        private fun epochSeconds(iso: String): Long? =
            try {
                Instant.parse(iso).epochSecond
            } catch (_: DateTimeParseException) {
                null
            }

        /** Ticks (100 ns) as "H:MM:SS". */
        private fun clock(ticks: Long): String {
            val seconds = ticks / TICKS_PER_SECOND
            return String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        }

        /**
         * The sync of [entity] through [source], with the source's own cache prefs
         * (`xtream_cache_<id>`, cleared when the source goes) and the active profile's filters.
         */
        fun create(
            context: Context,
            entity: ProviderEntity,
            source: JellyfinCatalogueSource,
        ): JellyfinCatalogueSync {
            val app = context.applicationContext
            return JellyfinCatalogueSync(
                providerId = entity.id,
                serverUrl = entity.url,
                loginKey = loginKey(entity),
                source = source,
                database = XtreamDatabase.getInstance(app),
                prefs = app.getSharedPreferences("xtream_cache_${entity.id}", Context.MODE_PRIVATE),
                categoryFilters = { ProviderRepository(app).getProviderSettings(entity.id).categoryFilters },
            )
        }

        /** Changes when the source's server or user changes: the next sync is then a full one. No password in it. */
        internal fun loginKey(entity: ProviderEntity): String = "${entity.url.trim().trimEnd('/')}|${entity.username}".hashCode().toString()
    }
}
