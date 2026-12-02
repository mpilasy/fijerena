package org.njarasoa.fijerena.core.network.jellyfin

/**
 * The local integer id of a Jellyfin item in the shared catalogue tables (the Jellyfin merge plan,
 * JM-D4). It comes from the item's own id alone, so it is the same on every device and after a
 * wipe, with no stored state: the first 8 hex digits of the id (dashes removed, lower case), AND
 * 0x7FFFFFFF, never 0. Two items can give the same value (about 0.6 pairs in 50,000 items): an item
 * takes the first of the [SLOTS] slots from that value on that holds it already, else the first
 * free one ([resolve]).
 *
 * Never change these values: watch history and favourites keep the local ids from Phase 2 on.
 * JellyfinLocalIdsTest freezes them.
 */
object JellyfinLocalIds {
    /** How many slots an item can take, from its hash on. */
    const val SLOTS = 8

    private const val MAX_ID = 0x7FFFFFFFL

    /** The first slot of [serverItemId]: 1 to 0x7FFFFFFF. */
    fun hash(serverItemId: String): Int {
        val hex = normalize(serverItemId).take(HEX_DIGITS)
        val value =
            if (hex.length == HEX_DIGITS && hex.all { it in '0'..'9' || it in 'a'..'f' }) {
                hex.toLong(16).toInt()
            } else {
                // Not a Jellyfin id. Still the same value on every device.
                serverItemId.hashCode()
            }
        val masked = value and MAX_ID.toInt()
        return if (masked == 0) 1 else masked
    }

    /** The [SLOTS] slots of [serverItemId] in order: its [hash], then the next ones, after 0x7FFFFFFF back to 1. */
    fun slots(serverItemId: String): IntArray {
        val first = hash(serverItemId).toLong()
        return IntArray(SLOTS) { i -> ((first - 1 + i) % MAX_ID + 1).toInt() }
    }

    /** The id as the sync keeps it in `serverItemId`: no dashes, lower case. */
    fun normalize(serverItemId: String): String = serverItemId.replace("-", "").lowercase()

    /**
     * The local id of each of [serverItemIds] (normalized), from the rows now in their slots
     * ([taken]: slot to the `serverItemId` there, null for a row with none). An item already in one of
     * its slots keeps it; a new item takes its first free slot, which is then taken for the items
     * after it. An item with all its slots taken by others gets none (left out of the map).
     */
    fun resolve(
        serverItemIds: List<String>,
        taken: Map<Int, String?>,
    ): Map<String, Slot> {
        val inUse = HashMap(taken)
        val result = LinkedHashMap<String, Slot>()
        for (id in serverItemIds) {
            if (id in result) continue
            val slots = slots(id)
            val own = slots.firstOrNull { inUse.containsKey(it) && inUse[it] == id }
            if (own != null) {
                result[id] = Slot(own, existed = true)
                continue
            }
            val free = slots.firstOrNull { !inUse.containsKey(it) } ?: continue
            inUse[free] = id
            result[id] = Slot(free, existed = false)
        }
        return result
    }

    /** A local id, and whether a row of this item was there already. */
    data class Slot(
        val localId: Int,
        val existed: Boolean,
    )

    private const val HEX_DIGITS = 8
}
