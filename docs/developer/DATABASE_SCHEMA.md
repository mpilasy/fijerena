# Fijerena Database Schema

This document describes the full database schema of Fijerena: the Room SQLite databases and the SharedPreferences storage.

Room's own exported schema for `xtream_v2.db` and `providers.db` is committed under `code/core/network/schemas/`, one JSON file per version from `xtream_v2.db` v24 and `providers.db` v15 on. This document describes the schema in words. Those files give the exact shape that Room validates against. `epg_index.db` exports none (`exportSchema = false`).

**Which SQLite:** since 2026-11-30, every database opens with the bundled SQLite, not the system
SQLite. The bundled SQLite is requery `sqlite-android` 3.49, through `BundledSqlite` in
`core:network`. Before that date only `epg_index.db` used it.

| Database | SQLite | Header of a new file |
|---|---|---|
| `providers.db` | Bundled 3.49 | 4 KB pages, `auto_vacuum = FULL` |
| `xtream_v2.db` | Bundled 3.49 | 4 KB pages, `auto_vacuum = FULL` |
| `channel_index.db` | Bundled 3.49 | 4 KB pages, `auto_vacuum = FULL` |
| `epg_index.db` | Bundled 3.49 | 4 KB pages, `auto_vacuum = INCREMENTAL` (`docs/developer/EPG_INDEX_STORAGE.md`) |

Why: the system SQLite changes with the device (3.28 on Android 11, 3.22 on Android 9 and 10), and
`WatchStateDao` needs 3.24 (upsert, `ON CONFLICT … DO UPDATE`) and 3.25 (`ROW_NUMBER() OVER`).
Lint does not check SQL, so a query that needs a newer SQLite than the device has fails only on
that device. With one known version, it fails on every device or on none. The file format is the
same, so files that the system SQLite wrote before open as they are, with no migration. The
instrumented `BundledSqliteUpgradeTest` reads every row back.

Requery gives each new connection 1 KB pages, and the first table fixes the page size of a new
file. So `BundledSqlite.createFile` writes the header of a new file first, with the framework
SQLite, as the system SQLite made these files before: 4 KB pages and `auto_vacuum = FULL`. Requery
does every read and write after that. Requery throws the framework exception classes, so
`SQLiteFullException` still marks a full disk (`isDiskFull`). Tests on the JVM (Robolectric or
plain) cannot load the native library of requery: there, `BundledSqlite` gives the framework SQLite.

---

## 1. Settings Database (`providers.db`)
**Version:** 21

It holds the media provider configurations, authentication metadata, persistent EPG source URLs
and user profiles.

Migration history:

- v11 added `profiles`.
- v12 added `profiles.colorIndex`.
- v13 added `providers.providerKey` and `sync_tombstone` for live sync.
- v14 added `epg_source.source_key`, `sync_outbox` and `sync_clock`, filled by triggers.
- v15 turned `sync_outbox` into `sync_version`.
- v16 added `epg_source.refresh_interval_hours`.
- v17 dropped the login from automatic Xtream guide source URLs, with no schema change.
- v18 added the last failure time and the failure count: `providers.lastFailedAtMs` /
  `failuresSinceSuccess` and `epg_source.last_failed_at_ms` / `failures_since_success`.
- v19 added `epg_source.file_utc_offset_minutes` / `applied_utc_offset_minutes`, so that a changed
  offset moves the guide's times.
- v20 made one guide source per URL. `epg_source` lost `provider_id`, `epg_source_provider` links a
  guide source to the media sources that read it, and `epg_source_alias` holds the sync keys of
  merged copies.
- v21 added `epg_source.last_index_duration_ms`.

### Table: `epg_pipeline_stats`
| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Fixed singleton row ID (always 1, not auto-generated) |
| `updated_at_ms` | INTEGER | Timestamp of last pipeline run |
| `duration_ms` | INTEGER | Total duration of the run |
| `sources_processed` | INTEGER | Number of sources processed |
| `errors` | INTEGER | Number of errors encountered |
| `total_channels` | INTEGER | Total channels from pipeline |
| `total_programmes` | INTEGER | Total programmes from pipeline |

### Table: `profiles` (added v11)
The people who use the app. These are per profile: favourites, watch state, Recent Categories, the
last-browsed bookmarks, category filters, the sources of the profile, and a few settings (theme,
Look and Feel, Admin, PIN, see §5). Providers, EPG sources and the other settings are shared. See
the live sync plan → User profiles.

| Column | Type | Description |
|--------|------|-------------|
| `id` | TEXT (PK) | `default` for the profile every install starts with. A random UUID for any other |
| `name` | TEXT | Display name |
| `createdAt` | INTEGER | Creation timestamp |
| `colorIndex` | INTEGER | Avatar colour, an index into `CinemaProfileColors.palette` in core:ui. Default 0 (added v12) |

Deleting a profile (`ProfileRepository.deleteProfile`) spans both databases and SharedPreferences, so its order makes it crash-safe. First its `xtream_v2.db` rows (watch, favourites, sync tombstones/versions) go in one transaction, then its prefs. Last, one `providers.db` transaction deletes the `profiles` row with its tombstone and its pending `sync_version` rows. Every step is an idempotent delete. If the process is killed part-way, the profile is still listed, and deleting it again completes it.

`MIGRATION_10_11` inserts the `default` row on upgrade, and the database's `onCreate` callback
inserts it on a fresh install, with `INSERT OR IGNORE` in both. The id is fixed, not a UUID per
device, so that with sync the earlier data of every device comes together in one profile. The
profile that a device uses is `active_profile_id` in `app_settings` (§5), not a column here.

`default` can be deleted once another profile is in use. Its data lives in provider-level storage,
not in `_profile_` files, so `ProfileRepository` clears it there: the Recent Categories, `last_*`
bookmarks and legacy blobs in each `media_cache_<id>`. It sets the migration flags, so the legacy
backfill never creates rows for it again. Every source's login (`providers.username` and
`provider_creds_<id>`, Jellyfin's included) belongs to the household and stays.

### Table: `sync_tombstone` (added v13)
Deleted providers and profiles, kept so that live sync can tell other devices (see the live sync
plan → Deletions). A row is written in the same transaction as the delete
(`ProviderDao.deleteProviderRecordingTombstone`, `ProfileDao.deleteRecordingTombstone`). Rows are
pruned after 90 days at startup. Favourite and history deletions have their own `sync_tombstone` in
`xtream_v2.db`.

| Column | Type | Description |
|--------|------|-------------|
| `kind` | TEXT (PK) | `provider`, `profile` or `epg_source` (v14) |
| `itemKey` | TEXT (PK) | The provider's `providerKey`, the profile id, or the source's `source_key` |
| `deletedAt` | INTEGER | When it was deleted, on the sync clock (v14: written as 0 and stamped by trigger) |

**Index:** `(deletedAt)`

### Table: `providers`
| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Auto-generated ID |
| `name` | TEXT | User-friendly display name |
| `url` | TEXT | Server URL or connection string |
| `username` | TEXT | Username for authentication |
| `type` | TEXT | Provider type: `XTREAM`, `JELLYFIN`, `SMB`, `LOCAL`, `REMOTE_M3U` |
| `config` | TEXT | JSON blob for type-specific config (e.g., SMB share). `LOCAL`: `{"rootPaths": ["content://…"], "m3uPath": "content://…"}`, with the folder URIs from the system folder picker (`rootPaths` is a JSON array, so a URI can hold a comma) and an optional M3U file URI. A `LOCAL` source is device-only: it never leaves the device (no sync, export or Send to TV) |
| `providerSettings` | TEXT | JSON blob for per-provider preferences. Category filters are no longer kept here but per profile in `category_filters` (section 6). On upgrade they were copied to every profile and stripped from this JSON. Xtream: `extraLogins` lists the usernames of the source's extra logins (shared logins plan), written only by `ProviderRepository.saveSourceLogins`. A settings save keeps the stored list |
| `createdAt` | INTEGER | Timestamp when created |
| `lastUsedAt` | INTEGER | Timestamp of last access |
| `isActive` | INTEGER | Unused since sources moved to the profiles, as there is no current source. Never written, kept to avoid a migration. Only the one-time upgrade to per-profile sources reads what an older build left (`ProviderDao.legacyActiveProviderKey`) |
| `lastSyncedAtMs` | INTEGER | End time of the last successful manual/background content sync, 0 = never (added v6). Until v18 every run wrote it, failed runs too: `MIGRATION_17_18` leaves the value of a row with an error as it is (it cannot know if an earlier sync succeeded), so that row shows its last failure time here until its next success |
| `lastSyncDurationMs` | INTEGER | Duration of the last successful sync (added v6; failed runs write it until v18) |
| `lastSyncError` | TEXT | Error of the last sync (a `StoredError` code), null when it succeeded (added v6) |
| `lastSyncInserted` | INTEGER | Rows inserted by the last sync (added v9) |
| `lastSyncUpdated` | INTEGER | Rows updated by the last sync (added v9) |
| `lastSyncDeleted` | INTEGER | Rows deleted by the last sync (added v9) |
| `providerKey` | TEXT (unique) | Random UUID naming the provider in live sync. It is the same on every device, unlike `id`, and editing the URL or name does not change it. Backfilled for existing rows by `MIGRATION_12_13` (added v13) |
| `lastFailedAtMs` | INTEGER (nullable) | End time of the last failed sync. Null after a success. `MIGRATION_17_18` sets it to `lastSyncedAtMs` on rows with an error (added v18) |
| `failuresSinceSuccess` | INTEGER | Failed syncs since the last success, 0 after a success. `MIGRATION_17_18` sets 1 on rows with an error (added v18) |

The three `lastSync{Inserted,Updated,Deleted}` columns hold the `SyncDelta` of the last successful
sync. A failed run `COALESCE`s them and does not set them to zero. When all three are zero, the
catalogue did not change. `ProviderDao.updateSyncStats` writes a run. A success writes the time,
duration and counts, and clears `lastSyncError`, `lastFailedAtMs` and `failuresSinceSuccess`. A
failure keeps the time, duration and counts, and writes the error, `lastFailedAtMs` and one more
failure. A cancelled run writes nothing. None of these sync bookkeeping columns is synced, exported
or backed up.

### Table: `epg_source`
| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Auto-generated ID |
| `url` | TEXT | XMLTV source URL. An Xtream source's automatic guide source (label ending ` (Bulk)`) is stored as `<server>/xmltv.php`, without the login: `AutoXmltvSources.fetchUrl` adds `?username=…&password=…` from the encrypted credential store at download time, and live sync sends it with the login (inside the encrypted record) for older builds, stripped again on receipt. `MIGRATION_16_17` strips existing rows, with the sync triggers silenced. Hand-added URLs are stored as typed |
| `label` | TEXT | Display label for the source |
| `timezone_offset_hours` | INTEGER | Manual offset for parsing: when not 0, the file's times are read in this offset in place of their own zone part |
| `added_at_ms` | INTEGER | Timestamp when added |
| `last_ingested_at_ms` | INTEGER | Timestamp of last successful sync |
| `last_error` | TEXT | Error of the last refresh, null when it succeeded |
| `enabled` | INTEGER | Boolean (0/1) toggle |
| `last_channels` | INTEGER | Channel count from last ingest |
| `last_programmes` | INTEGER | Programme count from last ingest |
| `last_download_bytes` | INTEGER | Size of XML data fetched |
| `ingest_method` | TEXT | Always `DOWNLOADED` (the only ingest path left). Nothing reads it |
| `last_ingestion_duration_ms` | INTEGER | Time spent parsing/inserting |
| `last_download_duration_ms` | INTEGER | Time spent fetching XML file |
| `last_index_duration_ms` | INTEGER | Time the guide index took to take in the last import: the swap from staging, the search index rebuild and the vacuum. A run that imports several sources indexes them once, so each gets the same time. 0 until the next import after `MIGRATION_20_21`. Local, never synced (added v21) |
| `last_content_sha256` | TEXT | SHA-256 of the last ingested payload, decompressed for `.gz` sources. Null = never hashed (added v10) |
| `etag` | TEXT | `ETag` from the last download, sent back as `If-None-Match` (added v10) |
| `last_modified_header` | TEXT | `Last-Modified` from the last download, sent back as `If-Modified-Since` (added v10) |
| `source_key` | TEXT (unique) | Random UUID naming the source in live sync, like `providers.providerKey`. Backfilled by `MIGRATION_13_14` (added v14) |
| `refresh_interval_hours` | INTEGER (nullable) | The source's own auto-refresh interval in hours, `-1` = off. Synced. Null = not set: rows from before v16 (`MIGRATION_15_16` adds the column with no default) and rows received from an older app version. A not-set row uses the retired device-wide interval (`epg_auto_refresh` / `epg_refresh_interval`, §5) until the one-time copy (`epg_refresh_interval_copied_v1`) fills it. The copy fills only null rows, with the sync triggers silenced. Sources added on v16 start at 24 (added v16) |
| `last_failed_at_ms` | INTEGER (nullable) | Time of the last failed refresh (`EpgSourceDao.markError`). Null after a success (`markIngested`, `markUnchanged`) or an ingest reset. `MIGRATION_17_18` sets the migration time on rows with an error, which kept no failure time (added v18) |
| `failures_since_success` | INTEGER | Failed refreshes since the last success, 0 after a success or an ingest reset. `MIGRATION_17_18` sets 1 on rows with an error (added v18) |
| `file_utc_offset_minutes` | INTEGER (nullable) | The UTC offset, in minutes, written on every programme start time of the file at the last import (`+0800` = 480, no zone part = 0). Null when the times have more than one offset, or before the first import on v19. Local, never synced (added v19) |
| `applied_utc_offset_minutes` | INTEGER (nullable) | The UTC offset, in minutes, the source's programme times in the guide index were read with: `timezone_offset_hours` × 60 when not 0, else `file_utc_offset_minutes`. `EpgOffsetShift.reconcile` compares it with the offset the source asks for after a save, a live sync change and each import, and moves `epg_programme.start_epoch` / `end_epoch` by the difference. When one of the two is null it drops the validators so the next refresh imports again. `MIGRATION_18_19` sets `timezone_offset_hours` × 60 on rows with an offset, null on the others. Local, never synced (added v19) |

**Index:** `index_epg_source_source_key` (unique) on `(source_key)`. Until v20 a `provider_id` column
(with `index_epg_source_provider_id`) named the one media source of each row: a guide added for
several sources was one row per source. The media sources are now in `epg_source_provider`.

Migration 19 → 20 (`MIGRATION_19_20`, from the one guide source per URL plan). The rows of one
hand-added guide become one row, as `GuideMerge` says. Rows belong to one guide when
`GuideUrls.matchKey` gives the same URL: the case of the scheme and host, a default port and a
trailing `/` do not count. The row with the newest import keeps its id, guide index rows, stats,
validators and offsets. The guide takes the lowest `source_key` and that row's label, the offset
edited last (highest `sync_version.hlc`), and the shortest refresh interval that is on. It is on
when one copy was on, and it is linked to the sources whose copy was on. Each source's automatic
Xtream guide stays its own row. So does a row whose source is gone: it has no link, and Shrink
Database deletes it. The table is built again without `provider_id`, with the sync triggers held
off, so nothing is queued. At the next start, the startup step `EpgIndexer.purgeOrphanedSources`
deletes the guide index rows of the merged copies.

### Table: `epg_source_provider` (added v20)
| Column | Type | Description |
|--------|------|-------------|
| `source_id` | INTEGER (PK) | The guide source (`epg_source.id`) |
| `provider_id` | INTEGER (PK) | A media source (`providers.id`) that reads it |
| `linked_at_ms` | INTEGER | When the link was made. The first link (lowest, then `provider_id`) names the guide's source for older builds in live sync |

**Index:** `index_epg_source_provider_provider_id` on `(provider_id)`. No foreign keys: deleting a
source unlinks it from a guide another source still reads, and deletes a guide only it read, with
its guide index rows (`ProviderRepository.deleteProviderEpgSources`). Shrink Database deletes links
to sources that are gone, then guide sources with no link.

### Table: `epg_source_alias` (added v20)
| Column | Type | Description |
|--------|------|-------------|
| `alias_key` | TEXT (PK) | Another live sync key of a guide source: a merged copy's `source_key` |
| `source_id` | INTEGER | The guide source it names |
| `provider_id` | INTEGER (nullable) | With a source: an older build's row for that (guide, source) pair. Null: the same guide under another key |

**Index:** `index_epg_source_alias_source_id` on `(source_id)`. Deleted with its guide source.

Live sync reads an incoming `epg_source` record whose key is an alias as a change to the guide
(`SyncApplier.applyEpgSource`). With a source, the fields go to the guide and that source's link is
added. A deletion removes that link, and the guide too when no link is left. Without a source, the
record is the guide. The last writer wins on the newer of the alias key's and the guide key's
`sync_version`. The applier adds an alias when a record names a guide that is here under a key the
server knows already: the same URL by `GuideUrls.matchKey`, or the source's automatic guide. An
alias key is never sent as a record of its own. `EpgSourceDao.deleteGuide` removes every alias of
the guide, and `EpgSourceDao.unlink` removes the aliases of that source. Each records an
`epg_source` tombstone for the alias key, so that an older build deletes its copy. The tombstone has
`deletedAt` = 0, and `sync_tombstone_insert` stamps and queues it. This does not happen while
`applying` is set, because the device that made the change sends them.

`last_content_sha256`, `etag` and `last_modified_header` drive refresh change detection (see
`docs/developer/EPG_GUIDE.md` → "Change Detection"). Whenever the guide index is destroyed,
`EpgSourceDao.resetAllIngestionState()` clears them with the other ingest bookkeeping, the failure
time and count too.

### Tables: `sync_version` (v15; `sync_outbox` in v14), `sync_clock` (added v14)
The `providers.db` counterparts of the `xtream_v2.db` tables (§3). `sync_version` holds the sync
version of every synced key: the clock of its latest change, local or received, which the merge
compares an incoming record against. `pending` = 1 marks local changes not yet sent. The columns are
`kind` (`provider`, `profile`, `epg_source`, `provider_login`, `category_filters`, `setting`),
`profileId` (the profile for per-person kinds, `shared` otherwise), `itemKey` (`providerKey`,
profile id, `source_key` or setting key), `hlc` and `pending`. The primary key is
`(kind, profileId, itemKey)`, with an index on `(pending, hlc)`. `sync_clock` is this database's
one-row hybrid logical clock plus the `applying` flag. Deleting a provider removes the entries of its
logins and filters. Deleting a profile removes its entries. Their tombstones cover them.

### Sync Triggers (v14, Installed on Every Open)
`SettingsSyncTriggers.install` installs them in `onOpen`. Each trigger ticks `sync_clock` and writes
the key into `sync_version` as pending in the writing transaction, unless `applying` is set. Updates
count only when a synced column changes, so sync statistics, activation and EPG ingestion
bookkeeping are never queued.

| Trigger | Fires on | Queues |
|---|---|---|
| `sync_providers_insert` / `_update` | insert; update changing `name`, `url`, `username`, `type`, `config` or `providerSettings`. Both skip a row with `type = 'LOCAL'` (device-only, see `MediaProviderFactory.isDeviceOnly`) | `provider` |
| `sync_profiles_insert` / `_update` | insert; update changing `name` or `colorIndex` | `profile` |
| `sync_epg_source_insert` / `_update` | insert; update changing `url`, `label`, `timezone_offset_hours` or `refresh_interval_hours` (`enabled` until 2026-11-13: each device keeps its own on/off state; `provider_id` until v20) | `epg_source` |
| `sync_epg_source_provider_insert` / `_delete` (v20) | a link added or removed, while its guide source exists | the guide source's `epg_source` key |
| `sync_epg_source_delete` | delete | records an `epg_source` tombstone (which queues it) |
| none (v20, in `EpgSourceDao.deleteGuide` / `unlink`) | an alias removed with its guide or its link | records an `epg_source` tombstone for the alias key, unless `applying` is set |
| `sync_tombstone_insert` | a new `sync_tombstone` row | the tombstone's kind. Stamps `deletedAt` when it is 0 |

Values kept in SharedPreferences are queued by `SettingsSyncQueue` instead, just after they are
written, with no shared transaction:

- provider passwords (`provider`), a Jellyfin source's login too
- A `LOCAL` source's own records are never sent. A `profile_source:<providerKey>` setting of one may be queued, but `LocalRecords` drops it when the batch is built. Deleting the source takes its key out of every profile's sources and out of the queue (`ProviderRepository.deleteProvider`), so it cannot be seeded later.
- category filters (`category_filters`)
- the synced settings (`setting`):
  - `theme_id` and `ui_style_id`, per profile. A device-wide `theme_id` record from an older build,
    with profile `shared`, is ignored.
  - `admin`, per profile. A `dev_mode` record from an older build is applied to it, but `dev_mode`
    is no longer sent.
  - `child_profile`, `nerd_mode` and `autoplay_next_episode`, per profile
  - `audio_language`, `subtitle_language` and `subtitles_other_audio_only`, per profile. A received
    language is dropped unless it is blank, `off` for subtitles, or 2 to 3 lower-case letters.
  - `pin_hash`, per profile. A removed PIN is sent as blank.
  - `ui_theme_id`, `poster_backdrop`, `accent_id`, `ui_language` and `charts_show_missing`, per
    profile. A blank `accent_id` is dropped. A blank `ui_language` means follow the device, and any
    other value that is not `en`, `fr` or `mg` is dropped.
  - `tmdb_api_key`, shared. The key lives in `tmdb_secure_key` (§6).
  - the five Parental Controls lists (`parental_*`), one shared record per list
  - each live sync device's name, one shared record per device: `device_name:<deviceId>` = the
    name, or "" for its server name (the model). It is stored under the same key in `app_settings`.
  - each live sync device's build, one shared record per device: `device_build:<deviceId>` = a JSON
    `DeviceBuild` (version, build type, Android release), stored the same way
  - each live sync device's report, one shared record per device: `device_report:<deviceId>` = a
    JSON `DeviceReport`, stored the same way. The report is a masked summary of the device's recent
    crashes, ANRs, system kills and errors, at most 12,000 characters. A value over 16,000
    characters is not kept.
  - each profile's sources, one record per source: `profile_source:<providerKey>` = true / false,
    per profile. The last writer wins per source, so edits to different sources on two devices both
    survive. A whole-list `profile_sources` record from an earlier build is ignored.

The retired guide auto-refresh keys (`epg_auto_refresh`, `epg_refresh_time`,
`epg_refresh_interval`, §5) are no longer synced. When they come from an older app version, they
are ignored.

---

## 2. EPG Index Database (`epg_index.db`)
**Version:** 21

Indexed Electronic Programme Guide data from XMLTV sources. It uses FTS4 for fast schedule search. This database is derived data. Unlike `xtream_v2.db`, it holds no durable user data, so a schema change builds it again empty and every guide source downloads again. There is no migration. Before Room opens the file, `EpgIndexDatabase.deleteIfOlder` reads its version (framework SQLite, read-only). When the version is older than 21, it deletes the file, its `-wal` first. The new file then gets 4 KB pages (`seedPageSize`). `fallbackToDestructiveMigration(true)` covers any other version jump: Room drops every table, the unmanaged `epg_fts_progress` too. After either, `EpgIndexer.initialize` clears the stale flag and calls `EpgSourceDao.resetAllIngestionState`, as Clear All Data does. So every enabled guide source is due at once, and no validator (ETag, content hash) skips its download (the guide database footprint plan). Each rebuild of the search index, and each swap, first deletes the programmes that ended more than 8 days ago (`EpgIndexer.KEEP_ENDED_SECONDS`), then deletes the texts that no programme uses.

Since v21 (the guide database footprint plan), the title, description and category of the airings are stored once per guide source, in `epg_text`. Each airing keeps a text id and its channel's number in place of the text and the channel id. Programmes on a channel that the guide does not list are not stored. On a TV guide of 2 sources, 9,853 channels and 486,868 programmes, the file went from 238 MB to 129 MB, measured on the JVM (`docs/developer/EPG_INDEX_STORAGE.md` §11).

Opened through Requery's SQLite, in WAL mode. Its PRAGMAs, page size and space reclaim are in
`docs/developer/EPG_INDEX_STORAGE.md`. How the staging tables and the swap are used is in
`docs/developer/EPG_GUIDE.md` → "The EPG Index". Times are Unix epoch seconds.

### Table: `epg_channel`
| Column | Type | Description |
|--------|------|-------------|
| `xmltv_id` | TEXT (PK) | Unique channel ID from XMLTV (composite PK with `source_id`) |
| `source_id` | INTEGER (PK) | Originating source ID (composite PK with `xmltv_id`) |
| `display_name` | TEXT | Channel name |
| `icon_url` | TEXT | URL to channel logo |
| `channel_ref` | INTEGER | The channel's number in its guide source, which its programmes keep (added v21). The import gives it (`ChannelRefs`): a direct import keeps the numbers the table has for the source and gives the next free number to a new channel id. A staged import numbers its staging rows, and the swap moves channels and programmes together |
| `xmltv_id_lower` | TEXT | `xmltv_id` in lower case (Kotlin `lowercase()`, so letters such as Ä too, which SQLite's `lower()` and `NOCASE` leave). Written when the guide is indexed (added v19) |
| `name_normalized` | TEXT | `display_name` through `ChannelNameNormalizer` (no language prefix, quality word, country code, superscript or accent; NFKC, lower case, then the letters and digits of every script, `\p{L}` and `\p{N}`; can be empty). Written when the guide is indexed (added v19). A change to the normaliser needs a new schema version (the guide downloads again), and a new channel index key rule (§7) |

**Indices:** `idx_channel_ref` on `(source_id, channel_ref)`, UNIQUE, added in v21 in place of `idx_channel_source`. It leads with the source, so it also serves the per-source deletes. `idx_channel_id_lower` on `(xmltv_id_lower)` and `idx_channel_name_norm` on `(name_normalized, display_name)` were added in v19. These two serve the guide channel match (`GuideChannelLookup`) of the TV Guide, now playing and Search the guide. Each level is one lookup for the channels asked for, not a read of every guide channel. When several guide channels have the same key, the order `(source_id, rowid)` decides, as the in-memory maps before v19 did. The contains level scans `idx_channel_name_norm`, which is narrower than the table.

### Table: `epg_channel_staging`
Mirrors `epg_channel`, with the same columns, `channel_ref` too, which the swap copies. It has no match key index. Ingestion writes to it when staging is on, so the live `epg_channel` table stays queryable until the swap promotes the staged rows.

**Index (added v17):** `idx_channel_staging_source` on `(source_id)`. It backs the per-source staging queries of `EpgIndexDao` (`clearStagingChannelsForSources`, `transferChannelsFromStaging`, `getStagingChannelRefs`), because `source_id` is the second column of the primary key, not the leading one.

### Table: `epg_programme`
One airing. It stores no text and no channel id of its own (v21).

| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Auto-generated ID (`AUTOINCREMENT`: a direct import finds the rows it did not write again by id) |
| `source_id` | INTEGER | Reference to `epg_source.id` in Settings DB |
| `channel_ref` | INTEGER | The channel: the `epg_channel` row with the same `source_id` and `channel_ref` |
| `text_id` | INTEGER | The title, description and category: `epg_text.id` |
| `start_epoch` | INTEGER | Start time (Unix epoch) |
| `end_epoch` | INTEGER | End time (Unix epoch) |

**Indices (3):** `idx_programme_dedup` (source_id, channel_ref, start_epoch), UNIQUE, serves every channel lookup. It leads with the source, so it also serves every per-source read and delete, and v21 dropped `idx_programme_source`. `idx_programme_end` is on (end_epoch). `idx_programme_text` (text_id), added in v21, goes from a text that the search index finds to its airings, and serves the check for unused texts. A direct import drops `idx_programme_end` for its run. The other two stay.

Every read joins the channel (`c.source_id = p.source_id AND c.channel_ref = p.channel_ref`) and the text (`t.id = p.text_id`). `CROSS JOIN` fixes the order where SQLite could otherwise read every airing first. The TV Guide page, now and next, and the sports lookup start from the asked channels (`SEARCH c USING INDEX sqlite_autoindex_epg_channel_1`, then `SEARCH p USING INDEX idx_programme_dedup (source_id=? AND channel_ref=? AND start_epoch<?)`). Search starts from the search index (`SCAN f VIRTUAL TABLE`, then `SEARCH p2 USING INDEX idx_programme_text`). `GuideQueryPlanTest` checks that no guide query scans `epg_programme`.

### Table: `epg_programme_staging`
Mirrors `epg_programme`, with the same columns. A `text_id` above 0 is a live text. Below 0, it is the staging text `-text_id` in `epg_text_staging`, which the swap gives a live id.

**Index:** `idx_programme_staging_dedup` (source_id, channel_ref, start_epoch), UNIQUE. It leads with the source, so v21 dropped `idx_programme_staging_source`.

### Table: `epg_text` (added v21)
The title, description and category of airings, each distinct text once per guide source. Removing or clearing a source deletes its texts with it.

| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Auto-generated ID (`AUTOINCREMENT`: an id is never given twice, so an index entry left by a delete cannot match a new text) |
| `source_id` | INTEGER | Reference to `epg_source.id` in Settings DB |
| `hash` | INTEGER | `GuideTexts.hash(title, description, category)`, 32 bits: the lookup key. Two texts can have the same hash. A lookup also compares the three columns |
| `title` | TEXT | Programme title |
| `title_lowercase` | TEXT | Lowercase title (Kotlin `lowercase(Locale.ROOT)`), for the title search while the search index is stale |
| `description` | TEXT | Programme description |
| `category` | TEXT | Programme genre/category (the sports match and the search results read it) |

**Index:** `idx_text_hash` on `(source_id, hash)`.

An import finds each airing's text with `idx_text_hash` (`GuideTexts.idOf`): a text that the source has already, live or staged, else a new one. A refresh therefore adds only the texts that changed. After each refresh, a text that no programme uses is deleted. A programme here is a live one, or a staged one of its source. On the incremental path the texts go in batches with their search index entries (`IncrementalFts.cleanBatch`). Before a full rebuild they go as rows only (`EpgIndexDao.deleteUnusedTexts`). The texts of a source with staging programmes stay, as those programmes can use a live text.

### Table: `epg_text_staging` (added v21)
Mirrors `epg_text`: the texts that a staged import found and its source does not have yet. The swap moves them to `epg_text` with the id `boundary + id`, where `boundary` is the highest text id given so far (`sqlite_sequence`), and turns the programmes' negative `text_id` into those ids.

**Index:** `idx_text_staging_hash` on `(source_id, hash)`.

### Virtual Table: `epg_text_fts` (FTS4, added v21)
Full-text search over the texts: one entry per text, not per airing. It replaces `epg_programme_fts`.
The content entity is `EpgTextEntity` (external content). The columns are `title` and
`description`. Descriptions stay in the index, a user decision. The tokenizer is `unicode61`. The
option `matchinfo=fts3` leaves out the `_docsize` table, which only `matchinfo()` and ranking read,
and search uses neither. Prefix (`word*`) and phrase (`"two words"`) queries work as before.

### Table: `epg_index_metadata`
| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Always 1 |
| `file_size_bytes` | INTEGER | Always written as 0 (left from the single-file index) |
| `file_last_modified_ms`| INTEGER | Always written as 0 |
| `indexed_at_ms` | INTEGER | When the last FTS rebuild (swap, rebuild or purge) committed. Restored as `EpgIndexState.Indexed.indexedAtMs` at start. The parsed-EPG cache is keyed on it |
| `channel_count` | INTEGER | `epg_channel` rows at that time |
| `programme_count` | INTEGER | `epg_programme` rows at that time. 0 or no row means "not indexed" at start (unless the tables hold rows, which repairs it) |
| `timezone_offset_hours`| INTEGER | Always written as 0 (default 0). Offsets are per source, on `epg_source` |

### Table: `epg_fts_progress`
Room does not manage this table (`IncrementalFts`). It has one row (`id` = 1) while an incremental
index update runs: `phase` (ADD, CLEAN or MERGE), `source_ids`, `cursor` (the last text id done)
and `boundary` (the highest text id before the swap). The swap writes it in its own transaction.
Each batch commits its work and this row in one transaction, so a batch never runs twice: an FTS4
entry added or deleted twice damages the index. A staged refresh with a clean index updates the
index in these batches (`swapAndIndexIncrementally`). Only a stale index gets the full rebuild.

---

## 3. Xtream Cache Database (`xtream_v2.db`)
**Version:** 34

**Never dropped for a missing migration.** `fallbackToDestructiveMigrationFrom(1..6)` only: those
versions from before `MIGRATION_7_8` held rebuildable catalogue alone. Every later version holds user
data (`watch_state`, `favorite_state`, sync versions and tombstones), so every version jump needs a
real `Migration`. A file *newer* than the build, when an older APK is installed over a newer one, is
renamed to `xtream_v2.db.v<N>.bak` before Room opens. Its `-wal`/`-shm` files go with it, and only
the latest set is kept. The app then starts with an empty database, and the crash log records the
event (Settings → About → Logs).

Persistent cache for Xtream Codes API metadata for offline browsing, plus the durable `watch_state`
and `favorite_state` tables.

Migration history:

- v10 added FTS4 search tables for streams and series.
- v11 added `excluded` flags and indexes.
- v12 added TMDB detail fields.
- v13 added the `xtream_epg_cache` table.
- v14 added `plotFetchedAt` for TMDB synopses.
- v15 added `watch_state` and an index on `xtream_streams(providerId, tmdbId)`.
- v16 added `favorite_state`.
- v17 added `posterPath` on `xtream_streams` and `xtream_series`, to cache TMDB poster art.
- v18 added indices on `xtream_series(providerId, tmdbId)` and
  `xtream_episodes(providerId, season, episodeNum)` for the TMDB sibling-dedup joins below. Neither
  table had a covering index for them.
- v19 added `xtream_series.episodesFetchedAt`, a stored freshness stamp. With it, a series detail
  screen can skip the network round trip for its episode list while the stored copy is fresh (see
  the column below).
- v20 added `profileId` to the primary key of `watch_state` and `favorite_state`. It built both
  tables again and gave every existing row to the `default` profile. See the live sync plan → User
  profiles.
- v21 added `sync_tombstone` for live sync.
- v22 added `sync_outbox` and `sync_clock`, filled by triggers.
- v23 turned `sync_outbox` into `sync_version`.
- v24 dropped the indexes on the stream and series `excluded` flags, which are no longer used. Items
  follow their category's flag at query time. See the fast profile switch plan.
- v25 added `allowed` and an index on `(providerId, allowed)` to `xtream_streams` and
  `xtream_series`. A Parental controls exception lets a child see a film or series in a hidden
  category. See the parental controls plan.
- v26 added `wanted_title` (a profile's Wanted list) and `tmdbId` on `favorite_state`. See the
  wanted titles plan.
- v27 added the ask-once answer and release data to `wanted_title`. See the wishlist ux plan.
- v28 added `facts` to `xtream_streams` and `xtream_series`, and cleared their `detailFetchedAt` and
  `xtream_series.episodesFetchedAt`, so that the next open of each film or show fetches its facts
  once.
- v29 added `followed_sport`, the teams and leagues a profile follows. See the sports teams plan.
- v30 added `game_reminder`, the game reminders, local only. See the same plan.
- v31 added `tags` on `favorite_state`. See the favourite tags plan.
- v32 added `new_episode`, the new episodes of followed shows, local only. See the new episode
  alerts plan.
- v33 added `serverItemId` on `xtream_streams`, `xtream_series` and `xtream_episodes`: nullable, no
  default, no index. The step is three `ADD COLUMN`s and writes no row. A Jellyfin source's films,
  shows and episodes are stored here too. See the Jellyfin merge plan and "Jellyfin rows" below.
- v34 dropped the indexes `xtream_streams (providerId, type)` and `xtream_series (providerId)`,
  which start other indexes, and added `catalogue_image_prefix`. Image addresses are stored without
  their source's common start (see "Image addresses (v34)" below). The step writes no row.

**Image addresses (v34).** `xtream_streams.streamIcon`, `xtream_series.cover` and
`xtream_series.backdropPath` are stored without the common start of their source and kind (`LIVE`,
`VOD`, `COVER`, `BACKDROP`). `catalogue_image_prefix` holds that start once. The character U+0001
stands in place of each copy of the start (`replace(address, prefix, char(1))`). An address without
the start, or written while the kind has none, is stored whole. The DAO queries join the start back
(`CatalogueImagePrefix.STREAM_COLUMNS`, `SERIES_COLUMNS`), and `insertAll` takes it out, so every
reader and writer sees whole addresses. A raw query must do the same. The start is the one that
saves the most bytes on a sample of 1,000 addresses: of the starts that end with `/`, the highest
(count) × (length − 1). A source's first write of a kind with at least 50 addresses chooses it.
Each full catalogue sync offers its own best start, which takes the place of the stored one only
when the stored one saves less than 3/4 of it. After each sync of a source,
`CatalogueImageCompaction` rewrites the rows that a new or changed start leaves. When the start
changes, it first writes the marked rows back to whole addresses. Then it moves every row of a
pending kind to the end of its table, with the marker in place, 1,000 rows per commit. A moved row
gets a new rowid, and the search index follows through its triggers. Rows rewritten in place keep
their pages, so they are moved: on the TV emulator's 327 MB catalogue (727,000 rows) this gave
277 MB in about 20 s on a desktop JVM, with an 11 MB WAL peak.

**Jellyfin rows (v33).** `JellyfinCatalogueSync` copies a Jellyfin source's films (`xtream_streams`,
`type` = `VOD`), shows (`xtream_series`), every episode (`xtream_episodes`) and its film and show
libraries (`xtream_categories`, `categoryId` = the library id) into these tables. A mixed library
is in both `VOD` and `SERIES`. `serverItemId` holds the Jellyfin item id, with no dashes and in
lower case. It is null on every Xtream row. The integer key (`streamId`, `seriesId`, or the episode
`id` as decimal text) is the item's local id (`JellyfinLocalIds`): the first 8 hex digits of the
Jellyfin id, AND 0x7FFFFFFF, never 0, the same on every device. When two items give the same value,
an item takes the first of the 8 slots from that value on that holds it already, else the first
free one. The slots are read by primary key, as `serverItemId` has no index. `contentHash` is a hash
of the row that the sync wrote, so an unchanged item is not written again. Image URLs carry no
`api_key`.

Every connection also gets `PRAGMA synchronous = NORMAL` and `PRAGMA journal_size_limit = 10485760`
(10 MB) on open. These came with v18, with no schema change. With FULL, SQLite syncs every
transaction to disk, which keeps it safe from an OS-level crash. An app crash does not need this.
NORMAL gives up that sync for throughput under WAL. `journal_size_limit` caps the size of the WAL
file after a checkpoint, so that it does not grow without limit across the frequent syncs of this
catalogue.

Despite the file name, `watch_state` and `favorite_state` are not only for Xtream.
`MediaRepository` backs Xtream, SMB, Local and Remote M3U through them. They live here because
`MediaRepository` already owns this database. Jellyfin is out of scope, because it keeps this state
on the server.

### Table: `xtream_categories`
| Column | Type | Description |
|--------|------|-------------|
| `categoryId` | TEXT (PK) | Provider category ID |
| `providerId` | INTEGER (PK)| Foreign key to `providers.id` |
| `type` | TEXT (PK) | `LIVE`, `VOD`, or `SERIES` |
| `categoryName` | TEXT | Display name |
| `parentId` | INTEGER | Parent category reference |
| `contentHash` | INTEGER | For stale data detection |
| `excluded` | INTEGER | Category exclusion flag for this device's active profile (added v11). Since v24 the only exclusion flag read: streams and series in an excluded category are hidden by the queries, except those with `allowed` = 1 (v25). An excluded film or series category with such an item still shows, with only those items |

**Indices:** `(providerId, type)`, `(providerId, type, excluded)`

### Table: `xtream_streams`
| Column | Type | Description |
|--------|------|-------------|
| `streamId` | INTEGER (PK)| Provider stream ID |
| `providerId` | INTEGER (PK)| Foreign key to `providers.id` |
| `type` | TEXT (PK) | `LIVE` or `VOD` |
| `num` | INTEGER | Provider-supplied ordering number |
| `name` | TEXT | Stream name |
| `categoryId` | TEXT | Foreign key to `xtream_categories` |
| `streamIcon` | TEXT | Thumbnail URL, without its source's common start since v34 (see "Image addresses (v34)" above) |
| `epgChannelId` | TEXT | External EPG reference |
| `streamType` | TEXT | Protocol hint |
| `added` | TEXT | Timestamp from provider |
| `customSid` | TEXT | Provider custom SID passthrough |
| `directSource` | TEXT | Direct source URL override from provider |
| `tvArchive` | INTEGER | Boolean (0/1) for catch-up support |
| `tvArchiveDuration` | INTEGER | Catch-up window in days |
| `contentHash` | INTEGER | Catalogue fields hash. A sync rewrites the row only when it changes. Excludes `num` (list position). A rewrite keeps the detail-cache columns |
| `description` | TEXT | Enriched VOD plot/summary |
| `cast` | TEXT | Comma-separated cast members |
| `director` | TEXT | Director name |
| `genre` | TEXT | Genre string |
| `releaseDate` | TEXT | Release date |
| `rating` | TEXT | Content rating |
| `duration` | TEXT | Runtime |
| `youtubeTrailer` | TEXT | YouTube video ID |
| `excluded` | INTEGER | Unused since v24 (visibility follows the category). Kept: no migration drops it |
| `contentRating` | TEXT | Age/content classification rating (added v12) |
| `tmdbId` | TEXT | Sourced TMDB ID (added v12) |
| `containerExtension` | TEXT | Extension (e.g. `mp4`, `mkv`) (added v12) |
| `detailFetchedAt` | INTEGER | Timestamp of detail cache fetch (added v12) |
| `posterPath` | TEXT | Sourced TMDB poster path (added v17) |
| `facts` | TEXT? | `TitleFacts` as JSON: countries, original title and language, spoken languages, studios, tagline, from TMDB's details call, else the panel's `country` (added v28). Written with the detail cache, kept by a catalogue rewrite |
| `allowed` | INTEGER | 1: a Parental controls exception lets a child see this film although its category is excluded (added v25, default 0). Set by `XtreamCategoryExclusionSync` for this device's active profile, a child one only. Never on a live channel or in an adult category. A sync that rewrites the row resets it, and the recompute after the sync sets it again |
| `serverItemId` | TEXT? | The Jellyfin item id of a Jellyfin source's film, no dashes, lower case (added v33). Null for Xtream. `streamId` is then its local id (see "Jellyfin rows" above). No index: read back by primary key |

**Indices:** `(categoryId, providerId)`, `(providerId, type, categoryId)`, `(providerId, tmdbId)` (added v15, for TMDB sibling dedup), `(providerId, allowed)` (added v25). `(providerId, type, categoryId, excluded)` was dropped in v24, `(providerId, type)` in v34 (`(providerId, type, categoryId)` serves the same queries)

### Table: `xtream_series`
| Column | Type | Description |
|--------|------|-------------|
| `seriesId` | INTEGER (PK)| Provider series ID |
| `providerId` | INTEGER (PK)| Foreign key to `providers.id` |
| `num` | INTEGER | Provider-supplied ordering number |
| `name` | TEXT | Series title |
| `categoryId` | TEXT | Foreign key to `xtream_categories` |
| `cover` | TEXT | Poster URL, without its source's common start since v34 |
| `plot` | TEXT | Series summary |
| `cast` | TEXT | Cast members |
| `director` | TEXT | Director info |
| `genre` | TEXT | Genre string |
| `releaseDate` | TEXT | Launch date |
| `lastModified` | TEXT | Provider last-modified stamp |
| `rating` | TEXT | Content rating |
| `rating5based` | REAL | Numerical score |
| `youtubeTrailer` | TEXT | YouTube video ID |
| `episodeRunTime` | TEXT | Nominal episode runtime |
| `backdropPath` | TEXT | Comma-separated backdrop URLs, each without its source's common start since v34 |
| `contentHash` | INTEGER | Catalogue fields hash. A sync rewrites the row only when it changes. Excludes `num` (list position). A rewrite keeps the detail-cache columns but clears `episodesFetchedAt` |
| `excluded` | INTEGER | Unused since v24 (visibility follows the category). Kept: no migration drops it |
| `contentRating` | TEXT | Age/content classification rating (added v12) |
| `tmdbId` | TEXT | Sourced TMDB ID (added v12) |
| `detailFetchedAt` | INTEGER | Timestamp of detail cache fetch (added v12) |
| `posterPath` | TEXT | Sourced TMDB poster path (added v17) |
| `facts` | TEXT? | As `xtream_streams.facts`, for a show: also its networks, creators, status and TMDB's season and episode counts (added v28) |
| `episodesFetchedAt` | INTEGER | Timestamp episodes were last fetched/persisted for this series. Backs the episode-list cache in `XtreamMediaProvider.getSeriesDetail` (30 days; cleared by a catalogue sync when the series changes; added v19) |
| `allowed` | INTEGER | As `xtream_streams.allowed`, for series (added v25, default 0) |
| `serverItemId` | TEXT? | As `xtream_streams.serverItemId`, for a show (added v33) |

**Indices:** `(categoryId, providerId)`, `(providerId, tmdbId)` (added v18, for the TMDB sibling-dedup joins below), `(providerId, allowed)` (added v25). `(providerId, categoryId, excluded)` was dropped in v24, `(providerId)` in v34 (the two indexes that start with `providerId` serve its queries)

### Table: `xtream_episodes`
| Column | Type | Description |
|--------|------|-------------|
| `id` | TEXT (PK) | Xtream episode ID |
| `providerId` | INTEGER (PK)| Foreign key to `providers.id` |
| `seriesId` | INTEGER | Foreign key to `xtream_series.seriesId` |
| `season` | INTEGER | Season number |
| `episodeNum` | INTEGER | Episode number |
| `title` | TEXT | Episode title |
| `containerExtension` | TEXT | Extension (e.g. `mp4`, `mkv`) |
| `overview` | TEXT | Episode plot summary |
| `plot` | TEXT | Extended plot summary (added v9) |
| `airDate` | TEXT | Original air date (added v9) |
| `duration` | TEXT | Runtime as reported by provider (`HH:MM:SS`) |
| `durationSecs` | INTEGER | Runtime in seconds (added v9) |
| `bitrate` | INTEGER | Encoded bitrate (added v9) |
| `rating` | TEXT | Episode rating |
| `movieImage` | TEXT | Episode still/thumbnail URL |
| `tmdbId` | TEXT | TMDB identifier, used for synopsis enrichment (added v9) |
| `plotFetchedAt` | INTEGER | Timestamp of TMDB synopsis fetch (added v14) |
| `contentHash` | INTEGER | For stale data detection |
| `serverItemId` | TEXT? | As `xtream_streams.serverItemId`, for an episode (added v33). `id` is then its local id as text and `seriesId` its show's local id |

**Indices:** `(seriesId, providerId)`, `(providerId)`, `(providerId, season, episodeNum)` (added v18, for the sibling-episode joins below)

### Table: `catalogue_image_prefix` (added v34)
The common start of each source's image addresses of one kind. See "Image addresses (v34)" above.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | Foreign key to `providers.id` |
| `kind` | TEXT (PK) | `LIVE` or `VOD` (`xtream_streams.streamIcon` of that type), `COVER` or `BACKDROP` (`xtream_series.cover`, `.backdropPath`) |
| `prefix` | TEXT | What U+0001 stands for in the rows of this kind. Never replaced while rows use it |
| `nextPrefix` | TEXT? | A start that saves more, found by a full sync. While it is set, rows are written whole and `CatalogueImageCompaction` writes the marked rows back whole. Then it becomes `prefix` |
| `pending` | INTEGER | 1: rows of this kind can still hold `prefix` whole (written before it existed, or before a change). `CatalogueImageCompaction` rewrites them and sets 0 |

**Indices:** the primary key only. Deleted with the source's catalogue (last, after its rows).

### Table: `xtream_epg_cache` (added v13)
Per-stream cache of the source's own EPG (Xtream `get_simple_data_table`), the fallback wherever the
XMLTV index has nothing for a channel. A row is fresh for 6 hours
(`XtreamCacheKeys.EPG_CACHE_EXPIRY_MS`).

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK)| Foreign key to `providers.id` |
| `streamId` | INTEGER (PK)| Provider stream ID |
| `payload` | TEXT | JSON of the app's `EpgResponse`: epoch-second times, decoded titles, `has_archive` (since 2026-10-10; older rows held the panel's raw text times and base64 titles and age out within the 6 hours) |
| `updatedAt` | INTEGER | Timestamp when cached |

### Table: `watch_state` (added v15)
Durable playback position and completion state, kept forever. Replaces the `watch_history_v3`
SharedPreferences blob, which truncated to `providerSettings.watchHistorySize` on every write and
silently evicted anything older. See the watch state durable storage plan.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | Foreign key to `providers.id` |
| `profileId` | TEXT (PK) | Foreign key to `profiles.id` in `providers.db` (added v20) |
| `itemId` | TEXT (PK) | Movie / episode / channel ID |
| `contentType` | TEXT (PK) | `LIVE_TV`, `MOVIES`, or `TV_SHOWS` |
| `itemName` | TEXT | Display name at the time of writing |
| `categoryId` | TEXT | Owning category |
| `positionMs` | INTEGER | Saved playback position |
| `durationMs` | INTEGER | Item duration as known at save time |
| `isCompleted` | INTEGER | Boolean (0/1). Sticky on progress upserts (`MAX(existing, new)`). Only `setWatched(false)` / `setEpisodesWatched(…, false)` clears it |
| `updatedAt` | INTEGER | Last-modified stamp for this row |
| `lastPlayedAt` | INTEGER | Set by playback only. Drives the Recent row. Stays null for a manual watched/unwatched mark |
| `seriesId` | TEXT | Owning series, for episodes |
| `episodeId` | TEXT | Episode ID, for episodes |
| `seriesName` | TEXT | Series display name |
| `episodeExtension` | TEXT | Container extension needed to rebuild the episode URL |
| `audioTrackIndex` | INTEGER | Last selected audio track, restored on replay (series-level fallback) |
| `subtitleTrackIndex` | INTEGER | Last selected subtitle track, restored on replay |

**Indices:** `(providerId, profileId, contentType, lastPlayedAt)`, `(providerId, profileId, seriesId)`

Every read and write is for one provider and one profile, except the TMDB sibling reads below,
which read one profile's completed rows of several providers. Deleting a provider deletes every
profile's rows.

For TMDB dedup, a title cached under several catalogue variants (language/quality) is watched once
and reads as watched everywhere. Films join `xtream_streams` on a shared `tmdbId`. Episodes cannot,
because providers almost never fill the episode-level `tmdbId`. So the episode query is a two-level
join: `xtream_series` finds sibling series by a shared series-level `tmdbId`, then
`xtream_episodes` matches the `(season, episodeNum)` of each sibling. Dedup is Xtream-only by
construction. Other providers have no catalogue table to join against, so they have no dedup.

The siblings come from every Xtream source of the profile's source list (`watchMarkSourceIds` in
`MediaRepository`). A source outside the list, or Jellyfin, reads only its own rows. The completed
rows are read with `providerId IN (:sourceIds)`, and only the catalogue rows of the reading source
come back, in the categories it shows. An episode with a NULL season or `episodeNum = 0` never
matches: the panel sent none. The reads write nothing, and a watched mark writes only the row of
the pressed source. An unwatched mark (`clearGroupCompletion`) clears `isCompleted` on the
completed rows of the whole group in every one of those sources, matched by
`(providerId, itemId) IN (…)`. Positions stay, and the sync triggers queue each changed row. The
queries fix their join order with `CROSS JOIN`, because there are no `ANALYZE` statistics. So each
query drives from the few completed rows or sibling series through existing indexes, and no index
was added.

### Virtual Table: `xtream_streams_fts` (FTS4, added v10)
Full-text search over `xtream_streams.name`. Content table: `xtream_streams`. Tokenizer: `unicode61`.
Room generates the `room_fts_content_sync_xtream_streams_fts_*` triggers (AFTER INSERT/UPDATE,
BEFORE UPDATE/DELETE) for the `@Fts4(contentEntity = ...)` entity. They keep the index in sync on
every insert, update and delete, so no manual rebuild call is needed. Do not add one. A redundant
`INSERT INTO xtream_streams_fts(xtream_streams_fts) VALUES('rebuild')` used to run after every
stream sync. It did again what Room's triggers already did. On this catalogue's row count, it held
SQLite's single writer connection for 30-60+ seconds and blocked every other write in the app. It
was removed from `XtreamContentManager.syncStreams`.

### Virtual Table: `xtream_series_fts` (FTS4, added v10)
Full-text search over `xtream_series.name`. Content table: `xtream_series`. Tokenizer: `unicode61`.
It has the same Room-generated trigger sync as `xtream_streams_fts` above. The redundant post-sync
rebuild was removed from `XtreamContentManager.syncSeries` for the same reason.

---

### Table: `favorite_state` (added v16)
Durable favourites, kept forever. Replaces the `favorites_v2` and `favorite_categories`
SharedPreferences blobs, which were capped at `providerSettings.favoritesMaxSize` (default 100) and
truncated on every write, silently evicting the oldest entry. See
the favorites durable storage plan.

One table serves both blobs, and `kind` tells them apart. For `CATEGORY` rows, `itemId` is the
category id and `parentCategoryId` is NULL.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | Foreign key to `providers.id` |
| `profileId` | TEXT (PK) | Foreign key to `profiles.id` in `providers.db` (added v20) |
| `itemId` | TEXT (PK) | Stream ID, or the category ID when `kind = CATEGORY` |
| `contentType` | TEXT (PK) | `LIVE_TV`, `MOVIES`, or `TV_SHOWS` |
| `kind` | TEXT (PK) | `STREAM` or `CATEGORY` |
| `name` | TEXT | Display name at the time of favouriting |
| `parentCategoryId` | TEXT? | The stream's owning category. NULL for `kind = CATEGORY` |
| `createdAt` | INTEGER | When it was favourited. `FavoriteStateDao` returns rows newest first. The favourites lists themselves are sorted by name |
| `tmdbId` | TEXT? | The film's or show's TMDB id, when the catalogue has one (added v26): a favourite whose item the source dropped follows another copy with the same id. Always NULL for live channels and categories. Travels in the sync payload and the export |
| `tags` | TEXT | The profile's tags on a stream favourite (added v31), a JSON list of free-text names such as `["News","Sat, Sun"]`. `[]` (the default) when it has none, and always for categories. The profile's tag list is the names in use on its favourites across every provider: there is no tag table. Re-favouriting keeps the tags. Travels in the sync payload and the export |

**Index:** `(providerId, profileId, kind, contentType, createdAt)`

There is no cap. Rows are only inserted and deleted, and nothing truncates the table.
`MediaRepository` still serves reads from an in-memory snapshot of this table, because Compose calls
`isFavorite()` synchronously during composition. `setProvider()` fills the snapshot and runs on
`Dispatchers.IO`.

### Table: `wanted_title` (added v26)
A profile's Wanted list: films and shows from TMDB the user wants, whether or not a source has
them. Per profile and not per provider, because a wanted title belongs to no source. See
the wanted titles plan.

| Column | Type | Description |
|--------|------|-------------|
| `profileId` | TEXT (PK) | The owner profile |
| `contentType` | TEXT (PK) | `MOVIES` or `TV_SHOWS` |
| `tmdbId` | TEXT (PK) | The TMDB id |
| `title` | TEXT | TMDB title in the app language, for the card and the title + year match |
| `originalTitle` | TEXT? | TMDB original title, also used by the title + year match |
| `year` | INTEGER? | Release year, or first air year for a show |
| `posterPath` | TEXT? | TMDB poster path |
| `addedAt` | INTEGER | When the user added it |
| `notifiedAt` | INTEGER? | When a banner first said it is available. Only ever set, never cleared |
| `seenAt` | INTEGER? | When the user first opened it while it was available. Only ever set, never cleared |
| `askedAt` | INTEGER? | When the "remove it now you've watched it?" prompt was answered (added v27). Only ever set, so it is asked once on every device |
| `releaseDate` | TEXT? | First release, ISO day, from TMDB (added v27) |
| `digitalDate` | TEXT? | First digital or disc release, ISO day (added v27) |
| `inCinemas` | INTEGER | 1 when TMDB knows a cinema release (added v27) |
| `showStatus` | TEXT? | TMDB's status of a show (`Returning Series`, `Ended`, `In Production`…) (added v27) |
| `releaseCheckedAt` | INTEGER? | When the release data was last read from TMDB (added v27). Refreshed at most once a week, only while no source has the title |

Whether a source has the title is not stored: each device works it out from its own catalogue.
Live sync syncs the table as `wanted`. The release columns stay each device's own, and are kept when
a record arrives. The table is exported with favourites and deleted with its profile.

### Table: `followed_sport` (added v29)
The teams and leagues a profile follows. The Sports section, the Home row and game reminders fetch
games only for these. Per profile and not per provider: a team belongs to no source. See the sports
teams plan.

| Column | Type | Description |
|--------|------|-------------|
| `profileId` | TEXT (PK) | The owner profile |
| `kind` | TEXT (PK) | `TEAM` or `LEAGUE` (`FollowKind.id`) |
| `source` | TEXT (PK) | The sports source the item comes from: `espn`, `nhl` or `mlb` (`SportsSource.id`) |
| `itemId` | TEXT (PK) | The team or league id at that source |
| `league` | TEXT? | A team's league key at its source (ESPN `soccer/eng.1`…). NULL for a league |
| `name` | TEXT | The name the source gives |
| `shortName` | TEXT? | The short name or abbreviation |
| `altNames` | TEXT | The other names the source gives (location, nickname…), as a JSON list of strings. `[]` when none. Used to find the team in guide titles and in other sources |
| `sport` | TEXT | The sport, as the source names it (`soccer`, `basketball`…) |
| `logoUrl` | TEXT? | The logo |
| `createdAt` | INTEGER | When the profile first followed it. Following it again keeps it |

Live sync syncs every column as `followed_sport`. The table is exported with favourites and deleted
with its profile. A row whose kind or source the build does not know, written by a newer build, is
kept and not shown.

### Table: `game_reminder` (added v30)
A profile's game reminders: an alarm rings the device's Reminder Time before the game, 10 minutes by default (`GameReminders`, `AppSettings.reminderLeadMinutes`). Local
only: not synced (no triggers, no tombstones) and not exported. A reminder rings on the device where
it was set. See the sports teams plan → Reminders.

| Column | Type | Description |
|--------|------|-------------|
| `profileId` | TEXT (PK) | The owner profile |
| `source` | TEXT (PK) | The sports source of the game (`SportsSource.id`) |
| `gameId` | TEXT (PK) | The game id at that source. `team:<teamId>` for a team's standing row (below) |
| `startEpoch` | INTEGER | The game's start, UTC seconds. 0 for a team's standing row. Negative (minus the start) for a muted game |
| `homeName` | TEXT | The home team's name (the team's name on a standing row) |
| `awayName` | TEXT? | The away team's name. NULL for an event with one side |
| `competitionName` | TEXT | The competition, as the source names it |
| `teamKey` | TEXT? | `<source>:<teamId>` on the rows of "every game of this team". NULL for a game set on its own |
| `lookupTeam` | TEXT | The team whose schedule has the game, as JSON (`ReminderTeam`: source, id, name, sport, league): the alarm reads that schedule again when it fires, so a moved game rings at its new time |
| `createdAt` | INTEGER | When the reminder was first set (ms) |

**Index:** `(startEpoch)`

A team's bell writes a standing row (`gameId` `team:<teamId>`, `startEpoch` 0), plus one row per
coming game. The standing row is never scheduled, and keeps the choice while the team has no coming
game. When the bell of one game of that team is cleared, the game stays as a muted row, with its
start stored negative and no alarm. So the team's next refresh does not add it again. A reminder is
deleted when it rings, and when its game is over, cancelled or postponed. Every reminder, muted rows
too, is deleted once its start has passed. Reminders are deleted with their profile, and the backup
and restore scripts keep them.

### Table: `new_episode` (added v32)
An episode that a source added to a show that a profile of this device follows. The compare step
(`NewEpisodeCompare`) writes a row. It compares the episode list of the show with the stored
`xtream_episodes` rows. The list comes from the check after a catalogue sync, or from the open of a
show page. A show with no stored list gets its first list as the baseline, with no row. Catalogue
data, local to the device: not synced (no triggers, no tombstones), not exported, not in the backup
and restore scripts. Whether a row is new for a profile is worked out at read time from
`favorite_state` and `watch_state`. The table has no profile. See the new episode alerts plan.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | The source |
| `seriesId` | INTEGER (PK) | The Xtream id of the show |
| `episodeId` | TEXT (PK) | The episode id at the source |
| `season` | INTEGER? | The season number. NULL as in `xtream_episodes` |
| `episodeNum` | INTEGER | The episode number |
| `foundAt` | INTEGER | When the episode was found (ms). The first find stays |

Rows go after 30 days. They also go with their show when the catalogue no longer lists it, when
their episode leaves the source's list, and with the source, through the catalogue tables and the
orphan sweep of `ProviderRepository`.

### Table: `sync_tombstone` (added v21)
Removed favourites and cleared watch histories, kept so that live sync can tell other devices.
Without them, the next device to sync would bring the item back. See the live sync plan →
Deletions (tombstones).

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | The provider, by local id. The sync client sends its `providerKey`. 0 for `wanted` and `followed_sport` (no provider) |
| `profileId` | TEXT (PK) | The profile the favourite, history, Wanted title or followed item belonged to |
| `kind` | TEXT (PK) | `favorite_stream`, `favorite_category`, `watch_clear`, `wanted` (v26) or `followed_sport` (v29) |
| `itemId` | TEXT (PK) | The favourite's `itemId`, the Wanted title's `tmdbId`, or the followed item's `itemId`. Empty for `watch_clear` |
| `contentType` | TEXT (PK) | The favourite's `contentType`. For `followed_sport`, `<kind>:<source>` (`TEAM:espn`). Empty for `watch_clear` |
| `deletedAt` | INTEGER | When it was removed, on the sync clock (v22). For `watch_clear`, every older watch row of that provider and profile is dropped |

**Index:** `(deletedAt)`

`FavoriteStateDao`, `WatchStateDao`, `WantedTitleDao` and `FollowedSportDao` write a row in the same
transaction as the delete, with `deletedAt = 0`. The `sync_tombstone_insert` trigger replaces that
value with the sync clock (v22). Re-adding the same favourite, or restoring it from an export or a
provider copy, removes its tombstone. No tombstone is written for Jellyfin's history, which Jellyfin
keeps on the server. Deleting a provider or profile removes its rows here, because its own tombstone
in `providers.db` covers them. Rows are pruned after 90 days at startup.

### Table: `sync_version` (v23; `sync_outbox` in v22)
The sync version of every synced key. `hlc` is the clock of its latest change, local or received,
which the merge compares an incoming record against (last writer wins). `pending` = 1 marks a local
change not yet sent (the outbox). Only the key is kept: the sync client reads the current row, or
its tombstone, when it sends. So repeated changes to one item collapse into one entry. The key
columns are the same as in `sync_tombstone`, plus `hlc` and `pending`, with an index on
`(pending, hlc)`. `kind` is one of:

- `watch`, `favorite_stream`, `favorite_category` or `watch_clear`
- `wanted` (v26), with `providerId` 0 and the TMDB id as `itemId`
- `followed_sport` (v29), with `providerId` 0, the item's id as `itemId` and `<kind>:<source>` as
  `contentType`
- `track_choice`, a Jellyfin audio and subtitle choice kept in the profile's `media_cache`
  preferences (§4). It has the item's local id as `itemId`, and the content type, or
  `TV_SHOWS:series` for a show, as `contentType`. `SyncVersionDao.queue` queues it, not a trigger,
  and only when the tracks change. The record carries the item's Jellyfin server id (see
  `ServerTrackChoices`).

Deleting a provider or profile removes its entries, because its own tombstone covers them.

### Table: `sync_clock` (added v22)
One row (`id` = 1) with two values. `hlc` is this database's hybrid logical clock in milliseconds.
Each local change moves it to `max(now, hlc + 1)`. `applying` is set while changes received from
another device are written, so that they are not queued straight back.

### Sync Triggers (v22, Installed on Every Open)
Room does not manage these. `XtreamSyncTriggers.install` drops and recreates them in the database's
`onOpen`. So fresh installs, migrations and destructive rebuilds all get them, and an app update
that changes one replaces it. They queue with delete-then-insert, never `INSERT OR REPLACE`:
inside a trigger SQLite applies the conflict rule of the firing statement, and Room's
`@Insert`/`@Update` run as `OR ABORT`. Each trigger ticks `sync_clock` and writes the changed key
into `sync_version` as pending, in the writing transaction, unless `applying` is set:

| Trigger | Fires on | Queues |
|---|---|---|
| `sync_watch_state_insert` / `_update` | any insert/update of `watch_state` | `watch` |
| `sync_favorite_state_insert` / `_update` | any insert/update of `favorite_state` | `favorite_stream` / `favorite_category` |
| `sync_wanted_title_insert` / `_update` | any insert/update of `wanted_title` (v26) | `wanted`, with `providerId` 0 |
| `sync_followed_sport_insert` / `_update` | any insert/update of `followed_sport` (v29) | `followed_sport`, with `providerId` 0 and `<kind>:<source>` as `contentType` |
| `sync_tombstone_insert` | a new `sync_tombstone` row | the tombstone's own kind. Stamps `deletedAt` when it is 0 |

Row deletions fire nothing: a removal is queued through its tombstone, and rows deleted with their
provider or profile are covered by that one's tombstone.

### Catalogue Lifecycle, Orphan Pruning and Compaction
Catalogue entries (`xtream_streams`, `xtream_series`, `xtream_episodes`, `xtream_categories`, `favorite_state`, `xtream_epg_cache`, and `watch_state`) are in `xtream_v2.db`, and the provider entities that own them are in `providers.db`. SQLite cannot enforce foreign key cascades across databases, so deleting a provider in `providers.db` does not purge its rows in `xtream_v2.db` by itself.

1. Provider deletion cascades: `ProviderRepository.deleteProvider(id)` (the deletion of a `LOCAL` source is not recorded for live sync) goes through all catalogue tables in `xtream_v2.db`, and through the provider's `sync_tombstone` / `sync_version` rows. It clears its SharedPreferences (`provider_creds_{id}`, `media_cache_{id}`, `xtream_cache_{id}`) and deletes every profile's `provider_creds_{id}_profile_*` / `media_cache_{id}_profile_*`. It removes its EPG sources with their `epg_index.db` rows. Catalogue rows go 1,000 per commit (`deleteInBatches`), and no `VACUUM` follows (see 6).
2. Orphan pruning (`pruneOrphanedCatalogData`) sweeps only the downloaded catalogue (`xtream_streams`, `xtream_series`, `xtream_episodes`, `new_episode`, `xtream_categories`, `xtream_epg_cache`, `catalogue_image_prefix`) for `providerId NOT IN (valid ids)`, in the same 1,000-row commits. It also sweeps orphaned cache SharedPreferences (`media_cache_*`, `xtream_cache_*`). **It never sweeps `favorite_state` or `watch_state`.** "Orphaned" is inferred from `providers.db`, and whenever the two files disagree, the inference is wrong. This happens with a reset or restored `providers.db`, or with a provider synced between the read and the delete. It used to delete every favourite and history row. Those rows go only with `deleteProvider`. Only the user's "Shrink Database" removes orphaned credential files (`provider_creds_*`) and EPG sources (without sync tombstones). The provider list is read again before each step. See the next level rock solid resilience plan.
3. Safety circuit breaker: if `validProviderIds.isEmpty()`, `pruneOrphanedCatalogData()` stops at once and returns `(0, 0)`. This prevents accidental deletion if provider loading ever returned empty.
4. Automatic background maintenance: `sweepOrphanedCatalogData` runs during scheduled `EpgSyncWorker` runs. At app start it runs only when `orphan_sweep_pending` is set, which means that a provider deletion was interrupted. It never throws: a full disk or locked database is recorded in the crash log and skipped. It used to run unguarded from the composition of the nav hosts on every start. That was a full scan of the catalogue tables, competing with Home's first queries, and an exception there crashed every launch.
5. Manual maintenance: Settings → Sources & Guide → "Shrink Database" (`SettingsViewModel.pruneDatabase()`) passes `userRequested = true`, to force compaction and report the rows removed and bytes reclaimed.
6. Space and the WAL: `xtream_v2.db` runs `auto_vacuum = FULL`, so freed pages go back to the filesystem as rows are deleted. A `VACUUM` only defragments. In WAL mode a `VACUUM` first rewrites the whole database into `xtream_v2.db-wal`: 258 MB measured on a 263 MB database, which is room that a low-storage TV may not have. So it runs only for the manual "Shrink Database" (`userRequested = true`, followed by `PRAGMA wal_checkpoint(TRUNCATE)`), never automatically. Deleting in 1,000-row commits keeps the WAL peak at ~13 MB for a 285k-row provider. One unbounded `DELETE` gave 70 MB. The image address rewrite after the upgrade to v34 also runs in 1,000-row commits (11 MB WAL peak). One transaction for the whole catalogue, as a Room migration would be, made a 413 MB WAL on a 327 MB database.

---

## 4. Per-Provider Local Storage (SharedPreferences)

The file is `media_cache_{providerId}.xml`. It stores user data that the media server does not provide.

`recent_categories_{contentType}` and the `last_*` bookmarks belong to one profile. The `default`
profile keeps them in `media_cache_{providerId}.xml`, where they always lived. Any other profile has
its own `media_cache_{providerId}_profile_{profileId}.xml` with the same keys. The migration flags
stay in the shared file. Provider deletion and the orphan sweep remove the per-profile files with
the shared one.

Jellyfin track choices are per profile. `server_tracks_item_{contentType}_{localId}` is for a film or
an episode, and `server_tracks_series_{contentType}_{localId}` is for a show, as the fallback of its
episodes. The value is `<audio>|<subtitle>|<updatedAt>`, the player's track indexes. Subtitles off
is -1, and no choice is empty. Values from the first build have no `updatedAt`.
`MediaRepository.savePlaybackPosition` writes them for a server-backed source, never in
`watch_state`. They are synced as `track_choice` (§3 `sync_version`). Deleting the Default profile
removes them from the shared file.

### Stored JSON Objects
Data is stored as serialized JSON strings of Kotlin Data Classes.

| Key | Data Class | Description |
|-----|------------|-------------|
| `recent_categories_{contentType}` | `List<RecentCategory>` | Last 20 browsed categories, one key per content type (`LIVE_TV`, `MOVIES`, `TV_SHOWS`). Still a capped blob, see the note below. |

**Retired:** `watch_history_v3` (and its `watch_history_v2` predecessor) no longer exist. Watch
position and completion live in the `watch_state` table (§3). On the first `setProvider()` after
upgrade, `MediaRepository.backfillAndPurgeWatchState()` copies the blob into `watch_state`, sets
`watch_state_migrated_v1`, then removes both keys. The flag is per-provider, never global, so a
provider not opened between the dual-write and purge releases still gets copied before it is purged.

**Retired:** `favorites_v2` and `favorite_categories` no longer exist either. Favourites live in the
`favorite_state` table (§3). `MediaRepository.backfillAndPurgeFavorites()` copies both blobs on the
first `setProvider()` after upgrade, sets `favorites_migrated_v1`, then removes both keys. This is
also per provider, never global.

`recent_categories_{contentType}` is the last capped blob. It keeps 20 entries, and a decode failure
gives an empty list. It is left as it is on purpose: the user never edits this list, so dropping old
entries there is the intended behaviour, not data loss.

### Scalar Keys (Last-Browsed Position Restore)

| Key | Type | Description |
|-----|------|-------------|
| `watch_state_migrated_v1` | BOOLEAN | One-time flag: this provider's watch-history blob has been copied into `watch_state` |
| `favorites_migrated_v1` | BOOLEAN | One-time flag: this provider's favourites blobs have been copied into `favorite_state` |
| `last_content_type` | TEXT | Content type last browsed |
| `last_live_category` / `last_live_item` | TEXT | Last Live TV category and item |
| `last_movies_category` / `last_movies_item` | TEXT | Last Movies category and item |
| `last_tvshows_category` / `last_tvshows_item` | TEXT | Last TV Shows category and item |

---

## 5. App Global Settings (SharedPreferences)

The file is `app_settings.xml`, backed by `AppSettings` (`code/core/network/.../AppSettings.kt`).

| Key | Type | Description |
|-----|------|-------------|
| `admin_<profileId>` | BOOLEAN | That profile is an Admin (code: `AppSettings.admin`) (absent = off). Synced per profile. Removed with the profile. Replaced `dev_mode_<profileId>` and, before it, the install-wide `dev_mode`: a one-time upgrade at startup copies each `dev_mode_<profileId>` to `admin_<profileId>` (unless it is already there), gives the install-wide `dev_mode` to every other profile, and then removes the old keys (read as the fallback until then) |
| `child_profile_<profileId>` | BOOLEAN | That profile is a child's (absent = off): kids' filters, never Admin or Nerd. Synced per profile. Removed with the profile |
| `nerd_mode_<profileId>` | BOOLEAN | That profile is a Nerd (absent = off): it sees the stats and extra information. Read as off for a child. Synced per profile. Removed with the profile. See the Nerd role plan |
| `autoplay_next_episode_<profileId>` | BOOLEAN | "Play next episode automatically" for that profile (absent = off): near an episode's end the next one is offered and starts when it ends (Xtream). Synced per profile, like `admin` |
| `audio_language_<profileId>` | TEXT | That profile's audio language for films and episodes with no saved track choice: an ISO 639-1 code. Absent or blank = no setting (English first, as before). Synced per profile. Removed with the profile. See the preferred track languages plan |
| `subtitle_language_<profileId>` | TEXT | That profile's subtitle language: an ISO 639-1 code, `off`, or absent / blank for the stream's default. Synced per profile. Removed with the profile |
| `subtitles_other_audio_only_<profileId>` | BOOLEAN | Subtitles in `subtitle_language` only when the audio is in another language (absent = on). Synced per profile. Removed with the profile |
| `pin_hash_<profileId>` | TEXT | That profile's optional 4-digit PIN as `ProfilePins` stores it (`salt:hash`, salted PBKDF2). Absent or blank = no PIN. Synced per profile (a removal as blank). Removed with the profile. See the profile pin plan |
| `pin_failures_<profileId>`, `pin_wait_until_<profileId>` | INT, LONG | Wrong PINs in a row for that profile on this device, and when it may be tried again (epoch ms; 0 = now). Per device, never synced. Removed with the profile |
| `parental_kids_categories`, `parental_kids_film_categories`, `parental_adult_categories`, `parental_hidden_titles`, `parental_exceptions` | TEXT | The five Parental Controls lists, each a JSON array of entries. One for the household, synced as one shared record per list, so the later edit replaces the whole list. Filled once with the app's words (`AppSettings.seedParentalListsOnce`). |
| `child_lock_failures`, `child_lock_wait_until` | INT, LONG | Wrong PINs in a row typed to leave a child profile on this device, and when one may be tried again (epoch ms; 0 = now). The child lock's own count, apart from each profile's. Per device, never synced |
| `last_tab_<profileId>` | TEXT | The tab (`HOME` or a section's `ContentType`) that profile last had open in the phone's bottom bar, opened at the next start. Per device, never synced. Removed with the profile |
| `active_profile_id` | TEXT | Profile using this device. Absent means `default`. Per device, never synced |
| `last_provider_<profileId>` | TEXT | Retired when sources moved to the profiles: `providerKey` of the provider that profile last picked. No longer written nor synced (a value an older build sends is ignored). Read only by the one-time upgrade to per-profile sources (`profile_sources_seeded_v1`) |
| `profile_sources_<profileId>` | TEXT | The sources that profile has: a JSON array of `providerKey`s (sorted). Absent = none stored (a profile from before the upgrade, or one synced from an older build). A key with no provider on this device is kept and skipped (`ProviderRepository.profileSources`). A new provider is added to the profile in use's. A new profile copies the profile in use's. Removed with the profile. Synced per profile and per source (`profile_source:<providerKey>` setting records, on or off; linking seeds one for every source on or known here). See the multi-source search history plan |
| `profile_sources_seeded_v1` | BOOLEAN | One-time flag, per install (never synced): `AppSettings.seedProfileSourcesOnce` has given each profile without `profile_sources_<profileId>` its last-picked provider (if it still exists here), else the one an older build marked `isActive`. Run at startup and before a provider is added. Never overwrites a value received by sync. What it writes isn't sent |
| `profile_source_records_queued_v1` | BOOLEAN | One-time flag, per install (never synced): `ProfileRepository.seedProfileSourceRecordsOnce` has seeded the per-source `profile_source:<providerKey>` records for every profile with stored sources, for a device linked before they existed, which linking would never seed again. It uses the clock of the whole-list `profile_sources` record it replaces, so a newer change made on another device first still wins. Run at startup, after `profile_sources_seeded_v1` |
| `last_shrink_at_ms`, `last_shrink_duration_ms`, `last_shrink_rows_removed`, `last_shrink_bytes_reclaimed` | LONG | Stats of the last orphan prune (`pruneOrphanedCatalogData`, manual "Shrink Database" or the automatic sweep), shown to a Nerd. Per device |
| `share_now_playing` | BOOLEAN | Live sync: publish what this device is playing to its sync group (default off; turned on when the device joins a group). Per device, never synced. See the live sync now playing plan |
| `share_logs_with_group` | BOOLEAN | Live sync: send this device's report (`device_report:<deviceId>`) to its sync group (default on; off sends one empty report). Per device, never synced. See the device diagnostics sync plan |
| `diagnostics_cleared_at` | LONG | When Logs → Clear last ran on this device (epoch ms; absent = never). The device report leaves out older entries and exits. Per device, never synced. See the device diagnostics sync plan |
| `theme_id_<profileId>` | TEXT | That profile's colour theme (absent = `deep_night`). Synced per profile. A new profile copies the profile in use's. Removed with the profile. Replaced the device-wide `theme_id`, which is copied to every profile on upgrade and then removed (read as the fallback until then) |
| `ui_style_id_<profileId>` | TEXT | That profile's Look and Feel, independent of colour (absent = `modern`). Synced, copied, removed and upgraded from the device-wide `ui_style_id` like `theme_id_<profileId>` |
| `ui_theme_id_<profileId>`, `poster_backdrop_<profileId>` | TEXT, BOOLEAN | That profile's UI theme (absent = `custom`; an unknown id reads as Custom) and its Poster in the Background switch (absent = on). Synced per profile. Removed with the profile |
| `accent_id_<profileId>` | TEXT | That profile's accent colour (absent = `theme`, the colour theme's own accent; otherwise a preset id such as `blue`; an unknown id reads as `theme`). A packaged UI theme does not change it. Synced per profile, in the settings export, copied to a new profile, removed with the profile. An older app version ignores the synced record and the export field |
| `charts_show_missing_<profileId>` | BOOLEAN | That profile's "Titles not in your sources" switch on the Trending rows and a person's page (absent = off). Synced per profile. Removed with the profile |
| `ui_scale` | FLOAT | TV Text & Grid Size as picked: 0.4, 0.6, 0.8 or 1.0. Absent = Auto (the TV app works it out from the screen) |
| `auto_xmltv_sources_cleaned_v1` | BOOLEAN | One-time cleanup of duplicate / stale automatic Xtream guide sources has run (set only after it succeeds) |
| `epg_refresh_interval_copied_v1` | BOOLEAN | One-time flag, per install (never synced): `EpgRefreshSchedule.copyLegacyIntervalOnce` has written the retired device-wide interval (`epg_auto_refresh` off or `epg_refresh_interval` -1 → -1, else the interval) into every `epg_source` row whose `refresh_interval_hours` is null. Set only after it succeeds |
| `app_language` | TEXT | This device's app language, ISO 639-1 code (`en`, `fr`, `mg`; default `en`). Never synced or exported: a profile with no `ui_language_<profileId>` uses it |
| `ui_language_<profileId>` | TEXT | That profile's own app language (`en`, `fr`, `mg`). Absent or blank = follow `app_language`. Synced per profile (key `ui_language`; a received value that is not blank or one of the three codes is dropped), removed with the profile. The language in use is `AppSettings.effectiveLanguage`: the active profile's, else the device's. A profile switch or an edit of the active profile's language runs `LocaleManager.refresh`, and the activity restarts (`LocaleManager.changes`). A value that arrives by sync for the active profile applies at the next launch |
| `provider_name` | TEXT | Legacy single-provider name. Never written any more. A few screens still read it as a fallback (default `My Provider`) until the active provider's name loads |
| `has_provider_cache` | BOOLEAN | Cached "at least one provider exists" flag for a fast cold start (TV) |
| `orphan_sweep_pending` | BOOLEAN | Set while `deleteProvider` runs, cleared when it finishes. Still set at the next start means a deletion was interrupted, and that start sweeps for orphaned catalogue rows. Per device, never synced |
| `favorites_max_size`, `cache_expiry_hours` | INT | Unused: nothing reads or writes them. The live values are per provider, in `providers.providerSettings` (`favoritesMaxSize`, `cacheExpiryHours`) |
| `recent_row_size` | INT | How many cards each Recent row shows on this device (1–100). The rows merge every source, so it is one value for the device. Not synced |
| `per_source_playback_moved_v1` | BOOLEAN | One-time flag, per install (never synced): `AppSettings.movePerSourcePlaybackOnce` has written the largest `providerSettings.watchHistorySize` of the sources into `recent_row_size` (only when that key was absent). `watchHistorySize` is read only by this move |
| `show_clock` | BOOLEAN | The screens' clock at the top right (absent = on on a TV, off on a phone). Per device: not per profile, not synced, not exported |
| `clock_background` | TEXT | Backing plate of the TV clock and the player's top-of-hour clock: `none`, `light` (absent = default, 30 % tint + halo), `medium` (50 % tint + halo) or `glass` (`ClockBackground.key`). Per device: not per profile, not synced, not exported |
| `key_input_until` | LONG | When Show Key Input ends (TV, Settings → This Device), epoch ms. 0 or a past time = off. Per device |
| `reminder_lead_minutes` | INT | How many minutes before the start a game reminder rings on this device: 0, 5, 10, 15, 30 or 60 (absent = 10, `ReminderSchedule.DEFAULT_LEAD_MINUTES`). Set through `GameReminders.setLeadMinutes`, which moves the alarms already set. Per device, not synced |
| `show_tmdb_charts` | BOOLEAN | The TMDB chart rows on Home and the Charts lists (absent = on; they show only with a TMDB key). Off, no chart page is read. Per device, set by an Admin. Not synced, not exported |
| `show_sports` | BOOLEAN | The sports teams, leagues and games (absent = on). Off, no sports API is called. Per device, set by an Admin. Not synced, not exported |
| `new_episodes_told_at_<profileId>` | LONG | The newest find of new episodes that the Home banner told that profile about on this device (ms). Not synced: each device finds new episodes itself |
| `night_audio` | BOOLEAN | Night Audio (absent = off; `NightAudioSetting.KEY`): quiet speech louder, loud sounds quieter. Per device, not synced. The player service reads the key directly |
| `match_frame_rate` | BOOLEAN | Match Frame Rate (TV, absent = off): the full-screen player asks the display for a mode at the content's frame rate. Per device: not synced, not exported |
| `use_default_user_agent`, `custom_user_agent` | BOOLEAN, TEXT | Use Default User-Agent (a Nerd's row in Admin → This Device; absent = on): on, each call sends its own User-Agent; off, every call sends the custom one when it is not blank. Per device: not synced, not exported |
| `doh_service`, `doh_custom_url` | TEXT, TEXT | DNS over HTTPS (Settings → This Device): `off` (absent), `cloudflare`, `google`, `quad9` or `custom` (`DohService.key`), and the Custom https address (kept when another service is chosen; Custom without a valid address works as off). Handed to `SecureDns` at start and on each change. Per device: not synced, not exported |
| `watch_delay_seconds`| INT | Delay before a live channel counts as watched (5-120, default 10) |
| `epg_url` | TEXT | Legacy global XMLTV URL. Read once, by `EpgFileManager`'s migration into an `epg_source` row (`migrated_to_sources_v1`). Never written |
| `epg_timezone_offset`| INT | Legacy global XMLTV timezone offset (-12..14), carried into that migrated row. Never written |
| `epg_auto_refresh` | BOOLEAN | **Retired** device-wide guide auto-refresh switch (default true). Never written, synced or exported any more. Read only for guide sources without an interval of their own (`epg_source.refresh_interval_hours` null) and by the one-time copy. Settings import still reads an older file's `global.epgAutoRefreshEnabled`, only to set that file's guide sources without an interval to off when it is false. It does not write this key |
| `epg_refresh_time` | TEXT | **Retired** device-wide refresh time `HH:mm` (default `02:00`). Nothing reads or writes it any more |
| `epg_refresh_interval`| INT | **Retired** device-wide refresh interval hours: 4/8/12/24/48, or -1 (Never). Default 24. Read like `epg_auto_refresh` |
| `content_auto_refresh`| BOOLEAN | Background provider content sync toggle (default true) |
| `content_refresh_time`| TEXT | Content refresh start time `HH:mm` (default `04:00`) |
| `cellular_live_multiplier` | FLOAT | Live buffer multiplier on cellular (0.5-3.0). No longer shown or applied. Kept for settings export / import |
| `cellular_vod_multiplier` | FLOAT | VOD buffer multiplier on cellular (0.5-3.0). No longer shown or applied. Kept for export / import |
| `search_history_<profileId>` | TEXT | That profile's last 20 search terms, U+001F-separated. Per device, never synced. The install-wide `search_history` it replaced goes to the `default` profile on upgrade and is removed |
| `epg_search_history_<profileId>` | TEXT | Same, for "Search the guide". Replaced `epg_search_history` the same way |
| `favorite_category_rows_purged_v1` | BOOLEAN | One-time flag, per install (never synced): `FavoriteCategoryRowCleanup` has removed the bogus `fav_cat_<categoryId>` stream favourites from `favorite_state` (every provider and profile, each with a `sync_tombstone`). Set only after the purge succeeds |

There is no active provider since sources moved to the profiles. Each profile's sources are `profile_sources_<profileId>`.

---

## 6. Other Persistent Storage (SharedPreferences)

The app keeps internal state in these other SharedPreferences files.

| Filename | Keys | Purpose |
|----------|------|---------|
| `epg_file_manager` | `migrated_to_sources_v1` | One-time flag: the legacy global `epg_url` / `epg_timezone_offset` (§5) have been migrated to an `epg_source` row. |
| `epg_indexer_state` | `fts_stale` | Set while the FTS index doesn't match `epg_programme` (a direct-path ingest or a rebuild in progress). Survives process death: still set at the next start, `EpgFtsRebuildWorker` rebuilds it. |
| `xmltv_cache_{providerId}` | (none) | Retired: the parsed-EPG cache is in memory now. `XmltvEpgService` deletes this file the first time it reads the index. |
| `xtream_cache_{providerId}` | timestamps | Xtream catalogue fetch timestamps (`XtreamCacheKeys`, `XtreamContentManager`). `xtream_epg_prefs_purged` marks the one-time purge of the per-stream EPG blobs older builds kept here. `panel_guide_local_as_utc`: whether the source's own guide stamps its local time as UTC (`PanelGuideTimes`), re-measured against its `xmltv.php`. A Jellyfin source's catalogue sync (`JellyfinCatalogueSync`, v33): `jellyfin_sync_watermark_ms` (the server's clock at the start of the last finished sync; the next one asks for items saved since then minus 1 minute), `jellyfin_full_sync_at_ms` (the last full sync; a full one runs weekly), `jellyfin_sync_login` (a hash of the server address and username; a change makes the next sync full) and `jellyfin_sync_mapping` (the mapping version; a new one makes the next sync full). `xtream_cache` (no id) is the legacy single-provider file. |
| `category_filters` | `{providerId}_{profileId}` | Category filters (`CategoryFilters` JSON) of one profile on one provider, via `CategoryFiltersStore`. No key = no filters. A new profile copies the creating profile's keys. Provider and profile deletion remove theirs. |
| `provider_creds_{id}` | per-provider | (Encrypted) The source's login, the same for every profile, via `EncryptedSharedPreferences`: `password` (its username is `providers.username`). For Jellyfin also the session that this device uses, `jellyfin_token` and `jellyfin_user_id`, plus `jellyfin_device_id` only for a session that live sync sent (the device id that the server gave the token to; no value: this device's own session). Live sync sends the session (`SyncPayloads.JellyfinSession`) only for a source with no password (Quick Connect). A device takes it unless it has its own. Xtream extra logins' passwords as `extra_password_<username>` beside the main `password`. |
| `provider_creds_{id}_profile_{profileId}` | per-provider, per-profile | **Retired.** A profile's own Jellyfin login in older builds (`username`, `password`, `jellyfin_token`, `jellyfin_user_id`). At startup `ProviderRepository.moveJellyfinLoginsToSources` keeps one per source in `provider_creds_{id}` and `providers.username` (the admin profile in use, else the oldest admin, else the most recently used profile) and deletes every one of these files. |
| `xtream_secure_credentials_{providerId}` | `url`, `username`, `password`, `auth_response`, `remember_me` | (Encrypted) Xtream login credentials and cached auth response, held by `AccountManager`, one file per provider. `xtream_secure_credentials` (no id) is the legacy pre-multi-provider file. |
| `tmdb_secure_key` | `api_key`, `rejected_key` | (Encrypted) The user's TMDB key (`TmdbKeyStore`), app-wide. An empty `api_key` means removed. `rejected_key` is the key TMDB last answered 401 to: while it equals `api_key`, TMDB is off. Synced as the setting `tmdb_api_key` (sealed like every record). Never exported. |
| `credential_store_health` | one key per encrypted file name | Plain flags, never secrets: an encrypted file that could not be decrypted (lost Keystore key) was reset, so a failing login can say why. Cleared when a login is saved again. |

## 7. Channel Index Database (`channel_index.db`)
**Version:** 1

The lookup keys of every live channel of every source. With them, the sports game matcher and
Search the guide find a channel by key, and do not build an in-memory index of every channel. The
code is `ChannelIndexDatabase` and `ChannelIndex`, in the `core:network` `channelindex` package (the
channel index plan). Like `epg_index.db`, it is derived data: a `SupportSQLiteOpenHelper` database,
not Room, on the bundled SQLite, in WAL mode, built again from `xtream_v2.db`. A new version drops
its tables and starts empty. It has no user data and no migration.

### Table: `channel_key` (WITHOUT ROWID)
| Column | Type | Description |
|---|---|---|
| `kind` | INTEGER | The kind of key (`ChannelKeyKind`): 1 first broadcaster word, 2 broadcaster words joined, 3 a folded name word, 4 guide id, 5 guide id in lower case, 6 name, 7 normalized name |
| `key` | TEXT | The key text, as `channelKeys` builds it from the channel's name and guide id |
| `provider_id` | INTEGER | The source |
| `ord` | INTEGER | The channel's place in its source's list (`xtream_streams` by `num`, then `streamId`) |
| `stream_id` | INTEGER | The channel's `streamId` in `xtream_streams` |

**Primary key:** (`kind`, `key`, `provider_id`, `ord`, `stream_id`), the only index. A separator
row ("#### SPORTS ####") has only its guide id keys. Hidden channels have keys too: the hidden flags
depend on the profile and are read from `xtream_streams` and `xtream_categories` when a channel is found.

### Table: `channel_index_state`
| Column | Type | Description |
|---|---|---|
| `provider_id` | INTEGER PRIMARY KEY | The source |
| `signature` | TEXT | What the keys were built for: `<key rules>:<app version code>:<last catalogue sync>:<live channel count>`. Key rules 2: the normalized name of the new `ChannelNameNormalizer` rules |

A source's keys are built again after its catalogue sync (`ChannelIndex.refreshAfterSync`) and when
its signature changes. Keys of the same key rules stay in use meanwhile. Keys of other key rules are
never used. `ChannelIndex.KEY_RULES` is raised when `channelKeys` or the normaliser changes. Until
its keys are built again in the background, the source is matched the old way. A source with no
keys is matched the old way until its keys are built in the background. The keys of a deleted
source go on the next match (`ChannelIndex.prune`).

