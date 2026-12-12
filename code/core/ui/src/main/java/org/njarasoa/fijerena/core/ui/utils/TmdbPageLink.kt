package org.njarasoa.fijerena.core.ui.utils

/**
 * A film's or show's page on TMDB, for the Details tab's TMDB row: [url] to open, [shownUrl] (without
 * "https://www.") for the row and the TV QR code dialog.
 */
data class TmdbPageLink(
    val url: String,
    val shownUrl: String,
) {
    companion object {
        /** The page of the TMDB title [tmdbId] (a show when [isShow]); null when [tmdbId] is not a TMDB id. */
        fun of(
            tmdbId: String?,
            isShow: Boolean,
        ): TmdbPageLink? {
            val id = tmdbId?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
            val path = "themoviedb.org/${if (isShow) "tv" else "movie"}/$id"
            return TmdbPageLink(url = "https://www.$path", shownUrl = path)
        }
    }
}
