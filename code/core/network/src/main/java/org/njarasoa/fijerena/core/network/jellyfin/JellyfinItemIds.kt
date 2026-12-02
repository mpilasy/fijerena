package org.njarasoa.fijerena.core.network.jellyfin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.xtream.db.JellyfinCatalogueDao
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * The id translation at the edge of [JellyfinMediaProvider] (the Jellyfin merge plan, Phase 2). The
 * app keys a Jellyfin film, show or episode by its local integer id as text ([JellyfinLocalIds]),
 * as it keys an Xtream title; the server knows only its own id.
 *
 * In ([serverIds]): a server id (32 hex digits, with or without dashes) is used as it is. A local id
 * (a decimal number) becomes the `serverItemId` of its row, read by primary key in the table of its
 * [Kind]. When the caller does not know the kind, the ids seen last ([remember]) come first, then
 * the films, shows and episodes tables in that order. Any other text (an id of no known form) goes
 * to the server as it is. A local id with no row and no memory has no server id: left out of the
 * result.
 *
 * Out ([localIds]): a server id becomes the local id of its row: the slot ([JellyfinLocalIds.slots])
 * whose `serverItemId` is this id. An item with no row keeps its server id, which still plays.
 *
 * Null [dao]: no catalogue, so no translation (the source form's test login, unit tests).
 */
internal class JellyfinItemIds(
    private val providerId: Long,
    private val dao: JellyfinCatalogueDao?,
) {
    /** The table that holds a kind of item. */
    enum class Kind(
        val tag: String,
    ) {
        FILM("f:"),
        SHOW("s:"),
        EPISODE("e:"),
    }

    /** A local id, and the library (category) of its row; null for an episode. */
    data class Local(
        val id: String,
        val categoryId: String?,
    )

    // Local id to server id. Keys: the kind's tag plus the id, and the id alone for the item of any
    // kind seen last (a playback report does not say its kind). Cleared by trimMemory.
    private val known = ConcurrentHashMap<String, String>()

    /** The server id of [id], or null for a local id that is not known. */
    suspend fun serverId(
        id: String,
        kind: Kind?,
    ): String? = serverIds(listOf(id), kind)[id]

    /** The server id of each of [ids] that has one (see the class comment), keyed by the id as given. */
    suspend fun serverIds(
        ids: Collection<String>,
        kind: Kind?,
    ): Map<String, String> {
        val result = HashMap<String, String>()
        val wanted = ArrayList<Int>()
        for (id in ids.distinct()) {
            val local = localNumber(id)
            when {
                local == null -> result[id] = id
                kind == null -> known[id]?.let { result[id] = it } ?: wanted.add(local)
                else -> wanted.add(local)
            }
        }
        if (wanted.isNotEmpty() && dao != null) {
            var left: List<Int> = wanted
            withContext(Dispatchers.IO) {
                for (k in kind?.let { listOf(it) } ?: Kind.entries) {
                    if (left.isEmpty()) break
                    val found = read(dao, k, left)
                    found.forEach { (localId, serverId) ->
                        result[localId.toString()] = serverId
                        remember(k, localId.toString(), serverId)
                    }
                    left = left.filter { it !in found }
                }
            }
        }
        // The fallback for a row gone since it was shown (a sync removed it).
        if (kind != null) {
            for (local in wanted) {
                val id = local.toString()
                if (id !in result) known[kind.tag + id]?.let { result[id] = it }
            }
        }
        return result
    }

    /** The local id of each of [serverIds] with a row of [kind], keyed by the server id as given. */
    suspend fun localIds(
        serverIds: Collection<String>,
        kind: Kind,
    ): Map<String, Local> {
        if (dao == null || serverIds.isEmpty()) return emptyMap()
        val wanted = serverIds.distinct().filter { isServerId(it) }
        if (wanted.isEmpty()) return emptyMap()
        val candidates = wanted.flatMap { JellyfinLocalIds.slots(it).asList() }.distinct()
        val rows =
            withContext(Dispatchers.IO) {
                candidates.chunked(BATCH).flatMap { chunk -> rows(dao, kind, chunk) }
            }.associateBy { it.localId }
        val result = HashMap<String, Local>()
        for (serverId in wanted) {
            val normalized = JellyfinLocalIds.normalize(serverId)
            val slot = JellyfinLocalIds.slots(serverId).firstOrNull { rows[it]?.serverItemId == normalized } ?: continue
            val local = Local(slot.toString(), rows.getValue(slot).categoryId)
            result[serverId] = local
            remember(kind, local.id, normalized)
        }
        return result
    }

    /**
     * The local id of [serverId] of [kind] here: the slot of its row, else the slot its row will
     * take ([JellyfinLocalIds.resolve]: the first one no other item holds now). Null for an id that
     * is not a server id, or an item with all its slots held by others.
     */
    suspend fun localIdFor(
        serverId: String,
        kind: Kind,
    ): String? {
        if (dao == null || !isServerId(serverId)) return null
        val normalized = JellyfinLocalIds.normalize(serverId)
        val slots = JellyfinLocalIds.slots(normalized).asList()
        val taken = withContext(Dispatchers.IO) { rows(dao, kind, slots) }.associate { it.localId to it.serverItemId }
        return JellyfinLocalIds.resolve(listOf(normalized), taken)[normalized]?.localId?.toString()
    }

    /** Keeps [localId] to [serverId] of [kind] in memory. */
    fun remember(
        kind: Kind,
        localId: String,
        serverId: String,
    ) {
        known[kind.tag + localId] = serverId
        known[localId] = serverId
    }

    fun trimMemory() = known.clear()

    private class Row(
        val localId: Int,
        val serverItemId: String?,
        val categoryId: String?,
    )

    private fun rows(
        dao: JellyfinCatalogueDao,
        kind: Kind,
        ids: List<Int>,
    ): List<Row> =
        when (kind) {
            Kind.FILM -> {
                dao.streamRows(providerId, XtreamStreamEntity.TYPE_VOD, ids).map { Row(it.localId, it.serverItemId, it.categoryId) }
            }

            Kind.SHOW -> {
                dao.seriesRows(providerId, ids).map { Row(it.localId, it.serverItemId, it.categoryId) }
            }

            Kind.EPISODE -> {
                dao.episodeSlots(providerId, ids.map { it.toString() }).mapNotNull { row ->
                    row.id.toIntOrNull()?.let { Row(it, row.serverItemId, null) }
                }
            }
        }

    /** Local id to server id for the rows of [ids] that have one. */
    private fun read(
        dao: JellyfinCatalogueDao,
        kind: Kind,
        ids: List<Int>,
    ): Map<Int, String> =
        ids
            .chunked(BATCH)
            .flatMap { rows(dao, kind, it) }
            .mapNotNull { row -> row.serverItemId?.let { row.localId to it } }
            .toMap()

    companion object {
        private const val BATCH = 900
        private val DASHED = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        private const val SERVER_ID_LENGTH = 32
        private const val MAX_LOCAL_ID_DIGITS = 10

        /** True for a Jellyfin item id: 32 hex digits, or the dashed form. */
        fun isServerId(id: String): Boolean =
            (id.length == SERVER_ID_LENGTH && id.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) || DASHED.matches(id)

        /** The local id [id] stands for (a positive decimal number), or null for any other text. */
        fun localNumber(id: String): Int? =
            if (id.isEmpty() || id.length > MAX_LOCAL_ID_DIGITS || !id.all { it in '0'..'9' }) {
                null
            } else {
                id.toIntOrNull()?.takeIf { it > 0 }
            }
    }
}
