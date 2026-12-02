# M3U channels in the merged lists

**Status:** Planned 2026-12-02; decisions taken the same day (M3U-D1 to M3U-D7). No code yet.

## Goal

A Remote M3U source's live channels join the merged Live TV lists, Recent, Favourites, the guide and
Search, next to the Xtream sources' channels, and its video files join the merged Films list, as
Jellyfin's films and shows did (the Jellyfin merge plan). The **Browse <source>** entry for the
source goes.

Today an M3U source has only its own **Browse <source>** entry. Its playlist is read into memory on
each connect (a file cache of 6 hours for Remote M3U), with no copy in the database, so the merged
screens cannot list it without downloading and parsing the whole playlist.

## What is there today (survey 2026-12-02, at 3c244bf16)

Paths are under `code/core/network/src/main/java/org/njarasoa/fijerena/core/network/` unless stated.

- **Types.** `REMOTE_M3U` (`remote/RemoteM3uMediaProvider.kt`) and `LOCAL` with an M3U file
  (`local/LocalMediaProvider.kt`, debug only for new sources). Both extend `BaseM3uMediaProvider`.
  "iptv" is only the name of the emulator test source (the iptv-org index M3U).
- **Parse.** `local/M3uParser.kt` reads `group-title`, `tvg-logo` and `tvg-id`. A missing group is
  "Uncategorized". Live or video file is guessed from the URL (`isLiveUrl`). Header attributes such
  as `x-tvg-url` are ignored.
- **Cache and refresh.** An immutable snapshot in memory; Remote M3U also keeps
  `cacheDir/remote_m3u_<id>_<url hash>.m3u`, used for 6 hours (`CACHE_TTL_MS`), and as a fallback
  when a download fails. No background refresh: `MediaProviderFactory.syncsCatalogue` excludes M3U,
  and `ProviderSyncRunner` does nothing for it.
- **Ids.** A channel is `rm3u_m3u_<url.hashCode()>` (`local_m3u_…` for Local), a group is
  `<prefix>_cat_<group.hashCode()>`. A new playlist order keeps the ids. A changed URL (a rotating
  token, a new host) gives a new id; two entries with the same URL share one id; 32-bit hashes can
  collide in very large playlists. The user decided on 2026-10-04 not to spend work on the
  changed-URL case.
- **Recent and Favourites.** Rows in `watch_state` and `favorite_state` with the string id; category
  favourites `fav_cat_<categoryId>`. They already live-sync and export. M3U Recent and Favourite
  cards have no logo (`rehydrateThumbnails` reads integer ids from `xtream_streams` only).
- **Guide.** XMLTV only from guide sources linked to the source. Matching by `tvg-id`, then by name.
  Search the guide never links an airing to an M3U channel: `EpgChannelMatcher`, `ChannelIndex` and
  `EpgBrowserMatchedStream.streamId` (an `Int`) read `xtream_streams` only.
- **Video files.** Entries whose URL is not live go to Films as "video files", with no TMDB data.
  `getItems` and `search` ignore the content type, so a group with both kinds shows both in each
  section. No series.
- **No catch-up, no multiple logins** for M3U. Category name filters apply, but the profile filter
  screen hides M3U sources and a child profile loses them.

## How Xtream channels are merged (the pattern to follow)

- Channels are rows in `xtream_streams` (`type = 'LIVE'`, key `(streamId INT, providerId, type)`,
  with `serverItemId` since v33) and groups in `xtream_categories`, with FTS on the name.
  `LocalCatalogue` reads them; `ChannelIndex.refreshAfterSync` runs after each sync of a source with
  live TV.
- `MergedLists.merges(entity, live)` = `hasLocalCatalogue && (!live || hasLiveTv)`.
  `ProfileSections.of` makes Live TV a merged section only from such sources, and makes **Browse**
  from the others.
- Recent, Favourites and Recent Categories are each source's own rows, merged; they need no
  catalogue.

## Decisions (user, 2026-12-02)

| # | Question | Options | Decision |
|---|----------|---------|----------|
| M3U-D1 | What is merged? | (a) live channels only; (b) live channels and video files | **(b) Live channels and video files** (the recommendation was (a)). Video files join merged Films and film Search with the playlist's name, logo and group; they have no TMDB data (no poster, year or rating) unless a later plan adds a title match. Browse goes for every Remote M3U source. |
| M3U-D2 | Which M3U sources? | (a) Remote M3U only; (b) also Local M3U files | **(a) Remote M3U only.** Local M3U is a debug feature for new sources. It keeps Browse. |
| M3U-D3 | Channel id | (a) a local integer id from the URL, as today's id; (b) the same, and when a URL changes, find the channel again by `tvg-id`, then by name and group, so Favourites and Recent stay | **(a) From the URL**, as decided on 2026-10-04. A changed URL still gives a new channel. |
| M3U-D4 | Existing Recent and Favourites rows | (a) rewrite the `rm3u_m3u_…` rows to the new local ids in the migration; (b) leave them, and lose M3U Recent and Favourites once | **(a) Rewrite them** in the migration, as the Jellyfin merge did. Devices on older builds still sync string ids; the sync maps them on arrival. |
| M3U-D5 | When is the playlist read again? | (a) at the source's scheduled update, as an Xtream source, plus Sync Now and the first sync after add; (b) only on Refresh, as today | **(a) As an Xtream source.** Same interval, same Wi-Fi rule, same progress on Your Sources. |
| M3U-D6 | Parental rules and filters | (a) M3U channels follow the profile's category filters and child rules, as Xtream channels do; (b) keep today's rule (a child profile has no M3U source) | **(a) Same as Xtream.** |
| M3U-D7 | Very large playlists | (a) no limit, stream the parse into the database in batches; (b) a limit (for example 100,000 channels) with a message | **(a) No limit**, with batched writes and the free-space check that the download already does. |

## Design

### Phase 1: storage and sync

- **Storage (no new table).** Channels go into `xtream_streams` with `type = 'LIVE'`, video files with
  `type = 'MOVIE'`, and groups into `xtream_categories` (a group with both kinds becomes a live group
  and a film group), under the source's `providerId`, as Jellyfin rows do (JM-D4). The local id is
  an integer made from the URL (`M3uLocalIds`, the same method as `JellyfinLocalIds`: a hash masked to
  a positive `Int`, with probing on a collision, stable across syncs). The URL goes in
  `serverItemId`; `tvg-id` in `epgChannelId`; `tvg-logo` in `streamIcon`. A new migration (v34)
  rewrites `rm3u_m3u_…` ids in `watch_state`, `favorite_state`, `fav_cat_…` rows, Recent Categories
  and the last-played prefs (M3U-D4). `docs/developer/DATABASE_SCHEMA.md` and the rollback helpers in
  `XtreamDatabaseMigrationTest` change in the same commit.
- **Sync (`M3uCatalogueSync`).** Download as today (temp file, rename, `#EXTM3U` check, free space,
  custom User-Agent, stale cache on failure), then parse in a stream and write in batches: new rows,
  changed rows (`contentHash`), removed rows. Only rows that changed are written. Wired into
  `ProviderSyncRunner`, the worker, Sync Now and the first sync after add. `syncsCatalogue` takes
  `REMOTE_M3U`. Your Sources and the Home sync line show its progress and channel count.
- **Provider.** `RemoteM3uMediaProvider` reads `LocalCatalogue` for categories, channels, video files
  and search, each by its content type (today `getItems` and `search` ignore it), and plays a local id
  by reading the URL from `serverItemId`. The in-memory snapshot goes.
- Visible change: Your Sources shows the M3U sync and its count. Nothing else.

### Phase 2: open the gates

- `hasLocalCatalogue` takes `REMOTE_M3U` for the merged lists (Live TV and Films). Each of its 13
  call sites is checked: the TMDB features (Wishlist, charts, actor pages, related titles, TMDB title
  search) skip M3U video files, which have no TMDB id. A playlist with no video files has no Films
  entry, and one with no channels has no Live TV entry.
- Merged Live TV categories, Recent, Favourites, Recent Categories, the guide and channel Search show
  M3U channels with their source badge. Logos come back for M3U Recent and Favourites. Search the
  guide links airings to M3U channels (`ChannelIndex` reads the new rows).
- M3U video files show in merged Films, film Search, Recent and Favourites with their source badge,
  the playlist's logo and group, and a minimal detail page (no TMDB data).
- **Browse <source>** goes for Remote M3U (M3U-D1). `ProfileSections` drops the
  `XtreamMediaProvider` cast for the "no channels" check.
- Profile filters and child rules take M3U sources (M3U-D6).
- Tests that say "M3U is not merged" change (ProfileSectionsTest, MergedListsTest,
  SearchViewModelMultiSourceTest, CategoryViewModelMultiSourceTest, PlayRequestResolverTest,
  ProfileSourceRowsTest, SyncSummaryTest, GuideSourceCardsTest, tv BrowseEntryTest).
- User docs: FEATURES.md (type table, merged lists, Browse), USER_GUIDE.md; developer docs: DESIGN.md,
  NAVIGATION_GUIDE.md, DATABASE_SCHEMA.md, RUN_GUIDE.md.

## Risks

- **Id migration.** Rows with string ids also live-sync to devices on older builds, which still write
  string ids. The sync must map them on arrival until every device has the new build.
- **Size.** A large playlist (50,000 to 100,000 channels) becomes as many rows, plus FTS and the
  channel index. The parse must stream; it must not hold the whole list in memory as the snapshot
  does today.
- **Changed URLs.** With M3U-D3 (a), a provider that rotates tokens in its URLs gives new channels at
  each sync and loses Favourites and Recent for them, as today, but now in the merged lists.
- **Child profiles.** M3U-D6 (a) shows M3U channels and video files on child profiles that had none,
  under the same rules as Xtream.
- **Video files with no data.** M3U-D1 (b) puts rows with no poster, year or rating into merged Films.
  A playlist with many video files makes the Films list longer and harder to scan.

## Size

About 2 days: Phase 1 about 1 day (migration, sync, provider), Phase 2 about 1 day (gates for Live TV
and Films, tests, docs, walks on the TV and phone emulators with the "iptv" source). A release
follows Phase 2.

## Progress

| Phase | Status |
|---|---|
| 1 | Not started |
| 2 | Not started |
