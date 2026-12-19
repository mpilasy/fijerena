package org.njarasoa.fijerena.core.network.jellyfin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import org.njarasoa.fijerena.core.player.domain.SkipSegment
import org.njarasoa.fijerena.core.player.domain.SkipType

@Serializable
data class JellyfinAuthResponse(
    @SerialName("User") val user: JellyfinUser,
    @SerialName("AccessToken") val accessToken: String,
    @SerialName("ServerId") val serverId: String? = null,
)

@Serializable
data class JellyfinUser(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String,
)

@Serializable
data class JellyfinItemsResponse(
    @SerialName("Items") val items: List<JellyfinItem>,
    @SerialName("TotalRecordCount") val totalRecordCount: Int,
)

@Serializable
data class JellyfinItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String,
    @SerialName("Type") val type: String,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("CommunityRating") val communityRating: Float? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("ParentId") val parentId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Studios") val studios: List<JellyfinStudio> = emptyList(),
    @SerialName("People") val people: List<JellyfinPerson> = emptyList(),
    @SerialName("MediaSources") val mediaSources: List<JellyfinMediaSource> = emptyList(),
    @SerialName("UserData") val userData: JellyfinUserData? = null,
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("Container") val container: String? = null,
    @SerialName("RemoteTrailers") val remoteTrailers: List<JellyfinTrailer> = emptyList(),
    @SerialName("ProviderIds") val providerIds: Map<String, String> = emptyMap(),
    // The facts a details page lists (TitleFacts); only when the call asks for them in Fields.
    @SerialName("OriginalTitle") val originalTitle: String? = null,
    @SerialName("ProductionLocations") val productionLocations: List<String> = emptyList(),
    @SerialName("Taglines") val taglines: List<String> = emptyList(),
    // A series': "Continuing" or "Ended".
    @SerialName("Status") val status: String? = null,
    // ISO 8601 dates; DateCreated, DateLastSaved and DateLastMediaAdded only when the call asks for
    // them in Fields (the catalogue sync does).
    @SerialName("DateCreated") val dateCreated: String? = null,
    @SerialName("DateLastSaved") val dateLastSaved: String? = null,
    @SerialName("DateLastMediaAdded") val dateLastMediaAdded: String? = null,
    @SerialName("PremiereDate") val premiereDate: String? = null,
    // Only when the call asks for Chapters in Fields (the stream resolution does).
    @SerialName("Chapters") val chapters: List<JellyfinChapter> = emptyList(),
)

/** One chapter of an item: its name (often missing or a number) and where it starts, in ticks. */
@Serializable
data class JellyfinChapter(
    @SerialName("Name") val name: String? = null,
    @SerialName("StartPositionTicks") val startPositionTicks: Long = 0,
)

/** One media segment from `GET /MediaSegments/{itemId}` (Jellyfin 10.10 and later). */
@Serializable
data class JellyfinMediaSegment(
    @SerialName("Type") val type: String? = null,
    @SerialName("StartTicks") val startTicks: Long = 0,
    @SerialName("EndTicks") val endTicks: Long = 0,
)

/** The answer of `GET /MediaSegments/{itemId}`. */
@Serializable
data class JellyfinMediaSegmentsResponse(
    @SerialName("Items") val items: List<JellyfinMediaSegment> = emptyList(),
)

private const val TICKS_PER_MS = 10_000L

/** The chapters as player marks, in start order. A missing name becomes an empty title. */
fun List<JellyfinChapter>.toChapterMarks(): List<ChapterMark> =
    map { ChapterMark(title = it.name.orEmpty(), startMs = it.startPositionTicks / TICKS_PER_MS) }
        .sortedBy { it.startMs }

/**
 * The segments that the Skip control uses, in start order. Types other than Intro, Outro, Recap and
 * Preview (Commercial, Unknown, anything new) are left out. So is a segment that does not end after
 * it starts.
 */
fun List<JellyfinMediaSegment>.toSkipSegments(): List<SkipSegment> =
    mapNotNull { segment ->
        val type =
            when (segment.type) {
                "Intro" -> SkipType.INTRO
                "Outro" -> SkipType.OUTRO
                "Recap" -> SkipType.RECAP
                "Preview" -> SkipType.PREVIEW
                else -> return@mapNotNull null
            }
        val startMs = segment.startTicks / TICKS_PER_MS
        val endMs = segment.endTicks / TICKS_PER_MS
        if (endMs > startMs) SkipSegment(type, startMs, endMs) else null
    }.sortedBy { it.startMs }

/** One page of a paged item listing, with the server's clock (the HTTP `Date` header) when it sent one. */
data class JellyfinItemsPage(
    val items: List<JellyfinItem>,
    val totalRecordCount: Int,
    val serverDateMs: Long? = null,
)

@Serializable
data class JellyfinTrailer(
    @SerialName("Url") val url: String? = null,
    @SerialName("Name") val name: String? = null,
)

@Serializable
data class JellyfinStudio(
    @SerialName("Name") val name: String,
    @SerialName("Id") val id: String? = null,
)

@Serializable
data class JellyfinPerson(
    @SerialName("Name") val name: String,
    @SerialName("Id") val id: String? = null,
    @SerialName("Role") val role: String? = null,
    @SerialName("Type") val type: String? = null,
)

@Serializable
data class JellyfinMediaSource(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Size") val size: Long? = null,
    @SerialName("Bitrate") val bitrate: Int? = null,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("MediaStreams") val mediaStreams: List<JellyfinMediaStream> = emptyList(),
)

@Serializable
data class JellyfinMediaStream(
    @SerialName("Index") val index: Int = -1,
    @SerialName("Type") val type: String,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("BitRate") val bitRate: Int? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("SampleRate") val sampleRate: Int? = null,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("VideoDoViTitle") val videoDoViTitle: String? = null,
    @SerialName("VideoRange") val videoRange: String? = null,
    @SerialName("VideoRangeType") val videoRangeType: String? = null,
)

@Serializable
data class JellyfinUserData(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0,
    @SerialName("PlayCount") val playCount: Int = 0,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    /** When it was last played (ISO 8601), what Recent sorts by. */
    @SerialName("LastPlayedDate") val lastPlayedDate: String? = null,
)

@Serializable
data class JellyfinPlaybackProgress(
    @SerialName("ItemId") val itemId: String,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("IsPaused") val isPaused: Boolean,
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlayMethod") val playMethod: String? = null,
)

@Serializable
data class JellyfinPlaybackStopped(
    @SerialName("ItemId") val itemId: String,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlayMethod") val playMethod: String? = null,
)

@Serializable
data class JellyfinPlaybackStart(
    @SerialName("ItemId") val itemId: String,
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlayMethod") val playMethod: String? = null,
)

@Serializable
data class JellyfinQuickConnectResult(
    @SerialName("Secret") val secret: String,
    @SerialName("Code") val code: String,
    @SerialName("Authenticated") val authenticated: Boolean = false,
)

@Serializable
data class JellyfinQuickConnectAuthBody(
    @SerialName("Secret") val secret: String,
)

@Serializable
data class JellyfinClientCapabilities(
    @SerialName("PlayableMediaTypes") val playableMediaTypes: List<String> = listOf("Audio", "Video"),
    @SerialName("SupportedCommands") val supportedCommands: List<String> = emptyList(),
    @SerialName("SupportsMediaControl") val supportsMediaControl: Boolean = false,
    @SerialName("SupportsContentUploading") val supportsContentUploading: Boolean = false,
    @SerialName("SupportsPersistentIdentifier") val supportsPersistentIdentifier: Boolean = true,
)

@Serializable
data class JellyfinPlaybackInfoRequest(
    @SerialName("UserId") val userId: String,
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Long = JELLYFIN_MAX_BITRATE,
    @SerialName("StartTimeTicks") val startTimeTicks: Long = 0,
    @SerialName("AudioStreamIndex") val audioStreamIndex: Int? = null,
    @SerialName("SubtitleStreamIndex") val subtitleStreamIndex: Int? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("DeviceProfile") val deviceProfile: JsonElement,
)

@Serializable
data class JellyfinPlaybackInfoResponse(
    @SerialName("MediaSources") val mediaSources: List<JellyfinPlaybackMediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String? = null,
)

/**
 * A MediaSource of /Items/{id}/PlaybackInfo: unlike [JellyfinMediaSource] (catalogue browsing), it
 * carries the transcoding decision fields.
 */
@Serializable
data class JellyfinPlaybackMediaSource(
    @SerialName("Id") val id: String,
    @SerialName("Container") val container: String? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("DirectStreamUrl") val directStreamUrl: String? = null,
)
