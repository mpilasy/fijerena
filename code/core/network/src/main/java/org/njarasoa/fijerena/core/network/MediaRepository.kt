package org.njarasoa.fijerena.core.network

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.network.catalogue.TmdbCatalogueFeatures
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.CategoryFilters
import org.njarasoa.fijerena.core.network.provider.ParentalRules
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.sync.SyncKind
import org.njarasoa.fijerena.core.network.tmdb.CastMember
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.network.xmltv.XmltvEpgService
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexState
import org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
import org.njarasoa.fijerena.core.network.xtream.FOLLOWED_WATCHED_WINDOW_MS
import org.njarasoa.fijerena.core.network.xtream.NEW_EPISODE_TTL_MS
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteKind
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteStateDao
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteStateEntity
import org.njarasoa.fijerena.core.network.xtream.db.NewEpisodeEntity
import org.njarasoa.fijerena.core.network.xtream.db.RecentPlay
import org.njarasoa.fijerena.core.network.xtream.db.WatchStateDao
import org.njarasoa.fijerena.core.network.xtream.db.WatchStateEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamCategoryEntity
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamEpisodeDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.EpisodeItem
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MediaProvider
import org.njarasoa.fijerena.core.player.domain.MediaType
import org.njarasoa.fijerena.core.player.domain.MovieDetail
import org.njarasoa.fijerena.core.player.domain.PlayableStream
import org.njarasoa.fijerena.core.player.domain.PlaybackStatus
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities
import org.njarasoa.fijerena.core.player.domain.RelatedTitles
import org.njarasoa.fijerena.core.player.domain.SeriesDetail
import org.njarasoa.fijerena.core.player.domain.SeriesId
import org.njarasoa.fijerena.core.player.domain.isCategoryMarker
import org.njarasoa.fijerena.core.player.domain.isResumableAt
import org.njarasoa.fijerena.core.player.domain.isWatchedAt
import org.njarasoa.fijerena.core.player.domain.nextUnwatchedEpisodeId
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.EpgResponse
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class WatchedItem(
    val itemId: String,
    val itemName: String,
    val categoryId: String,
    val contentType: String,
    val timestamp: Long = System.currentTimeMillis(),
    val playbackPosition: Long = 0L,
    val duration: Long = 0L,
    val isCompleted: Boolean = false,
    val episodeId: EpisodeId? = null,
    val episodeExtension: String? = null,
    val seriesId: SeriesId? = null,
    val seriesName: String? = null,
    val audioTrackIndex: Int? = null,
    val subtitleTrackIndex: Int? = null,
)

/**
 * Fraction watched (0..1) when this item is far enough in to be worth resuming but not yet
 * watched ([isResumableAt]), else null — so anything that draws a progress bar is exactly what the
 * detail screen offers a Resume button for.
 */
fun WatchedItem.resumeProgress(): Float? =
    if (isCompleted || !isResumableAt(playbackPosition, duration)) null else playbackPosition.toFloat() / duration.toFloat()

/**
 * A list's progress bars and watched checks by item id, read from the server of a source that keeps
 * watch state there (Jellyfin): see [MediaRepository.getServerListMarks].
 */
data class ListMarks(
    val progress: Map<String, Float>,
    val watched: Set<String>,
)

/**
 * The title a Recent card names, for [oneRowPerTitle]: a film's or a show's name; null for a
 * channel or a card for a lone episode (two channels or two episodes can share a name).
 */
internal fun recentTitleKey(item: MediaItem): String? =
    item.name
        .trim()
        .lowercase()
        .takeIf { it.isNotEmpty() && (item.target is BrowseTarget.Movie || item.target is BrowseTarget.Series) }

/**
 * One Recent card per title of a source: a source can list the same film under two stream ids (two
 * files, or two libraries), and each play of one wrote its own history entry, so the film showed
 * twice. The newest entry stays, in its place.
 */
internal fun oneRowPerTitle(items: List<MediaItem>): List<MediaItem> {
    val seen = HashSet<String>()
    return items.filter { item -> recentTitleKey(item)?.let { seen.add(it) } ?: true }
}

/**
 * `watch_state` row as a [WatchedItem]. `timestamp` becomes `lastPlayedAt`, or 0 when the row has
 * none: a row only marked watched (a mark is not a play, the watched followups plan → Phase 1) or
 * one that `removeFromRecent` cleared, so neither outranks a row that was really played.
 */
private fun WatchStateEntity.toWatchedItem(): WatchedItem =
    WatchedItem(
        itemId = itemId,
        itemName = itemName,
        categoryId = categoryId,
        contentType = contentType,
        timestamp = lastPlayedAt ?: 0L,
        playbackPosition = positionMs,
        duration = durationMs,
        isCompleted = isCompleted,
        episodeId = episodeId?.let { EpisodeId(it) },
        episodeExtension = episodeExtension,
        seriesId = seriesId?.let { SeriesId(it) },
        seriesName = seriesName,
        audioTrackIndex = audioTrackIndex,
        subtitleTrackIndex = subtitleTrackIndex,
    )

/**
 * What [MediaRepository.removeFromRecent] took out of Recent, for [MediaRepository.restoreRecent]
 * — on [providerId]'s source, which a merged list's Undo goes back to.
 */
data class RecentRemoval(
    val contentType: String,
    val plays: List<RecentPlay>,
    val providerId: Long = 0L,
)

@Serializable
data class FavoriteItem(
    val itemId: String,
    val itemName: String,
    val categoryId: String,
    val contentType: String,
    val timestamp: Long = System.currentTimeMillis(),
    /** The profile's tags on this favourite; see the favourite tags plan. */
    val tags: List<String> = emptyList(),
)

@Serializable
data class FavoriteCategoryItem(
    val categoryId: String,
    val categoryName: String,
    val contentType: String,
    val timestamp: Long = System.currentTimeMillis(),
)

/** A favourited stream as a `favorite_state` row. */
private fun FavoriteItem.toEntity(
    providerId: Long,
    profileId: String,
): FavoriteStateEntity =
    FavoriteStateEntity(
        providerId = providerId,
        profileId = profileId,
        itemId = itemId,
        contentType = contentType,
        kind = FavoriteKind.STREAM,
        name = itemName,
        parentCategoryId = categoryId,
        createdAt = timestamp,
        tags = FavoriteStateEntity.encodeTags(tags),
    )

/** A favourited category as a `favorite_state` row: the category id *is* the item id. */
private fun FavoriteCategoryItem.toEntity(
    providerId: Long,
    profileId: String,
): FavoriteStateEntity =
    FavoriteStateEntity(
        providerId = providerId,
        profileId = profileId,
        itemId = categoryId,
        contentType = contentType,
        kind = FavoriteKind.CATEGORY,
        name = categoryName,
        parentCategoryId = null,
        createdAt = timestamp,
    )

@Serializable
data class RecentCategory(
    val categoryId: String,
    val categoryName: String,
    val contentType: String,
    val timestamp: Long = System.currentTimeMillis(),
)

/** Which layer answered [MediaRepository.getGuideForItems]. */
enum class GuideSource {
    /** The XMLTV index built from the guide sources. */
    XMLTV,

    /** The source's own EPG (Xtream `get_simple_data_table`). */
    NATIVE,
}

/**
 * A guide answer with its provenance. [updatedAtMs] is when the index was built or when the
 * newest native payload behind it was fetched; null when nothing says.
 */
data class GuideData(
    val epg: Map<String, EpgResponse>,
    val source: GuideSource,
    val updatedAtMs: Long?,
    /**
     * Windowed answers only ([MediaRepository.getGuideForItemsInWindow]): the last listing end these
     * channels have anywhere, in or out of the window — what tells "the data stops before this day"
     * from "no data". Null when they have none, or when nothing says.
     */
    val latestEndSec: Long? = null,
)

/**
 * [listings] that overlap [windowStartSec]..[windowEndSec): a programme straddling either edge is
 * kept, one ending exactly at the start or starting exactly at the end is not — the predicate of
 * [org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexDao.getProgrammesInWindow], applied to
 * the source's own EPG, which comes back whole.
 */
internal fun windowListings(
    listings: List<EpgProgram>,
    windowStartSec: Long,
    windowEndSec: Long,
): List<EpgProgram> = listings.filter { it.endTime > windowStartSec && it.startTime < windowEndSec }

/**
 * [index]'s window listings per channel, with [native]'s programmes in the window ahead of them: for
 * each channel [native] answers, the ones that end by the index's first programme in the window
 * (all of them when the index has none), then the index's. Ending, not starting: the two guides can
 * place one programme twenty minutes apart, and both copies would overlap in the grid.
 */
internal fun archivePast(
    index: Map<String, EpgResponse>,
    native: Map<String, EpgResponse>,
    windowStartSec: Long,
    windowEndSec: Long,
): Map<String, EpgResponse> {
    val merged = HashMap(index)
    for ((id, response) in native) {
        val indexed = index[id]?.listings.orEmpty()
        val indexStart = indexed.minOfOrNull { it.startTime } ?: Long.MAX_VALUE
        val before = windowListings(response.listings, windowStartSec, windowEndSec).filter { it.endTime <= indexStart }
        if (before.isNotEmpty()) merged[id] = EpgResponse((before + indexed).sortedBy { it.startTime })
    }
    return merged
}

/**
 * Whether a source can have a guide: its own EPG ([supportsNativeEpg]; null while the source is not
 * loaded, which never claims "no guide"), or at least one enabled guide source attached to it.
 */
internal fun hasGuide(
    supportsNativeEpg: Boolean?,
    enabledGuideSources: Int,
): Boolean = supportsNativeEpg != false || enabledGuideSources > 0

/**
 * The sources whose completed `watch_state` rows count on [ownId]'s copies of a title (the watched
 * on every copy change): the Xtream sources of the profile's own source list ([profileKeys], as the
 * merged lists resolve it), when [ownId] is one of them. Otherwise [ownId] alone: a source the
 * profile does not have, or one that is not Xtream (Jellyfin keeps its marks on its server), keeps
 * its marks to itself and reads no other's.
 */
internal fun watchMarkSourceIds(
    ownId: Long,
    providers: List<ProviderEntity>,
    profileKeys: Set<String>?,
): List<Long> {
    val xtream = ProviderRepository.resolveProfileSources(providers, profileKeys).filter { it.type == "XTREAM" }.map { it.id }
    return if (ownId in xtream) xtream else listOf(ownId)
}

class MediaRepository(
    private val context: Context,
    private val providerId: Long,
    // Whose favourites, watch state, Recent Categories and bookmarks this instance reads and writes
    // (the live sync plan → User profiles). Fixed for the instance's lifetime: a profile switch
    // makes a new MediaRepository, so no snapshot can hold one profile's data under another's id.
    private val profileId: String,
    private val providerSettings: ProviderSettings = ProviderSettings.DEFAULT,
    private val watchStateDao: WatchStateDao = XtreamDatabase.getInstance(context).watchStateDao(),
    // Injectable because the unit tests have no Room behind a plain mockk Context.
    private val streamDao: XtreamStreamDao = XtreamDatabase.getInstance(context).streamDao(),
    private val episodeDao: XtreamEpisodeDao = XtreamDatabase.getInstance(context).episodeDao(),
    private val favoriteStateDao: FavoriteStateDao = XtreamDatabase.getInstance(context).favoriteStateDao(),
    private val categoryDao: XtreamCategoryDao = XtreamDatabase.getInstance(context).categoryDao(),
    // Only for transactions spanning several DAOs (setEpisodesWatched). Lazy so the plain-JVM
    // tests above, which never reach it, don't need a real database.
    private val xtreamDb: Lazy<XtreamDatabase> = lazy { XtreamDatabase.getInstance(context) },
    // Queues a Jellyfin track choice (local id, slot) for live sync: see [ServerTrackChoices].
    // Injectable because the unit tests have no Room.
    private val queueTrackChoice: suspend (localId: String, slot: String) -> Unit = { localId, slot ->
        XtreamDatabase.getInstance(context).syncVersionDao().queue(providerId, profileId, SyncKind.TRACK_CHOICE, localId, slot)
    },
    // Where the server's Continue Watching read runs ([continueWatchingItems]). Injectable so the
    // unit tests can run a slow server in virtual time.
    serverCardsDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // The sources whose watched marks also count here ([watchMarkSourceIds]). Read on each call, so
    // a source turned on or off for the profile counts from the next list load. Injectable because
    // the unit tests have no Room.
    private val markSourceIds: suspend () -> List<Long> = {
        watchMarkSourceIds(
            providerId,
            SettingsDatabase.getInstance(context).providerDao().getAllProvidersList(),
            AppSettings(context).profileSourceKeys(profileId),
        )
    },
) : Closeable {
    @Volatile
    private var provider: MediaProvider? = null

    private val cacheName = "media_cache_$providerId"
    private val cache: SharedPreferences by lazy {
        context.getSharedPreferences(
            cacheName,
            Context.MODE_PRIVATE,
        )
    }

    // Recent Categories and the last-position bookmarks are per person. The Default profile keeps
    // them in media_cache_<providerId>, where they already live, so nothing moves on upgrade; any
    // other profile gets its own file. The legacy blobs and their migration flags stay in [cache].
    private val profileCache: SharedPreferences by lazy {
        if (profileId == ProfileEntity.DEFAULT_ID) {
            cache
        } else {
            context.getSharedPreferences(profileCacheName(providerId, profileId), Context.MODE_PRIVATE)
        }
    }
    private val appSettings = AppSettings(context)
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val xmltvEpgServiceLazy =
        lazy {
            XmltvEpgService(context, providerId)
        }
    private val xmltvEpgService: XmltvEpgService by xmltvEpgServiceLazy

    private val payloadSizes = ConcurrentHashMap<String, Long>()
    private val fetchTimes = ConcurrentHashMap<String, Long>()

    // Keyed by content type; see recentItems().
    private val recentItemsFlows = ConcurrentHashMap<String, MutableStateFlow<List<MediaItem>?>>()

    // In-memory caches to avoid repeated JSON deserialization from SharedPreferences
    private var cachedWatchHistory: List<WatchedItem>? = null

    private var cachedFavorites: List<FavoriteItem>? = null
    private var cachedFavoriteCategories: List<FavoriteCategoryItem>? = null

    // O(1) lookup sets for isFavorite/isFavoriteCategory — rebuilt when lists change
    private var favoriteIdSet: Set<Pair<String, String>>? = null
    private var favoriteCategoryIdSet: Set<Pair<String, String>>? = null
    private val favoriteLock = Any()

    // The favourites removed this session, by (item, content type), so that the removal's Undo
    // gets their tags (favourite tags plan, FT2) and their date back: a new date is later than the
    // finds of the new episode alerts, and hides them (NE-D7). Guarded by [favoriteLock].
    private val removedFavorites = LinkedHashMap<Pair<String, String>, FavoriteItem>()
    private val watchHistoryLock = Any()

    // Single-thread dispatcher for prefs writes. commit() blocks only this thread. apply() would
    // queue the write in QueuedWork, which a later Service start drains on the main thread (an ANR
    // trap). In-memory caches update on the caller's thread first, so reads stay consistent.
    //
    // watch_state is the exception: savePlaybackPosition/saveLastPlayedItem have no in-memory
    // mirror, so a read on another thread right after a write can race the upsert. A named
    // property so [awaitPendingWrites] can queue onto the same dispatcher.
    private val writeDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val writeScope = AppScopes.create("MediaRepository.write", writeDispatcher)

    private fun SharedPreferences.commitAsync(action: SharedPreferences.Editor.() -> Unit) {
        val prefs = this
        writeScope.launch { prefs.edit(commit = true, action = action) }
    }

    /**
     * Suspends until every write already queued on [writeScope] — specifically the
     * fire-and-forget `watch_state` upserts from [savePlaybackPosition]/[saveLastPlayedItem] — has
     * finished. [writeDispatcher] runs at most one task at a time, so an empty task queued here
     * can only run once every earlier one has. The player's last write awaits this before Back,
     * so the details page it returns to reads the new position; tests use it too.
     */
    suspend fun awaitPendingWrites() {
        withContext(writeDispatcher) {}
    }

    companion object {
        private const val GUIDE_TAG = "GuidePage"

        /** How long Continue Watching waits for one show's episode list from the provider. */
        private const val UP_NEXT_FETCH_TIMEOUT_MS = 5_000L

        /** How many removed favourites [removedFavorites] keeps for their Undo. */
        private const val REMOVED_FAVORITES_KEPT = 50

        private const val KEY_WATCH_HISTORY = "watch_history_v3"
        private const val KEY_WATCH_HISTORY_V2 = "watch_history_v2"
        private const val KEY_WATCH_STATE_MIGRATED = "watch_state_migrated_v1"
        private const val KEY_FAVORITES_MIGRATED = "favorites_migrated_v1"
        private const val KEY_FAVORITES = "favorites_v2"
        private const val KEY_FAVORITE_CATEGORIES = "favorite_categories"
        private const val KEY_RECENT_CATEGORIES = "recent_categories"
        private const val MAX_RECENT_CATEGORIES = 20

        /**
         * A non-Default profile's own prefs file for [providerId]. Named off `media_cache_<id>` so
         * [org.njarasoa.fijerena.core.network.provider.ProviderRepository]'s provider-delete and
         * orphan sweeps find it by the same prefix.
         */
        fun profileCacheName(
            providerId: Long,
            profileId: String,
        ): String = "media_cache_${providerId}_profile_$profileId"

        /**
         * The Default profile's own keys in the shared `media_cache_<id>`: Recent Categories,
         * bookmarks, Jellyfin track choices and Jellyfin Continue Watching cards.
         */
        internal fun isDefaultProfileKey(key: String): Boolean =
            key.startsWith(KEY_RECENT_CATEGORIES) ||
                key.startsWith("last_") ||
                ServerTrackChoices.isKey(key) ||
                ServerContinueWatching.isKey(key)

        /**
         * Deleting the Default profile: removes what is its own from a provider's shared
         * `media_cache_<id>` — Recent Categories and bookmarks — and its legacy pre-profile blobs,
         * marking them migrated so [backfillAndPurgeWatchState]/[backfillAndPurgeFavorites] never
         * copy them into a profile that no longer exists.
         */
        fun clearDefaultProfile(prefs: SharedPreferences) {
            prefs.edit(commit = true) {
                prefs.all.keys
                    .filter(::isDefaultProfileKey)
                    .forEach(::remove)
                remove(KEY_WATCH_HISTORY)
                remove(KEY_WATCH_HISTORY_V2)
                remove(KEY_FAVORITES)
                remove(KEY_FAVORITE_CATEGORIES)
                putBoolean(KEY_WATCH_STATE_MIGRATED, true)
                putBoolean(KEY_FAVORITES_MIGRATED, true)
            }
        }

        private const val KEY_LAST_LIVE_CATEGORY = "last_live_category"
        private const val KEY_LAST_LIVE_ITEM = "last_live_item"
        private const val KEY_LAST_MOVIES_CATEGORY = "last_movies_category"
        private const val KEY_LAST_MOVIES_ITEM = "last_movies_item"
        private const val KEY_LAST_TVSHOWS_CATEGORY = "last_tvshows_category"
        private const val KEY_LAST_TVSHOWS_ITEM = "last_tvshows_item"
        private const val KEY_LAST_CONTENT_TYPE = "last_content_type"
    }

    private val usesServerUserData: Boolean
        get() = provider?.capabilities?.supportsServerUserData == true

    val supportsRemoveFromRecent: Boolean
        get() = !usesServerUserData

    /**
     * Whether the source keeps watch state on its server (Jellyfin): its rows' progress bars and
     * watched checks come from [getServerListMarks], not from `watch_state`.
     */
    val keepsWatchStateOnServer: Boolean
        get() = usesServerUserData

    /**
     * Whether anything can be marked watched or unwatched here — a film or an episode ([setWatched]),
     * a season or a whole show ([setEpisodesWatched]). A source that keeps watched state on its
     * server (Jellyfin) writes the mark there, through [MediaProvider.setPlayed]: every source can.
     */
    val supportsMarkWatched: Boolean
        get() = true

    /** Whether favourites here can have tags: false when the source keeps them on its server (FT-D13). */
    val supportsFavoriteTags: Boolean
        get() = !usesServerUserData

    /**
     * Whether the source keeps favourites on its server (Jellyfin): a change goes through
     * [addFavoriteSuspend] / [removeFavoriteSuspend], never [addFavorite] / [removeFavorite], which
     * write this device's list only.
     */
    val keepsFavoritesOnServer: Boolean
        get() = usesServerUserData

    /**
     * The server's favourite ids by content type, where the source keeps favourites there, as last
     * read ([loadServerFavorites], [getFavoritesForContentTypeSuspend]) and changed since: what
     * [isFavorite] and [getFavoriteItemIds] answer from, as they can't ask the server.
     */
    private val serverFavoriteIds = ConcurrentHashMap<String, Set<String>>()

    /** Whether this provider's episodes may roll on to the next one — see ProviderCapabilities. */
    val supportsAutoplayNextEpisode: Boolean
        get() = provider?.capabilities?.supportsAutoplayNextEpisode == true

    fun setProvider(mediaProvider: MediaProvider) {
        provider = mediaProvider
        backfillAndPurgeWatchState()
        backfillAndPurgeFavorites()
    }

    /**
     * One-time per-provider copy of `watch_history_v3` into `watch_state`, then a purge of the blob
     * (the watch state durable storage plan, Phases 2 and 4). The flag is per provider: a provider
     * not opened since Phase 2 can still carry a blob that is not copied. Hooked off [setProvider],
     * not the constructor, so a repository with no provider does not count as a use.
     *
     * Backfill runs first when the flag is unset and the purge always runs after, so history is
     * never deleted before it is copied. Replay-safe: every row goes through the same upsert as
     * [savePlaybackPosition].
     */
    private fun backfillAndPurgeWatchState() {
        val alreadyMigrated = cache.getBoolean(KEY_WATCH_STATE_MIGRATED, false)
        writeScope.launch {
            if (!alreadyMigrated) {
                // Reads the blob, not getWatchHistory(): that reads watch_state, so this loop
                // would copy the table into itself.
                val blobHistory = synchronized(watchHistoryLock) { getWatchHistoryLocked() }
                for (item in blobHistory) {
                    watchStateDao.upsertProgress(
                        providerId = providerId,
                        // The blob predates profiles, so it is the Default profile's history,
                        // whichever profile happens to open this provider first.
                        profileId = ProfileEntity.DEFAULT_ID,
                        itemId = item.itemId,
                        contentType = item.contentType,
                        itemName = item.itemName,
                        categoryId = item.categoryId,
                        positionMs = item.playbackPosition,
                        durationMs = item.duration,
                        isCompleted = item.isCompleted,
                        now = item.timestamp,
                        seriesId = item.seriesId?.raw,
                        episodeId = item.episodeId?.raw,
                        seriesName = item.seriesName,
                        episodeExtension = item.episodeExtension,
                        audioTrackIndex = item.audioTrackIndex,
                        subtitleTrackIndex = item.subtitleTrackIndex,
                    )
                }
                cache.edit(commit = true) { putBoolean(KEY_WATCH_STATE_MIGRATED, true) }
            }
            // The blob is copied by now (here or on an earlier run), so the purge is safe.
            cache.edit(commit = true) {
                remove(KEY_WATCH_HISTORY)
                remove(KEY_WATCH_HISTORY_V2)
            }
            synchronized(watchHistoryLock) {
                cachedWatchHistory = emptyList()
            }
        }
    }

    /**
     * One-time per-provider copy of the `favorites_v2` and `favorite_categories` blobs into
     * `favorite_state`, then a purge of both keys (the favorites durable storage plan). The flag is
     * per provider because the hook is: a provider added later starts from its own unset flag.
     *
     * Runs before the snapshot is first read, because [loadFavoriteSnapshotLocked] fills from the
     * table. Reads the blobs from prefs, as the public getters read the table. Replay-safe: every
     * row goes through the same upsert as a normal favourite.
     */
    private fun backfillAndPurgeFavorites() {
        if (cache.getBoolean(KEY_FAVORITES_MIGRATED, false)) {
            synchronized(favoriteLock) { loadFavoriteSnapshotLocked() }
            return
        }
        val blobFavorites = decodeBlob<FavoriteItem>(KEY_FAVORITES)
        val blobCategories = decodeBlob<FavoriteCategoryItem>(KEY_FAVORITE_CATEGORIES)
        // The blobs predate profiles, so they are the Default profile's favourites, whichever
        // profile happens to open this provider first.
        for (item in blobFavorites) {
            favoriteStateDao.upsert(item.toEntity(providerId, ProfileEntity.DEFAULT_ID))
        }
        for (item in blobCategories) {
            favoriteStateDao.upsert(item.toEntity(providerId, ProfileEntity.DEFAULT_ID))
        }
        cache.edit(commit = true) {
            putBoolean(KEY_FAVORITES_MIGRATED, true)
            remove(KEY_FAVORITES)
            remove(KEY_FAVORITE_CATEGORIES)
        }
        synchronized(favoriteLock) {
            cachedFavorites = null
            cachedFavoriteCategories = null
            favoriteIdSet = null
            favoriteCategoryIdSet = null
            // Refill immediately rather than leaving it to whoever reads first: setProvider runs on
            // Dispatchers.IO, and the first reader is often on Main.
            loadFavoriteSnapshotLocked()
        }
    }

    /**
     * A legacy favourites blob, or an empty list if it is absent or unreadable. An empty list is
     * acceptable only on this one-shot migration read: a corrupt value is about to be deleted.
     */
    private inline fun <reified T> decodeBlob(key: String): List<T> {
        val raw = cache.getString(key, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<T>>(raw)
        } catch (_: Exception) {
            // cancellation-ok: non-suspend
            emptyList()
        }
    }

    fun getProvider(): MediaProvider? = provider

    fun getCapabilities(): ProviderCapabilities? = provider?.capabilities

    fun getProviderSettings(): ProviderSettings = providerSettings

    fun getCategoryFilters(): CategoryFilters = providerSettings.categoryFilters

    fun getProviderId(): Long = providerId

    fun getProfileId(): String = profileId

    // --- Provider-delegated operations ---

    suspend fun connect(): kotlin.Result<Unit> = provider?.connect() ?: kotlin.Result.failure(Exception("No provider set"))

    suspend fun disconnect() {
        provider?.disconnect()
    }

    /** See [MediaProvider.allowConnectRetry]. */
    fun allowConnectRetry() {
        provider?.allowConnectRetry()
    }

    fun isConnected(): Boolean = provider?.isConnected() == true

    suspend fun getCategories(contentType: String): kotlin.Result<List<MediaCategory>> =
        provider?.getCategories(contentType)
            ?: kotlin.Result.failure(Exception("No provider set"))

    /**
     * If no filters are set, returns all categories. A child profile's rules are a filter too: on a
     * source with no category flags of its own (M3U, Jellyfin) they are the only thing that hides
     * the categories that are not a kids' one.
     */
    suspend fun getFilteredCategories(contentType: String): kotlin.Result<List<MediaCategory>> {
        val result = getCategories(contentType)
        if (result.isFailure) return result

        val filters = providerSettings.categoryFilters
        if (filters.filtersNothing) return result

        // Filters on Dispatchers.Default: ScriptDetector.detectScript costs tens of milliseconds
        // for ~870 categories, and callers run on Dispatchers.Main.immediate.
        // A hidden category with a film or series that a Parental controls exception allows shows
        // with only those (Xtream: XtreamCategoryExclusionSync).
        val allowed = if (filters.child == null) emptySet() else allowedCategoryIds(contentType)
        return withContext(Dispatchers.Default) {
            result.map { categories ->
                categories.filter { category ->
                    filters.shouldShowCategory(category.name, films = contentType == ContentType.MOVIES) || category.id in allowed
                }
            }
        }
    }

    suspend fun getItems(
        categoryId: String,
        contentType: String,
    ): kotlin.Result<List<MediaItem>> =
        provider?.getItems(categoryId, contentType)
            ?: kotlin.Result.failure(Exception("No provider set"))

    fun getItemsIfCached(
        categoryId: String,
        contentType: String,
    ): List<MediaItem>? = provider?.getItemsIfCached(categoryId, contentType)

    suspend fun getItemsForSearch(
        categoryId: String,
        contentType: String,
    ): kotlin.Result<List<MediaItem>> =
        provider?.getItems(categoryId, contentType)
            ?: kotlin.Result.failure(Exception("No provider set"))

    suspend fun getAllItems(contentType: String): kotlin.Result<List<MediaItem>> =
        provider?.getAllItems(contentType)
            ?: kotlin.Result.failure(Exception("No provider set"))

    /** Re-fetches a catalogue the provider loads in one piece (remote M3U) — see MediaProvider. */
    suspend fun refreshCatalog(): kotlin.Result<Unit> = provider?.refreshCatalog() ?: kotlin.Result.success(Unit)

    /** Forces the next detail read for [itemId] to go back to the provider — see MediaProvider. */
    suspend fun invalidateCachedDetail(itemId: String) {
        provider?.invalidateCachedDetail(itemId)
    }

    /** See [MediaProvider.getCachedSeriesDetail]. */
    suspend fun getCachedSeriesDetail(seriesId: SeriesId): SeriesDetail? = provider?.getCachedSeriesDetail(seriesId)

    /** See [MediaProvider.getCatalogueTmdbId]. */
    suspend fun getCatalogueTmdbId(
        itemId: String,
        contentType: String,
    ): String? = provider?.getCatalogueTmdbId(itemId, contentType)

    suspend fun getSeriesDetail(seriesId: SeriesId): kotlin.Result<SeriesDetail> =
        provider?.getSeriesDetail(seriesId)
            ?: kotlin.Result.failure(Exception("No provider set"))

    /** See [MediaProvider.fetchEpisodePlot]. */
    suspend fun fetchEpisodePlot(
        seriesId: SeriesId,
        episode: EpisodeItem,
    ): String? = provider?.fetchEpisodePlot(seriesId, episode)

    suspend fun getMovieDetail(movieId: String): kotlin.Result<MovieDetail> =
        provider?.getMovieDetail(movieId)
            ?: kotlin.Result.failure(Exception("No provider set"))

    suspend fun resolvePlayableStream(
        itemId: String,
        contentType: String,
        episodeId: String? = null,
        extension: String? = null,
        subtitleTrackIndex: Int? = null,
    ): kotlin.Result<PlayableStream> =
        provider?.resolvePlayableStream(itemId, contentType, episodeId, extension, subtitleTrackIndex)
            ?: kotlin.Result.failure(Exception("No provider set"))

    /** See [MediaProvider.resolveCatchupStream]. */
    suspend fun resolveCatchupStream(
        itemId: String,
        startEpochSec: Long,
        durationSec: Long,
    ): kotlin.Result<PlayableStream> =
        provider?.resolveCatchupStream(itemId, startEpochSec, durationSec)
            ?: kotlin.Result.failure(Exception("No provider set"))

    /** See [MediaProvider.getCatchupDays]. Empty when the source has no catch-up. */
    suspend fun getCatchupDays(itemIds: Collection<String>): Map<String, Int> =
        provider?.takeIf { it.capabilities.supportsCatchup }?.getCatchupDays(itemIds).orEmpty()

    /**
     * Archive days of the channels among a list's [items] that keep one, for the lists' catch-up
     * badge: category rows and `####` separators are left out. Empty when the lookup fails — a
     * missing badge is the whole cost.
     */
    suspend fun getCatchupDaysForRows(items: List<MediaItem>): Map<String, Int> {
        val channelIds =
            items
                .filter { it.target !is BrowseTarget.CategoryRef && !it.isCategoryMarker }
                .map { it.id }
        val days =
            if (channelIds.isEmpty()) {
                emptyMap()
            } else {
                suspendRunCatching { getCatchupDays(channelIds) }.getOrDefault(emptyMap())
            }
        return days
    }

    /**
     * The ids of the rows among [items] (a Recent list) whose channel or title this source no longer
     * lists ([MediaProvider.missingItems]). Episode cards, category rows and `####` separators are
     * never checked. Empty when the lookup fails: a row not marked gone is the whole cost.
     */
    suspend fun goneFromSource(
        items: List<MediaItem>,
        contentType: String,
    ): Set<String> {
        val ids =
            items
                .filter { it.target !is BrowseTarget.CategoryRef && it.target !is BrowseTarget.Episode && !it.isCategoryMarker }
                .map { it.id }
        val source = provider
        return if (ids.isEmpty() || source == null) {
            emptySet()
        } else {
            suspendRunCatching { source.missingItems(ids, contentType) }.getOrDefault(emptySet())
        }
    }

    suspend fun search(
        query: String,
        contentType: String,
        includeExcluded: Boolean = false,
    ): kotlin.Result<List<MediaItem>>? = provider?.search(query, contentType, includeExcluded)

    /**
     * What the New Episodes read side needs of this source for the profile in use (see
     * `NewEpisodes.forProfile`, core:ui): the rows of the last 30 days and, per show, whether the
     * profile follows it and from when, filtered as Favourite Shows (content filters and the
     * kids' filter). A profile follows a show from its favourite, or from its first play when it
     * played an episode in the last 60 days; a not finished test would be no use here, as an
     * unwatched new episode makes every show not finished. Null when this source has nothing,
     * and on a source that keeps its own state.
     */
    suspend fun getNewEpisodeFacts(now: Long = System.currentTimeMillis()): NewEpisodeFacts? {
        val rows =
            if (usesServerUserData) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) { xtreamDb.value.newEpisodeDao().getAll(providerId) }
                    .filter { now - it.foundAt < NEW_EPISODE_TTL_MS }
            }
        return if (rows.isEmpty()) null else newEpisodeFacts(rows, now)
    }

    private suspend fun newEpisodeFacts(
        rows: List<NewEpisodeEntity>,
        now: Long,
    ): NewEpisodeFacts {
        val favoriteSince =
            withContext(Dispatchers.IO) { favoriteStateDao.getAllOfKind(providerId, profileId, FavoriteKind.STREAM) }
                .filter { it.contentType == ContentType.TV_SHOWS }
                .associate { it.itemId to it.createdAt }
        val watchRows = watchStateDao.getByContentType(providerId, profileId, ContentType.TV_SHOWS)
        val playedAt = watchRows.filter { it.seriesId != null }.groupBy({ it.seriesId }, { it.lastPlayedAt })
        val since: (String) -> Long? = { seriesId ->
            val plays = playedAt[seriesId].orEmpty().filterNotNull()
            val firstPlayKept = plays.minOrNull().takeIf { plays.any { now - it <= FOLLOWED_WATCHED_WINDOW_MS } }
            listOfNotNull(favoriteSince[seriesId], firstPlayKept).minOrNull()
        }
        val series =
            rows
                .map { it.seriesId }
                .distinct()
                .mapNotNull { id -> withContext(Dispatchers.IO) { xtreamDb.value.seriesDao().getSeriesById(providerId, id) } }
        val items =
            rehydrateRatings(
                rehydrateThumbnails(
                    withoutHiddenCategories(
                        series.map { MediaItem(it.seriesId.toString(), it.name, MediaType.SERIES, it.categoryId, providerId = providerId) },
                        ContentType.TV_SHOWS,
                    ),
                    ContentType.TV_SHOWS,
                ),
                ContentType.TV_SHOWS,
            )
        val rowsBySeries = rows.groupBy { it.seriesId }
        val shows =
            items.map { item ->
                val seriesRows = rowsBySeries[item.id.toInt()].orEmpty()
                val storedEpisodes = withContext(Dispatchers.IO) { episodeDao.getEpisodes(providerId, item.id.toInt()) }
                val newIds = seriesRows.mapTo(HashSet()) { it.episodeId }
                val newSeasons =
                    seriesRows
                        .map { it.season }
                        .distinct()
                        .filterTo(HashSet()) { season -> storedEpisodes.filter { it.season == season }.all { it.id in newIds } }
                NewEpisodeFacts.Show(item, since(item.id), newSeasons)
            }
        val seen =
            watchRows
                .filter { it.isCompleted || it.positionMs > 0 || it.lastPlayedAt != null }
                .flatMapTo(HashSet()) { listOfNotNull(it.itemId, it.episodeId) }
        shows.forEach { seen += getSiblingCompletedEpisodeIds(it.item.id) }
        return NewEpisodeFacts(rows, shows, seen)
    }

    /** See [MediaProvider.getRelatedTitles]. Either list is empty when its row should not appear. */
    suspend fun getRelatedTitles(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): RelatedTitles = provider?.getRelatedTitles(itemId, tmdbId, contentType) ?: RelatedTitles()

    /**
     * See [TmdbCatalogueFeatures.findTmdbTitles]: this source's title for each TMDB title, or null.
     * All null for a source without those features: today every source but Xtream (the chart rows
     * are Xtream only, CH-D5).
     */
    suspend fun findTmdbTitles(
        results: List<TmdbRecommendation>,
        contentType: String,
    ): List<MediaItem?> = (provider as? TmdbCatalogueFeatures)?.findTmdbTitles(results, contentType) ?: results.map { null }

    /** See [MediaProvider.getTmdbTitle]. */
    suspend fun getTmdbTitle(
        tmdbId: String?,
        contentType: String,
    ): String? = provider?.getTmdbTitle(tmdbId, contentType)

    /** See [TmdbCatalogueFeatures.getTmdbCredits]. Null for a source without those features. */
    suspend fun getTmdbCredits(
        tmdbId: String?,
        contentType: String,
    ): TitleCredits? = (provider as? TmdbCatalogueFeatures)?.getTmdbCredits(tmdbId, contentType)

    /** See [TmdbCatalogueFeatures.getTmdbKeywords]. Null for a source without those features. */
    suspend fun getTmdbKeywords(
        tmdbId: String?,
        contentType: String,
    ): List<String>? = (provider as? TmdbCatalogueFeatures)?.getTmdbKeywords(tmdbId, contentType)

    /** See [TmdbCatalogueFeatures.getTmdbEpisodeGuests]. Null for a source without those features. */
    suspend fun getTmdbEpisodeGuests(
        tmdbId: String?,
        season: Int,
        episode: Int,
    ): List<CastMember>? = (provider as? TmdbCatalogueFeatures)?.getTmdbEpisodeGuests(tmdbId, season, episode)

    /** See [MediaProvider.getTmdbLogoUrl]. */
    suspend fun getTmdbLogoUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = provider?.getTmdbLogoUrl(tmdbId, contentType)

    /** See [MediaProvider.getTmdbBackdropUrl]. */
    suspend fun getTmdbBackdropUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = provider?.getTmdbBackdropUrl(tmdbId, contentType)

    /** See [MediaProvider.getTmdbTrailerUrl]. */
    suspend fun getTmdbTrailerUrl(
        tmdbId: String?,
        contentType: String,
    ): String? = provider?.getTmdbTrailerUrl(tmdbId, contentType)

    /** See [MediaProvider.getAlternateStreams]. */
    suspend fun getAlternateStreams(
        itemId: String,
        tmdbId: String?,
        contentType: String,
    ): List<MediaItem> = provider?.getAlternateStreams(itemId, tmdbId, contentType) ?: emptyList()

    /** Matches for [query] that search skipped because their category is hidden by category filters. */
    suspend fun countExcludedSearchMatches(
        query: String,
        contentType: String,
    ): Int = provider?.countExcludedSearchMatches(query, contentType) ?: 0

    fun getLastSearchDataSize(contentType: String): Long? = provider?.getLastSearchDataSize(contentType)

    suspend fun getEpg(streamId: String): kotlin.Result<EpgResponse>? = provider?.getEpg(streamId)

    suspend fun getEpgBulk(streamIds: List<String>): kotlin.Result<Map<String, EpgResponse>>? = provider?.getEpgBulk(streamIds)

    suspend fun clearEpgCache() {
        provider?.clearEpgCache()
    }

    suspend fun getEpgBulkForItems(items: List<MediaItem>): kotlin.Result<Map<String, EpgResponse>> = getGuideForItems(items).map { it.epg }

    /**
     * [getEpgBulkForItems] with its provenance: the XMLTV index answers when it holds listings for
     * at least one requested item (not just cached leftovers), the source's native EPG otherwise.
     */
    suspend fun getGuideForItems(items: List<MediaItem>): kotlin.Result<GuideData> {
        try {
            val xmltvResult = xmltvEpgService.getEpgForChannels(items)
            if (items.any { xmltvResult.containsKey(it.id) }) {
                val indexedAtMs =
                    (EpgIndexer.getInstance(context).state.value as? EpgIndexState.Indexed)?.indexedAtMs
                return kotlin.Result.success(GuideData(xmltvResult, GuideSource.XMLTV, indexedAtMs))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to provider EPG
        }
        val streamIds = items.map { it.id }
        val native = provider?.getEpgBulk(streamIds) ?: return kotlin.Result.success(GuideData(emptyMap(), GuideSource.NATIVE, null))
        return native.map { epg ->
            GuideData(epg, GuideSource.NATIVE, if (epg.isEmpty()) null else nativeEpgUpdatedAtMs(streamIds))
        }
    }

    /**
     * One page of the TV Guide (GD4): [items]' listings overlapping [windowStartSec]..[windowEndSec)
     * — one index query for the page ([XmltvEpgService.getEpgForChannelsInWindow]) when the index
     * knows these channels, else the source's own EPG (fetched whole and cut to the window here).
     * Debug builds log the page's time and which path answered.
     */
    suspend fun getGuideForItemsInWindow(
        items: List<MediaItem>,
        windowStartSec: Long,
        windowEndSec: Long,
    ): kotlin.Result<GuideData> {
        val startNs = System.nanoTime()

        fun logPage(path: String) {
            if (BuildConfig.DEBUG) {
                Log.d(GUIDE_TAG, "guide page: ${items.size} channels from $path in ${(System.nanoTime() - startNs) / 1_000_000} ms")
            }
        }
        try {
            val window = xmltvEpgService.getEpgForChannelsInWindow(items, windowStartSec, windowEndSec)
            if (window != null) {
                val indexedAtMs = (EpgIndexer.getInstance(context).state.value as? EpgIndexState.Indexed)?.indexedAtMs
                val epg = withArchivePast(items, window.epg, windowStartSec, windowEndSec)
                logPage("the index")
                return kotlin.Result.success(GuideData(epg, GuideSource.XMLTV, indexedAtMs, window.latestEndSec))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(GUIDE_TAG, "Index query for a guide page failed; asking the source", e)
        }
        val streamIds = items.map { it.id }
        val native =
            provider?.getEpgBulk(streamIds)
                ?: return kotlin.Result.success(GuideData(emptyMap(), GuideSource.NATIVE, null)).also { logPage("nowhere (no source EPG)") }
        return native
            .map { epg ->
                val latestEnd = epg.values.maxOfOrNull { response -> response.listings.maxOfOrNull { it.endTime } ?: Long.MIN_VALUE }
                GuideData(
                    epg = epg.mapValues { (_, response) -> EpgResponse(windowListings(response.listings, windowStartSec, windowEndSec)) },
                    source = GuideSource.NATIVE,
                    updatedAtMs = if (epg.isEmpty()) null else nativeEpgUpdatedAtMs(streamIds),
                    latestEndSec = latestEnd?.takeIf { it != Long.MIN_VALUE },
                )
            }.also { logPage("the source EPG") }
    }

    /**
     * A past day's page from the index ([index]), with the hours before its first programme (the
     * guide file starts where it starts) filled in from the source's own guide, for the channels
     * whose archive reaches them — the programmes catch-up can replay. Only for a window that is
     * entirely past: today's page asks nothing more.
     * See the catchup plan → "Decided while building" 4.
     */
    private suspend fun withArchivePast(
        items: List<MediaItem>,
        index: Map<String, EpgResponse>,
        windowStartSec: Long,
        windowEndSec: Long,
    ): Map<String, EpgResponse> {
        val nowSec = System.currentTimeMillis() / 1000
        val archived =
            if (windowEndSec <= nowSec) {
                getCatchupDays(items.map { it.id }).keys
            } else {
                emptySet()
            }
        val native =
            if (archived.isEmpty()) {
                null
            } else {
                try {
                    provider?.getEpgBulk(archived.toList())?.getOrNull()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(GUIDE_TAG, "The source's guide for the archive's past failed; the index alone", e)
                    null
                }
            }
        return if (native.isNullOrEmpty()) index else archivePast(index, native, windowStartSec, windowEndSec)
    }

    /**
     * Whether this source can have a guide at all — its own EPG, or an enabled guide source attached
     * to it — decided per source, not from the shared index's state (another source's guide being
     * indexed says nothing about this one).
     */
    suspend fun hasGuideForSource(): Boolean {
        val supportsNativeEpg = provider?.capabilities?.supportsEpg
        if (hasGuide(supportsNativeEpg, enabledGuideSources = 0)) return true
        val enabledGuideSources =
            if (providerId <= 0L) {
                0
            } else {
                withContext(Dispatchers.IO) {
                    SettingsDatabase
                        .getInstance(context)
                        .epgSourceDao()
                        .getEnabledSourcesForProvider(providerId)
                        .size
                }
            }
        return hasGuide(supportsNativeEpg, enabledGuideSources)
    }

    /** Newest `xtream_epg_cache` row behind a native answer — the fetch time the guide shows as "updated". */
    private suspend fun nativeEpgUpdatedAtMs(streamIds: List<String>): Long? {
        val intIds = streamIds.mapNotNull { it.toIntOrNull() }
        if (intIds.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            XtreamDatabase
                .getInstance(context)
                .epgCacheDao()
                .getFresh(providerId, intIds, 0L)
                .maxOfOrNull { it.updatedAt }
        }
    }

    fun clearXmltvCache() {
        xmltvEpgService.clearCache()
    }

    /** Drops the guide's channel match maps, if they were built; see [XmltvEpgService.dropChannelMaps]. */
    fun dropGuideChannelMaps() {
        if (xmltvEpgServiceLazy.isInitialized()) xmltvEpgService.dropChannelMaps()
    }

    /** Item id → the guide channel (xmltv id) the guide grid shows for it; empty when there is no index. */
    suspend fun matchGuideChannels(items: List<MediaItem>): Map<String, String> =
        try {
            xmltvEpgService.matchGuideChannels(items)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }

    suspend fun getNowPlayingFromIndex(items: List<MediaItem>): Map<String, EpgProgram> =
        try {
            xmltvEpgService.getNowPlayingForItems(items)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }

    fun hasIndexedEpgData(): Boolean {
        val state =
            org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexer
                .getInstance(context)
                .state.value
        return state !is org.njarasoa.fijerena.core.network.xmltv.epgindex.EpgIndexState.NotIndexed
    }

    suspend fun onPlaybackStarted(itemId: String) {
        provider?.onPlaybackStarted(itemId)
    }

    suspend fun onPlaybackProgress(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        isPaused: Boolean = false,
    ) {
        provider?.onPlaybackProgress(itemId, positionMs, durationMs, isPaused)
    }

    suspend fun onPlaybackStopped(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        provider?.onPlaybackStopped(itemId, positionMs, durationMs)
        // The server has the play's position now: its Continue Watching cards are read again.
        if (usesServerUserData) serverCardsChanged()
    }

    // --- Local-only operations (favorites, watch history, playback progress) ---

    fun saveLastPlayedItem(
        categoryId: String,
        itemId: String,
        itemName: String,
        contentType: String,
        episodeId: EpisodeId? = null,
        episodeExtension: String? = null,
        seriesId: SeriesId? = null,
        seriesName: String? = null,
    ) {
        profileCache.commitAsync {
            when (contentType) {
                ContentType.LIVE_TV -> {
                    putString(KEY_LAST_LIVE_CATEGORY, categoryId)
                    putString(KEY_LAST_LIVE_ITEM, itemId)
                }

                ContentType.MOVIES -> {
                    putString(KEY_LAST_MOVIES_CATEGORY, categoryId)
                    putString(KEY_LAST_MOVIES_ITEM, itemId)
                }

                ContentType.TV_SHOWS -> {
                    putString(KEY_LAST_TVSHOWS_CATEGORY, categoryId)
                    putString(KEY_LAST_TVSHOWS_ITEM, itemId)
                }
            }
            putString(KEY_LAST_CONTENT_TYPE, contentType)
        }

        // A server-backed source (Jellyfin) keeps its history on its server: a row here would only
        // go into the settings export, as history the server does not have.
        if (usesServerUserData) return
        // Owns recency and metadata only (Phase 4, the watch state durable storage plan).
        // Must not name positionMs/durationMs/isCompleted, so a start write can never erase
        // progress a later progress write already stored.
        val recencyNow = System.currentTimeMillis()
        writeScope.launch {
            watchStateDao.upsertRecency(
                providerId = providerId,
                profileId = profileId,
                itemId = itemId,
                contentType = contentType,
                itemName = itemName,
                categoryId = categoryId,
                now = recencyNow,
                seriesId = seriesId?.raw,
                episodeId = episodeId?.raw,
                seriesName = seriesName,
                episodeExtension = episodeExtension,
                audioTrackIndex = null,
                subtitleTrackIndex = null,
            )
        }
    }

    fun getLastCategoryId(contentType: String): String? =
        when (contentType) {
            ContentType.LIVE_TV -> profileCache.getString(KEY_LAST_LIVE_CATEGORY, null)
            ContentType.MOVIES -> profileCache.getString(KEY_LAST_MOVIES_CATEGORY, null)
            ContentType.TV_SHOWS -> profileCache.getString(KEY_LAST_TVSHOWS_CATEGORY, null)
            else -> null
        }

    fun getLastItemId(contentType: String): String? =
        when (contentType) {
            ContentType.LIVE_TV -> profileCache.getString(KEY_LAST_LIVE_ITEM, null)
            ContentType.MOVIES -> profileCache.getString(KEY_LAST_MOVIES_ITEM, null)
            ContentType.TV_SHOWS -> profileCache.getString(KEY_LAST_TVSHOWS_ITEM, null)
            else -> null
        }

    fun getLastContentType(): String? = profileCache.getString(KEY_LAST_CONTENT_TYPE, null)

    // The memory copy of Recent Categories is the truth: the prefs commit runs later on
    // [writeDispatcher]. ConcurrentHashMap because addToCategoryHistory() writes from
    // Dispatchers.IO while getRecentlyViewedCategories() reads on the UI thread.
    // [recentCategoriesLock] makes each read-and-update of the list one step (thread races plan, 8).
    private val cachedRecentCategories: MutableMap<String, List<RecentCategory>> = ConcurrentHashMap()
    private val recentCategoriesLock = Any()

    // Set by clearCache(): its prefs clear also runs later, so a reader must not load the old lists.
    @Volatile
    private var recentCategoriesCleared = false

    fun addToCategoryHistory(
        categoryId: String,
        categoryName: String,
        contentType: String,
    ) {
        val key = KEY_RECENT_CATEGORIES + "_" + contentType
        synchronized(recentCategoriesLock) {
            val existing = cachedRecentCategories[contentType] ?: getRecentCategoryList(key)
            val updated = existing.filter { it.categoryId != categoryId }.toMutableList()
            updated.add(0, RecentCategory(categoryId, categoryName, contentType, System.currentTimeMillis()))
            val trimmed = updated.take(MAX_RECENT_CATEGORIES)
            cachedRecentCategories[contentType] = trimmed
            profileCache.commitAsync { putString(key, json.encodeToString(trimmed)) }
        }
    }

    fun getRecentlyViewedCategories(contentType: String): List<RecentCategory> {
        cachedRecentCategories[contentType]?.let { return it }
        val key = KEY_RECENT_CATEGORIES + "_" + contentType
        return synchronized(recentCategoriesLock) {
            cachedRecentCategories.getOrPut(contentType) { getRecentCategoryList(key) }
        }
    }

    private fun getRecentCategoryList(key: String): List<RecentCategory> {
        if (recentCategoriesCleared) return emptyList()
        val raw = profileCache.getString(key, null) ?: return emptyList()
        return try {
            json.decodeFromString(raw)
        } catch (_: Exception) {
            // cancellation-ok: non-suspend
            emptyList()
        }
    }

    /** Every watch-state row of this provider and profile, across every content type, unbounded. */
    suspend fun getWatchHistory(): List<WatchedItem> = watchStateDao.getAll(providerId, profileId).map { it.toWatchedItem() }

    /**
     * The legacy `watch_history_v3`/`v2` blob, decoded and cached. [backfillAndPurgeWatchState]
     * reads it to copy it into `watch_state` before the purge (Phase 4). `internal` only for tests;
     * a caller outside `synchronized(watchHistoryLock)` gets an unsynchronized read.
     */
    internal fun getWatchHistoryLocked(): List<WatchedItem> {
        val currentCache = cachedWatchHistory
        val history =
            if (currentCache != null) {
                currentCache
            } else {
                val v3Json = cache.getString(KEY_WATCH_HISTORY, null)
                val loaded =
                    if (v3Json != null) {
                        try {
                            json.decodeFromString<List<WatchedItem>>(v3Json)
                        } catch (e: Exception) {
                            // cancellation-ok: non-suspend
                            emptyList()
                        }
                    } else {
                        val v2Json = cache.getString(KEY_WATCH_HISTORY_V2, null)
                        if (v2Json != null) {
                            try {
                                val v2Items = json.decodeFromString<List<WatchedItem>>(v2Json)
                                val normalized =
                                    v2Items.map { item ->
                                        if (item.contentType == ContentType.TV_SHOWS && item.episodeId == null) {
                                            item.copy(episodeId = EpisodeId(item.itemId))
                                        } else {
                                            item
                                        }
                                    }
                                cache.commitAsync { putString(KEY_WATCH_HISTORY, json.encodeToString(normalized)) }
                                normalized
                            } catch (e: Exception) {
                                // cancellation-ok: non-suspend
                                emptyList()
                            }
                        } else {
                            emptyList()
                        }
                    }
                cachedWatchHistory = loaded
                loaded
            }
        return history
    }

    /**
     * No-op since Phase 4 (the watch state durable storage plan): each table upsert dispatches to
     * [writeScope] at once, so there is nothing to flush. Kept so its callers need no change.
     */
    fun flushWatchHistory() {
        // Intentionally empty.
    }

    /**
     * Wipes this provider's watch progress: the `watch_state` rows, the retired blob keys, and the
     * in-memory views of both. Also empties the published Recent lists, so no surface keeps
     * entries whose rows are gone.
     */
    suspend fun clearWatchHistory() {
        // Recorded for live sync unless the provider keeps history itself (Jellyfin) — see
        // the live sync plan → Jellyfin.
        if (usesServerUserData) {
            watchStateDao.deleteAll(providerId, profileId)
        } else {
            watchStateDao.deleteAllRecordingClear(providerId, profileId)
        }
        synchronized(watchHistoryLock) {
            cachedWatchHistory = emptyList()
            cache.commitAsync {
                remove(KEY_WATCH_HISTORY)
                remove(KEY_WATCH_HISTORY_V2)
            }
        }
        recentItemsFlows.values.forEach { it.value = emptyList() }
    }

    fun addFavorite(
        itemId: String,
        itemName: String,
        categoryId: String,
        contentType: String,
    ): Boolean =
        synchronized(favoriteLock) {
            val favorites = getFavoriteItems().toMutableList()
            val alreadyFavorite = favorites.any { it.itemId == itemId && it.contentType == contentType }
            if (!alreadyFavorite) {
                // An Undo of a removal (or favouriting it again soon after) brings its tags and date back.
                val item =
                    removedFavorites.remove(itemId to contentType)?.copy(itemName = itemName, categoryId = categoryId)
                        ?: FavoriteItem(itemId, itemName, categoryId, contentType)
                // No cap: a cap would evict the oldest favourite (the favorites durable storage plan).
                favorites.add(0, item)
                cachedFavorites = favorites
                favoriteIdSet = null
                writeScope.launch { favoriteStateDao.upsertClearingTombstone(item.toEntity(providerId, profileId)) }
            }
            return !alreadyFavorite
        }

    fun removeFavorite(
        itemId: String,
        contentType: String,
    ): Boolean =
        synchronized(favoriteLock) {
            val favorites = getFavoriteItems().toMutableList()
            val favorite = favorites.firstOrNull { it.itemId == itemId && it.contentType == contentType }
            val removed = favorites.removeAll { it.itemId == itemId && it.contentType == contentType }
            if (favorite != null) {
                removedFavorites[itemId to contentType] = favorite
                if (removedFavorites.size > REMOVED_FAVORITES_KEPT) removedFavorites.remove(removedFavorites.keys.first())
                cachedFavorites = favorites
                favoriteIdSet = null
                writeScope.launch {
                    favoriteStateDao.deleteRecordingTombstone(providerId, profileId, itemId, contentType, FavoriteKind.STREAM)
                }
            }
            return removed
        }

    /**
     * Fills both favourite snapshots from `favorite_state` in one read. Caller must hold
     * [favoriteLock].
     *
     * Blocking, not suspending: Compose asks [isFavorite] while it composes a row, and
     * `CategoryViewModel.rebuildVirtualCategories` asks [getFavoriteCategoriesForContentType] from
     * `Dispatchers.Main.immediate`. The `runBlocking(Dispatchers.IO)` is necessary: Room throws on
     * a blocking query on the main thread. [setProvider] warms the snapshot on IO, so a cold read
     * here is rare.
     */
    private fun loadFavoriteSnapshotLocked() {
        if (cachedFavorites != null && cachedFavoriteCategories != null) return
        val rows = runBlocking(Dispatchers.IO) { favoriteStateDao.getAll(providerId, profileId) }
        cachedFavorites =
            rows
                .asSequence()
                .filter { it.kind == FavoriteKind.STREAM }
                .map {
                    FavoriteItem(
                        it.itemId,
                        it.name,
                        it.parentCategoryId ?: "",
                        it.contentType,
                        it.createdAt,
                        FavoriteStateEntity.decodeTags(it.tags),
                    )
                }.toList()
        cachedFavoriteCategories =
            rows
                .asSequence()
                .filter { it.kind == FavoriteKind.CATEGORY }
                .map { FavoriteCategoryItem(it.itemId, it.name, it.contentType, it.createdAt) }
                .toList()
    }

    private fun getFavoriteItems(): List<FavoriteItem> =
        synchronized(favoriteLock) {
            loadFavoriteSnapshotLocked()
            return cachedFavorites.orEmpty()
        }

    fun getFavoritesForContentType(contentType: String): List<MediaItem> =
        synchronized(favoriteLock) {
            val mediaType = contentTypeToMediaType(contentType)
            return getFavoriteItems()
                .asSequence()
                .filter { it.contentType == contentType }
                .map { fav ->
                    MediaItem(
                        id = fav.itemId,
                        name = fav.itemName,
                        mediaType = mediaType,
                        categoryId = fav.categoryId,
                        providerId = providerId,
                    )
                }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .toList()
        }

    fun isFavorite(
        itemId: String,
        contentType: String,
    ): Boolean {
        if (usesServerUserData) return itemId in serverFavoriteIds[contentType].orEmpty()
        return synchronized(favoriteLock) {
            val set =
                favoriteIdSet ?: getFavoriteItems()
                    .mapTo(HashSet()) { it.itemId to it.contentType }
                    .also { favoriteIdSet = it }
            (itemId to contentType) in set
        }
    }

    fun getFavoriteItemIds(contentType: String): Set<String> {
        if (usesServerUserData) return serverFavoriteIds[contentType].orEmpty()
        return synchronized(favoriteLock) {
            val set =
                favoriteIdSet ?: getFavoriteItems()
                    .mapTo(HashSet()) { it.itemId to it.contentType }
                    .also { favoriteIdSet = it }
            val matching = HashSet<String>(set.size)
            for ((id, type) in set) {
                if (type == contentType) {
                    matching.add(id)
                }
            }
            matching
        }
    }

    /** The tags of a stream favourite of this provider; empty when it has none or is not a favourite. */
    fun getFavoriteTags(
        itemId: String,
        contentType: String,
    ): List<String> =
        synchronized(favoriteLock) {
            getFavoriteItems().firstOrNull { it.itemId == itemId && it.contentType == contentType }?.tags.orEmpty()
        }

    /**
     * Sets the tags of a stream favourite of this provider, cleaned by [FavoriteTags.normalise]
     * against [existing] (the profile's tags, so a name in another case uses the existing one).
     * False when the item is not a favourite here (a server-kept favourite has no row to tag).
     */
    fun setFavoriteTags(
        itemId: String,
        contentType: String,
        tags: List<String>,
        existing: Collection<String> = emptyList(),
    ): Boolean =
        synchronized(favoriteLock) {
            val favorites = getFavoriteItems()
            val index = favorites.indexOfFirst { it.itemId == itemId && it.contentType == contentType }
            if (index < 0) return false
            val cleaned = FavoriteTags.normalise(tags, existing)
            cachedFavorites = favorites.toMutableList().also { it[index] = it[index].copy(tags = cleaned) }
            writeScope.launch {
                favoriteStateDao.setTags(providerId, profileId, itemId, contentType, FavoriteStateEntity.encodeTags(cleaned))
            }
            return true
        }

    /** The ids of this provider's [contentType] favourites that have [tag] (without regard to case). */
    fun getFavoriteItemIdsWithTag(
        contentType: String,
        tag: String,
    ): Set<String> =
        synchronized(favoriteLock) {
            getFavoriteItems()
                .filter { fav -> fav.contentType == contentType && fav.tags.any { it.equals(tag, ignoreCase = true) } }
                .mapTo(HashSet()) { it.itemId }
        }

    /** The tags used by this provider's [contentType] favourites. */
    fun getFavoriteTagsInUse(contentType: String): Set<String> =
        synchronized(favoriteLock) {
            getFavoriteItems().filter { it.contentType == contentType }.flatMapTo(HashSet()) { it.tags }
        }

    /** The profile's tags, from its favourites on every provider, sorted; see [FavoriteTags.sorted]. */
    suspend fun getProfileFavoriteTags(): List<String> =
        withContext(Dispatchers.IO) {
            FavoriteTags.sorted(favoriteStateDao.getTagged(profileId).flatMap { FavoriteStateEntity.decodeTags(it.tags) })
        }

    /**
     * Renames the profile's tag [from] to [to] on every provider. Other providers' repositories
     * must drop their snapshot after it ([invalidateFavoriteSnapshot]).
     */
    suspend fun renameFavoriteTag(
        from: String,
        to: String,
    ) {
        withContext(Dispatchers.IO) { favoriteStateDao.renameTag(profileId, from, to) }
        invalidateFavoriteSnapshot()
    }

    /** Removes the profile's tag [name] on every provider; see [renameFavoriteTag]. */
    suspend fun deleteFavoriteTag(name: String) {
        withContext(Dispatchers.IO) { favoriteStateDao.deleteTag(profileId, name) }
        invalidateFavoriteSnapshot()
    }

    /** Streams only — both "Clear All Favorites" dialogs say "favorited streams". */
    fun clearFavorites() =
        synchronized(favoriteLock) {
            cachedFavorites = emptyList()
            favoriteIdSet = null
            writeScope.launch { favoriteStateDao.deleteAllOfKindRecordingTombstones(providerId, profileId, FavoriteKind.STREAM) }
        }

    fun addFavoriteCategory(
        categoryId: String,
        categoryName: String,
        contentType: String,
    ): Boolean =
        synchronized(favoriteLock) {
            val favorites = getFavoriteCategoryItems().toMutableList()
            if (favorites.any { it.categoryId == categoryId && it.contentType == contentType }) {
                return false
            }
            val item = FavoriteCategoryItem(categoryId, categoryName, contentType)
            favorites.add(0, item)
            cachedFavoriteCategories = favorites
            favoriteCategoryIdSet = null
            writeScope.launch { favoriteStateDao.upsertClearingTombstone(item.toEntity(providerId, profileId)) }
            return true
        }

    fun removeFavoriteCategory(
        categoryId: String,
        contentType: String,
    ): Boolean =
        synchronized(favoriteLock) {
            val favorites = getFavoriteCategoryItems().toMutableList()
            val removed = favorites.removeAll { it.categoryId == categoryId && it.contentType == contentType }
            if (!removed) return false
            cachedFavoriteCategories = favorites
            favoriteCategoryIdSet = null
            writeScope.launch {
                favoriteStateDao.deleteRecordingTombstone(providerId, profileId, categoryId, contentType, FavoriteKind.CATEGORY)
            }
            return true
        }

    fun getFavoriteCategoryItems(): List<FavoriteCategoryItem> =
        synchronized(favoriteLock) {
            loadFavoriteSnapshotLocked()
            return cachedFavoriteCategories.orEmpty()
        }

    fun getFavoriteCategoriesForContentType(contentType: String): List<MediaCategory> =
        synchronized(favoriteLock) {
            return@synchronized getFavoriteCategoryItems()
                .asSequence()
                .filter { it.contentType == contentType }
                .map { fav ->
                    MediaCategory(
                        id = fav.categoryId,
                        name = fav.categoryName,
                        isVirtual = false,
                    )
                }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .toList()
        }

    fun isFavoriteCategory(
        categoryId: String,
        contentType: String,
    ): Boolean =
        synchronized(favoriteLock) {
            val set =
                favoriteCategoryIdSet ?: getFavoriteCategoryItems()
                    .mapTo(HashSet()) { it.categoryId to it.contentType }
                    .also { favoriteCategoryIdSet = it }
            return (categoryId to contentType) in set
        }

    fun getFavoriteCategoryIds(contentType: String): Set<String> =
        synchronized(favoriteLock) {
            val set =
                favoriteCategoryIdSet ?: getFavoriteCategoryItems()
                    .mapTo(HashSet()) { it.categoryId to it.contentType }
                    .also { favoriteCategoryIdSet = it }
            val matching = HashSet<String>(set.size)
            for ((id, type) in set) {
                if (type == contentType) {
                    matching.add(id)
                }
            }
            matching
        }

    fun clearFavoriteCategories() =
        synchronized(favoriteLock) {
            cachedFavoriteCategories = emptyList()
            favoriteCategoryIdSet = null
            writeScope.launch { favoriteStateDao.deleteAllOfKindRecordingTombstones(providerId, profileId, FavoriteKind.CATEGORY) }
        }

    /**
     * Records a resume point and the identity of what was played. This write can create the row
     * for a short session ([saveLastPlayedItem] runs only after a few percent), so a caller that
     * knows the episode and series must pass them, or Recent reads an episode as a series. Omitted
     * fields keep the values of the existing row.
     */
    fun savePlaybackPosition(
        itemId: String,
        itemName: String,
        categoryId: String,
        contentType: String,
        position: Long,
        duration: Long,
        audioTrackIndex: Int? = null,
        subtitleTrackIndex: Int? = null,
        episodeId: EpisodeId? = null,
        episodeExtension: String? = null,
        seriesId: SeriesId? = null,
        seriesName: String? = null,
    ) {
        // A server-backed source (Jellyfin) keeps only the track choice here, apart from watch_state.
        if (usesServerUserData && contentType != ContentType.LIVE_TV) {
            saveServerTrackChoice(itemId, contentType, seriesId, audioTrackIndex, subtitleTrackIndex)
        }
        // Live TV never gets a resume point, server-backed providers own this state themselves,
        // and an empty session (left while idle or still buffering) carries no information —
        // writing it would overwrite a real resume point, and any completed mark, with zeroes.
        val shouldRecord =
            contentType != ContentType.LIVE_TV && !usesServerUserData && !(position <= 0L && duration <= 0L)
        if (shouldRecord) {
            val isCompleted = isWatchedAt(position, duration)
            // Owns position, duration, completion and lastPlayedAt (Phase 4, the watch state
            // durable storage plan). The upsert's `COALESCE` keeps the metadata this call omits.
            val progressNow = System.currentTimeMillis()
            writeScope.launch {
                watchStateDao.upsertProgress(
                    providerId = providerId,
                    profileId = profileId,
                    itemId = itemId,
                    contentType = contentType,
                    itemName = itemName,
                    categoryId = categoryId,
                    positionMs = position,
                    durationMs = duration,
                    isCompleted = isCompleted,
                    now = progressNow,
                    seriesId = seriesId?.raw,
                    episodeId = episodeId?.raw,
                    seriesName = seriesName,
                    episodeExtension = episodeExtension,
                    audioTrackIndex = audioTrackIndex,
                    subtitleTrackIndex = subtitleTrackIndex,
                )
            }
        }
    }

    /**
     * Bulk lookup for a category page: every stored position/completion for [contentType],
     * filtered down to [itemIds]. Fetches the whole content type rather than an `IN (…)` query —
     * deliberate, see "Fetching the whole content type…" in the plan — so this is one indexed
     * query plus an in-memory filter instead of a bind-variable list sized to the category.
     */
    suspend fun getPlaybackPositions(
        itemIds: List<String>,
        contentType: String,
    ): Map<String, WatchedItem> {
        val idSet = itemIds.toHashSet()
        val rows = watchStateDao.getByContentType(providerId, profileId, contentType)
        val result = HashMap<String, WatchedItem>()
        for (row in rows) {
            if (row.itemId in idSet) {
                result[row.itemId] = row.toWatchedItem()
            }
        }
        return result
    }

    /**
     * Per-series watch rollup for the TV Shows list: fraction of a series' episodes that are
     * completed, keyed by series id.
     *
     * Series rows can't use [getPlaybackPositions]: history is keyed by episode id, so this is an
     * aggregate over `watch_state` divided by the provider's cached episode count. A series the
     * provider can't count has no entry, so it shows no progress rather than a wrong one.
     *
     * The numerator applies Phase 5 TMDB dedup, so a series watched through one language variant,
     * or on another of the profile's Xtream sources, shows progress on every variant, as its episode
     * list does ([getSiblingCompletedEpisodeIds]).
     */
    suspend fun getSeriesWatchProgress(): Map<String, Float> {
        val totals = provider?.getEpisodeCountsBySeries()
        val result = HashMap<String, Float>()
        if (totals != null && totals.isNotEmpty()) {
            val completedPerSeries = watchStateDao.getSeriesCompletedCounts(providerId, profileId, ContentType.TV_SHOWS)
            val deduped = episodeDao.getSiblingCompletedCountsBySeries(providerId, markSourceIds(), profileId)
            val completed = HashMap<String, Int>(completedPerSeries.size + deduped.size)
            for (row in completedPerSeries) {
                completed[row.seriesId] = row.completed
            }
            // Union by max, not plus: the dedup query reaches only series with a `tmdbId` and
            // episodes still in the catalogue cache, the direct count reaches any series with a
            // `watch_state` row, and both can count the same episode.
            for ((seriesId, count) in deduped) {
                val key = seriesId.toString()
                if (count > (completed[key] ?: 0)) {
                    completed[key] = count
                }
            }
            for ((seriesId, count) in completed) {
                val total = totals[seriesId]
                if (total != null && total > 0) {
                    result[seriesId] = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                }
            }
        }
        return result
    }

    /**
     * TMDB dedup (Phase 5, the watch state durable storage plan): movie ids completed under a
     * different catalogue entry for the same title (another language track, a 4K copy), in this
     * source or in another of the profile's Xtream sources ([watchMarkSourceIds]). Xtream only:
     * other sources have no catalogue rows, so the query returns nothing for them. Only the watched
     * mark crosses: a resume position belongs to one file, and another copy can differ in length.
     */
    suspend fun getSiblingCompletedMovieIds(): Set<String> =
        streamDao
            .getSiblingCompletedStreamIds(providerId, markSourceIds(), profileId, ContentType.MOVIES, XtreamStreamEntity.TYPE_VOD)
            .toSet()

    /**
     * TMDB dedup (Phase 5, the watch state durable storage plan) for episodes: episode ids of
     * [seriesId] completed in a different `xtream_series` row with the same `tmdb_id` (a language
     * or quality variant of the show), in this source or in another of the profile's Xtream
     * sources ([watchMarkSourceIds]), matched by season and episode number. A [seriesId] that is
     * not numeric (a source that is not Xtream) gives no dedup.
     */
    suspend fun getSiblingCompletedEpisodeIds(seriesId: String): Set<String> {
        val numericSeriesId = seriesId.toIntOrNull()
        val result =
            if (numericSeriesId != null) {
                episodeDao.getSiblingCompletedEpisodeIds(providerId, markSourceIds(), profileId, numericSeriesId).toSet()
            } else {
                emptySet()
            }
        return result
    }

    /**
     * Shared per-content-type Recent list. One list feeding every surface that shows it — the
     * browse row, the Live TV preview panel and the player's channel flyout — so they cannot
     * disagree after a write. null means "not loaded yet", which is what callers render a
     * spinner for; an empty list means loaded and genuinely empty.
     */
    fun recentItems(contentType: String): StateFlow<List<MediaItem>?> = recentItemsFlow(contentType).asStateFlow()

    /** Re-reads the Recent list and publishes it to every [recentItems] collector. */
    suspend fun refreshRecentItems(contentType: String): List<MediaItem> {
        // A Recent write just queued (saveLastPlayedItem) lands first: else this reads the old order.
        awaitPendingWrites()
        val items = getRecentItemsSuspend(contentType)
        recentItemsFlow(contentType).value = items
        return items
    }

    private fun recentItemsFlow(contentType: String): MutableStateFlow<List<MediaItem>?> =
        recentItemsFlows.getOrPut(contentType) { MutableStateFlow(null) }

    /**
     * The single "Recent" list: everything watched for [contentType], newest first (in-progress
     * titles are Continue watching's). `watch_state` is unbounded; `AppSettings.recentRowSize` is
     * a display cap per content type that the query takes, so channel surfing cannot push a film
     * out of its own row.
     */
    internal suspend fun getRecentItemsFromWatchState(contentType: String): List<MediaItem> = oneRowPerTitle(recentRows(contentType))

    // Recent's history rows as cards, before [oneRowPerTitle].
    private suspend fun recentRows(contentType: String): List<MediaItem> {
        val mediaType = contentTypeToMediaType(contentType)
        // One size for every source on this device (Settings reorg, D4).
        val limit = appSettings.recentRowSize
        // TV Shows: one card per series rather than one per episode, collapsed in SQL before the
        // LIMIT — collapsing after would yield fewer cards than asked for. See "Series collapse
        // before the limit, not after" in the plan.
        val rows =
            if (contentType == ContentType.TV_SHOWS) {
                watchStateDao.getRecentSeriesCollapsed(providerId, profileId, contentType, limit)
            } else {
                watchStateDao.getRecent(providerId, profileId, contentType, limit)
            }
        return rows.map { it.toWatchedItem().toRecentMediaItem(mediaType) }
    }

    /**
     * A history entry as a Recent row card. A TV Shows entry that knows its series becomes a card
     * for the show, carrying the episode to resume; one that does not stays a card for the episode
     * itself, which plays. Both say so in [MediaItem.target] rather than leaving the nav hosts to
     * infer it, which would send an episode id to the series screen.
     */
    private fun WatchedItem.toRecentMediaItem(mediaType: MediaType): MediaItem {
        val seriesCardId = if (contentType == ContentType.TV_SHOWS) seriesId else null
        return MediaItem(
            id = seriesCardId?.raw ?: itemId,
            name = if (seriesCardId != null) seriesName ?: itemName else itemName,
            mediaType = mediaType,
            categoryId = categoryId,
            target = recentTarget(seriesCardId),
            providerId = this@MediaRepository.providerId,
            lastPlayedAt = timestamp,
        )
    }

    /**
     * A TV Shows history entry is always written from the player, whose stream id is the
     * episode's — so [WatchedItem.itemId] names the episode even on entries too old to carry an
     * explicit `episodeId`, and an entry with no series id is still safe to play.
     */
    private fun WatchedItem.recentTarget(seriesCardId: SeriesId?): BrowseTarget =
        when {
            seriesCardId != null -> {
                BrowseTarget.Series(seriesId = seriesCardId, resumeEpisodeId = episodeId ?: EpisodeId(itemId))
            }

            contentType == ContentType.TV_SHOWS -> {
                BrowseTarget.Episode(
                    episodeId = episodeId ?: EpisodeId(itemId),
                    seriesId = seriesId,
                    seriesName = seriesName,
                    extension = episodeExtension,
                )
            }

            contentType == ContentType.MOVIES -> {
                BrowseTarget.Movie(itemId)
            }

            else -> {
                BrowseTarget.Channel(itemId)
            }
        }

    /**
     * Cross-content-type "Jump Back In" shelf (the ui ux transitions flow uplift plan,
     * Phase 3), Movies and TV Shows merged and sorted by recency, newest first.
     *
     * Movies: only genuinely in-progress ones — see [WatchedItem.resumeProgress]'s band ([isResumableAt]),
     * enforced in SQL by [WatchStateDao.getResumable]. A finished movie has nothing to continue.
     *
     * TV Shows: one card per show, from its most recently played episode. Mid-watch, the card
     * resumes it. Finished, the card offers the first unwatched episode after it ("Up next"), else
     * the first unwatched one from the start, else (every episode watched) the first episode — the
     * series screen's rule, [nextUnwatchedEpisodeId]. A show whose episode list is known nowhere
     * leaves the shelf once finished. Barely started (under 2%), the card offers that episode itself
     * as up next. See [upNextForShows].
     *
     * Live TV never appears: [savePlaybackPosition] records no position for a live stream.
     *
     * Server-backed providers (Jellyfin): the server's resume lists ([MediaProvider.getContinueWatching]).
     * See [continueWatchingItems]. The content filters hide them by library, as here.
     *
     * Read once: for a server-backed source, it waits for the server's answer (the last known
     * cards when the server fails). Home uses [continueWatchingItems], which does not wait.
     */
    suspend fun getContinueWatchingItems(limit: Int = 10): List<ContinueWatchingItem> = continueWatchingItems(limit).last()

    /**
     * The Continue Watching shelf ([getContinueWatchingItems]) as Home shows it: at once, then
     * again when it changes.
     *
     * A source with watch state on the device: one value. A server-backed source (Jellyfin): first
     * the cards of the server's last good answer, kept on the device for this profile
     * ([ServerContinueWatching]), so the shelf shows at once even when the server is slow, down or
     * not signed in yet. Then the server is read, with no time limit: the read goes on when the
     * collector stops (it keeps the answer for the next load), and a load that starts during a read
     * waits for the same one. A new answer that is not the same as the kept cards comes as a second
     * value and replaces them: a card the server no longer lists goes. A failed read keeps them.
     */
    fun continueWatchingItems(limit: Int = 10): Flow<List<ContinueWatchingItem>> =
        flow {
            if (!usesServerUserData) {
                emit(localContinueWatching(limit))
                return@flow
            }
            val stored = storedServerCards()
            emit(serverShelf(stored, limit))
            val fresh = readServerCards().await() ?: return@flow
            if (fresh != stored) emit(serverShelf(fresh, limit))
        }

    // The read of the server's Continue Watching cards under way: a load that starts meanwhile
    // waits for it rather than send another one.
    private val serverCardsScope = AppScopes.create("MediaRepository.serverCards", serverCardsDispatcher)
    private val serverCardsLock = Any()
    private var serverCardsRead: Deferred<List<ContinueWatchingItem>?>? = null

    private fun storedServerCards(): List<ContinueWatchingItem> =
        ServerContinueWatching.decode(profileCache.getString(ServerContinueWatching.KEY, null), providerId)

    /**
     * Reads the server's cards and keeps them on the device; null when the read fails. Gives the
     * read under way when there is one, unless [afterChange]: a watch state change on the server
     * (a mark, a play's stop) needs a read that starts after it, so a new one starts once the read
     * under way ends.
     */
    private fun readServerCards(afterChange: Boolean = false): Deferred<List<ContinueWatchingItem>?> =
        synchronized(serverCardsLock) {
            val running = serverCardsRead?.takeIf { it.isActive }
            if (running != null && !afterChange) return running
            serverCardsScope
                .async {
                    running?.join()
                    val cards =
                        suspendRunCatching { provider?.getContinueWatching()?.getOrNull() }
                            .onFailure { Log.w("MediaRepository", "Continue Watching read failed for provider $providerId", it) }
                            .getOrNull()
                            ?.take(ServerContinueWatching.KEPT)
                    if (cards != null) {
                        withContext(writeDispatcher) {
                            profileCache.edit(commit = true) { putString(ServerContinueWatching.KEY, ServerContinueWatching.encode(cards)) }
                        }
                    }
                    cards
                }.also { serverCardsRead = it }
        }

    /**
     * After a watch state change on the server: the kept cards that [drop] names go at once, then
     * the server is read again, in the background ([readServerCards]).
     */
    private suspend fun serverCardsChanged(drop: ((ContinueWatchingItem) -> Boolean)? = null) {
        if (drop != null) {
            withContext(writeDispatcher) {
                val stored = storedServerCards()
                val kept = stored.filterNot(drop)
                if (kept.size != stored.size) {
                    profileCache.edit(commit = true) { putString(ServerContinueWatching.KEY, ServerContinueWatching.encode(kept)) }
                }
            }
        }
        readServerCards(afterChange = true)
    }

    /** The card of [itemId]: its film or show, or the show whose episode it resumes. */
    private fun ContinueWatchingItem.isFor(itemId: String): Boolean =
        id == itemId || (target as? BrowseTarget.Series)?.resumeEpisodeId?.raw == itemId

    /** The server's [cards] that the profile may see, newest first, at most [limit]. */
    private suspend fun serverShelf(
        cards: List<ContinueWatchingItem>,
        limit: Int,
    ): List<ContinueWatchingItem> {
        val (films, shows) = cards.partition { it.contentType == ContentType.MOVIES }
        val visible =
            visibleHistory(
                films,
                ContentType.MOVIES,
                catalogueId = { it.id },
                categoryId = { it.categoryId },
                title = { it.name },
            ) +
                visibleHistory(
                    shows,
                    ContentType.TV_SHOWS,
                    catalogueId = { it.id },
                    categoryId = { it.categoryId },
                    title = { it.name },
                )
        return visible.sortedByDescending { it.lastPlayedAt }.take(limit)
    }

    /** [getContinueWatchingItems] for a source with watch state on the device. */
    private suspend fun localContinueWatching(limit: Int): List<ContinueWatchingItem> {
        // Titles the profile may not see stay out, as in Recent and Favourites ([visibleHistory]).
        val movieRows =
            visibleHistory(
                watchStateDao.getResumable(providerId, profileId, ContentType.MOVIES, limit),
                ContentType.MOVIES,
                catalogueId = { it.itemId },
                categoryId = { it.categoryId },
                title = { it.itemName },
            )
        // Over-fetched: a finished show whose episodes are unknown drops out below.
        val latestPerShow =
            visibleHistory(
                watchStateDao.getRecentSeriesCollapsed(providerId, profileId, ContentType.TV_SHOWS, limit * 3),
                ContentType.TV_SHOWS,
                catalogueId = { it.seriesId },
                categoryId = { it.categoryId },
                title = { it.seriesName ?: it.itemName },
            )
        val upNext = upNextForShows(latestPerShow, limit)
        val seriesRows = latestPerShow.filter { it.isResumable() || upNext[it] != null }.take(limit)

        val movieItems =
            rehydrateThumbnails(
                movieRows.map { it.toWatchedItem().toRecentMediaItem(MediaType.MOVIE) },
                ContentType.MOVIES,
            )
        val seriesItems =
            rehydrateThumbnails(
                seriesRows.map { it.toWatchedItem().toRecentMediaItem(MediaType.SERIES) },
                ContentType.TV_SHOWS,
            )

        val entries =
            movieRows.zip(movieItems) { row, item -> row.toContinueWatchingItem(item, ContentType.MOVIES) } +
                seriesRows.zip(seriesItems) { row, item ->
                    val next = upNext[row]
                    if (next == null) {
                        row.toContinueWatchingItem(item, ContentType.TV_SHOWS)
                    } else {
                        row.toUpNextItem(item, next)
                    }
                }

        return entries.sortedByDescending { it.second }.map { it.first }.take(limit)
    }

    private fun WatchStateEntity.isResumable(): Boolean = !isCompleted && isResumableAt(positionMs, durationMs)

    /** An episode to offer as "Up next": its id and title. */
    private data class UpNextEpisode(
        val episodeId: String,
        val title: String,
    )

    /**
     * The "Up next" episode of each show in [latestPerShow] (its most recently played episode per
     * show) that isn't mid-watch: once it is finished, the first unwatched episode by
     * [nextUnwatchedEpisodeId] (the watched followups plan → Phase 1) — watched
     * meaning a completed row, or the same episode completed in a TMDB sibling, as in
     * [episodesWatchState]; the episode itself when barely started. Absent from the map: shows to
     * resume, and shows whose episode list is known nowhere.
     *
     * The episodes come from this device's stored episode list. A show whose list this device
     * has never stored — typically one watched on another device, its history arriving by sync —
     * has its list fetched from the provider (stored as a side effect, so once per show), for the
     * first [limit] shows only, in parallel and at most [UP_NEXT_FETCH_TIMEOUT_MS] each.
     */
    private suspend fun upNextForShows(
        latestPerShow: List<WatchStateEntity>,
        limit: Int,
    ): Map<WatchStateEntity, UpNextEpisode> {
        val found = mutableMapOf<WatchStateEntity, UpNextEpisode>()
        val unknown = mutableListOf<WatchStateEntity>()
        // Read once for every show, and only when some show is finished.
        var completedRows: Set<String>? = null
        for (row in latestPerShow) {
            if (row.isResumable() || row.seriesId?.toIntOrNull() == null) continue
            val episodeId = row.episodeId ?: row.itemId
            if (!row.isFinished()) {
                found[row] = UpNextEpisode(episodeId, row.itemName)
                continue
            }
            val completed = completedRows ?: completedEpisodeRows().also { completedRows = it }
            val current = episodeDao.getEpisode(providerId, episodeId)
            if (current == null) {
                unknown += row
                continue
            }
            val episodes = withContext(Dispatchers.IO) { episodeDao.getEpisodes(providerId, current.seriesId) }
            firstUnwatched(row, episodes.map { UpNextEpisode(it.id, it.title) }, completed)?.let { found[row] = it }
        }
        val toFetch = unknown.filter { latestPerShow.indexOf(it) < limit }
        if (toFetch.isNotEmpty()) {
            val completed = completedRows.orEmpty()
            coroutineScope {
                toFetch
                    .map { row -> async { row to withTimeoutOrNull(UP_NEXT_FETCH_TIMEOUT_MS) { nextFromProvider(row, completed) } } }
                    .awaitAll()
            }.forEach { (row, next) -> if (next != null) found[row] = next }
        }
        return found
    }

    /** [upNextForShows] from the show's episode list as the provider gives it: season, then episode order. */
    private suspend fun nextFromProvider(
        row: WatchStateEntity,
        completedRows: Set<String>,
    ): UpNextEpisode? {
        val seriesId = row.seriesId ?: return null
        val detail = provider?.getSeriesDetail(SeriesId(seriesId))?.getOrNull() ?: return null
        val ordered =
            detail.episodes
                .flatMap { (seasonKey, episodes) -> episodes.map { (it.seasonNumber ?: seasonKey.toIntOrNull() ?: 0) to it } }
                .sortedWith(compareBy({ it.first }, { it.second.episodeNumber }))
                .map { UpNextEpisode(it.second.id, it.second.title) }
        return firstUnwatched(row, ordered, completedRows)
    }

    /** Ids of every completed TV Shows row, for [upNextForShows]. */
    private suspend fun completedEpisodeRows(): Set<String> =
        watchStateDao
            .getByContentType(providerId, profileId, ContentType.TV_SHOWS)
            .filter { it.isCompleted }
            .mapTo(HashSet()) { it.itemId }

    /**
     * The episode of [ordered] (show order) to offer after [row]'s finished one, by
     * [nextUnwatchedEpisodeId]; null when [row]'s episode isn't in the list.
     */
    private suspend fun firstUnwatched(
        row: WatchStateEntity,
        ordered: List<UpNextEpisode>,
        completedRows: Set<String>,
    ): UpNextEpisode? {
        val siblingCompleted = row.seriesId?.let { getSiblingCompletedEpisodeIds(it) }.orEmpty()
        val nextId =
            nextUnwatchedEpisodeId(ordered.map { it.episodeId }, row.episodeId ?: row.itemId) { id ->
                id in completedRows || id in siblingCompleted
            }
        return nextId?.let { id -> ordered.first { it.episodeId == id } }
    }

    private fun WatchStateEntity.isFinished(): Boolean = isCompleted || isWatchedAt(positionMs, durationMs)

    /** A show's card offering [next] to start: no progress, opening the show on that episode. */
    private fun WatchStateEntity.toUpNextItem(
        item: MediaItem,
        next: UpNextEpisode,
    ): Pair<ContinueWatchingItem, Long> {
        val seriesTarget = item.target as? BrowseTarget.Series
        val upNextItem =
            ContinueWatchingItem(
                id = item.id,
                name = item.name,
                subtitle = next.title,
                contentType = ContentType.TV_SHOWS,
                categoryId = item.categoryId,
                thumbnailUrl = item.thumbnailUrl,
                progress = 0f,
                remainingMs = 0L,
                target = seriesTarget?.copy(resumeEpisodeId = EpisodeId(next.episodeId)) ?: requireNotNull(item.target),
                upNext = true,
                providerId = providerId,
                lastPlayedAt = lastPlayedAt ?: 0L,
            )
        return upNextItem to (lastPlayedAt ?: 0L)
    }

    /**
     * Paired with its sort key ([WatchStateEntity.lastPlayedAt]) rather than embedding recency
     * into [ContinueWatchingItem] itself — the shelf card has no use for it once merged and sorted.
     */
    private fun WatchStateEntity.toContinueWatchingItem(
        item: MediaItem,
        contentType: String,
    ): Pair<ContinueWatchingItem, Long> {
        val continueWatchingItem =
            ContinueWatchingItem(
                id = item.id,
                name = item.name,
                subtitle = if (contentType == ContentType.TV_SHOWS) itemName else null,
                contentType = contentType,
                categoryId = item.categoryId,
                thumbnailUrl = item.thumbnailUrl,
                progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                remainingMs = (durationMs - positionMs).coerceAtLeast(0L),
                target = requireNotNull(item.target) { "toRecentMediaItem always sets target" },
                providerId = providerId,
                lastPlayedAt = lastPlayedAt ?: 0L,
            )
        return continueWatchingItem to (lastPlayedAt ?: 0L)
    }

    // --- Server-aware suspend methods (branch on supportsServerUserData) ---

    /**
     * Reads the server's favourites of [contentType] once, where the source keeps them there, so
     * [isFavorite] and [getFavoriteItemIds] can answer; nothing for any other source, or when they
     * were read already.
     */
    suspend fun loadServerFavorites(contentType: String) {
        if (usesServerUserData && !serverFavoriteIds.containsKey(contentType)) getFavoritesForContentTypeSuspend(contentType)
    }

    suspend fun isFavoriteSuspend(
        itemId: String,
        contentType: String,
    ): Boolean {
        val result =
            if (usesServerUserData) {
                (provider?.isFavorite(itemId) ?: false).also { favorite ->
                    // Only once the list was read: a partial copy would read as the whole list.
                    serverFavoriteIds.computeIfPresent(contentType) { _, ids -> if (favorite) ids + itemId else ids - itemId }
                }
            } else {
                isFavorite(itemId, contentType)
            }
        return result
    }

    suspend fun addFavoriteSuspend(
        itemId: String,
        itemName: String,
        categoryId: String,
        contentType: String,
    ): Boolean {
        val result =
            if (usesServerUserData) {
                (provider?.setFavorite(itemId, true)?.isSuccess ?: false)
                    .also { if (it) serverFavoriteIds.computeIfPresent(contentType) { _, ids -> ids + itemId } }
            } else {
                addFavorite(itemId, itemName, categoryId, contentType)
            }
        return result
    }

    suspend fun removeFavoriteSuspend(
        itemId: String,
        contentType: String,
    ): Boolean {
        val result =
            if (usesServerUserData) {
                (provider?.setFavorite(itemId, false)?.isSuccess ?: false)
                    .also { if (it) serverFavoriteIds.computeIfPresent(contentType) { _, ids -> ids - itemId } }
            } else {
                removeFavorite(itemId, contentType)
            }
        return result
    }

    suspend fun getFavoritesForContentTypeSuspend(contentType: String): List<MediaItem> {
        val result =
            if (usesServerUserData) {
                // Ids mapped to the catalogue's by the provider; the filters hide by library, as in the lists.
                withoutHiddenCategories(
                    provider
                        ?.getFavoriteItems(contentType)
                        ?.getOrNull()
                        ?.also { items -> serverFavoriteIds[contentType] = items.mapTo(HashSet()) { it.id } }
                        .orEmpty(),
                    contentType,
                )
            } else {
                // Sorted again below, as the server's list needs it too.
                rehydrateRatings(
                    rehydrateThumbnails(withoutHiddenCategories(getFavoritesForContentType(contentType), contentType), contentType),
                    contentType,
                )
            }
        return result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /**
     * Server-backed providers own the resume/recency semantics themselves, so the two endpoints
     * are merged rather than re-filtered: newest first, each title once. Providers implementing
     * only one endpoint degrade to just that one.
     */
    suspend fun getRecentItemsSuspend(contentType: String): List<MediaItem> {
        val items =
            if (usesServerUserData) {
                val mediaProvider = provider
                if (mediaProvider == null) {
                    emptyList()
                } else {
                    coroutineScope {
                        val resumeItems = async { mediaProvider.getResumeItems(contentType)?.getOrNull().orEmpty() }
                        val recentlyPlayed = async { mediaProvider.getRecentlyPlayed(contentType)?.getOrNull().orEmpty() }
                        // Newest first, as every Recent; a title in both lists (a show with one
                        // episode in progress and one watched) once, where it was played last.
                        (resumeItems.await() + recentlyPlayed.await()).sortedByDescending { it.lastPlayedAt }.distinctBy { it.id }
                    }.let { withoutHiddenCategories(it, contentType) }
                }
            } else {
                rehydrateThumbnails(withoutHiddenCategories(getRecentItemsFromWatchState(contentType), contentType), contentType)
            }
        return items
    }

    /**
     * [items] without those in a category the profile in use's content filters hide on this
     * source: a filter hides a title from Recent, Favourites and Continue watching too, not only
     * from the catalogue (the household UX plan, Phase 2). The entries stay stored, so removing the
     * filter brings them back. A title that a Parental controls exception allows stays, as in the
     * catalogue. See [visibleHistory].
     */
    internal suspend fun withoutHiddenCategories(
        items: List<MediaItem>,
        contentType: String,
    ): List<MediaItem> =
        visibleHistory(
            items,
            contentType,
            // An episode card's id is the episode's, not a catalogue id of its section.
            catalogueId = { if (it.target is BrowseTarget.Episode) null else it.id },
            categoryId = { it.categoryId },
            title = { it.name },
        )

    /**
     * The history entries of [items] (Recent, Favourites, Continue watching) that the profile in
     * use may see. [catalogueId] is the entry's film, channel or series id in the catalogue (null
     * when it has none), [categoryId] the category stored with it (can be blank) and [title] its name.
     *
     * A grown-up, or any profile on a source without a catalogue on the device: an entry stays
     * unless its category is one the content filters hide (and no Parental controls exception
     * allows it).
     *
     * A child profile on a source with a catalogue (Xtream, Jellyfin): an entry stays only when it
     * is known to be visible —
     * its category (the stored one, else the catalogue's) is one the profile sees on this source,
     * or an exception allows it — and its title is not hidden. An entry whose category is unknown
     * (no catalogue yet, or the catalogue does not have it) stays out. The entries stay stored.
     */
    private suspend fun <T> visibleHistory(
        items: List<T>,
        contentType: String,
        catalogueId: (T) -> String?,
        categoryId: (T) -> String,
        title: (T) -> String,
    ): List<T> {
        val child = childRules()
        val type = categoryType(contentType)
        return when {
            items.isEmpty() -> {
                items
            }

            // A source with a catalogue on the device (Xtream, Jellyfin): it has the TMDB features.
            child != null && type != null && provider is TmdbCatalogueFeatures -> {
                val known = knownCategories(items, type, catalogueId, categoryId)
                withContext(Dispatchers.IO) {
                    val visible = categoryDao.getVisibleCategoryIds(providerId, type).toHashSet()
                    val allowed =
                        if (type ==
                            XtreamCategoryEntity.TYPE_LIVE
                        ) {
                            emptySet()
                        } else {
                            categoryDao.getAllowedItemIds(providerId, type).toHashSet()
                        }
                    items.filter { item ->
                        val category = known(item)
                        ((category.isNotEmpty() && category in visible) || catalogueId(item) in allowed) && !child.hidesTitle(title(item))
                    }
                }
            }

            else -> {
                val hidden = hiddenCategoryIds(contentType)
                if (hidden.isEmpty() && child == null) {
                    items
                } else {
                    val allowed = allowedItemIds(contentType, hidden)
                    items.filterNot {
                        (categoryId(it) in hidden && catalogueId(it) !in allowed) || child?.hidesTitle(title(it)) == true
                    }
                }
            }
        }
    }

    /**
     * Each entry's category: the stored one, else the catalogue's for its [catalogueId], else blank.
     * One catalogue query for all the entries stored without a category.
     */
    private suspend fun <T> knownCategories(
        items: List<T>,
        type: String,
        catalogueId: (T) -> String?,
        categoryId: (T) -> String,
    ): (T) -> String {
        val blankIds = items.filter { categoryId(it).isBlank() }.mapNotNull { catalogueId(it)?.toIntOrNull() }.distinct()
        val catalogue: Map<Int, String> =
            when {
                blankIds.isEmpty() -> {
                    emptyMap()
                }

                type == XtreamCategoryEntity.TYPE_SERIES -> {
                    withContext(Dispatchers.IO) { categoryDao.getSeriesCategoryIds(providerId, blankIds) }
                }

                else -> {
                    withContext(Dispatchers.IO) { categoryDao.getStreamCategoryIds(providerId, type, blankIds) }
                }
            }
        return { item -> categoryId(item).ifBlank { catalogueId(item)?.toIntOrNull()?.let { catalogue[it] }.orEmpty() } }
    }

    /** The `xtream_categories` type of [contentType]; null for any other section. */
    private fun categoryType(contentType: String): String? =
        when (contentType) {
            ContentType.MOVIES -> XtreamCategoryEntity.TYPE_VOD
            ContentType.LIVE_TV -> XtreamCategoryEntity.TYPE_LIVE
            ContentType.TV_SHOWS -> XtreamCategoryEntity.TYPE_SERIES
            else -> null
        }

    /** The profile in use's Parental controls rules when it is a child's: its hidden titles stay out too. */
    private fun childRules(): ParentalRules? = if (appSettings.isChildProfile(profileId)) appSettings.parentalRules() else null

    /** The categories of [contentType] the content filters hide on this source; empty for any but Xtream's. */
    private suspend fun hiddenCategoryIds(contentType: String): Set<String> {
        val type =
            when (contentType) {
                ContentType.MOVIES -> XtreamCategoryEntity.TYPE_VOD
                ContentType.LIVE_TV -> XtreamCategoryEntity.TYPE_LIVE
                ContentType.TV_SHOWS -> XtreamCategoryEntity.TYPE_SERIES
                else -> null
            }
        return if (type == null) {
            emptySet()
        } else {
            withContext(Dispatchers.IO) { categoryDao.getExcludedCategoryIds(providerId, type).toHashSet() }
        }
    }

    /** The categories of [contentType] that show only for the items a Parental controls exception allows. */
    private suspend fun allowedCategoryIds(contentType: String): Set<String> {
        val type =
            when (contentType) {
                ContentType.MOVIES -> XtreamCategoryEntity.TYPE_VOD
                ContentType.TV_SHOWS -> XtreamCategoryEntity.TYPE_SERIES
                else -> return emptySet()
            }
        return withContext(Dispatchers.IO) { categoryDao.getAllowedCategoryIds(providerId, type).toHashSet() }
    }

    /**
     * The films or series of [contentType] that a Parental controls exception shows although their
     * category is hidden (the `allowed` flag, set for the profile in use). Not read when nothing is [hidden].
     */
    private suspend fun allowedItemIds(
        contentType: String,
        hidden: Set<String>,
    ): Set<String> {
        val type =
            when (contentType) {
                ContentType.MOVIES -> XtreamCategoryEntity.TYPE_VOD
                ContentType.TV_SHOWS -> XtreamCategoryEntity.TYPE_SERIES
                else -> null
            }
        return if (type == null || hidden.isEmpty()) {
            emptySet()
        } else {
            withContext(Dispatchers.IO) { categoryDao.getAllowedItemIds(providerId, type).toHashSet() }
        }
    }

    /**
     * A stored favourite keeps only its id and name: its rating comes from the catalogue row, for
     * the rating on its Home card. Items the catalogue does not have keep none.
     */
    private suspend fun rehydrateRatings(
        items: List<MediaItem>,
        contentType: String,
    ): List<MediaItem> {
        val ids = items.filter { it.metadata.rating == null }.mapNotNull { it.id.toIntOrNull() }
        if (ids.isEmpty()) return items
        val ratings: Map<Int, String> =
            withContext(Dispatchers.IO) {
                val db = XtreamDatabase.getInstance(context)
                when (contentType) {
                    ContentType.MOVIES -> db.streamDao().getRatingsByIds(providerId, XtreamStreamEntity.TYPE_VOD, ids)
                    ContentType.TV_SHOWS -> db.seriesDao().getRatingsByIds(providerId, ids)
                    else -> emptyMap()
                }
            }
        if (ratings.isEmpty()) return items
        return items.map { item ->
            val rating = if (item.metadata.rating == null) item.id.toIntOrNull()?.let { ratings[it] } else null
            if (rating.isNullOrBlank()) item else item.copy(metadata = item.metadata.copy(rating = rating))
        }
    }

    /**
     * A stored favourite or history entry keeps no poster URL: it comes back from the Xtream
     * catalogue (`streamIcon` for films and channels, `cover` for series). Items the catalogue does
     * not have keep a null thumbnail.
     */
    private suspend fun rehydrateThumbnails(
        items: List<MediaItem>,
        contentType: String,
    ): List<MediaItem> {
        val missing = items.filter { it.thumbnailUrl.isNullOrBlank() }
        val ids = missing.mapNotNull { it.id.toIntOrNull() }
        val result =
            if (missing.isEmpty() || ids.isEmpty()) {
                items
            } else {
                val icons: Map<Int, String?> =
                    withContext(Dispatchers.IO) {
                        val db = XtreamDatabase.getInstance(context)
                        when (contentType) {
                            ContentType.MOVIES -> db.streamDao().getIconsByIds(providerId, XtreamStreamEntity.TYPE_VOD, ids)
                            ContentType.LIVE_TV -> db.streamDao().getIconsByIds(providerId, XtreamStreamEntity.TYPE_LIVE, ids)
                            ContentType.TV_SHOWS -> db.seriesDao().getCoversByIds(providerId, ids)
                            else -> emptyMap()
                        }
                    }
                if (icons.isEmpty()) {
                    items
                } else {
                    items.map { item ->
                        val url = if (item.thumbnailUrl.isNullOrBlank()) item.id.toIntOrNull()?.let { icons[it] } else null
                        if (url.isNullOrBlank()) item else item.copy(thumbnailUrl = url)
                    }
                }
            }
        return result
    }

    suspend fun getPlaybackPositionSuspend(
        itemId: String,
        contentType: String,
    ): WatchedItem? {
        val result =
            if (usesServerUserData) {
                // The server's position and watched state, with the track choice this device keeps.
                val tracks = serverTrackChoice(ServerTrackChoices.itemKey(contentType, itemId))
                val status = provider?.getPlaybackPosition(itemId)
                if (status == null && tracks == null) {
                    null
                } else {
                    WatchedItem(
                        itemId = itemId,
                        itemName = status?.itemName ?: "",
                        categoryId = status?.categoryId ?: "",
                        contentType = contentType,
                        playbackPosition = status?.positionMs ?: 0L,
                        duration = status?.durationMs ?: 0L,
                        isCompleted = status?.isCompleted ?: false,
                        audioTrackIndex = tracks?.audio,
                        subtitleTrackIndex = tracks?.subtitle,
                    )
                }
            } else {
                watchStateDao.getItem(providerId, profileId, itemId, contentType)?.toWatchedItem()
            }
        return result
    }

    /**
     * Track fallback for an episode with no saved audio or subtitle choice: the series' most
     * recent choice, if any. A server-backed provider (Jellyfin) reads the choice this device keeps
     * ([saveServerTrackChoice]).
     */
    suspend fun getSeriesTrackPrefs(
        seriesId: SeriesId,
        contentType: String,
    ): Pair<Int?, Int?>? {
        if (usesServerUserData) {
            return serverTrackChoice(ServerTrackChoices.seriesKey(contentType, seriesId.raw))?.let {
                it.audio to
                    it.subtitle
            }
        }
        val row = watchStateDao.getLatestSeriesTrackPrefs(providerId, profileId, seriesId.raw, contentType)
        return row?.let { it.audioTrackIndex to it.subtitleTrackIndex }
    }

    /**
     * Keeps a server-backed source's (Jellyfin) audio and subtitle choice for [itemId], and for its
     * show, on this device: the server keeps position, watched state and favourites, but not this.
     * In [profileCache], not `watch_state`, so nothing that reads progress (Recent, Continue
     * Watching, progress bars, resume points, watched marks, export) ever sees it. A choice this
     * call leaves out keeps its saved value, as the `watch_state` upsert does. Each key whose tracks
     * change is queued for live sync ([queueTrackChoice], [ServerTrackChoices]); the same choice
     * saved again (the player saves the restored choice at each start) queues nothing. On
     * [writeScope], one write at a time, so each compares with the value the write before it left.
     */
    private fun saveServerTrackChoice(
        itemId: String,
        contentType: String,
        seriesId: SeriesId?,
        audioTrackIndex: Int?,
        subtitleTrackIndex: Int?,
    ) {
        if (audioTrackIndex == null && subtitleTrackIndex == null) return
        val now = System.currentTimeMillis()
        writeScope.launch {
            val itemKey = ServerTrackChoices.itemKey(contentType, itemId)
            val old = serverTrackChoice(itemKey)
            val choice = ServerTrackChoices.Choice(audioTrackIndex ?: old?.audio, subtitleTrackIndex ?: old?.subtitle, now)
            // (preference key, local id, sync slot) of each key whose tracks change.
            val changed =
                listOfNotNull(
                    Triple(itemKey, itemId, contentType),
                    seriesId?.let {
                        Triple(ServerTrackChoices.seriesKey(contentType, it.raw), it.raw, ServerTrackChoices.seriesSlot(contentType))
                    },
                ).filterNot { (key, _, _) -> choice.sameTracks(serverTrackChoice(key)) }
            if (changed.isEmpty()) return@launch
            profileCache.edit(commit = true) { changed.forEach { (key, _, _) -> putString(key, ServerTrackChoices.encode(choice)) } }
            for ((_, localId, slot) in changed) {
                try {
                    queueTrackChoice(localId, slot)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The choice stays on this device; the next change queues it again.
                    Log.w("MediaRepository", "Couldn't queue a track choice for sync", e)
                }
            }
        }
    }

    /** The track choice saved under [key] by [saveServerTrackChoice]; null when none. */
    private fun serverTrackChoice(key: String): ServerTrackChoices.Choice? = ServerTrackChoices.decode(profileCache.getString(key, null))

    suspend fun getPlaybackPositionsSuspend(
        itemIds: List<String>,
        contentType: String,
    ): Map<String, WatchedItem> {
        val result =
            if (usesServerUserData) {
                val positions = provider?.getPlaybackPositions(itemIds)?.getOrNull()
                if (positions != null) {
                    positions.mapValues { (id, status) ->
                        WatchedItem(
                            itemId = id,
                            itemName = status.itemName ?: "",
                            categoryId = status.categoryId ?: "",
                            contentType = contentType,
                            playbackPosition = status.positionMs,
                            duration = status.durationMs,
                            isCompleted = status.isCompleted,
                        )
                    }
                } else {
                    emptyMap()
                }
            } else {
                getPlaybackPositions(itemIds, contentType)
            }
        return result
    }

    /**
     * The progress bars and watched checks of a list's rows [itemIds], read from the server of a
     * source that keeps watch state there (Jellyfin), in one batched read. A film or an episode has
     * a bar in the resumable band only ([isResumableAt]), as for every source; a show has its share
     * of watched episodes. Null for any other source, or when the server did not answer.
     */
    suspend fun getServerListMarks(
        itemIds: List<String>,
        contentType: String,
    ): ListMarks? {
        if (!usesServerUserData || itemIds.isEmpty()) return null
        val statuses = provider?.getPlaybackPositions(itemIds)?.getOrNull() ?: return null
        val progress = HashMap<String, Float>()
        val watched = HashSet<String>()
        for ((id, status) in statuses) {
            val showShare = status.playedFraction
            when {
                status.isCompleted || (showShare != null && showShare >= 1f) -> {
                    watched.add(id)
                }

                showShare != null -> {
                    if (showShare > 0f) progress[id] = showShare
                }

                isResumableAt(status.positionMs, status.durationMs) -> {
                    progress[id] =
                        status.positionMs.toFloat() / status.durationMs.toFloat()
                }
            }
        }
        return ListMarks(progress, watched)
    }

    /**
     * Manual watched/unwatched mark (Phase 6, the watch state durable storage plan). Not routed
     * through [savePlaybackPosition], which ignores `position <= 0 && duration <= 0`, the shape of
     * a manual mark.
     *
     * `watched = true` writes one row; the sibling query (Phase 5) spreads it across the TMDB
     * group. `watched = false` must clear the group here, or a sibling's completion turns the check
     * back on. The group clear is Xtream only: other sources have no catalogue. A title is one
     * thing across its copies, so the group is in every source of [watchMarkSourceIds]: unwatched
     * here also clears the completed mark of the profile's other Xtream sources' copies.
     */
    suspend fun setWatched(
        itemId: String,
        contentType: String,
        watched: Boolean,
    ): kotlin.Result<Unit> {
        // A server-backed source (Jellyfin) owns this state: the mark goes to the server only, and a
        // refused one changes nothing here. A title marked watched leaves the kept Continue Watching
        // cards at once; the server's new answer follows.
        if (usesServerUserData) {
            val marked = provider?.setPlayed(itemId, watched) ?: kotlin.Result.failure(IllegalStateException("No provider set"))
            if (marked.isSuccess) serverCardsChanged(drop = if (watched) ({ it.isFor(itemId) }) else null)
            return marked
        }
        // This device's mark.
        val now = System.currentTimeMillis()
        if (watched) {
            // An episode never played has no row with a seriesId: take it from the catalogue,
            // or getSeriesCompletedCounts drops the row.
            val seriesId =
                if (contentType == ContentType.TV_SHOWS) {
                    episodeDao.getSeriesIdForEpisode(providerId, itemId)?.toString()
                } else {
                    null
                }
            watchStateDao.markWatched(
                providerId,
                profileId,
                itemId,
                contentType,
                now,
                seriesId = seriesId,
                episodeId = if (seriesId != null) itemId else null,
            )
        } else {
            watchStateDao.markUnwatched(providerId, profileId, itemId, contentType, now)
            when (contentType) {
                ContentType.MOVIES -> {
                    streamDao.clearGroupCompletion(
                        providerId,
                        markSourceIds(),
                        profileId,
                        contentType,
                        XtreamStreamEntity.TYPE_VOD,
                        itemId,
                        now,
                    )
                }

                ContentType.TV_SHOWS -> {
                    episodeDao.clearGroupCompletion(providerId, markSourceIds(), profileId, itemId, now)
                }
            }
        }
        return kotlin.Result.success(Unit)
    }

    /**
     * [setWatched] for every episode of a season ([season]) or of the whole show ([season] null),
     * in one transaction (the season show watched plan). The mark stays per
     * episode: one `watch_state` row for each episode that exists now, so an episode the provider
     * adds later has no row and shows unwatched. Watched leaves `lastPlayedAt` alone (nothing joins
     * Recent); unwatched clears only the flag, plus the TMDB sibling group, keeping positions.
     *
     * The episode list comes from [getSeriesDetail], which fetches it when the provider's cached
     * list is missing or stale, so a show never opened here works too. Fails only when that load
     * fails. A source that keeps watched state on its server (Jellyfin) marks each episode there
     * ([setEpisodesPlayedOnServer]).
     */
    suspend fun setEpisodesWatched(
        seriesId: String,
        season: Int?,
        watched: Boolean,
    ): kotlin.Result<Unit> {
        val result =
            if (usesServerUserData) {
                setEpisodesPlayedOnServer(seriesId, season, watched).onSuccess {
                    // A whole show marked watched leaves the kept Continue Watching cards at once.
                    serverCardsChanged(drop = if (watched && season == null) ({ it.id == seriesId }) else null)
                }
            } else {
                getSeriesDetail(SeriesId(seriesId)).map { detail ->
                    val episodeIds = detail.episodeIdsIn(season)
                    val now = System.currentTimeMillis()
                    val sourceIds = if (watched) emptyList() else markSourceIds()
                    xtreamDb.value.withTransaction {
                        for (episodeId in episodeIds) {
                            if (watched) {
                                watchStateDao.markWatched(
                                    providerId,
                                    profileId,
                                    episodeId,
                                    ContentType.TV_SHOWS,
                                    now,
                                    seriesId = seriesId,
                                    episodeId = episodeId,
                                )
                            } else {
                                watchStateDao.markUnwatched(providerId, profileId, episodeId, ContentType.TV_SHOWS, now)
                                episodeDao.clearGroupCompletion(providerId, sourceIds, profileId, episodeId, now)
                            }
                        }
                        // The show's own row, from the old one-toggle mark on a show row, would keep
                        // the show's check on after every episode is unmarked.
                        if (!watched && season == null) {
                            watchStateDao.markUnwatched(providerId, profileId, seriesId, ContentType.TV_SHOWS, now)
                        }
                    }
                }
            }
        return result
    }

    /**
     * Whether every episode of a season ([season]) or of the whole show ([season] null) is
     * watched, for the wording of [setEpisodesWatched]'s toggle: true when all are, false when any
     * isn't, null when no episodes are known here. A source that keeps watched state on its server
     * (Jellyfin) answers from there ([serverEpisodesWatchState]).
     * Watched means what the episode list shows: the episode's own row completed, or the same
     * episode completed in a TMDB sibling ([getSiblingCompletedEpisodeIds]). Reads only the cached
     * episode list ([getCachedSeriesDetail]), never the network.
     */
    suspend fun episodesWatchState(
        seriesId: String,
        season: Int?,
    ): Boolean? {
        if (usesServerUserData) return serverEpisodesWatchState(seriesId, season)
        val episodeIds =
            if (usesServerUserData) {
                emptyList()
            } else {
                getCachedSeriesDetail(SeriesId(seriesId))?.episodeIdsIn(season).orEmpty()
            }
        val result =
            if (episodeIds.isEmpty()) {
                null
            } else {
                val completed = getPlaybackPositions(episodeIds, ContentType.TV_SHOWS)
                val siblingCompleted = getSiblingCompletedEpisodeIds(seriesId)
                episodeIds.all { id -> completed[id]?.isCompleted == true || id in siblingCompleted }
            }
        return result
    }

    /**
     * Marks exactly [episodeIds] of the show [seriesId] watched or unwatched: the New Episodes
     * card's menu and its Undo (the new episode alerts plan). The same writes as
     * [setEpisodesWatched], for episodes that are not a whole season.
     */
    suspend fun setEpisodesWatched(
        seriesId: String,
        episodeIds: Collection<String>,
        watched: Boolean,
    ) {
        if (usesServerUserData || episodeIds.isEmpty()) return
        val now = System.currentTimeMillis()
        val sourceIds = if (watched) emptyList() else markSourceIds()
        xtreamDb.value.withTransaction {
            for (episodeId in episodeIds) {
                if (watched) {
                    watchStateDao.markWatched(
                        providerId,
                        profileId,
                        episodeId,
                        ContentType.TV_SHOWS,
                        now,
                        seriesId = seriesId,
                        episodeId = episodeId,
                    )
                } else {
                    watchStateDao.markUnwatched(providerId, profileId, episodeId, ContentType.TV_SHOWS, now)
                    episodeDao.clearGroupCompletion(providerId, sourceIds, profileId, episodeId, now)
                }
            }
        }
    }

    /**
     * [setEpisodesWatched] on a source that keeps watched state on its server: each episode of
     * [season] (every season when null) marked there, one call per episode, in show order. The first
     * refused call stops it and is the result; the episodes marked before it stay marked.
     */
    private suspend fun setEpisodesPlayedOnServer(
        seriesId: String,
        season: Int?,
        watched: Boolean,
    ): kotlin.Result<Unit> {
        val mediaProvider = provider ?: return kotlin.Result.failure(IllegalStateException("No provider set"))
        val detail = getSeriesDetail(SeriesId(seriesId)).getOrElse { return kotlin.Result.failure(it) }
        for (episodeId in detail.episodeIdsIn(season)) {
            val marked = mediaProvider.setPlayed(episodeId, watched) ?: kotlin.Result.failure(IllegalStateException("No mark call"))
            if (marked.isFailure) return marked
        }
        return kotlin.Result.success(Unit)
    }

    /** [episodesWatchState] from the server: whether it has every episode in scope played; null when unknown. */
    private suspend fun serverEpisodesWatchState(
        seriesId: String,
        season: Int?,
    ): Boolean? {
        val episodeIds =
            getSeriesDetail(SeriesId(seriesId))
                .getOrNull()
                ?.episodeIdsIn(season)
                ?.takeIf { it.isNotEmpty() } ?: return null
        val statuses = provider?.getPlaybackPositions(episodeIds)?.getOrNull() ?: return null
        return episodeIds.all { statuses[it]?.isCompleted == true }
    }

    /** Episode ids of [season], or of every season when null — keyed as the episode screens key them. */
    private fun SeriesDetail.episodeIdsIn(season: Int?): List<String> {
        val lists = if (season == null) episodes.values else listOfNotNull(episodes[season.toString()])
        return lists.flatMap { list -> list.map { it.id } }.distinct()
    }

    /**
     * Removes an item (or every episode of a series) from Recent: clears its
     * [WatchStateEntity.lastPlayedAt], keeps position and completion, then refreshes [recentItems].
     * Returns what it cleared, for the Undo in [restoreRecent] (the TV recents and favourites
     * plan, A). Null, with nothing changed, on a server-backed provider ([supportsRemoveFromRecent]).
     */
    suspend fun removeFromRecent(
        itemId: String,
        contentType: String,
        seriesId: String? = null,
    ): RecentRemoval? {
        if (usesServerUserData) return null
        val now = System.currentTimeMillis()
        val key = seriesId ?: itemId
        // The card stands for every entry of its title (oneRowPerTitle): all of them leave Recent.
        val rows = recentRows(contentType)
        val title = rows.firstOrNull { it.id == key }?.let(::recentTitleKey)
        val keys = listOf(key) + rows.filter { it.id != key && title != null && recentTitleKey(it) == title }.map { it.id }
        val plays = keys.distinct().flatMap { watchStateDao.takeRecentSeries(providerId, profileId, it, contentType, now) }
        refreshRecentItems(contentType)
        return RecentRemoval(contentType, plays, providerId)
    }

    /**
     * Undoes [removeFromRecent]: each row it cleared gets its previous `lastPlayedAt` back, so the
     * entry returns to its place in Recent. A row played again in between keeps its newer time.
     * Synced like the removal: `updatedAt` moves on.
     */
    suspend fun restoreRecent(removal: RecentRemoval) {
        watchStateDao.restoreRecentPlays(providerId, profileId, removal.contentType, removal.plays, System.currentTimeMillis())
        refreshRecentItems(removal.contentType)
    }

    /**
     * Clear Recent for one section: every [contentType] row leaves the Recent list, keeping its
     * position and completion, for this source and profile — unlike [clearWatchHistory], which
     * wipes every section's progress. Synced like [removeFromRecent]. False (nothing done) for a
     * source that keeps its own history ([supportsRemoveFromRecent]).
     */
    suspend fun clearRecent(contentType: String): Boolean {
        if (usesServerUserData) return false
        watchStateDao.clearRecent(providerId, profileId, contentType, System.currentTimeMillis())
        refreshRecentItems(contentType)
        return true
    }

    fun getAppSettings(): AppSettings = appSettings

    fun getPayloadSize(key: String): String? {
        if (!appSettings.isNerdMode) return null
        val sizeInBytes = payloadSizes[key] ?: return null
        return formatBytes(sizeInBytes)
    }

    fun getFetchTimeFormatted(key: String): String? {
        if (!appSettings.isNerdMode) return null
        val timeMs = fetchTimes[key] ?: return null
        return "$timeMs ms"
    }

    /** Drops the favourite snapshots; the next read refills them from `favorite_state`. */
    fun invalidateFavoriteSnapshot() =
        synchronized(favoriteLock) {
            cachedFavorites = null
            cachedFavoriteCategories = null
            favoriteIdSet = null
            favoriteCategoryIdSet = null
        }

    /**
     * Changes received from another device rewrote this provider's favourites or history rows
     * behind the in-memory views: refill them and re-publish every Recent list, so the UI shows the
     * new state without a restart. See the live sync plan → Applying remote records.
     */
    suspend fun reloadAfterRemoteChange() {
        synchronized(favoriteLock) {
            cachedFavorites = null
            cachedFavoriteCategories = null
            favoriteIdSet = null
            favoriteCategoryIdSet = null
            getFavoriteItems()
            getFavoriteCategoryItems()
        }
        synchronized(watchHistoryLock) {
            cachedWatchHistory = null
        }
        recentItemsFlows.keys.toList().forEach { refreshRecentItems(it) }
    }

    fun clearCache() {
        // Only this profile's file. For Default that is media_cache_<providerId>; for any other
        // profile, a clear of that shared file would wipe Default's Recent Categories and bookmarks.
        profileCache.commitAsync { clear() }
        payloadSizes.clear()
        fetchTimes.clear()
        cachedFavorites = null
        cachedFavoriteCategories = null
        synchronized(recentCategoriesLock) {
            recentCategoriesCleared = true
            cachedRecentCategories.clear()
        }
        synchronized(watchHistoryLock) {
            cachedWatchHistory = null
        }
    }

    fun getCacheSize(): Long {
        var totalSize = 0L
        val entries = if (profileCache === cache) cache.all.values else cache.all.values + profileCache.all.values
        entries.forEach { value ->
            when (value) {
                // Estimate UTF-8 size without allocating byte arrays (worst-case 3 bytes per char)
                is String -> totalSize += value.length.toLong() * 3

                is Long -> totalSize += 8

                is Int -> totalSize += 4

                is Boolean -> totalSize += 1
            }
        }
        return totalSize
    }

    private fun formatBytes(bytes: Long): String =
        when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.2f KB", bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }

    private fun contentTypeToMediaType(contentType: String): MediaType =
        when (contentType) {
            ContentType.LIVE_TV -> MediaType.LIVE_CHANNEL
            ContentType.MOVIES -> MediaType.MOVIE
            ContentType.TV_SHOWS -> MediaType.SERIES
            else -> MediaType.LIVE_CHANNEL
        }

    /**
     * Leaves the write queue running on purpose. Each [writeScope] job is a short one-shot write,
     * and a profile or provider switch closes every cached repository while screens can still hold
     * one: a cancel here dropped queued writes (a favourite toggle, the last progress save) and
     * every later write. See the rock solid stability resilience plan → F-15.
     */
    override fun close() = Unit
}
