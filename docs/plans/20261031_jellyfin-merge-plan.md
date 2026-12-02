# Jellyfin in the merged lists

**Status:** Planned 2026-10-31; questions answered and design detailed 2026-12-02 (JM-D4 to JM-D9). Phase 1 done 2026-12-01; Phase 2 done 2026-12-02, with the Quick Connect token sync; released in v0.10.20261202134530 (2026-12-02). Phase 3 lite (progress bars, shows in TV Shows Recent, mark watched and Continue Watching from the server, the audio and subtitle choice kept on the device) done 2026-12-02 and released in v0.10.20261202181105. The track choice also goes to the other devices of the sync group by live sync since 2026-12-02 (see the Phase 3 notes). Next: use it for a while; the full Phase 3 (local copy, two-way sync, offline use) is in the backlog.

## Goal

A Jellyfin source's films and shows join the merged Movies and TV Shows lists, Search, Recent,
Continue Watching, Favourites and the Home rows, next to the Xtream sources, as an Xtream source's
titles do today. The Jellyfin server stays the master copy of watch history and favourites: what
the app changes goes to the server, and what another Jellyfin client changes comes back to the app.

Today (the multi-source search history plan, archived, Q6 and O1)
a Jellyfin source has only its own **Browse <source>** entry, and is read live from the server.

## Decisions (user, 2026-10-31)

| # | Question | Decision |
|---|----------|----------|
| JM-D1 | Live queries or a local copy? | A **local copy** of the Jellyfin library, filled by a catalogue sync, so merged screens open at once, TV focus does not jump while results arrive, big A–Z lists sort on the device, and the lists stay when the server is down. |
| JM-D2 | What is merged? | **Films and shows only.** The app does not use Jellyfin's Live TV. |
| JM-D3 | Watch history and favourites? | The **Jellyfin server stays current**: every change in the app goes to the server at once (as today), and changes made on other Jellyfin clients come back to the app. The app keeps a local copy of the server's user state for the merged screens. |

## Decisions (user, 2026-12-02)

| # | Question | Decision |
|---|----------|----------|
| JM-D4 | Where does the local copy live? (was JM-Q1) | **The shared catalogue tables, with an id column.** Jellyfin rows go into `xtream_streams`, `xtream_series` and `xtream_episodes` with a local integer id, and a new nullable text column holds the Jellyfin item id. The migration only adds the column: no rewrite of the big tables, and no size growth for Xtream rows. Merged lists and search read one place. This replaces both options of the old JM-Q1. |
| JM-D5 | One Jellyfin login per household (was JM-Q2) | **Keep it, and say so.** Edit Source says that all profiles share the Jellyfin login's history and favourites. Parental rules still hide libraries per profile. A Jellyfin user per profile can be a later plan. |
| JM-D6 | How to ship? | **Release after Phase 2**, use it for a while, then do Phase 3. |
| JM-D7 | Jellyfin Recent and Favourites in the Phase 2 release (Browse <source> goes) | **Merge the server's lists**: the merged Recent and Favourites rows also show Jellyfin's lists, read from the server as today, with ids mapped to local ids. A server that is down shows nothing. Continue Watching for Jellyfin waits for Phase 3. |
| JM-D8 | Store UserData in Phase 1? | **No, in Phase 3.** Phase 1 syncs the catalogue only (`EnableUserData=false`). Phase 3 tells server-owned state rows apart by source type, not by a new column. |
| JM-D9 | Episodes up front or on open? | **Sync every episode** in the catalogue sync. Phase 3 (Continue Watching, Up Next, watched on every copy) needs local episode rows; later syncs fetch only changes. |

## What exists (survey 2026-12-02, at a9e4aca26)

Paths are under `code/`. N = `core/network/.../core/network`, U = `core/ui/.../core/ui`.

- **Shared layer:** `MediaItem` with `providerId` / `sourceKey`; `CatalogueHit(providerId, itemId: String)`
  (N/wanted/CatalogueLookup.kt:13); `watch_state` key (providerId, profileId, itemId TEXT, contentType);
  `favorite_state` key adds `kind`; `new_episode` key (providerId, seriesId INT, episodeId).
- **"XTREAM"-only gates:**
  - Merged lists: U/history/MergedLists.kt :234, :265, :269, :295-302, :314; users in CategoryViewModel
    :586, :589, :647, `mergedCategories` :721-738; EpgViewModel :159, :170 (the guide stays live only);
    PersonViewModel :324; PeopleSearchViewModel :146; NewEpisodesStore :80; TvNavHost :240;
    ContentTypeSelectionScreen :293; MobileHomeScreen :275.
  - U/home/ProfileSections.kt :69-74 (merged sections), :76 (Browse <source>), :88-92 (channel count).
  - Search and TMDB: SearchViewModel :69, :237 (server search :604); WantedTitles :91, :232;
    TmdbTitleSearch :53, :66; RelatedInSources :14-18; ProfileFavorites :42; MediaRepository :854
    (charts), :866 (credits), :873 (episode guests); `XtreamMediaProvider.getRelatedTitles` :878.
  - Parental controls and filters: ParentalControlsRepository :51; ProfilesViewModel :485, :491;
    ProfileRepository :110; ProviderRepository :909, :977, :1018, :1070, :1103 (exclusion recompute);
    PlayRequestResolver :164; MediaRepository :2224 (`visibleHistory`).
  - Sync: XtreamSyncWorker :64 (and :65 skips a source with no stored password: every Quick Connect
    Jellyfin source); ProviderSyncRunner :162; ProviderSyncManager :194-197.
  - Your Sources: ProviderViewModel :195, :408 (Quick Connect add starts no sync), :488;
    DataManagementSection :79; TvAddProviderScreen :774; NetworkPowerInfo :187.
  - Stay Xtream-only: ExpiringSources :28, extra logins, auto XMLTV, `XtreamLoginPicker`.
- **`usesServerUserData`** (N/MediaRepository.kt:442) branches: :446, :454, :458, :466, :779, :1305,
  :1426, :1437, :1647, :1877, :2083-2157, :2413-2453, :2491-2684. `saveLastPlayedItem` (:1120-1171) is
  not gated, so Browse already writes GUID-keyed `watch_state` rows (recency only; nothing reads them).
- **Integer item ids** for catalogue lookups: MediaRepository :822, :1754, :1958, :2267, :2282, :2353,
  :2366, :2381, :2400; FavoriteCatalogueCheck :69; PlayRequestResolver :201; NewEpisodes :61;
  NewEpisodeCompare :77.
- **Catalogue storage** (`xtream_v2.db`, `DB_VERSION = 32`, latest `MIGRATION_31_32`): `xtream_streams`
  key (streamId INT, providerId, type); `xtream_series` (seriesId INT, providerId); `xtream_episodes`
  (id TEXT, providerId), `containerExtension` NOT NULL; `xtream_categories`. FTS4 external content on
  `name` for streams and series, filled by Room triggers. Migration tests: one Robolectric test per step
  plus `XtreamDatabaseMigrationChainTest`; rollback helpers in androidTest
  `XtreamDatabaseMigrationTest.kt:108-160`.
- **Jellyfin client** (N/jellyfin/): `JellyfinItem` has ProviderIds, Container, images, RunTimeTicks,
  ratings, UserData, but no DateCreated / DateLastSaved / DateLastMediaAdded / PremiereDate. `getItems`
  (:249) has no paging and no ProviderIds; only `getItemById` asks for ProviderIds. Provider
  capabilities :67-76; `toDomainItem` (:640) uses the GUID as id.
- **Already there:** the Edit Source note for JM-D5 (`provider_jellyfin_household_login`, shown on TV
  and phone); it needs rewording only.
- **Bugs to fix on the way:** `JellyfinMediaProvider.getCategories` returns every library for Live TV
  (:145, `else -> true`); sync skips Quick Connect sources (no stored password).

## Design

### Phase 1: storage and catalogue sync

- **Column:** `serverItemId TEXT` (nullable, no index) on `xtream_streams`, `xtream_series` and
  `xtream_episodes`. `MIGRATION_32_33` is three `ALTER TABLE … ADD COLUMN`: no row rewrite, instant on
  big TV databases. Rollback helper `dropServerItemIdColumns`, migration test, DATABASE_SCHEMA.md.
- **Local integer id:** deterministic: the first 8 hex digits of the Jellyfin id, AND 0x7FFFFFFF, never 0.
  The same on every device and after a wipe, with no state. Collisions (about 0.6 pairs in 50k items):
  probe slots h … h+7, take the slot whose `serverItemId` is this id, else the first free one; read the
  candidate slots per page by primary key, so no whole-library map is held.
- **Item ids in `MediaItem`, `watch_state`, `favorite_state`:** the local integer as text, from Phase 2.
  Every integer-keyed path then works for Jellyfin rows. `JellyfinMediaProvider` translates at its
  edge: a GUID in (Browse, old prefs, old play requests) is used as is; a decimal id is read back to the
  GUID by primary key. Server calls always use the GUID.
- **Mapping:** libraries → `xtream_categories` (movies → VOD, tvshows → SERIES, mixed → both; skip Live
  TV, collections, playlists, music, photos, books, home videos); an item in two libraries is listed
  under the first by name. Movie → `xtream_streams` (image URLs without `api_key`, `tmdbId` from
  ProviderIds in any case, `containerExtension` from Container, facts JSON, `serverItemId`). Series →
  `xtream_series` (`lastModified` = DateLastMediaAdded). Episode → `xtream_episodes` (`seriesId` = the
  show's local id, `containerExtension` "" when missing; skip episodes whose show is absent). Plain
  REPLACE inserts, then the exclusion recompute.
- **Paged sync** (new `getItemsPage`): per library and type, `Recursive=true`, `StartIndex`,
  `Limit=300`, `Fields` with ProviderIds, Overview, Genres, dates, `EnableUserData=false` (JM-D8), no
  People or MediaSources. Every episode is synced (JM-D9). Later syncs: a content pass with
  `MinDateLastSaved` (the watermark minus 1 minute, saved only after a sync that finished) and an id-only
  pass that finds removals and library moves. A server that returns 0 items while rows exist deletes
  nothing. Full sync when there is no watermark, the URL or login changed, weekly, or the mapping
  version changed.
- **Wiring:** `ProviderSyncRunner` :162 becomes a `when` with a Jellyfin branch (no EPG matching, no
  new-episode check); XtreamSyncWorker and ProviderSyncManager include Jellyfin and use
  `getLogin(entity).password`, which may be empty, so Quick Connect sources sync. First sync after an
  add (ProviderViewModel :408, :488). Progress reports FILMS and SHOWS (episodes under SHOWS); same
  failure rules. FTS fills itself through Room's triggers.
- **Tests:** local id values, probing and stability; paging; mapping; ids unchanged across syncs; delta
  and removal passes; empty-server guard; library moves; FTS finds Jellyfin rows; migration 32→33;
  sync runner for Jellyfin and Quick Connect; a 50k-item memory benchmark.

### Phase 2: merging

1. `MediaProviderFactory.hasLocalCatalogue(entity)` (Xtream, Jellyfin) next to `hasLiveTv`; every gate
   uses it.
2. MergedLists: split catalogue sources (Movies, TV Shows, Home) from live sources (Live TV, guide).
3. CategoryViewModel: Live TV lists only live sources; Jellyfin `getCategories` returns nothing for Live
   TV.
4. ProfileSections: Browse <source> only for sources without a local catalogue (M3U, SMB, Local stay).
5. Search: all local-catalogue sources, one ranking; Jellyfin `searchesLocally = true`.
6. Jellyfin lists read the database through a shared `LocalCatalogue` extracted from
   XtreamContentManager; details and playback stay live with the id translation.
7. TMDB features (charts, credits, guests, More Like This, logos, trailers) behind a shared interface,
   not `as? XtreamMediaProvider`; open WantedTitles, TmdbTitleSearch, RelatedInSources, ProfileFavorites.
8. Parental controls and category hiding for libraries: open the gates listed above; recompute after
   each Jellyfin sync.
9. Recent and Favourites: merged rows include Jellyfin's server lists, ids mapped (JM-D7).
10. Edit Source note: name history and watched marks too (en, fr, mg).
11. Docs: FEATURES, USER_GUIDE, DATABASE_SCHEMA, DESIGN (ids), NAVIGATION_GUIDE (Browse), RUN_GUIDE
    (test recipe).

**Test setup:** Jellyfin on the host at :8096, the jellyxtream bridge at :8080 (start it with the host's
LAN IP as `JELLYFIN_URL` so Xtream copies play on the emulator). Add both to an emulator
(`http://10.0.2.2:8096` and `:8080`, same user): every title shows twice with two source badges in
merged lists and Search; the other-copies picker offers the other source; TMDB features match both
copies; a child profile that hides a library hides its titles; Browse is gone for Jellyfin, still there
for M3U.

### Phase 3: watch state and favourites (JM-D3)

- **App → server:** unchanged calls (play, progress, stop, favourite), plus a write to the local copy at
  once. A failed call is kept and sent again later, oldest first.
- **Server → app:** UserData read in the catalogue sync from now on (JM-D8), and a light check
  (`MinDateLastSavedForUser`) on app start and on return to Home. Newest change wins.
- **Local copy:** Jellyfin rows in `watch_state` and `favorite_state`, told apart by source type; the
  `usesServerUserData` branches read the local copy. The old GUID-keyed rows are remapped or deleted.
- Live sync keeps skipping Jellyfin state. Mark watched (`/Users/{id}/PlayedItems/{id}`) and Remove
  from Recent come on for Jellyfin; Continue Watching shows Jellyfin titles.
- **Watched on every copy:** since 2026-12-02 a film or an episode completed on one of the profile's
  Xtream sources shows watched on the other Xtream sources' copies (same TMDB id; for an episode,
  the show's TMDB id, season and number; `MediaRepository.getSiblingCompleted*`). Jellyfin is not
  part of it: its marks are on its server, not in `watch_state`. Matching across Xtream and
  Jellyfin in both directions waits for the full Phase 3, when the local copy has the Jellyfin rows.

## Phases

| Phase | What | Visible change |
|---|---|---|
| 1 | Storage (JM-D4) and the Jellyfin catalogue sync, paged, with TMDB ids and every episode | Your Sources and the Home sync line show the Jellyfin sync |
| 2 | Open the gates: Jellyfin films and shows in merged Movies, TV Shows, Search, Wishlist, charts, actor pages, Recent and Favourites; Browse entry gone | Jellyfin titles merged |
| 3 | Watch state and favourites: local copy, write-through to the server with retry, the changed-state check, Continue Watching and Mark watched for Jellyfin | Jellyfin titles in Continue Watching, Recent and Favourites, kept current both ways |

Phase 2 gives most of the value. Phase 3 carries the most risk (two-way state). A release follows
Phase 2 (JM-D6).

## Progress

| Phase | Status |
|---|---|
| 1 | Done 2026-12-01. `MIGRATION_32_33` (v33, `serverItemId` on the three tables), `JellyfinLocalIds`, `JellyfinCatalogueDao`, `JellyfinApiService.getItemsPage`, `JellyfinCatalogueSync`, wired into `ProviderSyncRunner`, the worker, Sync Now and the first sync after an add (password and Quick Connect). Changes from the design: (a) the order is id pass, content pass, removal pass, so the content pass already writes each item under its first library by name; (b) the removal pass also fetches by id (100 a time) the items that the id pass found with no row: a page that shifted during the sync, a new library whose items are older than the watermark; (c) the watermark is the server's clock (HTTP `Date`) at the first answer of the sync, not the device clock, so a skewed device clock loses no change; (d) an unchanged row is not written again (`contentHash` = hash of the row), so a weekly full sync rewrites only what changed and the delta counts are true; (e) id pages are 1000 ids, content pages 300; (f) episodes ask `IsMissing=false`; (g) `MediaProviderFactory.syncsCatalogue(type)` (Xtream, Jellyfin) drives the sync, Sync Now, the Your Sources counts and Device info; `hasLocalCatalogue` stays Xtream only for Phase 2; (h) LocalCatalogue has only reads, so the sync writes through its own DAO. Also fixed: `getCategories` gave every library for Live TV; Quick Connect sources never synced; a failed re-sign-in now keeps its cause (401 permanent, network transient). Verified: unit tests (local ids frozen, probing, paging, mapping, ids across syncs, changes-only and removal passes, empty-server guard, library moves, fetch by id, full-sync triggers, failed sync keeps no watermark, FTS, migration 32→33, runner with Jellyfin and Quick Connect, the page query against a local socket), a 50,000-item benchmark (13.6 s on the JVM, 6 MB peak heap growth), ktlint, lint, both debug builds and the script gates. Checked 2026-12-02 on the phone emulator against a real Jellyfin server: v32→v33 upgrade kept the data; the first sync added 464 films, 10 shows, 227 episodes and 4 libraries; a second Sync Now gave no changes and the same 464 ids; Your Sources shows the counts. |
| 2 | Done 2026-12-02, released in v0.10.20261202134530. Quick Connect token sync included (unit tests only, no two-device walk): lane B b85c56ec7 (UI gates), lane A 7dddc93af (the provider reads the local catalogue, id translation, TMDB features, network gates). Walked on the phone emulator against a real Jellyfin server and the bridge on the same library: Search lists Robots from both sources with their library; the Jellyfin copy's detail page loads from the server (local id → Jellyfin id) and plays; the profile Sources pane has content filters for Jellyfin; the avatar menu and the TV rail show Browse only for the M3U source. Release after the token sync (JM-D6). Follow-ups done 2026-12-02: the resume point fix, and the server's progress marks in the lists and Jellyfin shows in TV Shows Recent (Phase 2 notes). |
| 3 | Phase 3 lite done 2026-12-02 (user 2026-12-02: mark watched and Continue Watching from the server; the full Phase 3 later). See Phase 3 notes. |

Phase 2 notes:

- Prepared 2026-12-01: LocalCatalogue, TMDB interface, hasLocalCatalogue (steps 1, 6 and 7, no
  visible change). `catalogue/LocalCatalogue.kt` holds the catalogue reads and row mappers that
  XtreamContentManager and XtreamMediaProvider had; `catalogue/CatalogueTmdb.kt` holds the TMDB
  features behind `TmdbCatalogueFeatures` (MediaRepository no longer casts to
  `XtreamMediaProvider`); `MediaProviderFactory.hasLocalCatalogue` is Xtream only and no gate uses
  it yet.
- Lane A done 2026-12-01 (core/network): `JellyfinMediaProvider` reads categories, titles, search
  (FTS, `searchesLocally`), episode counts, other copies, excluded-search counts and the catalogue
  TMDB id from its `LocalCatalogue`, and the server only while the catalogue has no film or show
  (first sync not done); Live TV is always empty, also in the server's Recent and Favourites. `JellyfinItemIds` translates ids at the provider
  edge (DESIGN.md, Jellyfin ids): a Jellyfin id goes to the server as it is, a decimal id becomes
  its row's `serverItemId` by primary key (calls with no kind: last ids seen first, then films, shows,
  episodes), an unknown decimal id fails with no server call; server items, details and episodes
  come back under local ids, with the row's library in Recent and Favourites. The provider
  implements `TmdbCatalogueFeatures` and More Like This, logo, backdrop and trailer through
  `CatalogueTmdb`. Gates: WantedTitles, TmdbTitleSearch, ProfileFavorites,
  ParentalControlsRepository and ProfileRepository use `hasLocalCatalogue` (Jellyfin
  included since lane B); the exclusion recomputes in ProviderRepository use `syncsCatalogue`, so filters and
  parental rules hide Jellyfin libraries now (the sync already recomputes); `visibleHistory` asks
  `is TmdbCatalogueFeatures`; the server's Recent and Favourites go through the content filters.
  FEATURES.md: Not in your sources, Available, charts and the child rules name Jellyfin.
  Old GUID-keyed `watch_state` rows from Browse stay for Phase 3 (nothing reads them).

- Quick Connect token sync (user, 2026-12-02; done): a Jellyfin source signed in with Quick
  Connect has no password, so live sync also carries its session (token, user id), encrypted, so
  every device of the household can use it. Revoking that device in Jellyfin signs every device out.
  Quick Connect token sync done 2026-12-02: `SyncPayloads.Provider.jellyfinSession` (token, user id,
  device id; null for a source with a password and from older builds); stored in
  `provider_creds_<id>` with `jellyfin_device_id` set only for a synced session; a device keeps its
  own session, a newer synced session or login replaces a synced one; the shared token goes with the
  original device id (the server issued it to that device; a sign-in of a device uses its own id,
  so it never signs the original device out); a 401 on a synced session with no password shows the
  refused pop-up (Quick Connect wording) and sends no sign-in, which would count toward Jellyfin's
  lockout on each device.
- Lane B done 2026-12-02 (b85c56ec7): `hasLocalCatalogue` includes Jellyfin; merged Films, TV Shows,
  Search, More Like This and profile content filters include Jellyfin libraries; Live TV and the guide
  stay live-only; Browse <source> only for sources without a local catalogue; Edit Source note reworded.
- Resume point check 2026-12-02 (JM-D8): a Jellyfin film or episode opened under its local id
  reports start, progress and stop to the server with its Jellyfin id, play session and media
  source, and reads its resume point back (two new tests in JellyfinLocalCatalogueTest). A
  reported "no resume point" for Robots was the bridge copy (badge JEL is the Xtream bridge, the
  Jellyfin source has its own badge), stopped at 1.3 %: below `RESUME_MIN_PERCENT` (2 %), so no
  Resume and no progress bar, as designed. At 3 min 27 s it shows Resume and resumes there.
- Resume point fix 2026-12-02: on the real Jellyfin source, Robots stopped at 52 % lost its
  resume point. The server had it, but the item was also Played from an earlier watch, and
  `JellyfinMediaProvider` read Played as completed, which hides Resume. Now completed means Played
  with no resume point (`isWatched()`), as in Jellyfin's own clients. Also, the server's Recent and
  Favourites rows had no source (`providerId` 0), so the merged list gave them its own source: a
  wrong badge, and the row opened on that source. `toDomainItem` now sets the source. Walked on the
  phone emulator: Robots (Jellyfin) shows "Resume from 47:11" and resumes there, then 47:39 after a
  replay; an episode resumes at 10:46; Recent shows Robots first with the Jellyfin badge. Left for
  Phase 3 (DEVELOPING.md Known Issues): no progress bar on Jellyfin rows in the lists, and a show in
  progress is not in TV Shows Recent.
- List marks and shows in Recent 2026-12-02 (the two Known Issues above, done before Phase 3, read
  from the server, no local copy): `CategoryViewModel` shows the local marks first, then reads the
  marks of the rows of each source with `keepsWatchStateOnServer` with
  `MediaRepository.getServerListMarks`: one batched read per source and list load, in calls of at
  most 100 ids (`JellyfinApiService.getUserDataItems`: UserData, run time and library only, no
  images), each source in at most 8 s; a newer read cancels it, and a source that fails or is late
  has no marks. A film or an episode has a bar in the resumable band, as for every source; a show
  has its `PlayedPercentage` (one call: `RecursiveItemCount` is asked for, which older servers need
  for it). The server's Recent for TV Shows now asks for episodes (the resume list has no show, the
  played list a show only when every episode is watched) and gives one row per show, under the
  show's local id and library, opening on the newest episode; the merged Recent keeps each title
  once, at its last play. Search results have no bars for any source, so none for Jellyfin either.

Phase 3 notes:

- Phase 3 lite, user 2026-12-02: mark watched and Continue Watching from the server; the full Phase 3
  later. The server stays the only owner of watch state: no local copy, no retry queue.
  `JellyfinApiService.markPlayed` / `markUnplayed` (`POST` / `DELETE /Users/{userId}/PlayedItems/{id}`,
  server ids through `JellyfinItemIds`), `MediaProvider.setPlayed`; `MediaRepository.setWatched` now
  gives a `Result`: on Jellyfin the server call only, a refusal changes nothing, and each screen reads
  the state back and says so (`showWatchedMarkFailure`, the "Couldn't update the watched marks" notice
  with the cause). `supportsMarkWatched` is true for every source. A season or a show on Jellyfin: the
  same call for each episode, in show order, stopping at the first refusal (`setEpisodesPlayedOnServer`);
  `episodesWatchState` reads the episodes' state from the server in one batched read. Remove from Recent
  stays off. Jellyfin clears the resume point on both calls, so marking a Continue Watching film on
  Jellyfin has no Undo (TV and phone). Continue Watching: `JellyfinMediaProvider.getContinueWatching`
  (the two resume lists, films and episodes, one card per show from its newest episode, with position
  and the source), read by `MediaRepository.getContinueWatchingItems` (at first in at most 5 s; since
  the kept cards fix below, with no time limit) and filtered by library; MergedLists merges it by last
  played. No "Up next" for Jellyfin cards yet (full Phase 3).
- Track choice (user 2026-12-02, option 1): a Jellyfin film's or episode's audio and subtitle choice
  stays on the device, as for the other sources; the server keeps position, watched state and
  favourites. `MediaRepository.savePlaybackPosition` keeps only the track indexes for a
  server-backed source, for the item and for its show, in the profile's `media_cache` preferences
  (`server_tracks_item_*`, `server_tracks_series_*`), not in `watch_state`: Recent, Continue
  Watching, the progress bars, resume points, watched marks, live sync and export read
  `watch_state`, so a row there could leak; the preferences file is read only by the player path
  and the track choice sync (below), and goes with the source when it is removed.
  `getPlaybackPositionSuspend` adds the choice to the server's position; `getSeriesTrackPrefs` gives
  the show's last choice. The progress reports still send no stream indexes to the server.
- Track choice live sync (2026-12-02): the choice goes to the other devices of the sync group as
  `SyncKind.TRACK_CHOICE` (per profile, per source by its `providerKey`, per film or episode, and per
  show for the fallback; payload `SyncPayloads.TrackChoice`: audio index, subtitle index, time of the
  choice; newest wins on the record clock; sealed like every record). The key is the item's Jellyfin
  server id, not the local id: the local id is the item's first free slot, so two items with the
  same first 8 hex digits can take different slots on two devices. The version row in
  `xtream_v2.db` keeps the local id; `LocalRecords` maps it to the server id
  (`JellyfinItemIds.serverId`), `SyncApplier` back to this device's local id
  (`JellyfinItemIds.localIdFor`: the row's slot, else the slot the row will take). The value is the
  player's track index, as for Xtream: the place in Media3's list of the stream's audio or text
  tracks. Every device sends the same device profile, so the server gives each one the same stream
  (direct play of the file, or the same transcode), and Media3 lists every track of the file in its
  order, decodable or not: the index names the same track on each device. Only a server rule that
  makes one device transcode (for example a bitrate limit for connections from outside the home)
  can give it another track list; an index out of that list is ignored. `MediaRepository` queues a
  choice only when its tracks change, so the restored choice saved again at each start and the
  progress saves send nothing. Removing the source removes the records (the server's provider
  cascade; locally the preference files and version rows go with the source). Nothing goes to
  `watch_state` or to the Jellyfin server.
- Continue Watching kept cards (fix 2026-12-02, seen on a phone): a Jellyfin film with a server
  resume point was sometimes missing from Home → Continue Watching and came back on a later load.
  Cause: `getContinueWatchingItems` gave the server at most 5 s (`withTimeoutOrNull`) for
  `getContinueWatching` (a sign-in when the session is cold, then two resume list reads with
  `MediaSources` and `UserData`); on the first Home load after a start, or on a busy device, the
  read took longer, the cards were dropped and nothing read them again until the next Home load.
  Fix (user design): the profile's `media_cache` preferences keep the server's last good answer
  (`server_continue_watching`, the newest 30 cards, the fields that draw a card and open its title,
  image addresses without the token; `ServerContinueWatching`). `MediaRepository.continueWatchingItems`
  is a flow: the kept cards at once, then the server's answer with no time limit, when it is not the
  same. The read runs in the repository's own scope, so it ends and is kept when Home is left, and a
  load that starts during a read waits for the same one: still one read per Home load. A failed read
  keeps the cards; a new answer replaces them, so a card the server no longer lists goes.
  `MergedLists.continueWatching` combines the sources' flows; TV and phone Home collect it, and the
  phone changes only the Continue Watching row on the late value. A watched mark (`setWatched`,
  `setEpisodesWatched`) takes the title's card (a film, or the show of the episode) out at once and
  reads the server again; a play's stop (`onPlaybackStopped`, after the stop report) reads it again.
  The kept cards go with the source (its `media_cache` files) and with the Default profile
  (`isDefaultProfileKey`).

## Risks

- A large library makes the first sync long (every episode, JM-D9); paging and the progress line keep
  it visible. Each Jellyfin row adds about 1 KB to `xtream_v2.db`.
- Local ids must never change: the hash is frozen by a test. Jellyfin gives a re-created item a new id.
- `/Users/{id}/Items` is deprecated from Jellyfin 10.9 but still served.
- The new id column (JM-D4) is a Room migration: it needs the migration tests, the rollback helpers
  in `XtreamDatabaseMigrationTest`, and docs/developer/DATABASE_SCHEMA.md.
- Two-way state can lose a change if both sides change the same item between checks; newest wins.
- Shared Jellyfin login (JM-D5) shows every profile's Jellyfin history to all profiles.
