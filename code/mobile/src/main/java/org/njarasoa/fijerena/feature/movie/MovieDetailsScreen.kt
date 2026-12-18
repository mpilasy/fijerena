package org.njarasoa.fijerena.feature.movie

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.tmdb.TitleCredits
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.MovieDetail
import org.njarasoa.fijerena.core.player.domain.RelatedTitles
import org.njarasoa.fijerena.core.player.domain.cleanTitle
import org.njarasoa.fijerena.core.player.model.channelLabel
import org.njarasoa.fijerena.core.player.model.computeEndsAt
import org.njarasoa.fijerena.core.player.model.extractYear
import org.njarasoa.fijerena.core.player.model.formatRating
import org.njarasoa.fijerena.core.player.model.formatTime
import org.njarasoa.fijerena.core.player.model.hasMeaningfulDuration
import org.njarasoa.fijerena.core.player.model.resolutionLabel
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaBadge
import org.njarasoa.fijerena.core.ui.components.CinemaIcon
import org.njarasoa.fijerena.core.ui.components.CinemaSpinner
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.OwnSourceBadge
import org.njarasoa.fijerena.core.ui.components.PanelFill
import org.njarasoa.fijerena.core.ui.components.RetryWhenOnline
import org.njarasoa.fijerena.core.ui.components.SourceBadge
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.components.ThumbnailContentType
import org.njarasoa.fijerena.core.ui.components.panel
import org.njarasoa.fijerena.core.ui.components.rememberChartRankLine
import org.njarasoa.fijerena.core.ui.components.rememberChildProfile
import org.njarasoa.fijerena.core.ui.history.LocalShowSourceBadges
import org.njarasoa.fijerena.core.ui.history.rememberSourceName
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaAlpha
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.trailer.rememberPlayTrailer
import org.njarasoa.fijerena.core.ui.utils.displayDate
import org.njarasoa.fijerena.core.ui.utils.formatDurationText
import org.njarasoa.fijerena.core.ui.utils.titleFactRows
import org.njarasoa.fijerena.core.ui.viewmodels.MovieDetailsViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.MovieDetailsViewModelFactory
import org.njarasoa.fijerena.core.ui.viewmodels.SendItem
import org.njarasoa.fijerena.core.ui.wanted.rememberWishlist
import org.njarasoa.fijerena.feature.settings.components.SettingsPickerDialog
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.CinemaPullToRefresh
import org.njarasoa.fijerena.ui.components.CinemaTabRow
import org.njarasoa.fijerena.ui.components.ExpandablePlot
import org.njarasoa.fijerena.ui.components.HeaderGround
import org.njarasoa.fijerena.ui.components.LocalSendToTv
import org.njarasoa.fijerena.ui.components.MetaBadge
import org.njarasoa.fijerena.ui.components.MetaLine
import org.njarasoa.fijerena.ui.components.MetaText
import org.njarasoa.fijerena.ui.components.MobileCategoryLinkRow
import org.njarasoa.fijerena.ui.components.MobileChartRanks
import org.njarasoa.fijerena.ui.components.MobileCreditsTabContent
import org.njarasoa.fijerena.ui.components.MobileDetailHero
import org.njarasoa.fijerena.ui.components.MobileDetailRow
import org.njarasoa.fijerena.ui.components.MobileErrorState
import org.njarasoa.fijerena.ui.components.MobileScreenHeader
import org.njarasoa.fijerena.ui.components.MobileTmdbLinkRow
import org.njarasoa.fijerena.ui.components.OtherCopiesList
import org.njarasoa.fijerena.ui.components.RelatedTitlesRow
import org.njarasoa.fijerena.ui.components.SavedCopyNote
import org.njarasoa.fijerena.ui.components.WishlistRemovePrompt
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaIconButton
import org.njarasoa.fijerena.ui.components.buttons.DetailIconAction
import org.njarasoa.fijerena.ui.components.buttons.PlayButtonLabel
import org.njarasoa.fijerena.ui.components.ratingOutOfTen
import org.njarasoa.fijerena.ui.theme.MobileDimensions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileMovieDetailsScreen(
    movieId: String,
    movieName: String,
    categoryId: String,
    onPlayMovie: (movieId: String, movieName: String, extension: String, startFromBeginning: Boolean, categoryId: String) -> Unit,
    onCategorySelected: (categoryId: String) -> Unit,
    onBack: () -> Unit,
    onRelatedTitleSelected: (MediaItem) -> Unit = {},
    // The route's source.
    providerId: Long = 0L,
    // A cast card or a crew name of the Cast tab: opens the person page.
    onPersonSelected: (personId: String, name: String, crew: Boolean) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val sendToTv = LocalSendToTv.current
    val viewModel: MovieDetailsViewModel =
        viewModel(
            factory =
                remember(movieId, categoryId, providerId) {
                    MovieDetailsViewModelFactory(context.applicationContext, movieId, categoryId, movieName, providerId)
                },
        )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Back from the player: the resume time the player just saved.
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshResumeState()
        onPauseOrDispose {}
    }
    val relatedTitles by viewModel.relatedTitles.collectAsStateWithLifecycle()
    val tmdbTitle by viewModel.tmdbTitle.collectAsStateWithLifecycle()
    val credits by viewModel.credits.collectAsStateWithLifecycle()
    val logoUrl by viewModel.logoUrl.collectAsStateWithLifecycle()
    val backdropUrl by viewModel.backdropUrl.collectAsStateWithLifecycle()
    val alternateStreams by viewModel.alternateStreams.collectAsStateWithLifecycle()
    val sourceNames by viewModel.sourceNames.collectAsStateWithLifecycle()
    val keywords by viewModel.keywords.collectAsStateWithLifecycle()
    val sourceName = rememberSourceName(providerId)
    val isFavorite = (uiState as? MovieDetailsViewModel.UiState.Success)?.isFavorite ?: false
    val isWatched = (uiState as? MovieDetailsViewModel.UiState.Success)?.isWatched ?: false

    // Kept across a refresh, so the details stay under the pull spinner instead of a full-screen
    // loading state, as on the episode screen.
    var lastSuccess by remember { mutableStateOf<MovieDetailsViewModel.UiState.Success?>(null) }
    (uiState as? MovieDetailsViewModel.UiState.Success)?.let { lastSuccess = it }
    val isRefreshing = uiState is MovieDetailsViewModel.UiState.Loading && lastSuccess != null

    // The page opens on the backdrop under a clear top bar (TV visual refresh, Phase 5); the bar
    // turns solid with the title once the backdrop has scrolled up under it, or while there is no
    // page to show (loading, error).
    var heroCovered by remember { mutableStateOf(false) }
    val solidBar = heroCovered || lastSuccess == null

    Scaffold(
        topBar = {
            MobileScreenHeader(
                // The film's own title, as the episodes screen shows the show's (phone UI audit,
                // #2): TMDB's clean title once it resolves, the provider's name until then.
                title = if (solidBar) tmdbTitle ?: cleanTitle(lastSuccess?.movieDetail?.name?.ifEmpty { null } ?: movieName) else "",
                onBack = onBack,
                ground = if (solidBar) HeaderGround.Covered else HeaderGround.Artwork,
                // Favourite and Watched are in the icon row under Play (see MovieDetailsContent),
                // not in the top bar.
            )
        },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (lastSuccess == null) paddingValues.calculateTopPadding() else CinemaSpacing.none,
                        bottom = paddingValues.calculateBottomPadding(),
                    ),
        ) {
            val state = uiState
            val shown = lastSuccess
            when {
                state is MovieDetailsViewModel.UiState.Error -> {
                    MobileErrorState(
                        message = state.message,
                        onRetry = { viewModel.loadMovieInfo() },
                        title = stringResource(R.string.movie_error_loading),
                        onBack = onBack,
                        extra = {
                            OtherCopiesList(alternateStreams, sourceNames) {
                                if (viewModel.otherSourceOf(it) !=
                                    null
                                ) {
                                    onRelatedTitleSelected(it)
                                } else {
                                    viewModel.switchToAlternateStream(it)
                                }
                            }
                        },
                    )
                }

                shown != null -> {
                    CinemaPullToRefresh(
                        isRefreshing = isRefreshing,
                        onRefresh = { viewModel.refreshMovieInfo() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        MovieDetailsContent(
                            movieDetail = shown.movieDetail,
                            onRetry = { viewModel.refreshMovieInfo() },
                            relatedTitles = relatedTitles,
                            credits = credits,
                            onPersonSelected = onPersonSelected,
                            tmdbTitle = tmdbTitle,
                            alternateStreams = alternateStreams,
                            sourceNames = sourceNames,
                            sourceName = sourceName,
                            movieId = shown.movieDetail.id,
                            movieName = shown.streamName,
                            resumePositionMs = shown.resumePositionMs,
                            resumeDurationMs = shown.resumeDurationMs,
                            categoryName = shown.categoryName,
                            keywords = keywords,
                            logoUrl = logoUrl,
                            backdropUrl = backdropUrl,
                            onHeroCovered = { heroCovered = it },
                            isFavorite = isFavorite,
                            isWatched = isWatched,
                            onToggleFavorite = { viewModel.toggleFavorite(shown.streamName) },
                            onToggleWatched = if (viewModel.supportsWatchedMark) ({ viewModel.toggleWatched() }) else null,
                            onPlayMovie = {
                                id,
                                name,
                                extension,
                                fromStart,
                                ->
                                onPlayMovie(id, name, extension, fromStart, viewModel.currentCategoryId)
                            },
                            onSendToTv =
                                if (sendToTv?.canSend(providerId) == true) {
                                    { name, extension ->
                                        sendToTv.send(
                                            SendItem(
                                                providerId = providerId,
                                                streamId = movieId,
                                                streamName = name,
                                                categoryId = viewModel.currentCategoryId,
                                                contentType = ContentType.MOVIES,
                                                episodeExtension = extension,
                                                title = name,
                                            ),
                                        )
                                    }
                                } else {
                                    null
                                },
                            onCategorySelected = { onCategorySelected(shown.categoryId) },
                            onRelatedTitleSelected = onRelatedTitleSelected,
                            // A copy on another source opens on that source, as a related title does.
                            onAlternateStreamSelected = {
                                if (viewModel.otherSourceOf(it) != null) {
                                    onRelatedTitleSelected(it)
                                } else {
                                    viewModel.switchToAlternateStream(it)
                                }
                            },
                        )
                    }
                }

                else -> {
                    LoadingScreen()
                }
            }
        }
    }
}

@Composable
private fun MovieDetailsContent(
    movieDetail: MovieDetail,
    onRetry: () -> Unit,
    relatedTitles: RelatedTitles,
    credits: TitleCredits?,
    onPersonSelected: (personId: String, name: String, crew: Boolean) -> Unit,
    tmdbTitle: String?,
    alternateStreams: List<MediaItem>,
    sourceNames: Map<Long, String>,
    // The source's name, a Source row for a Nerd.
    sourceName: String?,
    movieId: String,
    movieName: String,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    categoryName: String?,
    keywords: List<String>,
    logoUrl: String?,
    backdropUrl: String?,
    onHeroCovered: (Boolean) -> Unit,
    isFavorite: Boolean,
    isWatched: Boolean,
    onToggleFavorite: () -> Unit,
    onToggleWatched: (() -> Unit)?,
    onPlayMovie: (movieId: String, movieName: String, extension: String, startFromBeginning: Boolean) -> Unit,
    onSendToTv: ((name: String, extension: String) -> Unit)? = null,
    onCategorySelected: () -> Unit,
    onRelatedTitleSelected: (MediaItem) -> Unit,
    onAlternateStreamSelected: (MediaItem) -> Unit,
) {
    val extension = movieDetail.extension ?: "mp4"

    Box(modifier = Modifier.fillMaxSize().panel(PanelFill.Ground)) {
        // Lazy, not Column(verticalScroll): a scrolling Column measures every child, so the
        // off-screen related rows paid their full layout cost (on TV that was 200 ms of a 215 ms
        // measure pass). Everything above the related rows stays in one item: it is one block,
        // mostly on screen, so splitting it saves no measurement.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = CinemaSpacing.md,
                    end = CinemaSpacing.md,
                    bottom =
                        CinemaSpacing.md + LocalDockInset.current,
                ),
        ) {
            item(key = "detail") {
                Column {
                    val movieTitleText = tmdbTitle ?: cleanTitle(movieDetail.name.ifEmpty { movieName })
                    val rankLine = rememberChartRankLine(movieDetail.metadata.tmdbId, ContentType.MOVIES)
                    MobileDetailHero(
                        title = movieTitleText,
                        backdropUrl = backdropUrl,
                        posterUrl = movieDetail.coverUrl,
                        logoUrl = logoUrl,
                        thumbnailContentType = ThumbnailContentType.MOVIE,
                        bleed = CinemaSpacing.md,
                        onCovered = onHeroCovered,
                    )

                    if (movieDetail.isSavedCopy) SavedCopyNote(onRetry = onRetry)

                    Spacer(modifier = Modifier.height(CinemaSpacing.md))

                    movieDetail.metadata.genre?.let { genre ->
                        CinemaText(
                            text = genre,
                            role = TextRole.Heading,
                            tone = TextTone.Secondary,
                        )
                    }
                    MobileChartRanks(rankLine)

                    // One dot-separated facts line in TV's order ("1999 • 8.2/10 • R • 2h 16m"):
                    // content rating and resolution as small outlined badges, the rest plain text.
                    // The length is the provider's, else the one the player saw last time (phone UI
                    // audit, P4): many providers send none.
                    val length =
                        movieDetail.metadata.duration?.takeIf(::hasMeaningfulDuration)
                            ?: (resumeDurationMs / 1000).takeIf { it > 0 }?.toString()
                    val endsAtContext = LocalContext.current
                    val endsAtText =
                        remember(length, resumePositionMs) {
                            computeEndsAt(endsAtContext, length, resumePositionMs)
                        }
                    val year =
                        extractYear(movieDetail.metadata.year, movieDetail.metadata.releaseDate, movieDetail.name.ifBlank { movieName })
                    val resolution =
                        movieDetail.videoInfo?.let { video -> video.width?.let { w -> video.height?.let { h -> resolutionLabel(w, h) } } }
                    val metaSegments =
                        listOfNotNull<@Composable () -> Unit>(
                            year?.let { { MetaText(it.toString()) } },
                            movieDetail.metadata.rating?.let { { MetaText(ratingOutOfTen(it)) } },
                            movieDetail.metadata.contentRating?.let { { MetaBadge(it) } },
                            length?.let { { MetaText(formatDurationText(it)) } },
                            endsAtText?.let { { MetaText(stringResource(R.string.movie_ends_at_format, it)) } },
                            resolution?.let { { MetaBadge(it) } },
                        )
                    if (metaSegments.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(CinemaSpacing.sm))
                        MetaLine(segments = metaSegments)
                    }

                    Spacer(modifier = Modifier.height(CinemaSpacing.lg))

                    val hasResume = resumePositionMs > 0L
                    if (hasResume) {
                        val resumeTimeText = formatTime(resumePositionMs)
                        CinemaButton(
                            onClick = {
                                onPlayMovie(movieId, movieDetail.name, extension, false)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            PlayButtonLabel(stringResource(R.string.movie_resume_from_format, resumeTimeText))
                        }
                    } else {
                        CinemaButton(
                            onClick = {
                                onPlayMovie(movieId, movieDetail.name, extension, false)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            PlayButtonLabel(stringResource(R.string.movie_play_action))
                        }
                    }

                    // Secondary actions: only what the app supports (no Cast or Shuffle).
                    Spacer(modifier = Modifier.height(CinemaSpacing.md))
                    val playTrailer = rememberPlayTrailer()
                    // The Wishlist icon and its ask-once prompt (wishlist UX plan, Phase 1); none for a child.
                    val wishlistTitle = tmdbTitle ?: cleanTitle(movieDetail.name.ifEmpty { movieName })
                    val wishlist =
                        rememberWishlist(
                            contentType = ContentType.MOVIES,
                            tmdbId = movieDetail.metadata.tmdbId,
                            title = wishlistTitle,
                            year = year,
                            watched = isWatched,
                        )
                    if (wishlist?.askRemove == true) WishlistRemovePrompt(wishlistTitle, wishlist.answer)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        if (hasResume) {
                            DetailIconAction(
                                icon = CinemaIcons.Replay,
                                label = stringResource(R.string.player_osd_start_over),
                                onClick = { onPlayMovie(movieId, movieDetail.name, extension, true) },
                            )
                        }
                        DetailIconAction(
                            icon = if (isFavorite) CinemaIcons.Star else CinemaIcons.StarBorder,
                            label = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add),
                            onClick = onToggleFavorite,
                            tone = if (isFavorite) TextTone.Accent else TextTone.Primary,
                        )
                        // The watched mark; on Jellyfin it goes to its server.
                        if (onToggleWatched != null) {
                            DetailIconAction(
                                icon = if (isWatched) CinemaIcons.CheckCircleFilled else CinemaIcons.CheckCircleOutline,
                                label = stringResource(if (isWatched) R.string.watched_unmark else R.string.watched_mark),
                                onClick = onToggleWatched,
                                tone = if (isWatched) TextTone.Accent else TextTone.Primary,
                            )
                        }
                        if (wishlist != null) {
                            DetailIconAction(
                                icon = if (wishlist.isOn) CinemaIcons.Bookmark else CinemaIcons.BookmarkBorder,
                                label = stringResource(if (wishlist.isOn) R.string.wanted_remove else R.string.wanted_add),
                                onClick = wishlist.toggle,
                                tone = if (wishlist.isOn) TextTone.Accent else TextTone.Primary,
                            )
                        }
                        movieDetail.metadata.trailerUrl?.let { trailer ->
                            DetailIconAction(
                                icon = CinemaIcons.Movie,
                                label = stringResource(R.string.details_watch_trailer),
                                onClick = { playTrailer(trailer, movieDetail.metadata.tmdbTrailerUrl) },
                            )
                        }
                        if (LocalSendToTv.current?.available == true && onSendToTv != null) {
                            DetailIconAction(
                                icon = CinemaIcons.Tv,
                                label = stringResource(R.string.send_to_tv_action),
                                onClick = { onSendToTv(movieDetail.name, extension) },
                            )
                        }
                    }

                    movieDetail.metadata.facts.tagline?.let {
                        Spacer(modifier = Modifier.height(CinemaSpacing.md))
                        CinemaText(text = it, tone = TextTone.Secondary)
                    }
                    movieDetail.metadata.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Spacer(modifier = Modifier.height(CinemaSpacing.md))
                        ExpandablePlot(plot = plot, modifier = Modifier.fillMaxWidth())
                    }

                    // Segmented detail sections (the ui ux transitions flow uplift plan, Phase 4
                    // 3c), as TV's tabs (the tv detail hero ui plan, Phase 4): built from what this
                    // film has, so no empty tab. TMDB's credits when it has them (cast tab plan),
                    // else the source's cast names (CT-D7).
                    val tmdbCredits = credits?.takeUnless { it.isEmpty }
                    val hasCast = tmdbCredits != null || !movieDetail.metadata.cast.isNullOrBlank()
                    val hasMoreLikeThis = relatedTitles.moreLikeThis.isNotEmpty() || relatedTitles.collection.isNotEmpty()
                    val tabs =
                        remember(hasCast, hasMoreLikeThis) {
                            buildList {
                                add(MovieDetailTab.DETAILS)
                                if (hasCast) add(MovieDetailTab.CAST)
                                // Last: it loads late, so it shifts no other tab when it appears.
                                if (hasMoreLikeThis) add(MovieDetailTab.MORE_LIKE_THIS)
                            }
                        }
                    // Kept by tab, not index: a tab appearing or going never moves the selection.
                    var pickedTab by rememberSaveable { mutableStateOf<MovieDetailTab?>(null) }
                    val selectedTab = pickedTab?.takeIf { it in tabs } ?: tabs.first()

                    Spacer(modifier = Modifier.height(CinemaSpacing.lg))
                    // One tab only (no cast or related titles) has nothing to switch: no strip.
                    if (tabs.size > 1) {
                        CinemaTabRow(
                            selectedIndex = tabs.indexOf(selectedTab),
                            labels = tabs.map { movieDetailTabLabel(it) },
                            onSelect = { pickedTab = tabs[it] },
                            // Each tab as wide as its label: equal widths cut the longer ones ("Antsipi…").
                            scrollable = true,
                        )
                        Spacer(modifier = Modifier.height(CinemaSpacing.md))
                    }
                    when (selectedTab) {
                        MovieDetailTab.DETAILS -> {
                            MovieDetailsTabContent(
                                movieDetail = movieDetail,
                                movieName = movieName,
                                alternateStreams = alternateStreams,
                                sourceNames = sourceNames,
                                sourceName = sourceName,
                                onAlternateStreamSelected = onAlternateStreamSelected,
                                categoryName = categoryName,
                                keywords = keywords,
                                onCategorySelected = onCategorySelected,
                            )
                        }

                        MovieDetailTab.CAST -> {
                            if (tmdbCredits != null) {
                                MobileCreditsTabContent(
                                    credits = tmdbCredits,
                                    section = ThumbnailContentType.MOVIE,
                                    onPersonSelected = onPersonSelected,
                                )
                            } else {
                                CastChipsTabContent(cast = movieDetail.metadata.cast.orEmpty())
                            }
                        }

                        MovieDetailTab.MORE_LIKE_THIS -> {
                            Column {
                                if (relatedTitles.collection.isNotEmpty()) {
                                    RelatedTitlesRow(
                                        title = relatedTitles.collectionName ?: stringResource(R.string.details_collection_fallback),
                                        items = relatedTitles.collection,
                                        onItemClick = onRelatedTitleSelected,
                                    )
                                }
                                if (relatedTitles.moreLikeThis.isNotEmpty()) {
                                    RelatedTitlesRow(
                                        title = stringResource(R.string.details_more_like_this),
                                        items = relatedTitles.moreLikeThis,
                                        onItemClick = onRelatedTitleSelected,
                                        modifier =
                                            if (relatedTitles.collection.isNotEmpty()) {
                                                Modifier.padding(
                                                    top = CinemaSpacing.lg,
                                                )
                                            } else {
                                                Modifier
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Section tabs, in display order. */
private enum class MovieDetailTab { DETAILS, CAST, MORE_LIKE_THIS }

@Composable
private fun movieDetailTabLabel(tab: MovieDetailTab): String =
    when (tab) {
        MovieDetailTab.DETAILS -> stringResource(R.string.details_tab_details)
        MovieDetailTab.CAST -> stringResource(R.string.details_tab_cast)
        MovieDetailTab.MORE_LIKE_THIS -> stringResource(R.string.details_more_like_this)
    }

/** Details tab: label / value rows, then the category link. */
@Composable
private fun MovieDetailsTabContent(
    movieDetail: MovieDetail,
    movieName: String,
    alternateStreams: List<MediaItem>,
    sourceNames: Map<Long, String>,
    sourceName: String?,
    onAlternateStreamSelected: (MediaItem) -> Unit,
    categoryName: String?,
    keywords: List<String>,
    onCategorySelected: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Label / value rows, every value starting at the same place (phone UI audit, #2).
        Column(verticalArrangement = Arrangement.spacedBy(CinemaSpacing.xs)) {
            movieDetail.metadata.releaseDate?.let {
                MobileDetailRow(
                    label = stringResource(R.string.details_label_released),
                    value = displayDate(it),
                )
            }
            movieDetail.metadata.director?.let { MobileDetailRow(label = stringResource(R.string.details_label_director), value = it) }
            titleFactRows(movieDetail.metadata.facts, movieDetail.name.ifBlank { movieName }, isShow = false).forEach {
                MobileDetailRow(label = it.label, value = it.value)
            }
            if (keywords.isNotEmpty()) {
                MobileDetailRow(label = stringResource(R.string.details_label_keywords), value = keywords.joinToString(", "))
            }
            // A child's page has no technical rows (UX-D5).
            val child = rememberChildProfile()
            // The catalogue's raw name: alternates are listed under it, not under movieDetail.name.
            MobileDetailRow(label = stringResource(R.string.details_label_stream_name)) {
                StreamNamePicker(
                    currentName = movieName,
                    alternates = alternateStreams,
                    sourceNames = sourceNames,
                    ownSource = sourceName,
                    onSelect = onAlternateStreamSelected,
                )
            }

            movieDetail.videoInfo?.takeUnless { child }?.let { video ->
                val videoText =
                    video.displayTitle ?: run {
                        val parts = mutableListOf<String>()
                        video.width?.let { w ->
                            video.height?.let { h ->
                                parts.add(resolutionLabel(w, h))
                            }
                        }
                        video.codecName?.let { codec -> parts.add(codec.uppercase()) }
                        video.videoRange?.let { range -> parts.add(range) }
                        video.width?.let { w ->
                            video.height?.let { h ->
                                parts.add("$w×$h")
                            }
                        }
                        parts.joinToString(" · ")
                    }
                if (videoText.isNotBlank()) {
                    MobileDetailRow(label = stringResource(R.string.tech_video_label), value = videoText)
                }
            }
            if (movieDetail.audioTracks.isNotEmpty() && !child) {
                val audioTexts =
                    movieDetail.audioTracks.mapNotNull { audio ->
                        val text =
                            audio.displayTitle ?: run {
                                val parts = mutableListOf<String>()
                                audio.language?.let { lang -> if (lang.isNotBlank()) parts.add(lang) }
                                audio.codecName?.let { codec -> parts.add(codec.uppercase()) }
                                audio.channels?.let { ch -> parts.add(channelLabel(ch)) }
                                if (audio.isDefault) parts.add(stringResource(R.string.tech_default_label))
                                parts.joinToString(" · ")
                            }
                        text.ifBlank { null }
                    }
                if (audioTexts.isNotEmpty()) {
                    MobileDetailRow(label = stringResource(R.string.tech_audio_label), value = audioTexts.joinToString("\n"))
                }
            }
            if (movieDetail.subtitleTracks.isNotEmpty() && !child) {
                val subTexts =
                    movieDetail.subtitleTracks.mapNotNull { sub ->
                        val text =
                            sub.displayTitle ?: run {
                                val parts = mutableListOf<String>()
                                sub.language?.let { lang -> if (lang.isNotBlank()) parts.add(lang) }
                                sub.codecName?.let { codec -> parts.add(codec.uppercase()) }
                                if (sub.isDefault) parts.add(stringResource(R.string.tech_default_label))
                                parts.joinToString(" · ")
                            }
                        text.ifBlank { null }
                    }
                if (subTexts.isNotEmpty()) {
                    MobileDetailRow(label = stringResource(R.string.tech_subtitle_label), value = subTexts.joinToString("\n"))
                }
            }
            movieDetail.extension?.takeUnless { child }?.let { ext ->
                MobileDetailRow(label = stringResource(R.string.tech_container_label), value = ext.uppercase())
            }
            MobileTmdbLinkRow(tmdbId = movieDetail.metadata.tmdbId, isShow = false)
            categoryName?.let { MobileCategoryLinkRow(categoryName = it, onClick = onCategorySelected) }
        }
    }
}

/** Cast tab without TMDB's credits (CT-D7): the source's comma string split into plain chips, not tappable. */
@Composable
internal fun CastChipsTabContent(cast: String) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
    ) {
        cast.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { member ->
            CinemaBadge(
                text = member,
                role = TextRole.Body,
            )
        }
    }
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CinemaSpacing.md),
        ) {
            CinemaSpinner()
            CinemaText(
                stringResource(R.string.movie_loading_details),
                role = TextRole.Body,
                tone = TextTone.Inherit,
            )
        }
    }
}

/**
 * The "Stream name: X" row. Plain text when [alternates] is empty (most titles). A dropdown when
 * another catalogue entry has the same TMDB id, to open that copy's detail screen.
 */
@Composable
private fun StreamNamePicker(
    currentName: String,
    alternates: List<MediaItem>,
    sourceNames: Map<Long, String>,
    ownSource: String?,
    onSelect: (MediaItem) -> Unit,
) {
    // As the other rows' values (MobileDetailRow): the row already says "Stream name:".

    if (alternates.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.xs)) {
            CinemaText(
                text = currentName,
                role = TextRole.Body,
                tone = TextTone.Primary,
                modifier = Modifier.weight(1f, fill = false),
            )
            OwnSourceBadge(ownSource, sourceNames)
        }
        return
    }

    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                // look-ok: a picker that opens its list, not a list row
                Modifier.clickable {
                    expanded = true
                },
        ) {
            CinemaText(
                text = currentName,
                role = TextRole.Body,
                tone = TextTone.Primary,
                modifier = Modifier.weight(1f, fill = false),
            )
            OwnSourceBadge(ownSource, sourceNames)
            // The "opens a picker" mark of every row (Settings' ›).
            CinemaIcon(
                imageVector = CinemaIcons.KeyboardArrowRight,
                contentDescription = stringResource(R.string.details_other_instances),
                tone = TextTone.Accent,
                modifier = Modifier.size(MobileDimensions.iconSmall),
            )
        }
        if (expanded) {
            // The copies of this title: this one marked, each other one opens there; with several
            // sources, each copy's own.
            CompositionLocalProvider(LocalShowSourceBadges provides true) {
                SettingsPickerDialog(
                    title = stringResource(R.string.details_other_instances),
                    options = listOf(currentName to null) + alternates.map { it.name to it },
                    selected = null,
                    onSelect = { alternate ->
                        expanded = false
                        alternate?.let(onSelect)
                    },
                    onDismiss = { expanded = false },
                    // Each copy's source as the badge at the end of its name, as on every row.
                    sourceName = { alternate ->
                        if (alternate ==
                            null
                        ) {
                            ownSource.takeIf { sourceNames.isNotEmpty() }
                        } else {
                            sourceNames[alternate.providerId]
                        }
                    },
                    labelMaxLines = 2,
                )
            }
        }
    }
}
