package org.njarasoa.fijerena.core.network.xtream

import android.content.Context
import android.util.Log
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.ErrorKind
import org.njarasoa.fijerena.core.network.FreeSpace
import org.njarasoa.fijerena.core.network.HttpStatusException
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.SpaceNeed
import org.njarasoa.fijerena.core.network.StorageSpace
import org.njarasoa.fijerena.core.network.StoredError
import org.njarasoa.fijerena.core.network.XtreamMediaProvider
import org.njarasoa.fijerena.core.network.isDiskFull
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinMediaProvider
import org.njarasoa.fijerena.core.network.networkCause
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.xmltv.EpgChannelMatcher
import org.njarasoa.fijerena.core.network.xtream.db.CatalogSearchIndex
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImageCompaction
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog

/**
 * The one per-provider catalogue sync (Xtream, Jellyfin), shared by [ProviderSyncManager] (manual and periodic
 * foreground refresh) and [XtreamSyncWorker] (WorkManager). Classifies a failure as transient or
 * permanent and retries in-run with exponential backoff, as EpgFileManager.downloadSource() does.
 */
object ProviderSyncRunner {
    private const val TAG = "ProviderSyncRunner"
    private const val MAX_ATTEMPTS = 3

    // A server that answers 5xx (Cloudflare's 521: the panel behind it is down) needs minutes, not
    // seconds: wait what it asks for (Retry-After), else 2 minutes, at most 5.
    private const val SERVER_DOWN_WAIT_MS = 120_000L
    private const val MAX_SERVER_WAIT_MS = 300_000L

    /** Syncs running in this process per source id; a count, as the worker and a manual sync can overlap. */
    private val runningCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())

    /**
     * Ids of the sources whose catalogue sync is running now, whichever caller started it (manual,
     * TV's in-process refresh, [XtreamSyncWorker]). Home's source pill shows "Updating…" from it
     * (the tv home overhaul plan → Phase 1).
     */
    val running: Flow<Set<Long>> = runningCounts.map { it.keys }.distinctUntilChanged()

    private val firstSyncIds = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * Ids of the sources whose first catalogue sync (none ever recorded) is running now: Home says
     * the library is still loading instead of leaving its empty sections blank.
     */
    val firstSyncs: StateFlow<Set<Long>> = firstSyncIds.asStateFlow()

    private val successes = MutableStateFlow(0L)

    /**
     * How many catalogue syncs have succeeded in this process: goes up after each one. The Wanted
     * list and the gone favourites are checked again on each change (the wanted titles plan →
     * Matching).
     */
    val catalogueUpdates: StateFlow<Long> = successes.asStateFlow()

    sealed interface Outcome {
        /**
         * Sync completed. [delta] is the row-level change count for an Xtream or Jellyfin provider,
         * null for any other provider type (they have no equivalent diff).
         */
        data class Success(
            val delta: SyncDelta? = null,
        ) : Outcome

        /** Retrying won't help (bad credentials, unsupported provider). [error] is kept and shown as a message. */
        data class Permanent(
            val error: StoredError,
        ) : Outcome

        /** Network blip — worth another WorkManager-backed retry later. [error] is kept and shown as a message. */
        data class Transient(
            val error: StoredError,
        ) : Outcome
    }

    /**
     * Syncs one provider, with in-run retries of transient network failures.
     * The returned errors are codes ([StoredError]): persist their encoded form via
     * `updateSyncStats`, and show their message in the app language in use.
     *
     * With storage low, or with less free [space] than the catalogue needs ([SpaceNeed.catalogueSync]),
     * the sync does not start; the source keeps a failure that says so. Storage low is
     * [Outcome.Transient]: the storage-not-low rule holds [XtreamSyncWorker]'s retry until there
     * is space. Not enough space for this catalogue is [Outcome.Permanent]: the next period starts
     * it again (the low storage plan, LS-Q5).
     */
    suspend fun syncProvider(
        context: Context,
        provider: ProviderEntity,
        password: String,
        space: FreeSpace = FreeSpace.of(context),
    ): Outcome {
        val lowFree = StorageSpace.lowFreeBytes(context)
        val catalogueBytes = context.getDatabasePath(XtreamDatabase.DB_NAME).length()
        val shortfall = StorageSpace.shortfall(SpaceNeed.catalogueSync(catalogueBytes), space)
        return when {
            lowFree != null -> {
                Outcome.Transient(StoredError(ErrorKind.STORAGE_LOW, catalogue = true, raw = StorageSpace.rawText(lowFree)))
            }

            shortfall != null -> {
                Log.w(TAG, "Sync not started for ${provider.name}: ${shortfall.raw}")
                CrashLog.note("catalogue sync not started: ${provider.name}", shortfall.raw.orEmpty())
                Outcome.Permanent(shortfall.copy(catalogue = true))
            }

            else -> {
                syncCounted(context, provider, password)
            }
        }
    }

    /** [syncWithRetries], counted in [running] and [firstSyncs] while it runs. */
    private suspend fun syncCounted(
        context: Context,
        provider: ProviderEntity,
        password: String,
    ): Outcome {
        runningCounts.update { it + (provider.id to (it[provider.id] ?: 0) + 1) }
        if (provider.lastSyncedAtMs == 0L) firstSyncIds.update { it + provider.id }
        try {
            return syncWithRetries(context, provider, password).also { if (it is Outcome.Success) successes.update { n -> n + 1 } }
        } finally {
            runningCounts.update { counts ->
                val left = (counts[provider.id] ?: 1) - 1
                if (left > 0) counts + (provider.id to left) else counts - provider.id
            }
            if (provider.id !in runningCounts.value) firstSyncIds.update { it - provider.id }
        }
    }

    private suspend fun syncWithRetries(
        context: Context,
        provider: ProviderEntity,
        password: String,
    ): Outcome {
        var attempt = 1
        while (true) {
            try {
                // A Jellyfin provider opens its encrypted session prefs here (Keystore) — keep it off Main,
                // which is where ProviderSyncManager's scope runs this.
                val mediaProvider = withContext(Dispatchers.IO) { MediaProviderFactory.create(provider, context, password) }
                when (mediaProvider) {
                    is XtreamMediaProvider -> {
                        return syncXtream(context, provider, mediaProvider)
                    }

                    // No guide matching and no new episode check: Jellyfin has no channels here,
                    // and new episodes come with Phase 3 (the Jellyfin merge plan).
                    is JellyfinMediaProvider -> {
                        val delta = mediaProvider.syncCatalogue(context, provider)
                        CatalogueImageCompaction.run(context, provider.id)
                        CatalogSearchIndex.compact(context)
                        return Outcome.Success(delta)
                    }

                    else -> {
                        return Outcome.Success()
                    }
                }
            } catch (e: CancellationException) {
                // Worker stopped or timed out: not a sync failure, so nothing is recorded.
                throw e
            } catch (e: Exception) {
                val transient = isTransient(e)
                if (transient && attempt < MAX_ATTEMPTS) {
                    val backoff = backoffMs(e, attempt)
                    Log.w(TAG, "Sync failed for ${provider.name} (attempt $attempt), retrying in ${backoff}ms", e)
                    delay(backoff)
                    attempt++
                    continue
                }
                Log.e(TAG, "Sync failed for ${provider.name} (attempt $attempt, transient=$transient)", e)
                CrashLog.record("catalogue sync failed: ${provider.name} (attempt $attempt)", e)
                val error = failureError(context, e)
                return if (transient) Outcome.Transient(error) else Outcome.Permanent(error)
            }
        }
    }

    /** One try of an Xtream source's sync. Throws a failure for [syncWithRetries] to sort. */
    private suspend fun syncXtream(
        context: Context,
        provider: ProviderEntity,
        mediaProvider: XtreamMediaProvider,
    ): Outcome {
        if (!mediaProvider.isConnected()) {
            // A failed connect says why: a network failure (server down, no connection)
            // is retried and reported as such, not taken for a refused login.
            mediaProvider.connect().exceptionOrNull()?.let { failure ->
                throw (failure.cause as? Exception) ?: (failure as? Exception) ?: Exception(failure)
            }
        }
        if (!mediaProvider.isConnected()) {
            // connect() succeeded yet no session: nothing better to say than the login.
            CrashLog.note("catalogue sync failed: ${provider.name}", "connect() returned not-connected")
            return Outcome.Permanent(StoredError(ErrorKind.UNAUTHORIZED, raw = "connect() returned not-connected"))
        }

        val delta = mediaProvider.syncAll()

        // The guide's matcher for this source holds the old streams: dropped, so the next
        // guide search builds it from the new ones. Not built here: a sync also runs in the
        // background, where the matcher only holds memory.
        EpgChannelMatcher.remove(provider.id)

        // Rows still holding an image address start whole (the catalogue footprint plan, Phase 2);
        // never fails the sync. Before the merge below, as it moves rows.
        CatalogueImageCompaction.run(context, provider.id)

        // The sync's row-by-row index updates leave the search indexes in many segments:
        // merge them, or they grow to eight times their size (disk-footprint plan, Phase 1).
        CatalogSearchIndex.compact(context)

        // In the same work (the worker's foreground service, or in-process); a failure here
        // never fails the sync (the new episode alerts plan).
        NewEpisodeCheck.runSafely(provider.name) { mediaProvider.checkNewEpisodes() }

        return Outcome.Success(delta)
    }

    /**
     * The password a catalogue sync of [entity] connects with, or null when it cannot sync. Xtream:
     * the stored one, null when there is none. Jellyfin: the source's login password, which may be
     * empty: a Quick Connect source has none and signs in with its saved session.
     */
    fun syncPassword(
        entity: ProviderEntity,
        repository: ProviderRepository,
    ): String? =
        when (entity.type) {
            "XTREAM" -> repository.getPassword(entity.id)
            "JELLYFIN" -> repository.getLogin(entity).password
            else -> null
        }

    /** A catalogue failure says so up front: the reason alone ("Network error") could read as a connect problem. */
    private fun failureError(
        context: Context,
        e: Exception,
    ): StoredError =
        if (e is CatalogSyncException) {
            // Describe the failure that decided the classification, so the text and the retry agree.
            val cause = e.failures.firstOrNull { it.isDiskFull() } ?: e.failures.firstOrNull { isTransient(it) } ?: e.failures.first()
            StoredError.of(cause, context).copy(catalogue = true)
        } else {
            StoredError.of(e, context)
        }

    /**
     * A catalogue run with any transient task failure is transient: a retry can fix that task. A
     * failure is transient when a network failure (a timeout included) is among its causes, or the
     * server answered 408, 429 or 5xx. A full disk ([isDiskFull]) is never transient, also next to
     * a network failure: each new try writes the same rows again and fails again.
     */
    internal fun isTransient(e: Throwable): Boolean =
        when {
            e is CatalogSyncException -> {
                e.failures.none { it.isDiskFull() } && e.failures.any { isTransient(it) }
            }

            e.isDiskFull() -> {
                false
            }

            else -> {
                when (val cause = e.networkCause()) {
                    null -> false
                    is ResponseException -> retryableStatus(cause.response.status.value)
                    is HttpStatusException -> retryableStatus(cause.code)
                    else -> true
                }
            }
        }

    private fun retryableStatus(code: Int): Boolean = code == 408 || code == 429 || code in 500..599

    /** The wait before the next attempt: 5 s, then 10 s; longer when a server answered (see [SERVER_DOWN_WAIT_MS]). */
    internal fun backoffMs(
        e: Throwable,
        attempt: Int,
    ): Long {
        val exponential = (5000L * (1 shl (attempt - 1))).coerceAtMost(60000L)
        val failures = (e as? CatalogSyncException)?.failures ?: listOf(e)
        val answer = failures.firstNotNullOfOrNull { it.networkCause() as? ResponseException } ?: return exponential
        val askedMs =
            answer.response.headers[HttpHeaders.RetryAfter]
                ?.toLongOrNull()
                ?.times(1000)
        return maxOf(exponential, (askedMs ?: SERVER_DOWN_WAIT_MS).coerceAtMost(MAX_SERVER_WAIT_MS))
    }
}

/** The error to persist (its [StoredError.encode] form) and show, or null on success. */
fun ProviderSyncRunner.Outcome.errorOrNull(): StoredError? =
    when (this) {
        is ProviderSyncRunner.Outcome.Success -> null
        is ProviderSyncRunner.Outcome.Permanent -> error
        is ProviderSyncRunner.Outcome.Transient -> error
    }
