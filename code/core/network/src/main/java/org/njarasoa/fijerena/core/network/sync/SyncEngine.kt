package org.njarasoa.fijerena.core.network.sync

import android.content.Context
import android.util.Log
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog
import org.njarasoa.fijerena.core.player.diagnostics.Redact

/**
 * One sync pass with the server this device is linked to: pull everything new and apply it, then
 * push everything pending. See the live sync plan → Flow.
 *
 * Order matters on a device's first pass after linking: it pulls first, so providers it already
 * had adopt the keys other devices gave them and received items get their versions; only then is
 * everything local queued ([LocalRecords.seedEverything]) and pushed — so an item both devices had
 * is sent only if this device's copy is the newer.
 *
 * Passes never overlap. Transport failures surface as [SyncApiException] for the caller to retry.
 */
class SyncEngine(
    private val context: Context,
    private val api: SyncApi = SyncApi(),
    private val store: SyncAccountStore = SyncAccountStore(context),
    private val mover: SyncServerMove = SyncServerMove(context, api, store),
) {
    /** What a pass changed that the UI layer must react to. */
    interface Listener {
        fun onUserDataChanged(providerIds: Set<Long>) {}

        /**
         * Providers whose record, login or category filters changed (or which were deleted), once
         * the page that changed them is committed: drop what is cached of them.
         */
        fun onProvidersChanged(providerIds: Set<Long>) {}

        /** Another device deleted the profile this one is using: switch away, then sync again. */
        fun onActiveProfileDeleted() {}

        /** Another device deleted a provider the profile in use had: no screen may stay on it. */
        fun onProviderDeleted() {}

        /** A Wanted title was added, changed or removed on another device. */
        fun onWantedChanged() {}

        /** How far the pass is: after each page received and applied, and each batch sent. */
        fun onProgress(progress: SyncProgress) {}
    }

    data class Outcome(
        val pulled: Int,
        val pushed: Int,
        val deferred: Int,
        val activeProfileDeleted: Boolean,
        /** This pass followed a move of the group: this device is on another server now (reconnect the socket). */
        val serverSwitched: Boolean = false,
    )

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    val isLinked: Boolean get() = store.link != null

    /**
     * One pass. Null when this device is not linked, or while a move that this device started is
     * not finished: no pass runs from the start of the move until the switch (the sync server move
     * plan → No sync during the move).
     *
     * A pull that brings a move record with this device in it sends nothing to the old server: the
     * device follows the move ([SyncServerMove.follow]), then does a pass on the new server, which
     * pushes its pending changes there. A move followed part way continues before anything else.
     */
    suspend fun syncNow(listener: Listener? = null): Outcome? =
        mutex.withLock {
            if (store.moveProgress != null || store.link == null) return@withLock null
            try {
                var switched = mover.follow()
                var outcome = pass(checkNotNull(store.link), listener)
                if (store.moveFollow != null) {
                    switched = mover.follow()
                    outcome = pass(checkNotNull(store.link), listener)
                }
                outcome.copy(serverSwitched = switched)
            } catch (e: SyncApiException) {
                store.lastError = e.message?.let(Redact::text)
                if (e.status == 401) Log.w(TAG, "Device token refused — revoked from another device?")
                throw e
            }
        }

    private suspend fun pass(
        link: SyncAccountStore.Link,
        listener: Listener?,
    ): Outcome {
        val crypto = AccountKeyCrypto(link.accountKey)
        val startedAt = System.currentTimeMillis()
        val fullPull = store.cursor == 0L || store.knownKinds?.containsAll(SyncKind.KEPT) != true
        if (store.knownKinds?.containsAll(SyncKind.KEPT) != true) {
            // An older build skipped the kinds it didn't know and moved past them: get them now.
            // Everything is applied against local versions, so only real changes land.
            Log.i(TAG, "This build keeps kinds the last full pull didn't know; pulling everything")
            store.startOver(SyncKind.KEPT)
        }
        val pull = pull(link, crypto, listener)
        // The group moved: nothing goes to the old server; the pending changes go to the new one.
        if (store.moveFollow != null) return Outcome(pull.applied, 0, pull.deferred, pull.activeProfileDeleted)
        if (!store.seeded) {
            LocalRecords(context).seedEverything()
            store.seeded = true
        }
        val pullDoneAt = System.currentTimeMillis()
        val pushed = push(link, crypto, listener)
        store.lastSyncAt = System.currentTimeMillis()
        store.lastError = null
        logPass(startedAt, pullDoneAt, fullPull, pull, pushed)
        return Outcome(pull.applied, pushed, pull.deferred, pull.activeProfileDeleted)
    }

    /**
     * Pushes [records] and does nothing else: no pull, no apply, no seed, no cursor, no socket. For
     * safe mode, where the rest of sync does not start (the device diagnostics sync plan). It uses
     * the stored link and account key, and the records' own clock values. Returns how many records
     * the server took. Throws [SyncApiException] when the call fails, [IllegalStateException] when
     * this device is not linked.
     */
    suspend fun pushOnly(records: List<SyncRecord>): Int =
        mutex.withLock {
            val link = checkNotNull(store.link) { "This device is not linked" }
            val crypto = AccountKeyCrypto(link.accountKey)
            api.push(link.serverUrl, link.deviceToken, records.map { SyncCodec.encode(it, crypto) }).accepted
        }

    /**
     * Pushes what is pending and does nothing else: no pull, no apply, no seed, no cursor, no socket.
     * For the background ping of the catalogue and EPG jobs (the background sync ping plan). Null when
     * nothing is sent because it must not be: this device is not linked, a move that it started is not
     * finished, or its first full pass has not happened (the seed is that pass's work). Otherwise how
     * many records the server took; no call is made when nothing is pending. Throws
     * [SyncApiException] when a call fails.
     */
    suspend fun pushPendingOnly(): Int? =
        mutex.withLock {
            val link = store.link
            if (link == null || store.moveProgress != null || !store.seeded) return@withLock null
            push(link, AccountKeyCrypto(link.accountKey), null)
        }

    /**
     * Runs [block] while no pass runs, and starts no pass until it ends. For the move to another
     * server (the sync server move plan → No sync during the move).
     */
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /** Full Resync: the next pass pulls everything from the server's first record again. */
    suspend fun startOver() =
        mutex.withLock {
            if (isLinked) store.startOver(SyncKind.KEPT)
        }

    private data class PullOutcome(
        val applied: Int,
        val deferred: Int,
        val activeProfileDeleted: Boolean,
        val received: Int = 0,
        val pages: Int = 0,
        // Where the pull time went: waiting for the server, decrypting, writing to the database.
        val waitMs: Long = 0,
        val decodeMs: Long = 0,
        val applyMs: Long = 0,
    )

    /**
     * Every pass's times and counts in the log; a pass over [SLOW_PASS_MS] in the diagnostics log
     * too, so a slow sync can be explained afterwards (the sync progress plan, SP-D7).
     */
    private fun logPass(
        startedAt: Long,
        pullDoneAt: Long,
        fullPull: Boolean,
        pull: PullOutcome,
        pushed: Int,
    ) {
        val total = System.currentTimeMillis() - startedAt
        val line =
            "Pass ${total}ms (pull ${pullDoneAt - startedAt}ms [wait ${pull.waitMs}, decode ${pull.decodeMs}, " +
                "apply ${pull.applyMs}], push ${total - (pullDoneAt - startedAt)}ms): " +
                "${pull.pages} pages, received ${pull.received}, applied ${pull.applied}, pushed $pushed" +
                if (fullPull) ", full pull" else ""
        if (pull.received + pushed > 0 || total >= SLOW_PASS_MS) Log.i(TAG, line)
        if (total >= SLOW_PASS_MS) CrashLog.note("slow live sync", line)
    }

    private suspend fun pull(
        link: SyncAccountStore.Link,
        crypto: SyncCrypto,
        listener: Listener?,
    ): PullOutcome {
        val applier = SyncApplier(context)
        var applied = 0
        var activeProfileDeleted = false
        var providerDeleted = false
        var waiting = store.deferred.mapNotNull { runCatching { json.decodeFromString<SyncWire.Record>(it) }.getOrNull() }
        var received = 0
        var pages = 0
        var waitMs = 0L
        var decodeMs = 0L
        var applyMs = 0L
        listener?.onProgress(SyncProgress(SyncProgress.Stage.RECEIVING, 0, null))
        // The next page downloads while this one is applied (the sync progress plan): pages still
        // apply in order and the cursor is still saved after each applied page, so a crash resumes
        // where it did. supervisorScope: a failed download fails the pass only when it is awaited,
        // after the page before it was applied and saved — never in the middle of that page.
        supervisorScope {
            var next = async { api.pull(link.serverUrl, link.deviceToken, store.cursor) }
            while (true) {
                val waitStart = System.currentTimeMillis()
                val page = next.await()
                waitMs += System.currentTimeMillis() - waitStart
                if (page.resync) {
                    // Tombstones this device never saw are gone from the server: start over from 0.
                    // Everything is re-applied against local versions, so only real changes land.
                    Log.i(TAG, "Cursor ${store.cursor} is past the server's tombstone horizon; pulling everything")
                    store.cursor = 0
                    next = async { api.pull(link.serverUrl, link.deviceToken, 0L) }
                    continue
                }
                val pageCursor = page.records.lastOrNull()?.seq ?: store.cursor
                if (page.more) next = async { api.pull(link.serverUrl, link.deviceToken, pageCursor) }
                val decodeStart = System.currentTimeMillis()
                // The move records go to the mover, never to the applier or the app settings.
                val (moveRecords, opened) =
                    page.records
                        .mapNotNull { wire -> SyncCodec.decode(wire, crypto)?.let { wire to it } }
                        .partition { SyncServerMove.isMoveKey(it.second.key) }
                moveRecords.forEach { (wire, record) -> mover.take(record, wire.seq) }
                val decodedPage = opened.map { it.second }
                decodeMs += System.currentTimeMillis() - decodeStart
                // Records waiting for a provider or profile get another go when a page brings one, and
                // after the last page. Not with every page: up to MAX_DEFERRED records decrypted and
                // applied again per page made a full resync of a large account many times slower.
                val retryWaiting =
                    waiting.isNotEmpty() &&
                        (!page.more || decodedPage.any { it.key.kind == SyncKind.PROVIDER || it.key.kind == SyncKind.PROFILE })
                val applyStart = System.currentTimeMillis()
                val result =
                    applier.apply(
                        if (retryWaiting) waiting.mapNotNull { SyncCodec.decode(it, crypto) } + decodedPage else decodedPage,
                    )
                applyMs += System.currentTimeMillis() - applyStart
                applied += result.applied
                activeProfileDeleted = activeProfileDeleted || result.activeProfileDeleted
                providerDeleted = providerDeleted || result.providerDeleted
                if (result.userDataChangedProviderIds.isNotEmpty()) listener?.onUserDataChanged(result.userDataChangedProviderIds)
                if (result.providerChangedIds.isNotEmpty()) listener?.onProvidersChanged(result.providerChangedIds)
                if (result.wantedChanged) listener?.onWantedChanged()
                val deferredKeys = result.deferred.map { crypto.keyId(it.key) }.toSet()
                val deferredNow = (if (retryWaiting) waiting + page.records else page.records).filter { it.key in deferredKeys }
                waiting = (if (retryWaiting) deferredNow else waiting + deferredNow).takeLast(MAX_DEFERRED)
                // Cursor and waiting records together, on every page: a cursor saved alone moves past
                // the records this page deferred, and a later failed page loses them for good. See the
                // rock solid stability resilience plan → F-09.
                store.savePullProgress(
                    cursor = pageCursor,
                    deferred = waiting.map { json.encodeToString(it) }.toSet(),
                )
                received += page.records.size
                pages++
                val total = page.remaining?.let { (received + it).toInt() }
                listener?.onProgress(SyncProgress(SyncProgress.Stage.RECEIVING, received, total))
                if (!page.more) break
            }
        }
        if (activeProfileDeleted) listener?.onActiveProfileDeleted()
        if (providerDeleted) listener?.onProviderDeleted()
        return PullOutcome(applied, waiting.size, activeProfileDeleted, received, pages, waitMs, decodeMs, applyMs)
    }

    private suspend fun push(
        link: SyncAccountStore.Link,
        crypto: SyncCrypto,
        listener: Listener?,
    ): Int {
        val local = LocalRecords(context)
        val clock = SettingsDatabase.getInstance(context).settingsSyncDao()
        var pushed = 0
        // Volatile records (now playing) have no version row: they ride with the first batch,
        // stamped now — a handful at most, well inside the server's 500-record batch limit.
        var volatile = VolatileRecords.outbox.take { clock.nextClock() }
        val toSend = local.pendingCount() + volatile.size
        var sent = 0
        if (toSend > 0) listener?.onProgress(SyncProgress(SyncProgress.Stage.SENDING, 0, toSend))
        while (true) {
            val outgoing = volatile + local.pending(PUSH_BATCH)
            volatile = emptyList()
            if (outgoing.isEmpty()) break
            val encoded = outgoing.map { it to SyncCodec.encode(it.record, crypto) }
            // The server refuses a payload over its limit, which fails the whole batch; as the oldest
            // pending records go first, nothing would be pushed again. It can never succeed: drop it,
            // loudly. See the rock solid stability resilience plan → F-22.
            val (sendable, oversized) = encoded.partition { (_, wire) -> wire.payload.length <= MAX_PAYLOAD_CHARS }
            oversized.forEach { (pending, wire) ->
                val e =
                    IllegalStateException(
                        "${pending.record.key.kind} record not synced: ${wire.payload.length} chars sealed, over the server's $MAX_PAYLOAD_CHARS",
                    )
                Log.e(TAG, e.message, e)
                CrashLog.record("sync push", e)
            }
            local.markAllSent(oversized.map { it.first })
            if (sendable.isNotEmpty()) {
                val response = api.push(link.serverUrl, link.deviceToken, sendable.map { it.second })
                response.rejected.filter { it.reason != "stale" }.forEach { Log.w(TAG, "Server rejected a record: ${it.reason}") }
                // Accepted, rejected as stale (the server has something newer, which the next pull
                // brings) or rejected as invalid (it would be every time): this version is done.
                local.markAllSent(sendable.map { it.first })
                pushed += response.accepted
            }
            sent += outgoing.size
            // A change made while sending adds to the total, never past it.
            listener?.onProgress(SyncProgress(SyncProgress.Stage.SENDING, sent, maxOf(toSend, sent)))
            if (outgoing.size < PUSH_BATCH) break
        }
        return pushed
    }

    private companion object {
        const val TAG = "SyncEngine"
        const val PUSH_BATCH = 200

        /** A pass this long goes into the diagnostics log too (SP-D7). */
        const val SLOW_PASS_MS = 10_000L
        const val MAX_DEFERRED = 1000

        /** The server's `MAX_PAYLOAD` (code/server/src/account.ts). */
        const val MAX_PAYLOAD_CHARS = 64 * 1024
    }
}
