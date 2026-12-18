# SMB and Local File Playback

**Status:** Stage 1 (Phases 1A–1C) and Stage 2 (Phases 2A–2B) built and tested on Xperia XZ2 Compact (local storage and a home NAS) 2026-12-18. Review fixes applied 2026-12-18. SMB is offered on TV and phone (user decision 2026-12-18: TV counts as tested). All decisions taken (SL-D1 to SL-D8).

## Goal

Ship file playback in two stages, reached through **Browse <source>**:

1. **Local folders and local M3U files on phone only**, excluded from Live Sync and export.
2. **SMB shares on both Android TV and phones**, with full random-access seeking and Live Sync across household devices.

Both source types deal with filenames only. They do no media identification at all: no title parsing, no TMDB matching, no artwork or plot lookup, and no show or episode grouping. Both support embedded subtitle tracks and sidecar `.srt` / `.ass` subtitle files matching the video filename.

## What Is There Today (survey 2026-12-18)

- **Visibility:** `addSourceTypes` in `code/core/ui/.../model/AddSourceTypes.kt` offers `SMB` and `LOCAL` only in debug builds. Existing SMB or Local sources stay editable.
- **Navigation:** Both source types stay out of the merged lists, Home rows, and global Search. Each appears as a **Browse <source>** entry on the TV navigation rail and the phone profile menu.
- **Local (`code/core/network/.../local/`):**
  - `StreamingMediaSourceFactory` already passes `file://` and `content://` URIs to Media3's `DefaultDataSource`, so playback and seeking already work once a URI is configured.
  - `MobileAddProviderScreen` shows only the Name field for `LOCAL` and saves `config = ""`. There is no folder picker and no local M3U picker.
  - `LocalFileScanner.scanContentDirectory()` builds SAF category IDs from `categories.size` and item IDs from `items.size`, so adding or removing a file shifts IDs and breaks saved watch state and favourites.
  - `MediaProviderFactory.createLocal()` splits `rootPaths` on commas, which breaks paths or URIs that contain a comma.
- **Live Sync:** `LocalRecords` (`code/core/network/.../sync/LocalRecords.kt`) syncs every `ProviderEntity` unconditionally. A `LOCAL` source would sync device-specific paths and SAF URIs (which fail with permission errors on every other device) across the household.
- **SMB (`code/core/network/.../smb/`):**
  - `SmbClient` uses `com.hierynomus:smbj:0.15.0` (SMB2/SMB3). It connects, lists directories, and opens a sequential `InputStream`, with no random-access offset read and no exposed file size.
  - `SmbMediaProvider` scans the whole share recursively on `connect()`, holds all categories and items in memory, and calls `smbClient.isDirectory()` per entry (an extra network round-trip per entry instead of reading `FileIdBothDirectoryInformation.fileAttributes`).
  - `resolvePlayableStream()` returns `PlayableStream(uri = "smb://$smbPath")` with no host, share, or provider ID, and does not call `ensureConnected()` first.
  - `capabilities.supportsSearch` is `true`, but `SmbMediaProvider` does not override `search()`.
  - `StreamingMediaSourceFactory` (`core:player`) only configures `DefaultDataSource.Factory` + `OkHttpDataSource.Factory`. It has no `smb://` handler, and `core:player` cannot depend on `core:network`.
  - `TvAddProviderScreen` saves `url = ""` for SMB while `MobileAddProviderScreen` saves `url = "smb://host/share"`. Neither exposes the SMB `domain` field.
- **Subtitles:** `PlayableStream` and `StreamingMediaSourceFactory` do not yet pass Media3 `SubtitleConfiguration` entries for sidecar subtitle files.

## Decisions (user, 2026-12-18)

| # | Question | Options | Decision |
|---|---|---|---|
| SL-D1 | Media identification | (a) Filenames only, no identification; (b) parse titles and seasons/episodes, match TMDB | **(a) Filenames only. No identification at all.** Show folder names as categories and filenames (without extension) as items. No TMDB calls, no artwork or synopsis lookup, no show or episode grouping. Keep this explicit in user and developer documentation. |
| SL-D2 | Live Sync for Local sources | (a) Do not sync Local sources; (b) sync Local sources | **(a) Never sync Local sources.** Keep `LOCAL` providers, their watch state, favourites, category filters, and profile source flags strictly device-only, and exclude them from Live Sync and settings export/import. |
| SL-D3 | Live Sync for SMB sources | (a) Sync SMB sources across household devices; (b) keep SMB device-only | **(a) Sync SMB sources.** Home NAS shares work across household TVs and phones on home Wi-Fi. Offline errors when traveling on a phone are accepted. |
| SL-D4 | Merged lists vs. Browse | (a) Keep **Browse <source>**; (b) merge into Home, Films, and global Search | **(a) Keep Browse <source>.** Neither source enters the merged lists, Home rows, or global Search. |
| SL-D5 | Order and platform scope | Rollout order and target apps | **1. Local on phone only, excluded from Live Sync. 2. SMB on both TV and phone.** Local will never be supported on Android TV (no TV folder browser or storage permissions). |
| SL-D6 | Local M3U support | Keep local `.m3u` file picking on phone, or video folders only? | **Keep local `.m3u` picking on phone** alongside video folder selection (`OpenDocument` + persistable read permission). |
| SL-D7 | SMB domain field | Expose optional Domain field, or keep `WORKGROUP` implicit? | **Expose optional Domain field** (default `WORKGROUP`) in Add/Edit Source on both TV and phone, saved in `smbSourceConfig`. |
| SL-D8 | Sidecar subtitles | Embedded tracks only, or also sidecar `.srt`/`.ass` files? | **Both embedded and sidecar subtitles.** Match `.srt` and `.ass` (and `.ssa`/`.vtt`) files in the same folder with the same base filename (including optional language suffix such as `.en.srt`), and attach them via Media3 `SubtitleConfiguration` so they appear in the existing subtitle picker alongside embedded tracks. |

## Design

### Stage 1: Local on Phone Only (Excluded from Sync)

#### Phase 1A: Exclude Local from Live Sync and Export

- **Live Sync & Send to TV:** Exclude `LOCAL` providers in `LocalRecords` (`seedEverything`, `settingsRecord`, `userDataRecord`), ignore any incoming `LOCAL` upserts or remote deletes in `SyncApplier`, exclude `LOCAL` provider keys from synced `profile_source_*` settings and `CATEGORY_FILTERS`, and hide/reject `LOCAL` items in Send to TV (`SendToTvAppGateway`, `SendToTvHost`).
- **Export / Import:** Exclude `LOCAL` providers and their user data from `SettingsExportManager` (both export and name-matching on import so an imported source never overwrites a Local source).
- **Tests:** Add unit tests proving a `LOCAL` provider, its watch state, favourites, filters, and profile link never produce outgoing sync records or leak onto another device.

#### Phase 1B: Local Scanner, Config, and Sidecar Subtitles

- **Stable 64-bit IDs:** Update `LocalFileScanner` (and `SmbMediaProvider`) to derive category and item IDs from deterministic 64-bit SHA-256 hex digests (`StableMediaIds.kt`) of the SAF document ID / URI / relative path instead of scan-order indices, 32-bit `hashCode()`, or the legacy `local_dir_root` bucket. Note: changing legacy debug Local/SMB IDs invalidates earlier debug watch state and favourites for those sources. Fail `LocalMediaProvider.connect()` cleanly when no configured root or M3U can be read (revoked SAF grants). When only some can be read, the source connects with those and the list screen shows a warning (`LocalMediaProvider.unavailableCount`); their missing items are not marked gone.
- **JSON config:** Store `rootPaths` as a JSON array and `m3uPath` as a string in `ProviderEntity.config` (with fallback reading of legacy comma-separated `rootPaths` in `MediaProviderFactory.createLocal()`).
- **Sidecar subtitle pipeline (shared by Local and SMB):**
  - Add a `SidecarSubtitle` model (URI, MIME type, optional language/label) to `core:player`, carried on `PlayableStream` → `StreamLoaderViewModel.StreamState.Success` → `PlayerMetadata` → `StreamingMediaSourceFactory.createMediaSource()` (`MediaItem.Builder.setSubtitleConfigurations(...)`).
  - Match `.srt`, `.ass`, `.ssa`, and `.vtt` files in the same directory whose base name matches the video filename (`<name>.srt` or `<name>.<lang>.srt`) during the directory scan, with no extra I/O round-trips.
- **Filename-only rule:** Keep folder names as categories and filenames (without extension) as items. No title parsing, TMDB lookup, or show/episode grouping.

#### Phase 1C: Phone SAF Folder and M3U Picker

- **Phone (`MobileAddProviderScreen`):**
  - Add folder selection via `ActivityResultContracts.OpenDocumentTree()`, persist read access with `takePersistableUriPermission()`, list selected folders, and allow adding or removing them.
  - Add optional local `.m3u` / `.m3u8` file selection via `ActivityResultContracts.OpenDocument()` (`audio/x-mpegurl`, `application/vnd.apple.mpegurl`, `text/plain`, `*/*` fallback) with `takePersistableUriPermission()`, plus a clear button (SL-D6).
  - Require at least one folder or one M3U file before saving a `LOCAL` source.
  - No storage permissions are needed in `AndroidManifest.xml`.
- **Platform visibility:** Update `addSourceTypes` so `ProviderType.LOCAL` is offered on phone only (including release builds) and is never offered on Android TV (existing debug TV sources remain editable only if already saved).
- **Strings:** Add all new UI strings in `values/`, `values-fr/`, and `values-mg/`.
- **Verification:** Test folder picking, local M3U picking, video playback, seeking, sidecar subtitle selection, resume, and Live Sync exclusion on a phone / emulator.

### Stage 2: SMB on Both TV and Phone

#### Phase 2A: SMB Media3 DataSource (`core:player` + `core:network` + `core:ui`)

- **Scheme hook in `core:player`:** Add a `DataSource.Factory` registry interface (for example `CustomSchemeDataSources`) in `core:player/source/`, using the same `@Volatile var installed` pattern as `AlternateLogin`. `core:player` stays independent of `core:network`.
- **Route `smb://` in `StreamingMediaSourceFactory`:** Dispatch `smb://` URIs (both video and sidecar subtitle URIs) to the installed SMB `DataSource.Factory` before falling back to `DefaultDataSource.Factory`.
- **Random-access reads in `SmbClient`:** Open `smbj` `File` handles with `FILE_SHARE_READ` and expose file length (`standardInformation.endOfFile`) and offset reads (`file.read(buffer, fileOffset)`).
- **`SmbDataSource` in `core:network`:** Implement Media3 `BaseDataSource` (`isNetwork = true`):
  - Encode the provider ID in the URI (`smb://<providerId>/<relativePath>`) so `SmbDataSource` looks up the active `SmbClient` for that source and reconnects if the share session dropped.
  - Return exact remaining bytes (`fileSize - dataSpec.position`) from `open(dataSpec)` so Media3 seeking and end-of-file MP4 `moov` reads work without downloading from byte 0.
  - Use a read-ahead buffer (for example 256 KB to 1 MB) inside `SmbDataSource` to avoid small-read overhead over Wi-Fi on high-bitrate 4K files. Reset the buffer on each `open()`.
  - Register the factory in `FijerenaApplication.onCreate()`.

#### Phase 2B: SMB Scanning, Search, Sidecars, and Form Alignment

- **Fast share scan, lazy on-demand scanning, junk-folder filter, & sidecar matching:** Authenticate and open the share in `SmbMediaProvider.connect()` without blocking Add/Edit Source validation on a scan. List only the share root in `getCategories()` (one round-trip) and scan each category folder lazily on demand in `getItems()` (caching only on success and dropping the result of a scan that a `disconnect()` overtook, so errors or concurrent disconnects never cache an empty share). Cap recursion depth (`MAX_SCAN_DEPTH = 16`), skip reparse-point directories, and check cancellation on every entry. Read directory status from `entry.fileAttributes` (`0x10L`) instead of calling `smbClient.isDirectory()` per entry. Share `IgnoredMediaEntries` across SMB and Local scans to exclude OS/NAS junk folders (`#recycle`, `#snapshot`, `@eaDir`, `@Recycle`, `@tmp`, `$RECYCLE.BIN`, `System Volume Information`, `lost+found`, `__MACOSX`), folders starting with any special character other than `_`, and hidden dotfiles (`.*`) (user decision 2026-12-18: keep this rule, even though it also hides folders such as `[Kids]` or `(2019) Films`). Pair matching `.srt` / `.ass` / `.ssa` / `.vtt` files in the same folder with their video item using the shared sidecar matcher from Phase 1B. Keep folder names as categories and filenames (without extension) as items. No title parsing or identification.
- **Stable IDs and reconnect:** Call `ensureConnected()` inside `resolvePlayableStream()` and `getMovieDetail()`. Use deterministic relative-path IDs so watch state and favourites stay valid across scans and across synced devices.
- **Search:** Override `search()` in `SmbMediaProvider` to match filenames in the loaded share list.
- **Unified save format, subdirectory paths, & Domain field:** Support share subdirectories in the Share field (such as `share/subfolder`, split into tree-connect share name + validated `basePath` in `SmbClient`). Expose the optional SMB `domain` field (default `WORKGROUP`) in `SmbForm` (TV) and `ProviderFormSection` (phone) (SL-D7), include `domain` in `smbSourceConfig`, and make `TvAddProviderScreen` and `MobileAddProviderScreen` save the same `url` and JSON `config` so Live Sync records match across TV and phone. Add strings in `values/`, `values-fr/`, and `values-mg/`.
- **Release gate:** Enable `ProviderType.SMB` in `addSourceTypes` on both TV and phone once Phase 2A and 2B pass unit tests and real-NAS checks on TV and phone.

## Risks

- **Revoked SAF grants on phone:** A Local source must fail cleanly with a clear message if the user revokes folder or M3U permission or deletes the target, without deleting watch state or favourites.
- **SMB1 shares:** `smbj` supports SMB2 and SMB3 only. Legacy SMB1-only servers cannot connect.
- **4K SMB throughput:** Pure-Java SMB reads without adequate read-ahead buffering can stutter on high-bitrate remuxes over Wi-Fi. Test with real 4K files on a Shield and a phone.
- **Sidecar subtitle encoding:** Non-UTF-8 `.srt` files (for example Windows-1252) may show garbled characters unless Media3 detects or handles the encoding; UTF-8 works out of the box.
- **Unindexed containers:** Raw `.ts` files or damaged `.mkv`/`.avi` files without seek tables fall back to approximate or disabled seeking in Media3, as over HTTP.

## Size

About 3 to 4.5 days total:

- Stage 1 (Local on phone only + shared sidecar subtitle pipeline): about 1.5 to 2 days (Phase 1A ~0.5 day, Phase 1B ~0.5 day, Phase 1C + tests + phone check ~0.5 to 1 day).
- Stage 2 (SMB on TV and phone): about 1.5 to 2.5 days (Phase 2A ~0.5 to 1 day, Phase 2B + tests + NAS check ~1 to 1.5 days).

## Not Here

- Local sources on Android TV: Local sources are phone-only permanently and will never be supported on TV (SL-D5).
- Title identification, filename parsing for films or shows, season/episode grouping, or TMDB metadata/artwork matching (SL-D1).
- Merging SMB or Local into Home, Films, TV Shows, or global Search (SL-D4).
- Automatic LAN discovery of SMB servers (mDNS or NetBIOS).

## Progress

| Phase | Scope | Status |
|---|---|---|
| 1A | Exclude `LOCAL` from Live Sync and export | Done 2026-12-18 |
| 1B | Stable SAF IDs, JSON config, shared sidecar subtitle pipeline | Done 2026-12-18 |
| 1C | Phone SAF folder + M3U picker, enable `LOCAL` on phone only, device check | Done 2026-12-18 |
| 2A | SMB Media3 `DataSource`, random-access reads, seeking, `core:player` hook | Done 2026-12-18 (tested on XZ2) |
| 2B | Fast lazy SMB scan + sidecars, `search()`, reconnect, SMB subdirectory + domain field + unified form, enable `SMB` on both, NAS check | Done 2026-12-18 (tested on XZ2; TV counted as tested by the user) |
