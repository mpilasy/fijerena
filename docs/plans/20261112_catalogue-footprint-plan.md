# Catalogue footprint

**Status:** Phases 1 and 2 done 2026-12-02 (database v34) and released after the real-TV check
(user, 2026-12-02). Real TVs, release build, 2026-12-02 (Device Info → Storage): mdarcy
`xtream_v2.db` 97.5 MB, `epg_index.db` 247.4 MB, 6.3 GB free of 11.6 GB; Bravia `xtream_v2.db`
87.2 MB, `epg_index.db` 242.6 MB, 1.3 GB free of 4.1 GB. So the saving there is about 13 to 15 MB
for each TV; the guide database is 2.5 times the catalogue (the guide database footprint plan).

## Goal

A smaller app footprint on the device, most of all on TVs with little storage, with no change to
what the user sees or to how fast the lists open.

## What exists (survey 2026-11-12)

- **The catalogue database is almost all of the footprint.** On the TV emulator on 2026-11-12,
  Device Info showed `xtream_v2.db` at 306 MB, with the guide database (`epg_index.db`) at 14 MB,
  the image cache at 6 MB, all caches at 10 MB and app files at 1.5 MB.
- **The image cache is already bounded:** Coil's `DiskCache` (`FijerenaApplication`, limit
  `ImageCache.maxBytes`: 2% of the storage, 64 MB to 512 MB). It removes the least recently used
  images first: each read writes a `READ` line in its journal and moves the entry to the recent
  end of an access-ordered map, so the order lasts across restarts (checked in the Coil 3.6.3
  classes). Android can also clear the app's cache folder when the storage is low. No work needed.
- **Deleted rows give their space back:** `xtream_v2.db` runs `auto_vacuum = FULL` (see
  `ProviderRepository`), so a periodic `VACUUM` would save nothing more.
- **Where the space goes**, measured with `dbstat` on an emulator copy of `xtream_v2.db` from
  2026-11-06 (305 MB, schema 31, page size 4096, no free pages; four sources, 601,000 channels and
  films, 122,000 series):

  | Part | Size | Notes |
  |---|---|---|
  | `xtream_streams` rows | 110 MB | `streamIcon` 43 MB, `name` 18 MB, `contentHash` 6 MB |
  | `xtream_series` rows | 108 MB | `plot` 37 MB, `backdropPath` 21 MB, `cover` 9 MB |
  | `xtream_streams` indexes | 54 MB | five indexes and the primary key |
  | Search (FTS) | 21 MB | streams 18.5 MB, series 2.6 MB |
  | `xtream_series` indexes | 8 MB | |

  - Image addresses (`streamIcon`, `cover`, `backdropPath`) are 73 MB together. Each one is a full
    address, and most of a source's addresses start with the same server and path (for example a
    TMDB image server and size folder), repeated in every row.
  - `index_xtream_streams_providerId_type` (8.3 MB) is a prefix of
    `index_xtream_streams_providerId_type_categoryId`, which SQLite can use for the same queries.
    On `xtream_series`, `Index(providerId)` is a prefix of `Index(providerId, tmdbId)` and
    `Index(providerId, allowed)`.

## Phases

| Phase | What | Saves (on the 305 MB copy) | Risk |
|---|---|---|---|
| 1 | Drop the indexes that are a prefix of another index (`XtreamStreamEntity` `[providerId, type]`, `XtreamSeriesEntity` `[providerId]`). Check with `EXPLAIN QUERY PLAN` that every DAO query still uses an index. New Room migration; update docs/developer/DATABASE_SCHEMA.md and the rollback helpers in `XtreamDatabaseMigrationTest`. | About 9 MB (3%) | Low |
| 2 | Store each source's common image address start once, and only the rest in each row; join them again where the address is read (sync writes, the 7 files that read `streamIcon`, the 5 that read `backdropPath`). New Room migration that rewrites the rows. | About 40 to 50 MB (15%) | Medium: touches sync and every screen with an image |

## Not planned

- **Load series descriptions only when a series opens** (up to 37 MB): details would open more
  slowly and would not show without a connection.
- **A periodic image-cache cleanup by age:** the size limit already bounds the cache, and an age rule
  would only make the app download posters again sooner.

## Decisions

| ID | Question | Decision (user, 2026-12-02) |
|---|---|---|
| CF-Q1 | Do Phase 1 at all? | (a) Yes, in the same database migration as Phase 2 (v34): one migration. |
| CF-Q2 | Do Phase 2 at all? | (a) Yes. Build and test it now; release it after the database is measured on the real TVs. |
| CF-Q3 | Phase 2: how to find the common start? | (a) The longest start shared by most of a source's addresses, found at each sync, per source (and per kind of address if that saves more). It must work for any server. |

## How it was built (2026-12-02)

- **One start per source and kind.** Kinds: `LIVE` and `VOD` (`xtream_streams.streamIcon`), `COVER`
  and `BACKDROP` (`xtream_series`). On the TV emulator's catalogue (2026-12-02, 327 MB, schema 33,
  seven sources, 727,000 rows), one start per kind saves 35.6 MB of the 77.1 MB of addresses, one
  per source 21.2 MB: channel logos, film posters, show posters and backdrops come from different
  folders (for example `…/stalker_portal/misc/logos/320/`, `…/t/p/w600_and_h900_bestv2/`,
  `…/t/p/w1280/`). A second start per kind would add about 4 MB more; not done.
- **The choice (CF-Q3).** Of the starts that end with `/` (after the host), the one with the highest
  (count of addresses that hold it) × (length − 1), on a sample of 1,000 addresses (reservoir
  sampling over every address a full sync reads). "Most" is thus weighed by length: a long start that
  60% of the addresses hold can win against a short one that all hold. The cut at `/` keeps the start
  the same when new items come (a numbered file name does not lengthen it). A source's first write of
  a kind with at least 50 addresses chooses a start; each full sync (Xtream, and Jellyfin's weekly
  full sync) offers its best start, which takes the place of the stored one only when that saves
  less than 3/4 of it.
- **Stored form.** The character U+0001 in place of each copy of the start:
  `replace(address, prefix, char(1))`, which `replace(stored, char(1), prefix)` reverses exactly
  (an address never holds U+0001; writes drop it). A backdrop list gets a marker for each address.
  An address without the start is stored whole.
- **One place for readers.** The DAO queries join the start back (`CatalogueImagePrefix.STREAM_COLUMNS`,
  `SERIES_COLUMNS`, and the icon and cover maps of Recent and Favourites), with the start looked up
  once per query. `insertAll` takes the start out. Mappers, `LocalCatalogue`, search, TMDB features
  and screens do not change. On the copy, the all-films list query of a 186,000-film source ran in
  0.30 to 0.38 s against 0.43 s before (sqlite3, desktop); the all-shows query was the same (0.14 s).
- **A change of start.** The new start waits in `nextPrefix`; rows are then written whole. After the
  next sync, `CatalogueImageCompaction` writes the marked rows back whole, then the new start takes
  the place of the old one and the rows are rewritten with it. Each row reads right at each step.
- **The migration writes no row.** A rewrite in place keeps each page as big as it was: on the copy,
  one `UPDATE` of the addresses grew the file from 327 MB to 343 MB (the search index grew with the
  triggers). A rebuild of the two tables in one transaction gave 272 MB, but with a 413 MB WAL: more
  than a low-storage TV may have free, and a Room migration is one transaction. So `MIGRATION_33_34`
  only drops the two indexes and adds `catalogue_image_prefix` (184 ms on the copy). Rows without a
  marker read as they are. After each source's next sync, `CatalogueImageCompaction` moves each row
  of a pending kind to the end of its table with the marker in place, 1,000 rows per commit (`auto_vacuum
  = FULL` gives the emptied pages back at each commit), and the sync's search index merge follows.
  Moving every row, not only those that hold the start, fills the pages: 277 MB against 288 MB, for
  20% more time.
- **Measured** with `CatalogueFootprintMeasureTest` (JVM, Robolectric's SQLite):

  | Database | Before | After | Rewrite time | Peak WAL (rewrite) |
  |---|---|---|---|---|
  | TV emulator copy, 727,000 rows, 7 sources | 327.1 MB | 277.3 MB (−15%) | 20 s | 11 MB |
  | Synthetic, 722,000 rows, 4 sources | 295.7 MB | 240.8 MB (−19%) | 14 s | 30 MB |

  The rewrite holds one source's rowids at a time (a `LongArray`, 1.5 MB for 186,000 rows). The JVM
  heap rose at most 52 MB above its level at the start, garbage included. On a busy desktop the
  same run took 40 s. A TV is slower, but the rewrite runs once, in the background, and
  an interrupted one starts again at the next sync. The search index merge after it (as after every
  sync) peaks at 52 MB of WAL on the copy.

  `dbstat` on the copy, before and after:

  | Part | Before | After |
  |---|---|---|
  | `xtream_streams` rows | 119.5 MB | 94.1 MB |
  | `xtream_series` rows | 115.3 MB | 96.3 MB |
  | `xtream_streams` indexes | 57.9 MB | 52.9 MB |
  | `xtream_series` indexes | 8.4 MB | 7.7 MB |
  | Search (FTS) | 23.5 MB | 23.6 MB |

- **Phase 1 check.** `CatalogueQueryPlanTest` runs every DAO query on the two tables (75 calls) on a
  real SQLite with the Room schema and checks its `EXPLAIN QUERY PLAN`: none scans either table. The
  queries that used `(providerId, type)` now use `(providerId, type, categoryId)`; those that used
  the series `(providerId)` use `(providerId, allowed)`.
- **Emulator walk (2026-12-02).** The branch build was installed over the release (v33 to v34) on
  the TV and phone emulators, then Sync data now ran on jellyxtream (Xtream) and njarasoa
  (Jellyfin). Home, Films (Recent, Favourites), TV Shows, Search and channel logos looked the same
  before the upgrade, after it and after the rewrite; the list areas of the screenshots matched pixel
  for pixel. Every stored address read back the same as in a copy taken before the upgrade (0
  differences in 727,000 rows on the TV, 292,000 on the phone). Device Info, `xtream_v2.db`: TV
  322.0 MB before, 312.4 MB after; phone 140.7 MB before, 136.4 MB after. Almost all of this is the
  two dropped indexes: only jellyxtream's rows were rewritten (782 films, 68 shows). The big sources
  (bears, bearstv, xstream4k) were not synced, so their rows stay whole until their next sync. The
  Jellyfin source ran a sync of changes only, which offers no start: its rows wait for the weekly
  full sync.

## Progress

| Phase | Status |
|---|---|
| 1 | Done 2026-12-02 (with Phase 2, one commit), released |
| 2 | Done 2026-12-02, released; measured on the real TVs first |
