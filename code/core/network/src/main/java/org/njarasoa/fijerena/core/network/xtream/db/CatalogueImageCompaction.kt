package org.njarasoa.fijerena.core.network.xtream.db

import android.content.Context
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix.KIND_BACKDROP
import org.njarasoa.fijerena.core.network.xtream.db.CatalogueImagePrefix.KIND_COVER

/**
 * Rewrites the catalogue rows of a source that an image address start leaves behind (see
 * [CatalogueImagePrefix]), after each catalogue sync of the source:
 *
 * 1. a kind with a `nextPrefix`: its marked rows get their whole address back (in place), then the
 *    next start takes the place of the old one and the kind is pending;
 * 2. a pending kind (a new start, the upgrade to v34, a change): each row of the kind gets the
 *    marker in place of the start it holds whole.
 *
 * A rewrite in place keeps each page as big as it was (measured: the file grew), so step 2 moves
 * each row to the end of the table (a new rowid; the search index follows through Room's
 * triggers, and the catalogue sync's CatalogSearchIndex.compact merges it after). The emptied
 * pages go back to the file at each commit (`auto_vacuum = FULL`). [BATCH_ROWS] rows per commit
 * keep the WAL small (11 MB on the TV emulator's 327 MB copy), as ProviderRepository's deletes do:
 * one transaction for the whole catalogue made a 413 MB WAL. Each commit leaves every row readable;
 * an interrupted run starts again at the next sync.
 */
internal object CatalogueImageCompaction {
    private const val TAG = "CatalogueImageCompaction"

    /** Rows per commit. */
    internal const val BATCH_ROWS = 1_000

    private const val INITIAL_IDS = 4_096
    private const val STREAMS = "xtream_streams"
    private const val SERIES = "xtream_series"

    // One run at a time: two syncs of a source can end together.
    private val running = Mutex()

    /**
     * Runs the steps for [providerId]. Never throws: a failure (a full disk, for example) is logged,
     * every row stays readable, and the next sync goes on.
     */
    suspend fun run(
        context: Context,
        providerId: Long,
    ) = withContext(Dispatchers.IO) {
        try {
            running.withLock { compact(XtreamDatabase.getInstance(context), providerId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Source $providerId: image address rewrite stopped", e)
        }
    }

    /** The steps, on [db]. internal: the tests run it on a database of their own. */
    internal suspend fun compact(
        db: XtreamDatabase,
        providerId: Long,
    ) {
        val dao = db.catalogueImagePrefixDao()
        dao.imagePrefixes(providerId).filter { it.nextPrefix != null }.forEach { change(db, it) }

        val rows = dao.imagePrefixes(providerId).filter { it.nextPrefix == null }
        for (row in rows.filter { it.pending && it.kind != KIND_COVER && it.kind != KIND_BACKDROP }) {
            compress(db, STREAMS, providerId, row.kind, listOf("streamIcon" to row.prefix))
            dao.clearImagePrefixPending(providerId, row.kind, row.prefix)
        }
        val series = rows.filter { it.kind == KIND_COVER || it.kind == KIND_BACKDROP }
        if (series.any { it.pending }) {
            compress(db, SERIES, providerId, null, series.map { columnOf(it.kind) to it.prefix })
            series.filter { it.pending }.forEach { dao.clearImagePrefixPending(providerId, it.kind, it.prefix) }
        }
    }

    private fun columnOf(kind: String) =
        when (kind) {
            KIND_COVER -> "cover"
            KIND_BACKDROP -> "backdropPath"
            else -> "streamIcon"
        }

    /** Step 1 for [row]: marked rows back to whole addresses, then the next start in place. */
    private suspend fun change(
        db: XtreamDatabase,
        row: CatalogueImagePrefixEntity,
    ) {
        val next = row.nextPrefix ?: return
        val table = if (row.kind == KIND_COVER || row.kind == KIND_BACKDROP) SERIES else STREAMS
        val type = row.kind.takeIf { table == STREAMS }
        val column = columnOf(row.kind)
        val sdb = db.openHelper.writableDatabase
        val scope = scope(type)
        val ids = rowids(sdb, table, row.providerId, type)
        val sql =
            "UPDATE `$table` SET `$column` = replace(`$column`, char(1), ?) " +
                "WHERE rowid BETWEEN ? AND ? AND $scope AND instr(`$column`, char(1)) > 0"
        forEachBatch(ids) { first, last ->
            db.runInTransaction { sdb.execSQL(sql, arrayOf(row.prefix, first, last, *scopeArgs(row.providerId, type))) }
        }
        // Rows written after the id list are whole (writes skip the start while a change runs):
        // this only makes sure before the start changes.
        db.runInTransaction {
            sdb.execSQL(
                "UPDATE `$table` SET `$column` = replace(`$column`, char(1), ?) WHERE rowid > ? AND $scope AND instr(`$column`, char(1)) > 0",
                arrayOf(row.prefix, ids.lastOrNull() ?: Long.MIN_VALUE, *scopeArgs(row.providerId, type)),
            )
            db.catalogueImagePrefixDao().finishImagePrefixChange(row.providerId, row.kind, next)
        }
        Log.i(TAG, "Source ${row.providerId} ${row.kind}: image address start changed")
    }

    /**
     * Step 2: each row of [providerId] (of [type]) moves to the end of [table], with the marker in
     * place of each of [columns]' starts it holds whole. A row without the start moves too: rows
     * that stay keep their page half empty. On the TV emulator's 327 MB copy, moving only the rows
     * with the start gave 288 MB, moving all of them 277 MB, for 20% more time.
     */
    private suspend fun compress(
        db: XtreamDatabase,
        table: String,
        providerId: Long,
        type: String?,
        columns: List<Pair<String, String>>,
    ) {
        val startMs = System.currentTimeMillis()
        val sdb = db.openHelper.writableDatabase
        val ids = rowids(sdb, table, providerId, type)
        // A column that holds its start whole was written before the start existed, so a stray
        // marker in it is dropped first: the address never held one (see CatalogueImagePrefix.encode).
        val sets =
            columns.joinToString { (column, _) ->
                "`$column` = CASE WHEN instr(`$column`, ?) > 0 THEN replace(replace(`$column`, char(1), ''), ?, char(1)) ELSE `$column` END"
            }
        val sql = "UPDATE `$table` SET rowid = rowid + ?, $sets WHERE rowid BETWEEN ? AND ? AND ${scope(type)}"
        val setArgs = columns.flatMap { (_, prefix) -> listOf(prefix, prefix) }
        var moved = 0
        forEachBatch(ids) { first, last ->
            db.runInTransaction {
                // New rowids above every row now, in the batch's order.
                val top = sdb.query("SELECT max(rowid) FROM `$table`").use { if (it.moveToFirst()) it.getLong(0) else 0L }
                val args = listOf<Any>(top + 1 - first) + setArgs + listOf(first, last) + scopeArgs(providerId, type)
                sdb.compileStatement(sql).use { statement ->
                    args.forEachIndexed { i, arg ->
                        when (arg) {
                            is Long -> statement.bindLong(i + 1, arg)
                            else -> statement.bindString(i + 1, arg.toString())
                        }
                    }
                    moved += statement.executeUpdateDelete()
                }
            }
        }
        Log.i(TAG, "Source $providerId ${type ?: table}: $moved rows rewritten in ${System.currentTimeMillis() - startMs} ms")
    }

    private fun scope(type: String?) = if (type == null) "providerId = ?" else "providerId = ? AND type = ?"

    private fun scopeArgs(
        providerId: Long,
        type: String?,
    ): Array<Any> = if (type == null) arrayOf(providerId) else arrayOf(providerId, type)

    /** The rowids of [providerId]'s rows (of [type]) in [table], in order: an index-only read. */
    private fun rowids(
        sdb: SupportSQLiteDatabase,
        table: String,
        providerId: Long,
        type: String?,
    ): LongArray {
        var ids = LongArray(INITIAL_IDS)
        var count = 0
        sdb.query("SELECT rowid FROM `$table` WHERE ${scope(type)}", scopeArgs(providerId, type)).use { cursor ->
            while (cursor.moveToNext()) {
                if (count == ids.size) ids = ids.copyOf(count * 2)
                ids[count++] = cursor.getLong(0)
            }
        }
        return ids.copyOf(count).also { it.sort() }
    }

    /** Calls [block] with the first and last rowid of each [BATCH_ROWS] of [ids], checking for cancellation between. */
    private suspend fun forEachBatch(
        ids: LongArray,
        block: (Long, Long) -> Unit,
    ) {
        var start = 0
        while (start < ids.size) {
            currentCoroutineContext().ensureActive()
            val end = minOf(start + BATCH_ROWS, ids.size)
            block(ids[start], ids[end - 1])
            start = end
        }
    }
}
