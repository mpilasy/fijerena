package org.njarasoa.fijerena.core.player.api

/**
 * The live stream format of an Xtream source set to Auto: MPEG-TS everywhere. Auto chose HLS on mobile
 * data from November 2026 (see the mobile data playback plan → Phase 1), as a way round the slow
 * plain request. The live request is now the FFmpeg request (FilmRequest), and on mobile data a live
 * MPEG-TS channel plays at full speed with it, where HLS does not get it. HLS stays a choice in the
 * provider's settings, and a refused HLS channel still falls back to TS.
 */
object LiveStreamFormat {
    /** Never stored: [ProviderSettings][org.njarasoa.fijerena.core.network.provider.ProviderSettings] keeps Auto as its own flag. */
    const val AUTO = "auto"
    const val HLS = "m3u8"
    const val TS = "ts"

    // An Xtream live HLS address: .../live/<user>/<password>/<stream id>.m3u8, maybe with a query.
    private val LIVE_HLS = Regex("""^(.+/live/[^/]+/[^/]+/[^/?#]+)\.m3u8([?#].*)?$""", RegexOption.IGNORE_CASE)

    /** The same stream as MPEG-TS when [url] is an Xtream live HLS address; null otherwise. */
    fun tsFallbackFor(url: String): String? = LIVE_HLS.matchEntire(url)?.let { "${it.groupValues[1]}.$TS${it.groupValues[2]}" }
}
