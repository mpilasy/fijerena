# Fijerena — System Design

Fijerena is a native Android media player for several content providers (Xtream IPTV, Jellyfin, SMB, local files, remote M3U). Two app targets share a common core: **mobile** (phones, tablets) and **tv** (NVIDIA Shield, Chromecast with Google TV, Sony Bravia). The TV app's `applicationId` is `org.njarasoa.fijerena`, and the phone app's is `org.njarasoa.fijerena.mobile`.

What the user sees: [FEATURES.md](../user/FEATURES.md). Routes, back stack and the TV focus contract: [NAVIGATION_GUIDE.md](NAVIGATION_GUIDE.md). Databases: [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md). Guide pipeline: [EPG_GUIDE.md](EPG_GUIDE.md).

Source paths below are relative to each module's `src/main/java/org/njarasoa/fijerena/` (core modules: `.../core/<module>/`).

---

## Module Architecture

```
fijerena/
  code/                the Gradle root (settings.gradle.kts, gradle/, gradlew)
    mobile/            app: phone/tablet
    tv/                app: Android TV
    core/
      player/          Media3 player and playback service, domain models, Xtream API client,
                       device detection, diagnostics (crash log, safe mode)
      network/         provider implementations, repositories, Room databases, EPG pipeline,
                       catalogue sync, profiles, live-sync engine, settings export
      ui/              shared ViewModels, theme tokens, shared components, AppContainer,
                       live-sync manager, TV Guide layout engine
      navigation/      Screen routes, navigateOnce, ContentType
    server/            live-sync server (Cloudflare Worker / Docker)
```

### Dependency Graph

```
tv, mobile ──→ core:ui, core:network, core:player, core:navigation
core:ui ─────→ core:network, core:player, core:navigation
core:network ─→ core:player   (api)
core:player, core:navigation  → no project dependencies
```

`core:player` cannot depend on `core:network`, because that would be circular. Callers pass in what the player needs from settings or the network layer.

### Key Classes

| Class | Module | Role |
|-------|--------|------|
| `AppContainer` (`di/`) | core:ui | Manual DI: one `ProviderRepository` and one `MediaRepository` per source, resolved behind a `Mutex`. `clearAllCaches()`. `externalSwitches` when live sync moves the device off its profile, `sourceDeletions` when it deletes a source the profile has |
| `FijerenaApplication` | core:ui | Start-up: crash-loop check, EPG initialisation, migrations, sync |
| `MediaRepository` | core:network | Per-source, per-profile facade: catalogue, favourites, watch state, Recent, guide pages |
| `ProviderRepository` (`provider/`) | core:network | Sources, per-source settings, credentials, database shrink |
| `ProfileRepository` (`profile/`) | core:network | Profiles and the active profile |
| `MediaProviderFactory` | core:network | Builds and caches one `MediaProvider` per source id |
| `ProviderSyncManager`, `XtreamSyncWorker` (`xtream/`) | core:network | Xtream catalogue sync into `xtream_v2.db` |
| `EpgFileManager`, `EpgIndexer`, `XmltvSearchService`, `XmltvEpgService` (`xmltv/`) | core:network | Guide download, index, search, TV Guide pages |
| `ChannelIndex`, `ChannelIndexDatabase` (`channelindex/`), `DbChannelSource` (`sports/`) | core:network | The lookup keys of every live channel in `channel_index.db`, built after a catalogue sync. The game matcher and Search the guide find their channels by key instead of an in-memory index of every channel (the channel index plan) |
| `SyncEngine` (`sync/`) and `SyncManager` (core:ui `sync/`) | core:network, core:ui | Live sync: records, crypto, transport. App wiring, now-playing, Remote Stop |
| `SettingsExportManager` | core:network | Settings export / import |
| `AppSettings` | core:network | `app_settings` preferences (device, per-profile and synced keys) |
| `StreamingPlaybackService` | core:player | The one ExoPlayer engine, as a `MediaSessionService` |
| `GuideLayout` (`guide/`) | core:ui | TV Guide time-to-pixel engine shared by `TvGuideGrid` and `MobileGuideGrid` |

ViewModels start their repositories asynchronously. There is no `runBlocking` during composition.

Live sync records: besides the data tables, live sync carries shared settings per device:

- `device_name:<deviceId>`.
- `device_build:<deviceId>`, sent at sync start, only when it changed. The build type comes from the manifest's `fijerena.buildType`.
- `device_report:<deviceId>`: a `DeviceReport`, masked by `Redact.report`, at most 12,000 characters, with the oldest entries dropped first. A receiver drops a value over 16,000. It is sent on return to the foreground when it changed or is 24 h old.
- `device_activity:<deviceId>`: a `DeviceActivity`, the time when a person last used that device, later times only. The server's `lastSeen` is when the device last synced.

Volatile, end-to-end encrypted requests have a one-use id: `pin_request` / `pin_answer` (`PinRequests`, `PinOnPhone`) and `play_request` / `play_answer` (`PlayRequests`). Request age uses `ServerClock`, not the device clock. Send to TV shows only for TVs that list the feature in `DeviceBuild.features`.

A Jellyfin audio and subtitle choice travels as `track_choice`, per profile, source and item, plus a fallback for a show. It is keyed by the item's Jellyfin server id, which each device maps to its own local id (`JellyfinItemIds.localIdFor`). It is written to the profile's `media_cache` preferences, never to `watch_state` or the server. It is queued only when the tracks change (`ServerTrackChoices`).

A build that keeps a record kind that the last full pull did not know (`SyncKind.KEPT`) does one full pull at its first sync, because older builds skip unknown kinds. The sender refreshes Now playing every 10 s and sends it again every 60 s. A pull downloads the next page while it applies the current one. It applies pages in order and saves its place after each page. A pass over 10 s goes into the diagnostics log. While the socket is down in the foreground, a pass runs every minute, and does not wait for the 5-minute reconnect delay.

---

## Multi-Provider Architecture

Which provider supports what: [FEATURES.md → Sources](../user/FEATURES.md#sources). Each provider declares it in `ProviderCapabilities` (content types, EPG, search, auth, progress sync, server-side user data, autoplay next episode).

### Domain Model (`core:player` `domain/`)

Every provider's data is mapped to these types before it reaches a screen.

```
MediaProvider (interface)   connect/disconnect, categories, items, series/movie detail,
                            resolvePlayableStream, search, EPG, related titles, TMDB art
MediaCategory               id, name, parentId, iconUrl, isVirtual
MediaItem                   id, name, mediaType, categoryId, thumbnailUrl, metadata, providerData, target
MediaMetadata               plot, cast, director, genre, rating, year, duration, tmdbId, trailer, …
SeriesDetail / MovieDetail  seasons with episodes / extended movie metadata
PlayableStream              uri, headers, isLive, title, mimeType
BrowseTarget                what a row opens: Series, Episode, Movie, Channel, CategoryRef
ProviderCapabilities        feature flags per provider
SkipSegment                 type (Intro, Outro, Recap, Preview), startMs, endMs; PlayableStream carries them and the chapters
ChapterSkipMatcher          chapter names to SkipSegment values (strict: English and French names, length and position guards)
ProviderType (enum)         XTREAM, JELLYFIN, SMB, LOCAL, REMOTE_M3U
MediaType (enum)            LIVE_CHANNEL, MOVIE, SERIES, EPISODE, VIDEO_FILE
TitleLanguage.kt            parseDisplayTitle, episodeOwnTitle, playerEpisodeName
```

IDs are `String` throughout (SMB paths, file URIs, Xtream numbers as text).

Jellyfin ids (the Jellyfin merge plan, Phase 2): a Jellyfin film, show or episode in the local
catalogue has a local integer id (`JellyfinLocalIds`). The id is the first 8 hex digits of its Jellyfin id, AND
0x7FFFFFFF, or the next free of 8 slots on a clash. The row keeps the Jellyfin id in `serverItemId`.
`MediaItem`, `SeriesDetail`, `EpisodeItem`, watch state and favourites use the local id as text, as
for an Xtream title. `JellyfinMediaProvider` translates at its edge (`JellyfinItemIds`):

- In: a Jellyfin id (32 hex digits, with or without dashes) goes to the server as it is. A decimal
  id becomes the `serverItemId` of its row, read by primary key in the table of its kind (streams for
  films, series for shows, episodes for episodes). A call that does not know the kind (playback
  reports, favourite writes, positions) first uses the ids the provider gave out or resolved last,
  then the films, shows and episodes tables. A decimal id with no row fails with no server call.
- Out: every item, detail and episode that the provider builds from server data gets the local id of
  its row. In Recent and Favourites, it also gets the row's library as its category. An item that the catalogue
  does not have yet keeps its Jellyfin id, and it still plays.

### Provider Implementations (`core:network`)

| File | Role |
|------|------|
| `XtreamMediaProvider.kt`, `XtreamMapper.kt`, `XtreamRepository.kt`, `xtream/` | Xtream: API via `XtreamApiService` (core:player `api/`, Ktor), mapping, cached catalogue and sync |
| `catalogue/LocalCatalogue.kt`, `CatalogueTmdb.kt`, `TmdbCatalogueFeatures.kt` | A source's catalogue on the device, shared by the sources that keep one (Xtream, and Jellyfin once its first catalogue sync is done): `LocalCatalogue` reads the catalogue tables of `xtream_v2.db` into models (categories, titles, search, other copies, counts, profile filter). `CatalogueTmdb` does the TMDB features that need only that catalogue and TMDB (More Like This, charts and actor pages, Cast tab, episode guests, logo, backdrop, trailer). `MediaRepository` asks `provider as? TmdbCatalogueFeatures`, not for a provider type. `MediaProviderFactory.hasLocalCatalogue` tells which source types keep one. |
| `jellyfin/JellyfinMediaProvider.kt`, `JellyfinApiService.kt`, `JellyfinModels.kt` | Jellyfin REST (Ktor + OkHttp engine). Lists, search, other copies and the TMDB features read the `LocalCatalogue` once the catalogue sync (`JellyfinCatalogueSync`) has stored titles, and the server before that. Details, playback, favourites and watch state go to the server, with ids translated by `JellyfinItemIds`. At stream start the item's `Chapters` and `GET /MediaSegments/{id}` come with the playback call; the segments get only `SEGMENTS_GRACE_MS` (300 ms) after the other calls finish, so a slow or old server never delays playback |
| `smb/SmbMediaProvider.kt`, `SmbClient.kt`, `SmbDataSource.kt`, `SmbSourceConfig.kt` | SMB2/3 shares (`smbj`) with optional subdirectory scoping (`share/subdir`), connect-only validation (plus `folderExists` check for subdirectories), lazy root/per-category scanning (depth-capped, loop-safe), random-access Media3 `SmbDataSource` with read-ahead buffering, sidecar subtitle pairing, and filename search. Filenames only: no title identification, no TMDB lookup, and no show or episode grouping |
| `local/LocalMediaProvider.kt`, `LocalFileScanner.kt`, `LocalSourceConfig.kt`, `M3uParser.kt` | Local files and M3U playlists (phone only; not supported on Android TV; excluded from Live Sync, export/import, and Send to TV via `MediaProviderFactory.isDeviceOnly`). Fails cleanly (`LocalSourceUnavailableException`) when no configured folder or M3U can be read (SAF grants revoked). When only some can be read, it connects with those, `unavailableCount` counts the others, the list screen shows a notice, and `missingItems` marks nothing gone. Video folders use filenames only: no title identification, no TMDB lookup, and no show or episode grouping |
| `chapters/ChapterService.kt`, `ChapterFileReader.kt`, `MatroskaChapterReader.kt`, `Mp4ChapterReader.kt`, `ChapterCache.kt`, `ChapterByteSources.kt`, `RandomAccessBytes.kt` | Chapters of SMB and Local files, read in the background when playback starts: the EBML Chapters element of an MKV file, the Nero `chpl` box or the QuickTime chapter track of an MP4 file, reading only the start of the file and the places its index points to, with a timeout. The result is cached in `cacheDir/chapters_<providerId>.json`, keyed by path, size and modified time. Playback never waits for it |
| `IgnoredMediaEntries.kt`, `StableMediaIds.kt` | Shared SMB and Local scan helpers: skips folders whose name starts with a character other than a letter, a digit or `_` (this covers `.thumbnails`, `#recycle`, `@eaDir`, `$RECYCLE.BIN`), the named folders `System Volume Information`, `lost+found` and `__MACOSX`, and hidden dotfiles (`.*`); generates deterministic 64-bit SHA-256 category/item IDs (replacing legacy 32-bit `hashCode()` and `local_dir_root`) |
| `remote/RemoteM3uMediaProvider.kt`, `BaseM3uMediaProvider.kt` | Remote M3U (fetched, parsed, cached) |
| `tmdb/` | TMDB synopses, logos, backdrops, title matching |

Xtream catch-up: a channel's archive comes from `tv_archive` (1–7 days). Rows get their badge from `MediaRepository.getCatchupDaysForRows` through `CatchupBadge` (`core:ui`). The app sends the start time in the panel's own clock, which it measures at each login. Some panels stamp their own guide in local time as UTC. `PanelGuideTimes` finds this by a comparison with the panel's `xmltv.php` in the index, and then reads the guide in the panel's zone. When the path form fails, the app tries the query form `…/streaming/timeshift.php?username=…&stream=…&start=…&duration=…` one time, then shows the "not available to replay" message. "Go back 30 minutes" starts on a whole minute (`CatchupAvailability.lastMinutes`).

Catalogue sync failures: a failed Xtream download deletes nothing. A failure counts as a network failure when one of its causes is a network error. A list read cut short by a timeout shows as a JSON error. A 408, 429 or 5xx answer also counts as a network failure (Cloudflare's 521: the panel behind it is down). After a server answer, the next try waits for its `Retry-After`, else 2 minutes, at most 5. A refused login does not retry.

Cut-off lists (`ProviderSyncRunner`): when the full list of channels, films or shows stops after some items (dropped connection, read timeout, JSON cut in the middle), the sync keeps the items read and reads the list again per category (`&category_id=`), one request at a time. When every category is complete, it deletes missing items only in the categories read. An item with no category stays. When a category fails, nothing is deleted and the sync fails. A panel that ignores `category_id` sends the full list for the first category. A complete list with items of other categories, and at least as many items as the cut-off list, counts as the full list. Thus the full list is not downloaded once per category. A refused login, an HTTP error or a cut before the first item is not a cut-off list.

TMDB calls and charts: every TMDB call goes through `TmdbRateLimiter`, with at most 20 calls a second and 4 at once. On HTTP 429, it waits for `Retry-After` (2 s when missing, 10 s at most) and tries once more. Charts read 20 titles a page, in English. They stop when 20 titles match the profile's Xtream sources, at the last page, or after page 25. Each page stays a day in the app's cache. Popular needs 500 votes (films) or 200 (shows). Top Rated needs 5,000 (films) or 2,000 (shows). Kids' Popular needs 200 votes (films) or 50 (shows). Related titles are looked up in English, because they are matched against the source's catalogue.

### Storage

| Store | Contents | Classes |
|-------|----------|---------|
| `providers.db` (`SettingsDatabase`, Room) | Sources (config, sync stats and last-sync delta), guide sources (with change-detection validators) and their links to sources, pipeline stats, profiles, live-sync bookkeeping | `ProviderEntity`, `EpgSourceEntity`, `EpgSourceProviderEntity`, `EpgSourceAliasEntity`, `EpgPipelineStatsEntity`, `ProfileEntity`, settings-sync entities |
| `xtream_v2.db` (`XtreamDatabase`, Room) | Xtream catalogue (categories, streams, series, episodes, per-stream EPG payloads, FTS4, new episodes), the provider-agnostic `watch_state` and `favorite_state` tables, the Wishlist (`wanted_title`), followed teams and leagues (`followed_sport`), game reminders (`game_reminder`) and live-sync bookkeeping | `Xtream*Entity`, `WatchStateEntity`, `FavoriteStateEntity`, and the entities of those tables |
| `epg_index.db` (`EpgIndexDatabase`, Room) | Guide programme index with FTS4 | `epgindex/` |
| EncryptedSharedPreferences | Passwords and sessions per source (one login per source, Jellyfin included) | `provider_creds_<id>`, `xtream_secure_credentials_<id>`, `tmdb_secure_key` (the TMDB key) |
| `xtream_cache_<id>` SharedPreferences | Per-source Xtream response cache | JSON blobs |
| `media_cache_<id>` SharedPreferences | Recent categories (up to 20 per content type), last-browsed position | JSON blobs + scalars |
| `app_settings` SharedPreferences | Device, per-profile and synced settings | `AppSettings` |

The database versions, every table and the migrations are in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md). Watch position, completion and favourites are durable Room rows that are never truncated. See [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §3. The SharedPreferences stores are in §4–§6.

Episode lists and TMDB people: an Xtream show's episode list stays on the device until one of these happens: the series' `last_modified` in the catalogue changes, the user refreshes the show, or 30 days pass. Panels change `last_modified` when they add episodes. A refetch keeps the stored TMDB synopses, and the app asks TMDB only for seasons with no synopsis. TMDB people and their credits (`TmdbPeople`) are cached in `cacheDir/tmdb_people/` for one week. Refresh Charts clears them. A show's Cast tab puts an actor in Show Cast when TMDB's season credits list the actor in a season's main cast. The season credits are read with the show's details, up to 20 seasons for each request. Without season credits, the tab uses the series regulars (`credits`), or a share of at least a quarter of the top actor's episodes (and 3 or more).

Free space before a write (`StorageSpace.shortfall`, `SpaceNeed`, with a 50 MB margin): the guide needs are in [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md). A catalogue sync needs 25 % of the catalogue database (at least 100 MB). A Remote M3U download needs 2 × its size. A guide download needs its size, else the size of the last download, else 50 MB. A full disk (ENOSPC or `SQLITE_FULL`, `isDiskFull`) never retries: there are no in-run retries and no `Result.retry()` in the guide workers. A failed catalogue compact never fails the sync.

---

## Player System

### Components (`core:player`)

```
service/
  StreamingPlaybackService     MediaSessionService: ExoPlayer lifecycle, wake locks, analytics, position saves
  PlaybackServiceConnection    binds the UI to the service
  PlaybackCapability           unplayable video track, final codec errors, codec names for error messages
  PlaybackServiceLocale        hook that gives the service the in-app language
config/
  AdaptiveLoadControl          network- and content-aware buffers, swapped at runtime
  NetworkBufferProfile         buffer, retry, timeout and byte-cap constants
  PlayerConfigFactory          track selector (device codec preference), ContentType
network/
  NetworkMonitor               ConnectivityManager callback → StateFlow<NetworkType>
  StreamHealthMonitor          live stream health (healthy / unstable / degraded)
  StallWatchdog                buffering with no data for 60 s → "Connection lost" (VOD and live)
  ThroughputMeter              bits per second actually received over the last 10 s
  SlowConnectionDetector       when to show the "connection too slow" banner
source/
  StreamingMediaSourceFactory  HLS / DASH / progressive detection, timeouts, auth headers, sidecar subtitles
  CustomSchemeDataSources      scheme hook + SchemeDispatchDataSource for custom protocols (smb://)
  AdaptiveLoadErrorPolicy      retries: Wi-Fi 5, cellular 8, exponential backoff 0.5–5 s
device/DeviceCapabilities.kt   DeviceDetector: device type, hardware HEVC/AV1/4K decoders, preferred codecs
model/                         PlaybackState, PlayerMetadata, SidecarSubtitle, track info, EpgModels, PositionSave, NowPlayingSnapshot
api/XtreamApiService           Xtream API client (Ktor)
diagnostics/                   CrashLog, ProcessExits, LaunchCounter, SafeMode, Redact
```

### Buffer Strategy

`AdaptiveLoadControl` swaps buffer parameters without restarting the player: `NetworkMonitor`'s `NetworkType` (Wi-Fi / cellular) and the content type (live / VOD) pick the profile. Values from `NetworkBufferProfile`:

| Profile | Min | Max | To start | After rebuffer |
|---------|-----|-----|----------|----------------|
| Wi-Fi Live TV | 15 s | 30 s | 0.5 s | 0.5 s |
| Wi-Fi VOD | 30 s | 40 s | 1 s | 1.5 s |
| Cellular Live TV | 50 s | 50 s | 1 s | 2.5 s |
| Cellular VOD | 40 s | 100 s | 1 s | 2.5 s |

There is no back buffer, so a seek back downloads again. Byte caps bound memory: live 32 MB, and VOD a quarter of the large-heap memory class, between 64 and 160 MB (`vodTargetBufferBytes`). On a device with 2.5 GiB of RAM or less the caps are 64 MB for VOD and 24 MB for live, whatever the large-heap class says. Cellular buffers are used as they are. The old multiplier keys (`cellular_live_multiplier`, `cellular_vod_multiplier`) are only carried through settings export / import, and never applied.

A film or episode request is FFmpeg's, byte for byte (`FilmRequest`, `FfmpegTailSocketFactory`, the film client in `NetworkModule`). See DEVELOPING.md → Player, and the buffering plan for how these values compare with Product X's.

Low memory: after `FijerenaApplication.onTrimMemory` (RUNNING_LOW or worse) calls `AdaptiveLoadControl.onLowMemory()`, loading stops at the minimum buffer until the next load. ExoPlayer cannot free what it holds, so this stops the buffer growing. See the buffering plan.

### Performance Analytics

`PerformanceAnalyticsListener` (inner class of `StreamingPlaybackService`) feeds Stats for Nerds:

| Metric | Source | Exposure |
|--------|--------|----------|
| Dropped / total frames, measured FPS, recent drop rate | `onDroppedVideoFrames`, `onVideoFrameProcessingOffset` | `StateFlow` |
| Rebuffer count and time | `onPlaybackStateChanged` (READY → BUFFERING) | `StateFlow<Int>`, `StateFlow<Long>` |
| Measured bandwidth | `onBandwidthEstimate` | `StateFlow<Long>` |
| ABR quality switches | `onDownstreamFormatChanged` (video height changes) | `StateFlow<Int>` |
| Stream retries | `AdaptiveLoadErrorPolicy` + live retry counter | `StateFlow<Int>` |
| Uptime | stream start time (`streamStartTimeMs`) | `StateFlow<Long>` |
| Stream health | `StreamHealthMonitor` | `StateFlow` |

### Formats and Codecs

- HLS (`.m3u8`, the usual Xtream format), DASH (`.mpd`), MPEG-TS, MP4, MKV, WebM, `content://` for local files, and `smb://` via `CustomSchemeDataSources` / `SmbDataSource` (random-access reads with read-ahead buffering for both video streams and sidecar subtitles).
- Jellyfin's pre-built FFmpeg decoder (`org.jellyfin.media3:media3-ffmpeg-decoder`) adds AC3, EAC3, DTS, TrueHD and MLP audio.
- `DeviceDetector` orders preferred video codecs for the track selector (each only when the device decodes it):

| Device | Codec order |
|--------|-------------|
| NVIDIA Shield, Chromecast with Google TV | AV1 → HEVC → AVC |
| Sony Bravia | HEVC → AVC |
| Other TVs, phones | AVC |

### Jellyfin Playback

Auth: `JellyfinApiService` adds `Authorization: MediaBrowser …` and, once signed in, `X-Emby-Token` to every request through an `HttpSend` interceptor. Sign-in body: `{"Username": "...", "Password": "...", "Pw": "..."}`. Quick Connect stores only the token. Live sync sends the session of a Quick Connect source with the source: the token, the user id, and the device id that the server gave the token to. A device that uses the session sends that device id with the token (`restoreSession(…, sessionDeviceId)`), and its own id for any sign-in of its own. A 401 on such a session with no password reports the refused login and sends no sign-in. `JellyfinMediaProvider.connect()` signs in one request at a time (a `Mutex`). Requests that find the session gone share one sign-in. A refused login (401 / 403, `JellyfinLoginRejectedException`) is the answer for 30 s (`REJECTED_LOGIN_RETRY_MS`), and is not sent again. Saving the source builds a new provider, so a corrected login is tried at once. A token refused mid-session is cleared only by the first request that finds it so. On 2026-10-09, a phone sent five refused logins in half a second.

Before each playback the app negotiates the stream with `POST /Items/{id}/PlaybackInfo`:

1. DeviceProfile (`buildDeviceProfile(capabilities)`) is built for each request from `DeviceDetector.cached()`. AV1 and HEVC are offered only with a hardware decoder. Dolby Vision profiles 5 and 7 are excluded without a Dolby Vision decoder. Subtitles: text formats External, image formats (PGS, VobSub, DVB) Embed. PlaybackInfo always carries `SubtitleStreamIndex`: the saved choice mapped to Jellyfin's stream index, else -1 = off. Direct-play containers are MP4/M4V, MKV, WebM and TS, with H.264, HEVC, VP9, AV1, AC3, EAC3, DTS, TrueHD, FLAC and Opus. The transcode profile is HLS/TS, H.264 + AAC/MP3, `BreakOnNonKeyFrames=true`. Codec profiles are H.264 up to High@L5.2 and HEVC Main/Main10 up to L6. `MaxStreamingBitrate` is 70 % of the source's measured line speed (`/Playback/BitrateTest`), kept between 1.5 and 140 Mbps. It is 140 Mbps when the line was not measured.
2. Response (`JellyfinPlaybackInfoResponse`): the first media source decides the URL.
   - `supportsDirectPlay` → `buildStreamUrl(itemId, container, mediaSourceId)` (`/Videos/{id}/stream…?Static=true`).
   - `transcodingUrl` → `$serverUrl$transcodingUrl` (HLS).
   - `supportsDirectStream` → the stream URL.
   - Otherwise, or with no source, the plain static URL.
3. Session: `playSessionId` and `mediaSourceId` are kept in `JellyfinMediaProvider` and sent with every progress / stop report, so the server can manage the transcode.
4. Fallback: if `PlaybackInfo` fails, the app uses the static direct-play URL. Requests time out after 60 s, enough for a transcode to start.

### Search Implementation

- Xtream uses FTS4 over the synced catalogue, with no network call. Each word becomes a prefix term (`the*`) matched against `xtream_streams_fts` / `xtream_series_fts`, up to 200 results per content type. A second FTS query per type counts the matches in categories that the content filters hide (the "N hidden" note). It uses `+s.categoryId`, so SQLite drives the lookup from the FTS matches and not from the `categoryId` index (see the CONTRIBUTING.md Performance & Bug Journal).
- Jellyfin uses FTS4 over the synced catalogue, as for Xtream. It uses the server's search endpoint only before the first catalogue sync.
- Local and Remote M3U use `BaseM3uMediaProvider.search`, a title match over the loaded playlist.
- SMB uses `SmbMediaProvider.search`, matching filenames case-insensitively over the loaded share listing.
- The guide uses a two-tier FTS4 MATCH on `epg_index.db` (raw query, then a sanitised AND-style retry), with a title-only `LIKE` scan while the index is stale. See [EPG_GUIDE.md](EPG_GUIDE.md).

---

## Navigation

Type-safe routes (`kotlinx.serialization`, Navigation Compose) defined once in `core:navigation` `Screen.kt` and used by `code/tv/navigation/TvNavHost.kt` and `code/mobile/navigation/MobileNavHost.kt`. The `Screen` list, the navigation tree, back-stack rules and TV focus rules are kept only in [NAVIGATION_GUIDE.md](NAVIGATION_GUIDE.md).

## EPG System

```
Guide sources (XMLTV URLs)
  → EpgFileManager (download or stream, RefreshQueue, WorkManager EpgSyncWorker)
    → XmltvParser (streaming parse)
      → EpgIndexer (batched Room inserts, FTS4) → epg_index.db

epg_index.db
  → EpgIndexDao
    → XmltvSearchService → EpgBrowserViewModel → Search the guide
    → XmltvEpgService (one page of channels per day) → MediaRepository → EpgViewModel → TV Guide
  EpgSourceDao (providers.db) → EpgManagementViewModel → Guide sources
```

Downloads run concurrently as producers (`Semaphore`, 3 on mobile, 2 on TV). 2 workers batch-insert into `epg_index.db`. `RefreshQueue` runs up to 3 tasks at once and de-duplicates by task id against queued and running tasks. Clear All Data destroys and recreates the Room instance, and does not use `DELETE FROM`. `EpgManagementViewModel` subscribes again to its `sources` Flow through a `_dbGeneration` counter. The TV Guide falls back to the source's own EPG (`getEpgBulk`) when the index has nothing for the channels. Full pipeline, state machine and search strategy: [EPG_GUIDE.md](EPG_GUIDE.md). Tables: [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md).

---

## Theme & Design System

### Style

- Category grids lead with poster art (content first), with gradient text overlays and no heavy borders or elevation. Items without art get a dark card with an accent icon and initials.
- Glass panels are frosted surfaces (`GlassPanel`, TV `TvGlassPanel` and `Modifier.glassPane()`). They show the theme's glass colour (`CinemaColorRoles.glass`) over a blurred view of what is behind, with the glass edge (`glassBorder`). The edge is accent-tinted when the theme's edge is its accent. See Frosted glass below.

### Frosted glass

Every glass surface takes its fill from `Modifier.glassFill(shape, fill, over)` (core:ui `components/GlassFrost.kt`). The values are in `theme/CinemaGlass.kt`. No screen has blur code. Each `MainActivity` wraps its content in `ProvideGlassFrost(isTv)`, which picks the method for the device (`glassFrostMode`):

| Device | Method | What frosts |
|---|---|---|
| Phone, Android 12+ | Live blur: the Haze library (`dev.chrisbanes.haze`, `haze-blur`) blurs on the GPU on each frame | The bottom bar (`dockBar`), the sheets (`CinemaSheet`, bottom and centred) and the dialogs (`CinemaAlertDialog`, centred and bottom sheet) frost the screen under them, also a list that scrolls, under a tint at most `BAR_FROST_ALPHA` (0.6, the bar) or `LIVE_FROST_ALPHA` (0.7, sheets and dialogs) opaque. Glass panels in a screen keep the glass colour (the phone has almost none over a backdrop image). |
| Phone, Android 9 to 11, and TV, every version (Shields on 11 and newer boxes take the same code) | Still image: no GPU time per frame | A glass panel over a backdrop with an image draws the part of the still image under it. The bottom bar, sheets and dialogs keep their plain fill. On TV, these frost on Home: the open navigation rail, the text strip of each shelf card (Continue Watching, Favourites, Channels, Wanted, Upcoming Games) and the sources pill. On a film, show or episode page, the info panel (title, facts, plot and buttons) frosts over the art, which is the backdrop there (`TvDetailHero`). |

- `AmbientBackdrop` (both apps) is the source of the frost. It marks itself with `Modifier.glassBackdrop(imageUrl)`. The URL is null when the poster background is off, or on TV with live video in front (`blur = false`). On TV, the art of the detail pages (`TvDetailHero`) is the backdrop too. A new screen's backdrop drops the image of the screen before it at once, so its panels never show the colours of the other screen. On the live blur, the phone nav host is the one Haze source (`glassContentSource()`). The bar, sheets and dialogs read it with `HazeInput.Sources(state)`. This is Haze's own bar-over-a-list pattern, with no nested source, key or z-index. An earlier version also made the backdrop a source inside the nav host and filtered by key, and the bar then showed no blur. A surface over the screens (`GlassOver.Content`) must never be inside that source. While full-screen video shows (the player, or a Live TV dock that covers the screen), the nav host is no source (`showsVideo`), and the bar, sheets and dialogs keep their plain fill. The blur would draw the `SurfaceView` a second time.
- Still image (`GlassStillImage.kt`, `StillFrostMath.kt`): when the image or size of the backdrop changes, `GlassStillImage` waits `STILL_DEBOUNCE_MS` (300 ms), because TV focus changes the backdrop at each step. Then, on `Dispatchers.Default`, it does these steps:
  - It loads a copy about `STILL_WIDTH_PX` (400) wide in the shape of the backdrop (Coil, software bitmap).
  - It cuts the copy at the centre, as `ContentScale.Crop` does (`centreCrop`).
  - It moves each colour towards mid-grey (`lowerContrast`, `STILL_CONTRAST` 0.82).
  - It blurs the copy once (`stackBlur`, our own Kotlin stack blur, `STILL_BLUR_RADIUS_PX`).

  A newer backdrop cancels the wait or the work (`collectLatest`). There is one image per window. A replaced image is recycled two frames later (`recycleAfterFrames`), and `onTrimMemory` (running low, or in the background) frees it until the next backdrop change. The node of each panel (`StillFrostNode`) maps its bounds on the screen into the image (`FrostSlice.map`) and draws that slice, then the tint, in its shape. The draw allocates nothing. The draw reads the bounds with the scale of a focused card, and a new place from the layout (a row that scrolls) draws again. A scale alone does not start a draw, because the layout does not report it. Thus, during a focus scale, the slice scales with the card, as its art does, and the blur hides the difference. A part of a panel off the backdrop takes the edge row or column of the image, stretched. The blur repeats the edge pixel too. Thus the open rail over a detail page hides the screen under it also below the art, with no line where the art ends. Where the backdrop has no GPU blur (before Android 12), `GlassStillWash` draws the same image as the wash of the backdrop, so the panels show the image that is behind them.
- Video cannot be frosted. Playback draws on a `SurfaceView`, which the app cannot read. Player controls, Up Next, the channel toast, the channel list, the stats card (`glassCard`) and other panels over video give `overVideo = true` (`GlassOver.Video`) and keep the plain glass colour. Do not switch the player to `TextureView` for this.
- Tint: the tint of a frosted surface is its fill, but never more opaque than the theme's glass colour (`CinemaGlass.frostTint`). Thus the opaque surface colour of a sheet becomes as see-through as glass. Over the still image, the tint is at most `STILL_FROST_ALPHA` (0.6) opaque (`stillFrostTint`), so the poster's colours show. Each panel draws the image under it through one colour filter per theme kind, made once (`stillPanelMatrix`). `stillPanelPixel` gives the same pixels for the tests. The filter first makes the colours `STILL_SATURATION` (2.2) times as strong, and keeps the lightness of each pixel (Rec. 709 weights). Then it dims them, so the text keeps 4.5:1. In a dark theme, each channel keeps `STILL_DIM_DARK` (0.45) of its value, so a grey 232 becomes 104 (Graphite sets it). In a light theme, each channel keeps `STILL_DIM_LIGHT` (0.4) of its distance from white, so a grey 23 becomes 162 (Meadow sets it). The GPU clamps each channel at the end. The wash of the backdrop (`GlassStillWash`) draws the same image without the filter, so the backdrop looks as before. There is no second image and no work per frame.

  Over the live blur, the tint is lighter (`liveFrostTint`), so the colours of the list show. It is at most `LIVE_FROST_ALPHA` (0.7) on sheets and dialogs. This is the lowest value at which the secondary text keeps 4.5:1 over mid-grey in every theme. Meadow sets it, Graphite needs 0.67, and the other themes less. On the bottom bar, it is `BAR_FROST_ALPHA` (0.6), because the icons and labels of the bar are all in the main text colour.

  `FrostTintContrastTest` keeps the theme's text at 4.5:1 or more over the tint on mid-grey, in every theme. On sheets and dialogs, it checks the main and secondary text. For the still image, it checks the main and secondary text on the glass colour and on the surface colour of the TV card strips and rail. It checks the final pixels after the saturation, the dimming and the tint, over 125 colours of the still image: each channel at its darkest (23), its lightest (232) and between. These include strong red, green, blue, yellow, cyan and magenta. The hardest cases are Graphite's secondary text, 4.58:1 over a strong green (23, 232, 23), and Meadow's, 4.64:1 over the darkest grey.
- Bottom sheets on the live blur use `FrostedModalBottomSheet`. The frost and the drag handle go on a column inside the sheet, because Material puts the sheet's own modifier outside its slide offset.
- TV helpers (`TvGlassPanel.kt`): `TvGlassPanel` clips its content. `glassPanelFill()` gives the same look without the clip, for the detail info panel, whose focused buttons scale past its edge. `glassPane()` is for the category list. `glassStrip()` is for the text strip of a shelf card, and uses the card's own surface colour where nothing frosts. The open rail uses `glassFill` with its opaque panel colour.
- Left plain on TV: panels on screens without a backdrop image (Settings, sources, the guide, the category lists, Live TV) keep the glass colour. They frost on their own when a backdrop image is behind them. Banners, the undo bar and notices keep their surface colour, because they can show over video. The rail at rest keeps its edge shade.
- Focus (TV): the selected look and feel (below) gives the scale, outline and shadow.

### Theme Architecture

```
CinemaThemePalette (data class)     complete colour set per theme
CinemaThemeHolder (object)          current palette for non-composable code
LocalCinemaTheme (CompositionLocal) composable access
UiStyle / LocalUiStyle / UiStyleHolder   look and feel, the same way

code/core/ui/.../theme/CinemaColors.kt   Cinema* colours read from the active palette
code/tv/.../ui/theme/CinemaColors.kt     re-exports (computed get() properties)
code/mobile/.../ui/theme/Color.kt        re-exports (computed get() properties)
```

### Palettes

| Theme | ID | Accent | Background | Surface |
|-------|----|--------|-----------|---------|
| Deep Night (default) | `deep_night` | `#2979FF` electric blue | `#0F1014` | `#161A20` |
| Midnight | `midnight` | `#8FD3FF` ice blue | `#0A1020`, glow `#1D2F5C`, to `#05070D` | `#0F1830` |
| Ember | `ember` | `#FFB547` amber | `#141010`, glow `#3B2414`, to `#0B0909` | `#1C1615` |
| Aurora | `aurora` | `#1CE783` green | `#0B0C0F` | `#16181D` |
| Graphite | `graphite` | `#C6F135` lime (cyan-blue `#3DA5FF` until 2026-10-19) | `#202124` (a neutral mid grey, the lightest dark theme), glow `#303236`, to `#18191B` | `#2A2B2F` |
| Pure Black | `amoled_black` | `#E0E0E0` near-white | `#000000` | `#0A0A0A` |
| Amethyst | `amethyst` | `#9C6BFF` purple | `#140E1F` plum, glow `#2E1B52`, to `#08060D` | `#1C1430` |
| Forest | `forest` | `#1DB954` green | `#121212` | `#181818` |
| Slate | `slate` | `#A8C7FA` light blue, `#062E6F` text on it | `#131314` (plain, no glow) | `#1E1F20` |
| Indigo | `indigo` | `#FFFFFF` white, `#1C1E3A` navy text on it. Badges and TV focus `#FFD23F` yellow (`badgeFill`, `focusFill`) | `#1C1E3A`, glow `#2A2E5C`, to `#14152B` | `#24274A` |
| Crimson | `crimson` | `#E8141C` red | `#141414` | `#1C1C1C` |
| Royal | `royal` | `#1F6FEB` royal blue | `#0F1322` navy, glow `#1E2A4F`, to `#040714` | `#1A1D29` |
| Clay | `clay` | `#D97757` terracotta, `#1F1E1D` text on it | `#262624` warm charcoal, glow `#332D29`, to `#1C1B1A` | `#30302E` |
| Console | `console` | `#FF9966` orange, black text on it | `#000000` (flat) | `#0A0A0E` |
| Meadow dusk | `meadow_dusk` | `#F2B45A` amber | `#161A33` painted night sky | `#24202E` |
| Daylight (light, admin only) | `daylight` | `#1565C0` deep blue | `#F4F6F9` | `#FFFFFF` |
| Meadow (light, admin only) | `meadow` | `#4E6E3A` moss green | `#E8F1E4` painted day sky | `#F7F1E1` cream |

Accent colour: a profile on a Custom UI theme can replace its theme's accent with a preset. A packaged UI theme always uses its own accent (`UiThemes.resolveLook`), and the Accent Colour row is locked until the profile picks Custom (`AccentColours`,
`code/core/ui/.../theme/AccentColours.kt`). The value is stored as `accent_id_<profileId>`, and `theme` = the theme's
own. Each app's theme applies it once to the palette (`paletteById(themeId).withAccent(accentId)`)
before the roles are made, so `accent`, `accentStrong`, `accentSoft`, `onAccent`, the focus glow and
an accent-tinted glass edge follow on every screen with no per-screen code. Each preset has a dark
tone (bright, black text) and a light tone (deep, white text, also the soft accent). The text colour
is stated, and `AccentColoursTest` checks 4.5:1 on the accent and on the grounds.

Midnight, Ember, Graphite, Amethyst, Indigo, Royal and Clay have a ground with depth (`groundGlow`, `groundEnd`). Teal (`teal`) went on 2026-10-19 and reads as Aurora (`paletteById`). `Modifier.cinemaGround` draws the glow from the top right over the background, which fades to the far colour corner to corner, behind every screen that has the ambient backdrop. The secondary colour is `#FF6D00` in Deep Night, Amoled Black, Amethyst and Graphite, and `#E65100` in Daylight. The other themes have their own. Each profile has its own theme (`theme_id_<profileId>`). `palettesFor(admin, current)` leaves Daylight and Meadow out of the picker for anyone but an admin.

### Look and Feel (`UiStyle`)

`code/core/ui/.../theme/UiStyle.kt` carries shape, font family, type weight and tracking, dialog position and scrim, grid spacing and focus effect, and icon style. Shape means the corner radii. Corners are always rounded, because the cut corners went with Serif. There are fifteen presets, each with its own font (`UiFonts`, bundled under `licenses/fonts/`). Standard uses the system font. The presets show as **Standard** (`material`), **Rounded** (`cupertino`), **Sharp** (`roku`), **Balanced** (`bravia`), **Modern** (`modern`, default), **Cinema** (`cinema`), **Soft** (`soft`), **Grotesk** (`grotesk`), **Console** (`console`: Antonio titles and labels over Inter, labels in capitals, pills, no zoom or glow, with `UiTypeTokens.labelFontFamily` and `capsLabels`, `UiGridTokens.flat`), **Meadow** (`meadow`: Klee One titles over Zen Maru Gothic, both cut to Latin, round 20 dp corners), **Bold** (`bold`), **Groove** (`groove`), **Spotlight** (`spotlight`), **Calm** (`calm`) and **Dial** (`dial`: Modern's fonts, 12 dp cards, pill buttons and chips, chip labels in spaced capitals, with `UiTypeTokens.chipLabel`). **Serif** (`serif`) went on 2026-10-19 and reads as Cinema (`styleById`). Each profile chooses its style on its page (`AppSettings.uiStyleId`, stored as `ui_style_id_<profileId>`). Any palette combines with any style. Both reach the screens through `CinemaTheme` (`theme/CinemaTheme.kt`: colour, text, shape and border roles) and the style classes. The rules are in CONTRIBUTING.md → Design system.

### UI Scale (TV)

Settings → This Device → Text & Grid Size: Auto (the default, worked out from the screen), or 0.4, 0.6, 0.8 or 1.0 (`AppSettings.uiScaleChoice`). TV `MainActivity` replaces `LocalDensity` with `Density(density = original * uiScale, fontScale = original)`, so every `dp` and `sp` scales. The `.scaled()` extensions in `code/tv/.../ui/theme/UiScale.kt` are no-ops, to avoid double scaling. `LocalUiScale` (core:ui) still carries the factor. Mobile has no UI scale.

### Design Token Files

| Token file | Module | Contents |
|-----------|--------|----------|
| `CinemaColors.kt` | core:ui | `Cinema*` colours from the active palette |
| `CinemaAlpha` | core:ui | Opacity constants (glass, scrim, tint, text levels) |
| `CinemaAnimation` | core:ui | Durations: focus, nav transition (300 ms), controls auto-hide (TV and mobile 5 s), toast (3 s), stats update (1 s) |
| `CinemaCornerRadius` | core:ui | Corner radii |
| `CinemaSpacing` | core:ui | Spacing scale (none, xxxs through xxl) |
| `CinemaThemePalette` | core:ui | Palette data class and the palettes |
| `CinemaTheme` | core:ui | Colour, text, shape and border roles read from the palette and the Look and Feel |
| `UiStyle` | core:ui | Look-and-feel presets |
| `WaitStyle` | core:ui | The player's wait indicator: sizes, the badge's logo height, turn and breath times |
| `TvDimensions` | tv | TV sizes (safe margins, dialog widths, progress bars, guide column) |
| `TvFocusTokens` | tv | Focus scale, border, containers, driven by `LocalUiStyle` |
| `MobileDimensions` | mobile | Mobile sizes (icons, overlays) |

### Typography (TV)

A 15-style scale (48 sp down to 14 sp): display and headline styles in Manrope, title, body and label in Roboto, unless the Look and Feel sets a font (`UiTypeTokens.fontFamily`, and `titleFontFamily` for titles). Body text is at least 18 sp.

### Focus System (TV)

- `LocalUiStyle.current.grid` gives the scale, outline and shadow through `TvFocusTokens`. Focus scale goes from 1.0 (Sharp, outline only) to 1.09 (Rounded). The outline is 3 dp when the style uses one, and never below `minFocusBorderWidth` (2 dp).
- A content row lifts by half the style's focus scale (`focusedScaleContent`). A row as wide as its list lifts by `focusedScaleRow` (at most 2%): Settings rows, and the sports rows with icon actions beside them (`TvCardLooks.listRow(wide = true)`: game, result and best-team rows, 16 dp from the icons), so a focused row never grows onto its panel's edge or the icons beside it.
- Modifiers: `code/tv/ui/components/modifiers/FocusModifiers.kt`. Focus behaviour (panes, return focus, retries) is the contract in [NAVIGATION_GUIDE.md](NAVIGATION_GUIDE.md#tv-focus).

### Safe Margins (TV Overscan)

56 dp horizontal / 32 dp vertical on every TV screen root (`Spacing.tvSafeMarginHorizontal`, `Spacing.tvSafeMarginVertical`, `TvDimensions.safeMarginHorizontal` / `safeMarginVertical`). Full-screen video is the exception.

### Shared Components (`core:ui` `components/`)

`GlassPanel`, `CinemaThumbnail`, `GradientOverlay`, `CinemaAlertDialog`, `BadgedTitle` / `LanguageBadge` / `CinemaBadge` / `RatingBadge`, `WatchedBadge`, `ProfileAvatar`, `EmbeddedPlayerSurface`, `RetryWhenOnline`, `AppLoadingScreen`, `QrCode`, `TitleLogoOrText`, up-next timing (`UpNext.kt`), the player's wait (`WaitIndicator.kt`: `WaitIndicator`, `PlayerWait`, `StreamBadge`, `rememberSceneTint`).

### TV Components (`code/tv/ui/components/`)

- Buttons (`buttons/CinemaButton.kt`): `CinemaButton`, `CinemaPrimaryButton`, `CinemaSecondaryButton`, `CinemaIconButton`, `CinemaDangerButton`, `CinemaDangerIconButton`.
- Detail screens: `TvDetailHero`, `AmbientBackdrop`, `RelatedTitlesRow`, `TvSectionTabs`, `TvActionMenu`.
- Input and focus (`input/`): `TvPane`, `NavReturnFocus`, `FocusRetry`, `FocusReturn`, `TvSearchField`, `TvToggleRows` (`TvRadioRow` is the one single-choice row), `TvSelectableButton`, `TvInputListItem`.
- Feedback and hints: `TvNoticeHost`, `TvUndoBar` and `TvKeyHints`. `TvNoticeHost` shows the app's messages at the bottom centre, and `LocalTvNotice` tells the screens that one shows. `TvKeyHints` is one line of remote key hints at the bottom right (`KeyHint(KeyLabel, word)`). Each key is in a chip with the raised fill, the hairline outline and the control corner, and its word is in the secondary tone. The line is never focusable and is one description. It keeps its room while hidden, and hides under a message or the Undo bar.
- Other: `TvGlassPanel`, `TvErrorState`, `ReadOnlyFieldWithEdit`, `AccentBlock` (`cards/`), `modifiers/FocusModifiers`, `modifiers/TvDpadEscape`.

---

## Shared ViewModels (`core:ui` `viewmodels/`)

Both apps share these. Several have a `…ViewModelFactory` for manual injection.

| ViewModel | Purpose |
|-----------|---------|
| `CategoryViewModel` | Categories (incl. virtual ones), items, Recent, last-played item |
| `SearchViewModel` | Search across content types, hidden-match counts, search history |
| `EpgViewModel` | TV Guide: channel rows, paged listings per day, row actions |
| `EpgBrowserViewModel` | Search the guide: FTS search, grouping, stale refresh |
| `EpgManagementViewModel` | Guide sources CRUD, refresh, maintenance |
| `ProviderViewModel` | Sources CRUD, sync |
| `MovieDetailsViewModel` / `SeriesDetailsViewModel` | Detail screens, TMDB, episode lists |
| `StreamLoaderViewModel` | Resolves what to play and starts it (zaps, next episode, history) |
| `SettingsViewModel` | Settings state |
| `ProfilesViewModel` | Profiles and the "Who's watching?" picker |
| `SyncSettingsViewModel` | Live sync setup, pairing, devices |
| `DiagnosticsViewModel` | Crash log and process-exit history |
| `DeviceInfoViewModel` | Device info sections (`code/core/ui/.../deviceinfo/`), Share text |
| `SafeModeViewModel` | Safe mode's Clear caches |
| `PlaybackViewModel` | Playback control over `StreamingPlaybackService` |

Profile rules and PIN: `ProfilesViewModel` enforces the profile rules through `ProfileRules` (child, grown-up, admin, Nerd). `SettingsViewModel` also checks the device-wide settings. Do not rely on hidden controls alone. `PinSession` holds the unlocked state in memory only. It locks after an hour or more in the background, and when the profile in use changes. Screens with `isPinGuarded` ask the PIN when reached by another route. `ProfilePins` stores a salted hash. The child lock is off in code (`SwitchLock.ON = false`). `ProfileRepository.needsAdminPinToSwitch` applies when it is on. A profile switch is fast, because only category rows carry the exclusion flag. Streams and series follow their category at query time. Recent, Favourites, Recent Categories and Continue watching merge across the profile's sources in `MergedLists` (core:ui). Source short names come from `SourceShortNames` and are stored by `ProviderRepository.setShortName`.

---

## Screen Inventory

### TV (`code/tv/`)

| Screen | File | Description |
|--------|------|-------------|
| Home | `feature/contentselection/ContentTypeSelectionScreen.kt` (+ `components/TvContinueWatchingShelf.kt`) | Header (clock, the sources' sync line, Search the guide), Continue Watching, Channels, favourites and favourite-category rows. No section tiles, because the rail has the sections |
| Navigation rail | `ui/components/rail/TvNavRail.kt`, `TvNavRailState.kt`, `navigation/TvSections.kt` | Profile, Home, Search, sections, Settings down the left edge, over every screen but the player and the Live TV preview |
| Category screen | `feature/category/TvCategoryGridScreen.kt` | Categories and items in two panes. Live TV preview layer |
| Movie details | `feature/movie/MovieDetailsScreen.kt` | Hero, Play / Resume, tabs, related titles |
| Episodes | `feature/episode/EpisodeSelectionScreen.kt` | Season tabs, episode list, episode detail panel |
| Player | `feature/player/TvPlayerScreen.kt` → `ui/player/PlayerScreen.kt` | The `Player` route (movies, episodes). `PlayerScreen` also renders Live TV full screen inside the preview layer |
| Search | `feature/search/SearchScreen.kt` | Query field, grouped results |
| Settings | `feature/settings/SettingsScreen.kt` (+ `components/`) | Group rail and pane |
| Sources | `feature/provider/ProviderSelectionScreen.kt` | Source list: guide, add, edit, copy, delete |
| Add / Edit Source | `feature/provider/TvAddProviderScreen.kt` (+ `components/`) | Connection form. Per-source settings, filters, library data |
| TV Guide | `feature/epg/TvEpgGuideScreen.kt` + `feature/epg/TvGuideGrid.kt` | Time grid |
| Guide sources | `feature/epg/TvEpgManagementScreen.kt` | XMLTV sources of every source, grouped by source |
| Search the guide | `feature/epgbrowser/TvEpgBrowserScreen.kt` | Programme search |
| Profile picker | `feature/profile/ProfilePickerScreen.kt` | "Who's watching?" |
| Live sync | `feature/settings/SyncSettingsScreen.kt` | Sync group setup, pairing, devices |
| Logs | `feature/settings/DiagnosticsScreen.kt` | Crash log and exit history |
| Device info | `feature/settings/DeviceInfoScreen.kt` | App, device, memory, storage, display, media, network and power facts |
| Safe mode | `feature/safemode/SafeModeScreen.kt` | Continue, Clear caches, Show logs |
| Newer data | `feature/safemode/NewerDataScreen.kt` | Close, Reset sources |
| Person | `feature/person/PersonScreen.kt` (+ `ShowAppearancesOverlay.kt`) | A cast or crew member's page from TMDB |
| Sports | `feature/sports/SportsSection.kt`, `SportsPages.kt`, `SportsRows.kt`, `GameSheetOverlay.kt` | The Sports section, team and league pages, a game's sheet |
| Reminders | `feature/sports/TvRemindersScreen.kt` | Game reminders, Reminder Time, Clear all |
| TMDB title | `feature/wanted/TmdbTitleScreen.kt` | A film or show from TMDB that no source has (the Wishlist) |
| Send to TV | `feature/sendtotv/TvSendToTvHost.kt` | The Play / Dismiss question when a phone sends something to this TV |
| About | `feature/settings/AboutScreen.kt`, `TermsScreen.kt`, `LicensesScreen.kt` | About Fijerena, Terms of Use, open-source licences |

Live TV and category parts (`feature/category/components/`): `TwoColumnLayout`, `CategoryList`, `StreamList`, `LiveTvSplitLayout` (preview and full screen), `LiveTvChannelPanel`, `ChannelContext`, `FavoriteMenuDialog` (row actions), `CategoryStates`, `CategoryGridUtils`.

Player parts (`ui/player/`): `PlayerScreenState`, `PlayerKeyHandler` and `PlayerEffects`. In `components/overlays/`: `TvPlayerControlsOverlay` (OSD), `TvStatsOverlay`, `TvTuningOverlay`, `TvUpNextOverlay`, `TvSkipChip` (the Skip chip, shown by `skipChipFor` in `core:ui`), `TvSlowConnectionBanner`. In `components/dialogs/`: audio, subtitle, quality and chapter pickers.

### Mobile (`code/mobile/`)

| Screen | File | Description |
|--------|------|-------------|
| Bottom bar | `navigation/MobileBottomBar.kt`, `MobileDockStyle.kt` | Home, the section tabs, Sports |
| Tab header | `feature/contentselection/MobileSourceTopBar.kt` | Section name, the sources' sync line, Search the guide, Search, the profile avatar |
| Category list | `feature/category/MobileCategoryListScreen.kt` | Categories and items. Live TV dock and full screen |
| Movie details | `feature/movie/MovieDetailsScreen.kt` | Hero, Play / Resume, related titles |
| Episodes | `feature/episode/EpisodeSelectionScreen.kt` | Season tabs, episode list |
| Player | `feature/player/MobilePlayerScreen.kt` (+ `components/`) | Touch controls, channel lists, stats, up next |
| Search | `feature/search/SearchScreen.kt` | Query field, grouped results |
| Settings | `feature/settings/SettingsScreen.kt` (+ `components/`) | Grouped list |
| Sources | `feature/provider/ProviderSelectionScreen.kt` | Source list |
| Add / Edit Source | `feature/provider/MobileAddProviderScreen.kt` (+ `components/`) | Connection form, Quick Connect, per-source settings, data management |
| TV Guide | `feature/epg/MobileEpgGuideScreen.kt` + `feature/epg/MobileGuideGrid.kt` | Date tabs, time grid, programme sheet |
| Guide sources | `feature/epg/MobileEpgManagementScreen.kt` | XMLTV sources of every source, grouped by source |
| Search the guide | `feature/epgbrowser/MobileEpgBrowserScreen.kt` | Programme search |
| Profile menu | `feature/profile/MobileProfileMenu.kt`, `ProfileSheet.kt` | The profiles, Settings, Browse entries |
| Profile page | `feature/settings/ProfileEditScreen.kt` | A profile's page |
| Live sync | `feature/settings/MobileSyncSettingsScreen.kt` (+ `components/QrScanner.kt`) | Sync group setup, pairing, devices, Remote Stop |
| Logs | `feature/settings/MobileDiagnosticsScreen.kt` | Crash log and exit history, Share |
| Device info | `feature/settings/MobileDeviceInfoScreen.kt` | App, device, memory, storage, display, media, network and power facts, Share |
| Safe mode | `feature/safemode/MobileSafeModeScreen.kt` | Continue, Clear caches, Show logs |
| Newer data | `feature/safemode/MobileNewerDataScreen.kt` | Close, Reset sources |
| Home | `feature/home/MobileHomeScreen.kt` | The Home tab's rows |
| Person | `feature/person/MobilePersonScreen.kt` (+ `ShowAppearancesSheet.kt`) | A cast or crew member's page from TMDB |
| Sports | `feature/sports/MobileSportsSection.kt`, `MobileSportsPages.kt`, `MobileSportsRows.kt`, `MobileGameSheet.kt` | The Sports tab, team and league pages, a game's sheet |
| Reminders | `feature/sports/MobileRemindersScreen.kt` | Game reminders, Reminder Time, Clear all |
| TMDB title | `feature/wanted/MobileTmdbTitleScreen.kt` | A film or show from TMDB that no source has (the Wishlist) |
| Parental Controls | `feature/settings/ParentalControlsScreen.kt` | The Parental Controls lists and Check a source |
| About | `feature/settings/MobileAboutScreen.kt`, `MobileLicensesScreen.kt` | About Fijerena, open-source licences |

Player parts (`feature/player/components/`): `MobileControlsOverlay`, `MobileChannelListSheet`, `MobileChannelToast`, `MobileStatsOverlay`, `MobileUpNextOverlay`, `MobileSkipChip`, `MobilePlayerDialogs` (with the Chapters list), `MobilePlayerStates`.

---

## Settings Export / Import

`SettingsExportManager` (`core:network`) serialises sources, guide sources, favourites, favourite categories, watch state and a few global settings to JSON through the Storage Access Framework. Device-only sources (`MediaProviderFactory.isDeviceOnly`, currently `LOCAL`) and their user data are excluded from both Live Sync and settings export/import. [FEATURES.md](../user/FEATURES.md#export--import) tells what is included and how conflicts resolve. On TV, the file-picker callbacks only store the URI, and the export / import runs in a `LaunchedEffect` keyed on it, so the work survives recomposition. Mobile runs it from the callback in the screen's coroutine scope. The import MIME filter includes `*/*` for older file managers.

---

## Build & Dependencies

Building, installing and device discovery: [RUN_GUIDE.md](RUN_GUIDE.md).

| Area | Libraries |
|---|---|
| UI | Jetpack Compose, `androidx.tv.material3` (TV), Coil |
| Networking | Ktor (OkHttp engine), kotlinx.serialization |
| Player | Media3 (ExoPlayer, HLS, DASH, session), Jellyfin's FFmpeg decoder |
| Trailers | `com.pierfrancescosoffritti.androidyoutubeplayer:core`: YouTube's embedded player in the system WebView (`core/ui` `trailer/TrailerPlayer.kt`) |
| Database | Room with KSP |
| Navigation | Navigation Compose with kotlinx.serialization routes |
| SMB | `com.hierynomus:smbj` |
| Encryption | `androidx.security:security-crypto` (EncryptedSharedPreferences) |
| Background | WorkManager (guide refresh, FTS rebuild, catalogue sync) |
| Lint | ktlint (`./gradlew ktlintCheck`, in `code/`) |

Open-source licences: the AboutLibraries Gradle plugin builds the list at build time from the real dependencies, offline (`offlineMode`). The fonts and every licence text are in `code/config/aboutlibraries/`. `code/config/aboutlibraries/libraries/` adds what the plugin cannot see (FFmpeg in Jellyfin's decoder, OkHttp's Public Suffix List). It also adds licence corrections tagged `licence-override`: an MIT or BSD library with its own copyright line, and CameraX with libyuv's BSD licence. A correction replaces the generic licence it duplicates. A correction for a library that the app does not ship (no version) is left out.
