package org.njarasoa.fijerena.core.network.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.njarasoa.fijerena.core.network.profile.ProfileEntity
import org.njarasoa.fijerena.core.network.provider.EpgSourceEntity
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.xtream.db.FavoriteStateEntity
import org.njarasoa.fijerena.core.network.xtream.db.FollowedSportEntity
import org.njarasoa.fijerena.core.network.xtream.db.WantedTitleEntity
import org.njarasoa.fijerena.core.network.xtream.db.WatchStateEntity
import org.njarasoa.fijerena.core.player.model.NowPlayingSnapshot

/**
 * The payload of each [SyncKind], as it travels in [SyncRecord.payload]: only what another device
 * needs to recreate the item, never local ids (they differ per device), sync statistics or
 * per-device state such as the Jellyfin session of a source with a password (a Quick Connect
 * source's session syncs, see [Provider]). See the live sync plan → What syncs.
 */
object SyncPayloads {
    val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Watch(
        val itemName: String,
        val categoryId: String,
        val positionMs: Long,
        val durationMs: Long,
        val isCompleted: Boolean,
        val updatedAt: Long,
        val lastPlayedAt: Long? = null,
        val seriesId: String? = null,
        val episodeId: String? = null,
        val seriesName: String? = null,
        val episodeExtension: String? = null,
        val audioTrackIndex: Int? = null,
        val subtitleTrackIndex: Int? = null,
    ) {
        fun toEntity(
            providerId: Long,
            profileId: String,
            itemId: String,
            contentType: String,
        ) = WatchStateEntity(
            providerId = providerId,
            profileId = profileId,
            itemId = itemId,
            contentType = contentType,
            itemName = itemName,
            categoryId = categoryId,
            positionMs = positionMs,
            durationMs = durationMs,
            isCompleted = isCompleted,
            updatedAt = updatedAt,
            lastPlayedAt = lastPlayedAt,
            seriesId = seriesId,
            episodeId = episodeId,
            seriesName = seriesName,
            episodeExtension = episodeExtension,
            audioTrackIndex = audioTrackIndex,
            subtitleTrackIndex = subtitleTrackIndex,
        )

        companion object {
            fun of(e: WatchStateEntity) =
                Watch(
                    e.itemName,
                    e.categoryId,
                    e.positionMs,
                    e.durationMs,
                    e.isCompleted,
                    e.updatedAt,
                    e.lastPlayedAt,
                    e.seriesId,
                    e.episodeId,
                    e.seriesName,
                    e.episodeExtension,
                    e.audioTrackIndex,
                    e.subtitleTrackIndex,
                )
        }
    }

    @Serializable
    data class Favorite(
        val name: String,
        val parentCategoryId: String? = null,
        val createdAt: Long,
        /** Null from a version before v26 of `xtream_v2.db`, and for channels and categories. */
        val tmdbId: String? = null,
        /** The profile's tags on a stream favourite; empty from a version before v31 of `xtream_v2.db`. */
        val tags: List<String> = emptyList(),
    ) {
        companion object {
            fun of(e: FavoriteStateEntity) =
                Favorite(e.name, e.parentCategoryId, e.createdAt, e.tmdbId, FavoriteStateEntity.decodeTags(e.tags))
        }
    }

    /** A title on a profile's Wanted list; the key carries the profile, TMDB id and content type. */
    @Serializable
    data class Wanted(
        val title: String,
        val originalTitle: String? = null,
        val year: Int? = null,
        val posterPath: String? = null,
        val addedAt: Long,
        val notifiedAt: Long? = null,
        val seenAt: Long? = null,
        /** Null from a version before v27 of `xtream_v2.db`; the release data is refreshed on each device. */
        val askedAt: Long? = null,
    ) {
        fun toEntity(
            profileId: String,
            contentType: String,
            tmdbId: String,
        ) = WantedTitleEntity(profileId, contentType, tmdbId, title, originalTitle, year, posterPath, addedAt, notifiedAt, seenAt, askedAt)

        companion object {
            fun of(e: WantedTitleEntity) =
                Wanted(e.title, e.originalTitle, e.year, e.posterPath, e.addedAt, e.notifiedAt, e.seenAt, e.askedAt)
        }
    }

    /**
     * A team or league a profile follows; the key carries the profile, the item id, and the kind
     * and source (`FollowedSportEntity.syncContentType`).
     */
    @Serializable
    data class FollowedSport(
        val league: String? = null,
        val name: String,
        val shortName: String? = null,
        val altNames: List<String> = emptyList(),
        val sport: String,
        val logoUrl: String? = null,
        val createdAt: Long,
    ) {
        fun toEntity(
            profileId: String,
            kind: String,
            source: String,
            itemId: String,
        ) = FollowedSportEntity(
            profileId,
            kind,
            source,
            itemId,
            league,
            name,
            shortName,
            FollowedSportEntity.encodeAltNames(altNames),
            sport,
            logoUrl,
            createdAt,
        )

        companion object {
            fun of(e: FollowedSportEntity) =
                FollowedSport(
                    e.league,
                    e.name,
                    e.shortName,
                    FollowedSportEntity.decodeAltNames(e.altNames),
                    e.sport,
                    e.logoUrl,
                    e.createdAt,
                )
        }
    }

    /**
     * A Jellyfin audio and subtitle choice ([SyncKind.TRACK_CHOICE]); the key carries the profile,
     * the source, the item's server id and the slot. Each index is the player's track index (see
     * `ServerTrackChoices`), -1 for subtitles off; null: no choice of that type. [updatedAt]: when
     * the choice was made, by the sender's clock; which choice wins goes by the record's clock.
     */
    @Serializable
    data class TrackChoice(
        val audioTrackIndex: Int? = null,
        val subtitleTrackIndex: Int? = null,
        val updatedAt: Long = 0,
    )

    /**
     * A provider. [username] and [password] are the source's login, the same for every profile —
     * a Jellyfin source's too; sealed end to end like every payload (Phase 8). [extraPasswords]: an
     * Xtream source's extra logins' passwords by username (the usernames are in
     * [providerSettings]); null from a version without extra logins. [jellyfinSession]: the session
     * of a Jellyfin source that has no password (Quick Connect), so that the other devices can use
     * it; null for every other source and from an older version. A source with a password never
     * sends its session: each device signs in with the password.
     */
    @Serializable
    data class Provider(
        val name: String,
        val url: String,
        val username: String,
        val type: String,
        val config: String,
        val providerSettings: String,
        val password: String? = null,
        val extraPasswords: Map<String, String>? = null,
        val jellyfinSession: JellyfinSession? = null,
    ) {
        companion object {
            fun of(
                e: ProviderEntity,
                password: String?,
                extraPasswords: Map<String, String>,
                jellyfinSession: JellyfinSession? = null,
            ) = Provider(e.name, e.url, e.username, e.type, e.config, e.providerSettings, password, extraPasswords, jellyfinSession)
        }
    }

    /**
     * A Jellyfin session: the access token, the Jellyfin user id and the device id that the server
     * gave the token to. A device that uses it sends that device id with the token.
     */
    @Serializable
    data class JellyfinSession(
        val token: String,
        val userId: String,
        val deviceId: String,
    )

    /** A profile's own Jellyfin login ([SyncKind.PROVIDER_LOGIN]), from an older build only. */
    @Serializable
    data class Login(
        val username: String,
        val password: String? = null,
    )

    /**
     * [refreshIntervalHours]: the source's own auto-refresh interval. Null — a record from an older
     * version, or a source without one of its own — keeps the receiver's value.
     *
     * [providerKeys]: the media sources that read the guide, the first link first. Empty in a
     * record from an older build, which names only [providerKey]. [providerKey] is always the
     * first link, so an older build sees the guide for that source (the one guide source per URL
     * plan, OG-Q3).
     *
     * [enabled]: the sender's on/off state. A receiver uses it only for a guide source it does not
     * have yet; an existing one keeps its own state, and turning a source on or off sends nothing.
     * An older build still applies it.
     */
    @Serializable
    data class EpgSource(
        val providerKey: String,
        val url: String,
        val label: String,
        val timezoneOffsetHours: Int,
        val enabled: Boolean,
        val refreshIntervalHours: Int? = null,
        val providerKeys: List<String> = emptyList(),
    ) {
        /** The media sources the record names: [providerKeys], or [providerKey] from an older build. */
        val keys: List<String> get() = providerKeys.ifEmpty { listOf(providerKey) }

        companion object {
            fun of(
                e: EpgSourceEntity,
                providerKeys: List<String>,
            ) = EpgSource(providerKeys.first(), e.url, e.label, e.timezoneOffsetHours, e.enabled, e.refreshIntervalHours, providerKeys)
        }
    }

    @Serializable
    data class Profile(
        val name: String,
        val colorIndex: Int,
        val createdAt: Long,
    ) {
        companion object {
            fun of(e: ProfileEntity) = Profile(e.name, e.colorIndex, e.createdAt)
        }
    }

    @Serializable
    data class Setting(
        val value: JsonPrimitive,
    )

    /**
     * What a device is playing ([SyncKind.NOW_PLAYING]). [sentAt] is the sender's wall clock, for
     * staleness: a device switched off at the wall never sends [STOPPED].
     */
    @Serializable
    data class NowPlaying(
        val state: String,
        val title: String = "",
        val showTitle: String? = null,
        val episodeLabel: String? = null,
        val isLive: Boolean = false,
        val channelName: String? = null,
        val programTitle: String? = null,
        val profileName: String = "",
        val positionMs: Long? = null,
        val durationMs: Long? = null,
        /** The sender's wall clock at [positionMs]; null from a sender before it was added. */
        val positionAtMs: Long? = null,
        /** The source the stream plays from; null from a sender before it was added. */
        val sourceName: String? = null,
        val sentAt: Long,
        /** The sender's playback id — what a remote Stop names. Null from a sender before Phase 4. */
        val sessionId: String? = null,
    ) {
        companion object {
            const val PLAYING = "playing"
            const val PAUSED = "paused"
            const val STOPPED = "stopped"

            /** [snapshot] null: nothing is playing. */
            fun of(
                snapshot: NowPlayingSnapshot?,
                profileName: String,
                sentAt: Long,
            ): NowPlaying =
                if (snapshot == null) {
                    NowPlaying(state = STOPPED, profileName = profileName, sentAt = sentAt)
                } else {
                    NowPlaying(
                        state = if (snapshot.paused) PAUSED else PLAYING,
                        title = snapshot.title,
                        showTitle = snapshot.showTitle,
                        episodeLabel = snapshot.episodeLabel,
                        isLive = snapshot.isLive,
                        channelName = snapshot.channelName,
                        programTitle = snapshot.programTitle,
                        profileName = profileName,
                        positionMs = snapshot.positionMs,
                        durationMs = snapshot.durationMs,
                        positionAtMs = snapshot.positionAtMs,
                        sourceName = snapshot.sourceName,
                        sentAt = sentAt,
                        sessionId = snapshot.sessionId,
                    )
                }
        }
    }

    /**
     * A command to the device the key names ([SyncKind.REMOTE_COMMAND]). The target obeys only if
     * [sessionId] is the playback it has on right now — never by clock, so a command re-read
     * later (a resync from 0) can't match anything. [fromDeviceName] is what the target shows
     * ("Playback stopped from Pixel 8"); [issuedBy] is the sender's server device id — the
     * device, not a profile: the command is from one device to another, and the id joins the
     * devices list. Kept for diagnostics; nothing checks it (any device of the group may send).
     */
    @Serializable
    data class RemoteCommand(
        val command: String,
        val sessionId: String,
        val fromDeviceName: String = "",
        val issuedBy: String = "",
    ) {
        companion object {
            const val STOP = "stop"
        }
    }

    /**
     * A device asks for [profileId]'s PIN ([SyncKind.PIN_REQUEST], keyed by the asking device's id).
     * [requestId] is random and used once. [open] false: the asking device stopped waiting (an
     * answer, Cancel, the pad, or the time limit). [sentAt] is the asking device's clock: a device
     * ignores a request older than [PinRequests.MAX_AGE_MS] by its own clock. See the PIN on the
     * phone plan.
     */
    @Serializable
    data class PinRequest(
        val requestId: String,
        val profileId: String,
        val profileName: String = "",
        val fromDeviceName: String = "",
        val open: Boolean = true,
        val sentAt: Long,
    )

    /**
     * The answer to the [PinRequest] [requestId] ([SyncKind.PIN_ANSWER], keyed by the asking
     * device's id). The answering device checked the PIN itself: the PIN is never sent.
     */
    @Serializable
    data class PinAnswer(
        val requestId: String,
        val result: String,
        val fromDeviceName: String = "",
    ) {
        companion object {
            const val UNLOCKED = "unlocked"
            const val CANCELLED = "cancelled"
        }
    }

    /**
     * A film, an episode or a channel sent to a TV ([SyncKind.PLAY_REQUEST], keyed by the target
     * TV's id). [requestId] is random and used once. The route fields are those of the player
     * route, with the source as its [providerKey] (a local id differs per device) and
     * [profileId] the profile it plays for. [title] and [subtitle] are what the TV's banner shows.
     * [open] false: the phone stopped waiting. [sentAt] is the phone's clock. See the send to TV
     * plan.
     */
    @Serializable
    data class PlayRequest(
        val requestId: String,
        val profileId: String,
        val profileName: String = "",
        val fromDeviceName: String = "",
        val providerKey: String,
        val streamId: String,
        val streamName: String = "",
        val categoryId: String = "",
        val contentType: String = "",
        val episodeId: String? = null,
        val episodeExtension: String? = null,
        val seriesId: String? = null,
        val seriesName: String? = null,
        /** Where the phone left it; null plays from the watch row (a film or an episode), or live. */
        val positionMs: Long? = null,
        val title: String = "",
        val subtitle: String? = null,
        val open: Boolean = true,
        val sentAt: Long,
    )

    /** What the TV did with the [PlayRequest] [requestId] ([SyncKind.PLAY_ANSWER], keyed by the target TV's id). */
    @Serializable
    data class PlayAnswer(
        val requestId: String,
        val result: String,
        val fromDeviceName: String = "",
    ) {
        companion object {
            /** The request applied: the TV shows a banner. Not final; the others are. */
            const val RECEIVED = "received"
            const val PLAYING = "playing"
            const val DISMISSED = "dismissed"
            const val BUSY = "busy"
            const val NO_SOURCE = "no_source"
            const val NO_PROFILE = "no_profile"
            const val NOT_ALLOWED = "not_allowed"

            val ALL = setOf(RECEIVED, PLAYING, DISMISSED, BUSY, NO_SOURCE, NO_PROFILE, NOT_ALLOWED)
        }
    }

    inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    inline fun <reified T> decode(payload: String?): T = json.decodeFromString(requireNotNull(payload) { "Record has no payload" })
}
