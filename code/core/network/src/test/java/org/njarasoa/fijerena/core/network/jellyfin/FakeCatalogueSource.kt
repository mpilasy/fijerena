package org.njarasoa.fijerena.core.network.jellyfin

import java.time.Instant

/**
 * A Jellyfin server in memory for the catalogue sync tests: libraries, the items in each library,
 * and the calls the sync made. Pages, `MinDateLastSaved` and `Ids` work as the server's do.
 */
internal class FakeCatalogueSource : JellyfinCatalogueSource {
    data class Call(
        val parentId: String?,
        val type: String,
        val startIndex: Int,
        val limit: Int,
        val fields: String?,
        val minDateLastSaved: String?,
        val ids: String?,
    )

    var libraries: List<JellyfinItem> = emptyList()

    /** The items under each library id. */
    val items: MutableMap<String, MutableList<JellyfinItem>> = mutableMapOf()
    val calls: MutableList<Call> = mutableListOf()
    var serverDateMs: Long? = SERVER_DATE_MS

    /** Thrown by every page call of this type. */
    var failOn: String? = null

    override suspend fun libraries(): List<JellyfinItem> = libraries

    override suspend fun itemsPage(
        parentId: String?,
        type: String,
        startIndex: Int,
        limit: Int,
        fields: String?,
        minDateLastSaved: String?,
        ids: String?,
    ): JellyfinItemsPage {
        calls += Call(parentId, type, startIndex, limit, fields, minDateLastSaved, ids)
        if (failOn == type) throw java.io.IOException("Connection reset")
        val since = minDateLastSaved?.let(Instant::parse)
        val wanted = ids?.split(',')?.toSet()
        val all =
            (if (parentId != null) items[parentId].orEmpty() else items.values.flatten().distinctBy { it.id })
                .filter { it.type == type }
                .filter { item -> since == null || item.dateLastSaved?.let(Instant::parse)?.isBefore(since) == false }
                .filter { wanted == null || it.id in wanted }
                .sortedBy { it.name }
        val page = all.drop(startIndex).take(limit)
        return JellyfinItemsPage(
            if (fields == null) page.map { JellyfinItem(id = it.id, name = it.name, type = it.type) } else page,
            all.size,
            serverDateMs,
        )
    }

    fun add(
        libraryId: String,
        vararg added: JellyfinItem,
    ) {
        items.getOrPut(libraryId) { mutableListOf() } += added
    }

    fun remove(id: String) = items.values.forEach { list -> list.removeAll { it.id == id } }

    companion object {
        val SERVER_DATE_MS = Instant.parse("2026-11-20T10:00:00Z").toEpochMilli()

        fun library(
            id: String,
            name: String,
            collectionType: String?,
        ) = JellyfinItem(id = id, name = name, type = "CollectionFolder", collectionType = collectionType)

        /** A Jellyfin-shaped id (32 hex digits) whose first 8 digits are [head]. */
        fun id(
            head: Long,
            tail: Long = head,
        ): String = String.format("%08x%024x", head, tail)
    }
}
