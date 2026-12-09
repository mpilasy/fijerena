package org.njarasoa.fijerena.core.player.model

/**
 * The bitrate limit that the app sent to Jellyfin for each recent stream URL, for the Stats overlay.
 * Only the latest few are kept.
 */
object StreamBitrateLimits {
    private const val KEPT = 16

    private val limits =
        object : LinkedHashMap<String, Long>(KEPT, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > KEPT
        }

    @Synchronized
    fun record(
        url: String,
        bitsPerSecond: Long,
    ) {
        limits[url] = bitsPerSecond
    }

    /** The limit sent for [url], or null when the app sent none (not a Jellyfin stream, or an old one). */
    @Synchronized
    fun of(url: String): Long? = limits[url]
}

private const val LOAD_FACTOR = 0.75f
