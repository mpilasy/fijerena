package org.njarasoa.fijerena.core.ui.home

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.XtreamMediaProvider
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.suspendRunCatching
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.history.MergedLists

/** A source the profile browses on its own, through its "Browse <name>" entry (O1). */
data class BrowseSource(
    val providerId: Long,
    val name: String,
)

/**
 * What the profile in use browses (the multi-source search history plan →
 * Phase 6): Movies and TV Shows over its sources with a local catalogue (Xtream, Jellyfin), Live
 * TV over the ones with live TV (Xtream), merged — the union of their sections — and a Browse
 * entry for each of its other sources (M3U, SMB, local), which stay out of the merged lists (O1).
 */
data class ProfileSections(
    /** The merged sections' content types; empty when the profile has no source with a local catalogue. */
    val merged: Set<String>,
    /** The profile's other sources, in its order. */
    val browse: List<BrowseSource>,
    /** The profile's sources with a local catalogue, in its order: what the merged sections list. */
    val catalogueIds: List<Long> = emptyList(),
) {
    /** The profile has no source at all (all deleted, or none turned on): Home offers Add source. */
    val hasNoSources: Boolean get() = catalogueIds.isEmpty() && browse.isEmpty()

    /** What a Browse entry opens. */
    sealed interface Opening {
        /**
         * The source has no login yet: its sign-in, which an Admin gives in Edit Source for the
         * whole household; anyone else is asked to get an admin.
         */
        data object SignIn : Opening

        /** The source's sections, in rail / bar order (Live TV, Movies, TV Shows). */
        data class Sections(
            val contentTypes: List<String>,
        ) : Opening
    }

    companion object {
        private const val TAG = "ProfileSections"

        /** The sections of a source with a local catalogue: Live TV too when it has live TV. */
        private val CATALOGUE_SECTIONS = setOf(ContentType.MOVIES, ContentType.TV_SHOWS)

        /** Section order, as the rail and the bottom bar show them. */
        private val SECTION_ORDER = listOf(ContentType.LIVE_TV, ContentType.MOVIES, ContentType.TV_SHOWS)

        /**
         * [sources] are the profile's, in its order; [noChannels] the live ones whose last sync
         * found no live categories (Live TV is left out when every one of them has none, or when
         * there is no live one).
         */
        internal fun of(
            sources: List<ProviderEntity>,
            noChannels: Set<Long>,
        ): ProfileSections {
            val catalogue = sources.filter { MediaProviderFactory.hasLocalCatalogue(it) }
            val live = catalogue.filter { MediaProviderFactory.hasLiveTv(it) }
            val merged =
                when {
                    catalogue.isEmpty() -> emptySet()
                    live.all { it.id in noChannels } -> CATALOGUE_SECTIONS
                    else -> CATALOGUE_SECTIONS + ContentType.LIVE_TV
                }
            val browse = sources.filter { !MediaProviderFactory.hasLocalCatalogue(it) }.map { BrowseSource(it.id, it.name) }
            return ProfileSections(merged, browse, catalogue.map { it.id })
        }

        /** [of] for the profile in use: its sources, and a count of each synced live one's live categories. */
        suspend fun load(context: Context): ProfileSections =
            withContext(Dispatchers.IO) {
                val providerRepo = ProviderRepository(context.applicationContext)
                val container = AppContainer.getInstance(context.applicationContext)
                val sources = providerRepo.profileSourcesList()
                val noChannels =
                    sources
                        .filter { MergedLists.merges(it, live = true) && it.lastSyncedAtMs > 0 }
                        .filter { entity ->
                            // Only stored data: a count of the source's live categories, no network call.
                            suspendRunCatching {
                                (container.getStoredDataRepository(entity.id).getProvider() as? XtreamMediaProvider)
                                    ?.getCategoryTotalCount(ContentType.LIVE_TV) == 0
                            }.onFailure { Log.w(TAG, "Source ${entity.id}'s channels unknown", it) }
                                .getOrDefault(false)
                        }.mapTo(HashSet()) { it.id }
                of(sources, noChannels)
            }

        /** [contentTypes] in section order. */
        internal fun inSectionOrder(contentTypes: Set<String>): List<String> = SECTION_ORDER.filter { it in contentTypes }

        /**
         * What [providerId]'s Browse entry opens: its sign-in while the source has no login (no
         * repository is built for it then: it could only fail to authenticate), else its
         * sections. Builds (and connects) its repository, as opening its list would.
         */
        suspend fun opening(
            context: Context,
            providerId: Long,
        ): Opening =
            withContext(Dispatchers.IO) {
                val providerRepo = ProviderRepository(context.applicationContext)
                val entity = providerRepo.getProviderById(providerId)
                if (entity != null && !providerRepo.hasLogin(entity)) {
                    Opening.SignIn
                } else {
                    val types =
                        AppContainer
                            .getInstance(context.applicationContext)
                            .getMediaRepository(providerId)
                            .getProvider()
                            ?.capabilities
                            ?.supportedContentTypes
                            .orEmpty()
                    Opening.Sections(inSectionOrder(types))
                }
            }
    }
}
