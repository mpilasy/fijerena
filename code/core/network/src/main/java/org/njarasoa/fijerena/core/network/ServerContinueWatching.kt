package org.njarasoa.fijerena.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.player.domain.BrowseTarget
import org.njarasoa.fijerena.core.player.domain.ContinueWatchingItem
import org.njarasoa.fijerena.core.player.domain.EpisodeId
import org.njarasoa.fijerena.core.player.domain.SeriesId

/**
 * A server-backed source's (Jellyfin) Continue Watching cards as the server last gave them, kept
 * in the profile's `media_cache` preferences ([MediaRepository.continueWatchingItems]). Home shows
 * them at once, then the server's new answer when it comes. They go with the source (its
 * `media_cache` files) and with the Default profile ([isKey]).
 *
 * Key: [KEY]. Value: a JSON list of the card fields that draw the card and open its title, the
 * newest [KEPT] cards. The thumbnails have no token: the provider sends them without one.
 */
internal object ServerContinueWatching {
    const val KEY = "server_continue_watching"

    /** The most cards kept: more than a shelf holds, as the content filters can hide some. */
    const val KEPT = 30

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Card(
        val id: String,
        val name: String,
        val subtitle: String? = null,
        val contentType: String,
        val categoryId: String = "",
        val thumbnailUrl: String? = null,
        val progress: Float = 0f,
        val remainingMs: Long = 0L,
        val lastPlayedAt: Long = 0L,
        /** The film to open; null for a show card. */
        val movieId: String? = null,
        /** The show to open, and the episode to open it on. */
        val seriesId: String? = null,
        val resumeEpisodeId: String? = null,
    )

    /** True for [KEY]: deleting the Default profile removes it with its other keys. */
    fun isKey(key: String): Boolean = key == KEY

    /** [cards] as the stored value. A card that opens neither a film nor a show is left out. */
    fun encode(cards: List<ContinueWatchingItem>): String =
        json.encodeToString(
            cards.mapNotNull { card ->
                val target = card.target
                val movieId = (target as? BrowseTarget.Movie)?.movieId
                val series = target as? BrowseTarget.Series
                if (movieId == null && series == null) {
                    null
                } else {
                    Card(
                        id = card.id,
                        name = card.name,
                        subtitle = card.subtitle,
                        contentType = card.contentType,
                        categoryId = card.categoryId,
                        thumbnailUrl = card.thumbnailUrl,
                        progress = card.progress,
                        remainingMs = card.remainingMs,
                        lastPlayedAt = card.lastPlayedAt,
                        movieId = movieId,
                        seriesId = series?.seriesId?.raw,
                        resumeEpisodeId = series?.resumeEpisodeId?.raw,
                    )
                }
            },
        )

    /** The stored [value] as [providerId]'s cards; empty for none or for a value it cannot read. */
    fun decode(
        value: String?,
        providerId: Long,
    ): List<ContinueWatchingItem> {
        if (value.isNullOrBlank()) return emptyList()
        val cards = runCatching { json.decodeFromString<List<Card>>(value) }.getOrNull() ?: return emptyList()
        return cards.mapNotNull { card ->
            val target =
                when {
                    card.movieId != null -> BrowseTarget.Movie(card.movieId)
                    card.seriesId != null -> BrowseTarget.Series(SeriesId(card.seriesId), card.resumeEpisodeId?.let(::EpisodeId))
                    else -> null
                }
            target?.let {
                ContinueWatchingItem(
                    id = card.id,
                    name = card.name,
                    subtitle = card.subtitle,
                    contentType = card.contentType,
                    categoryId = card.categoryId,
                    thumbnailUrl = card.thumbnailUrl,
                    progress = card.progress,
                    remainingMs = card.remainingMs,
                    target = it,
                    providerId = providerId,
                    lastPlayedAt = card.lastPlayedAt,
                )
            }
        }
    }
}
