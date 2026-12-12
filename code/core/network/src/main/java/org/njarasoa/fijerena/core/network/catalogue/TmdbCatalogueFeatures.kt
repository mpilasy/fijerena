package org.njarasoa.fijerena.core.network.catalogue

import org.njarasoa.fijerena.core.network.tmdb.CastMember
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.network.tmdb.TmdbRecommendation
import org.njarasoa.fijerena.core.player.domain.MediaItem

/**
 * The TMDB features of a source with a catalogue on the device ([LocalCatalogue]) that are not
 * `MediaProvider` calls: the chart rows and actor pages, the Cast tab and the episode guests.
 * Callers ask `provider as? TmdbCatalogueFeatures`, not for one provider type. [CatalogueTmdb]
 * has the shared implementation.
 */
interface TmdbCatalogueFeatures {
    /**
     * The catalogue title for each TMDB title, index-aligned with [results]: the first match, its
     * provider tags off and the TMDB title as its [MediaItem.listTitle]; null where this source has
     * none. For the chart rows and the actor pages (the TMDB charts plan), which pick across
     * sources and drop repeats themselves. Same matching as More Like This, outside the excluded
     * categories.
     */
    suspend fun findTmdbTitles(
        results: List<TmdbRecommendation>,
        contentType: String,
    ): List<MediaItem?>

    /** The Cast tab's people (cast tab plan): null without a TMDB id or key, or when TMDB fails. */
    suspend fun getTmdbCredits(
        tmdbId: String?,
        contentType: String,
    ): TitleCredits?

    /**
     * The title's TMDB keywords ("martial arts", "kung fu"), from the same call as [getTmdbCredits]:
     * null without a TMDB id or key, or when TMDB fails; empty when TMDB has none.
     */
    suspend fun getTmdbKeywords(
        tmdbId: String?,
        contentType: String,
    ): List<String>? = null

    /**
     * The guest stars of episode [episode] of season [season] of the TMDB show [tmdbId], in billing
     * order (the episode cast plan). Null without a TMDB id or key; empty when TMDB names none or
     * fails.
     */
    suspend fun getTmdbEpisodeGuests(
        tmdbId: String?,
        season: Int,
        episode: Int,
    ): List<CastMember>?
}
