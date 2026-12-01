package org.njarasoa.fijerena.core.network.channelindex

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import org.njarasoa.fijerena.core.network.BundledSqlite
import org.njarasoa.fijerena.core.network.xmltv.ChannelNameNormalizer

/** A channel found in the index: its source, its place in the source's list, its stream id. */
internal data class IndexedChannel(
    val providerId: Long,
    val ord: Int,
    val streamId: Int,
)

/**
 * The channel index: the lookup keys of every live channel of every source ([channelKeys]), in a
 * database of its own (`channel_index.db`, not the catalogue database). It is derived data: it is
 * built again from the catalogue whenever a source's signature changes, and a new version of this
 * file simply starts empty. One row per key: (kind, key, source, place in the list, stream id),
 * stored as a WITHOUT ROWID table, so the key order is the only index. It opens with the bundled
 * SQLite ([BundledSqlite]), as the other databases do; a null [name] gives a database in memory.
 */
internal class ChannelIndexDatabase(
    context: Context,
    name: String? = NAME,
) : SupportSQLiteOpenHelper.Callback(VERSION) {
    companion object {
        const val NAME = "channel_index.db"
        const val VERSION = 1

        // SQLite takes at most 999 bound arguments in one statement on older Android versions.
        private const val MAX_ARGS = 900
    }

    private val helper: SupportSQLiteOpenHelper =
        context.applicationContext.let { appContext ->
            if (name != null) BundledSqlite.createFile(appContext.getDatabasePath(name))
            BundledSqlite.factory().create(
                SupportSQLiteOpenHelper.Configuration
                    .builder(appContext)
                    .name(name)
                    .callback(this)
                    .build(),
            )
        }

    private val readableDatabase: SupportSQLiteDatabase get() = helper.readableDatabase

    private val writableDatabase: SupportSQLiteDatabase get() = helper.writableDatabase

    fun close() = helper.close()

    override fun onConfigure(db: SupportSQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE channel_key (kind INTEGER NOT NULL, key TEXT NOT NULL, provider_id INTEGER NOT NULL, " +
                "ord INTEGER NOT NULL, stream_id INTEGER NOT NULL, " +
                "PRIMARY KEY (kind, key, provider_id, ord, stream_id)) WITHOUT ROWID",
        )
        db.execSQL("CREATE TABLE channel_index_state (provider_id INTEGER PRIMARY KEY NOT NULL, signature TEXT NOT NULL)")
    }

    override fun onUpgrade(
        db: SupportSQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = rebuild(db)

    override fun onDowngrade(
        db: SupportSQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = rebuild(db)

    // Derived data: an old layout is dropped and built again from the catalogue.
    private fun rebuild(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS channel_key")
        db.execSQL("DROP TABLE IF EXISTS channel_index_state")
        onCreate(db)
    }

    /** The signature [providerId]'s keys were built for, or null when they were never built. */
    fun signature(providerId: Long): String? =
        readableDatabase
            .query("SELECT signature FROM channel_index_state WHERE provider_id = ?", arrayOf(providerId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    /**
     * Replaces [providerId]'s keys in one transaction: the old ones go, [fill] adds the new ones
     * through the writer it gets, and the state takes [signature]. A reader sees the old keys or
     * the new ones, never a mix.
     */
    fun replace(
        providerId: Long,
        signature: String,
        fill: (KeyWriter) -> Unit,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("channel_key", "provider_id = ?", arrayOf(providerId.toString()))
            val insert =
                db.compileStatement(
                    "INSERT OR IGNORE INTO channel_key (kind, key, provider_id, ord, stream_id) VALUES (?, ?, ?, ?, ?)",
                )
            insert.use { statement ->
                fill(
                    KeyWriter { key, ord, streamId ->
                        statement.clearBindings()
                        statement.bindLong(1, key.kind.toLong())
                        statement.bindString(2, key.key)
                        statement.bindLong(3, providerId)
                        statement.bindLong(4, ord.toLong())
                        statement.bindLong(5, streamId.toLong())
                        statement.executeInsert()
                    },
                )
            }
            db.execSQL(
                "INSERT OR REPLACE INTO channel_index_state (provider_id, signature) VALUES (?, ?)",
                arrayOf<Any>(providerId, signature),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Removes the keys and the state of every source not in [providerIds] (a deleted source). */
    fun keepOnly(providerIds: Collection<Long>) {
        val db = writableDatabase
        val stale =
            db.query("SELECT provider_id FROM channel_index_state").use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }
            } - providerIds.toSet()
        for (id in stale) {
            db.delete("channel_key", "provider_id = ?", arrayOf(id.toString()))
            db.delete("channel_index_state", "provider_id = ?", arrayOf(id.toString()))
        }
    }

    /** Adds one key of one channel; see [replace]. */
    fun interface KeyWriter {
        fun write(
            key: ChannelKey,
            ord: Int,
            streamId: Int,
        )
    }

    /** The channels of [providerIds] with a key of [kind] in [keys], each once at its first place. */
    fun withAnyKey(
        kind: Int,
        keys: Collection<String>,
        providerIds: Collection<Long>,
    ): List<IndexedChannel> {
        if (keys.isEmpty() || providerIds.isEmpty()) return emptyList()
        val found = LinkedHashMap<Pair<Long, Int>, IndexedChannel>()
        val providers = providerIds.joinToString(",") { it.toString() }
        for (chunk in keys.distinct().chunked(MAX_ARGS)) {
            val marks = chunk.joinToString(",") { "?" }
            readableDatabase
                .query(
                    "SELECT provider_id, ord, stream_id FROM channel_key " +
                        "WHERE kind = $kind AND key IN ($marks) AND provider_id IN ($providers)",
                    chunk.toTypedArray(),
                ).use { c ->
                    while (c.moveToNext()) {
                        val channel = IndexedChannel(c.getLong(0), c.getInt(1), c.getInt(2))
                        val id = channel.providerId to channel.streamId
                        val kept = found[id]
                        if (kept == null || channel.ord < kept.ord) found[id] = channel
                    }
                }
        }
        return found.values.toList()
    }

    /** The first channel of [providerId] (lowest place) with the key [key] of [kind], or null. */
    fun first(
        kind: Int,
        key: String,
        providerId: Long,
    ): IndexedChannel? =
        readableDatabase
            .query(
                "SELECT ord, stream_id FROM channel_key WHERE kind = $kind AND key = ? AND provider_id = ? ORDER BY ord LIMIT 1",
                arrayOf(key, providerId.toString()),
            ).use { if (it.moveToFirst()) IndexedChannel(providerId, it.getInt(0), it.getInt(1)) else null }

    /**
     * The first channel of [providerId] whose normalized name (4 letters or more) holds [normalized]
     * or is held in it, the shorter one in the longer, as [ChannelNameNormalizer.holds] allows:
     * EpgChannelMatcher's level 5.
     */
    fun firstContaining(
        normalized: String,
        providerId: Long,
    ): IndexedChannel? =
        readableDatabase
            .query(
                "SELECT ord, stream_id, key FROM channel_key WHERE kind = ${ChannelKeyKind.NORM} AND provider_id = ?2 " +
                    "AND length(key) >= 4 AND ((length(?1) >= length(key) AND instr(?1, key) > 0) " +
                    "OR (length(?1) < length(key) AND instr(key, ?1) > 0)) ORDER BY ord",
                arrayOf(normalized, providerId.toString()),
            ).use { c ->
                var found: IndexedChannel? = null
                while (found == null && c.moveToNext()) {
                    if (ChannelNameNormalizer.holds(normalized, c.getString(2))) {
                        found = IndexedChannel(providerId, c.getInt(0), c.getInt(1))
                    }
                }
                found
            }
}
