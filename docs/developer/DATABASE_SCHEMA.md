# Fijerena Database Schema

This document details the complete database schema for the Fijerena application, including Room SQLite databases and structured SharedPreferences storage.

Room's own exported schema for `xtream_v2.db` and `providers.db` is committed under `code/core/network/schemas/` (one JSON per version, from `xtream_v2.db` v24 and `providers.db` v15 on). This document is the prose; those files are the exact shape Room validates against. `epg_index.db` exports none (`exportSchema = false`).

**Which SQLite:** every database opens with the bundled SQLite (requery `sqlite-android` 3.49,
`BundledSqlite` in `core:network`), not the system SQLite, since 2026-11-30. Before that date only
`epg_index.db` used it (for FTS5).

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
same, so files that the system SQLite wrote before open as they are, with no migration
(`BundledSqliteUpgradeTest`, instrumented, reads every row back).

Requery gives each new connection 1 KB pages, and the first table fixes the page size of a new
file. So `BundledSqlite.createFile` writes the header of a new file first, with the framework
SQLite, as the system SQLite made these files before: 4 KB pages and `auto_vacuum = FULL`. Requery
does every read and write after that. Requery throws the framework exception classes, so
`SQLiteFullException` still marks a full disk (`isDiskFull`). Tests on the JVM (Robolectric or
plain) cannot load the native library of requery: there, `BundledSqlite` gives the framework SQLite.

---

## 1. Settings Database (`providers.db`)
**Version:** 21

Manages media provider configurations, authentication metadata, persistent EPG source URLs, and
user profiles. (v11 added `profiles`; v12 added `profiles.colorIndex`; v13 added
`providers.providerKey` and `sync_tombstone` for live sync; v14 added `epg_source.source_key`,
`sync_outbox` and `sync_clock`, filled by triggers; v15 turned `sync_outbox` into `sync_version`;
v16 added `epg_source.refresh_interval_hours`; v17, no schema change, dropped the login from
automatic Xtream guide source URLs; v18 added the last failure time and the failure count,
`providers.lastFailedAtMs` / `failuresSinceSuccess` and `epg_source.last_failed_at_ms` /
`failures_since_success`; v19 added `epg_source.file_utc_offset_minutes` /
`applied_utc_offset_minutes`, so a changed offset moves the guide's times; v20 made one guide
source per URL: `epg_source` lost `provider_id`, and `epg_source_provider` links a guide source to
the media sources that read it, with `epg_source_alias` for the sync keys of merged copies; v21 added
`epg_source.last_index_duration_ms`.)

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
The people using the app. Favourites, watch state, Recent Categories, the last-browsed
bookmarks, category filters, which sources a profile has and a few settings (theme, Look and Feel,
Admin, PIN; §5) are per profile; providers, EPG sources and the other settings are shared. See
the live sync plan → User profiles.

| Column | Type | Description |
|--------|------|-------------|
| `id` | TEXT (PK) | `default` for the profile every install starts with; a random UUID for any other |
| `name` | TEXT | Display name |
| `createdAt` | INTEGER | Creation timestamp |
| `colorIndex` | INTEGER | Avatar colour, an index into `CinemaProfileColors.palette` in core:ui; default 0 (added v12) |

**Deleting a profile** (`ProfileRepository.deleteProfile`) spans both databases and SharedPreferences, so it is crash-safe by ordering: its `xtream_v2.db` rows (watch, favourites, sync tombstones/versions) go in one transaction, then its prefs, then — last, in one `providers.db` transaction — the `profiles` row with its tombstone and its pending `sync_version` rows. Every step is an idempotent delete: killed part-way, the profile is still listed and deleting it again completes it.

The `default` row is inserted by `MIGRATION_10_11` on upgrade and by the database's `onCreate`
callback on a fresh install (`INSERT OR IGNORE` in both). A fixed id rather than a per-device UUID,
so that once sync lands every device's pre-existing data converges on one profile. Which profile a
device is using is `active_profile_id` in `app_settings` (§5), not a column here.

`default` can be deleted once another profile is in use. Its data lives in provider-level storage
rather than `_profile_` files, so `ProfileRepository` clears it there: the Recent Categories,
`last_*` bookmarks and legacy blobs in each `media_cache_<id>` (migration flags set, so the legacy
backfill never recreates rows for it). Every source's login (`providers.username` and
`provider_creds_<id>`, Jellyfin's included) is the household's and stays.

### Table: `sync_tombstone` (added v13)
Deleted providers and profiles, kept so live sync can tell other devices (see
the live sync plan → Deletions). Written in the same transaction as the delete
(`ProviderDao.deleteProviderRecordingTombstone`, `ProfileDao.deleteRecordingTombstone`); pruned after
90 days at startup. Favourite and history deletions have their own `sync_tombstone` in `xtream_v2.db`.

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
| `config` | TEXT | JSON blob for type-specific config (e.g., SMB share) |
| `providerSettings` | TEXT | JSON blob for per-provider preferences. Category filters are no longer kept here but per profile in `category_filters` (section 6); on upgrade they were copied to every profile and stripped from this JSON. Xtream: `extraLogins` lists the usernames of the source's extra logins (shared logins plan), written only by `ProviderRepository.saveSourceLogins`; a settings save keeps the stored list |
| `createdAt` | INTEGER | Timestamp when created |
| `lastUsedAt` | INTEGER | Timestamp of last access |
| `isActive` | INTEGER | Unused since multi-source Phase 6 (there is no current source): never written, kept to avoid a migration. Only the one-time upgrade to per-profile sources reads what an older build left (`ProviderDao.legacyActiveProviderKey`) |
| `lastSyncedAtMs` | INTEGER | End time of the last **successful** manual/background content sync, 0 = never (added v6). Until v18 every run wrote it, failed runs too: `MIGRATION_17_18` leaves the value of a row with an error as it is (it cannot know if an earlier sync succeeded), so that row shows its last failure time here until its next success |
| `lastSyncDurationMs` | INTEGER | Duration of the last successful sync (added v6; failed runs write it until v18) |
| `lastSyncError` | TEXT | Error of the last sync (a `StoredError` code), null when it succeeded (added v6) |
| `lastSyncInserted` | INTEGER | Rows inserted by the last sync (added v9) |
| `lastSyncUpdated` | INTEGER | Rows updated by the last sync (added v9) |
| `lastSyncDeleted` | INTEGER | Rows deleted by the last sync (added v9) |
| `providerKey` | TEXT (unique) | Random UUID naming the provider in live sync — the same on every device, unlike `id`, and unchanged by editing URL or name. Backfilled for existing rows by `MIGRATION_12_13` (added v13) |
| `lastFailedAtMs` | INTEGER (nullable) | End time of the last failed sync; null after a success. `MIGRATION_17_18` sets it to `lastSyncedAtMs` on rows with an error (added v18) |
| `failuresSinceSuccess` | INTEGER | Failed syncs since the last success, 0 after a success. `MIGRATION_17_18` sets 1 on rows with an error (added v18) |

The three `lastSync{Inserted,Updated,Deleted}` columns hold the last **successful** sync's `SyncDelta`
(they are `COALESCE`d, not zeroed, on a failed run). All three zero means the catalog did not change.
`ProviderDao.updateSyncStats` writes a run: a success writes the time, duration and counts and clears
`lastSyncError`, `lastFailedAtMs` and `failuresSinceSuccess`; a failure keeps the time, duration and
counts and writes the error, `lastFailedAtMs` and one more failure. A cancelled run writes nothing.
None of these sync bookkeeping columns is synced, exported or backed up.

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
| `ingest_method` | TEXT | Always `DOWNLOADED` (the only ingest path left); nothing reads it |
| `last_ingestion_duration_ms` | INTEGER | Time spent parsing/inserting |
| `last_download_duration_ms` | INTEGER | Time spent fetching XML file |
| `last_index_duration_ms` | INTEGER | Time the guide index took to take in the last import: the swap from staging, the search index rebuild and the vacuum. A run that imports several sources indexes them once, so each gets the same time. 0 until the next import after `MIGRATION_20_21`. Local, never synced (added v21) |
| `last_content_sha256` | TEXT | SHA-256 of the last ingested payload, decompressed for `.gz` sources; null = never hashed (added v10) |
| `etag` | TEXT | `ETag` from the last download, sent back as `If-None-Match` (added v10) |
| `last_modified_header` | TEXT | `Last-Modified` from the last download, sent back as `If-Modified-Since` (added v10) |
| `source_key` | TEXT (unique) | Random UUID naming the source in live sync, like `providers.providerKey`; backfilled by `MIGRATION_13_14` (added v14) |
| `refresh_interval_hours` | INTEGER (nullable) | The source's own auto-refresh interval in hours, `-1` = off; synced. Null = not set: rows from before v16 (`MIGRATION_15_16` adds the column with no default) and rows received from an older app version. A not-set row uses the retired device-wide interval (`epg_auto_refresh` / `epg_refresh_interval`, §5) until the one-time copy (`epg_refresh_interval_copied_v1`) fills it — the copy fills only null rows, with the sync triggers silenced. Sources added on v16 start at 24 (added v16) |
| `last_failed_at_ms` | INTEGER (nullable) | Time of the last failed refresh (`EpgSourceDao.markError`); null after a success (`markIngested`, `markUnchanged`) or an ingest reset. `MIGRATION_17_18` sets the migration time on rows with an error, which kept no failure time (added v18) |
| `failures_since_success` | INTEGER | Failed refreshes since the last success, 0 after a success or an ingest reset. `MIGRATION_17_18` sets 1 on rows with an error (added v18) |
| `file_utc_offset_minutes` | INTEGER (nullable) | The UTC offset, in minutes, written on every programme start time of the file at the last import (`+0800` = 480, no zone part = 0); null when the times have more than one offset, or before the first import on v19. Local, never synced (added v19) |
| `applied_utc_offset_minutes` | INTEGER (nullable) | The UTC offset, in minutes, the source's programme times in the guide index were read with: `timezone_offset_hours` × 60 when not 0, else `file_utc_offset_minutes`. `EpgOffsetShift.reconcile` compares it with the offset the source asks for after a save, a live sync change and each import, and moves `epg_programme.start_epoch` / `end_epoch` by the difference; when one of the two is null it drops the validators so the next refresh imports again. `MIGRATION_18_19` sets `timezone_offset_hours` × 60 on rows with an offset, null on the others. Local, never synced (added v19) |

**Index:** `index_epg_source_source_key` (unique) on `(source_key)`. Until v20 a `provider_id` column
(with `index_epg_source_provider_id`) named the one media source of each row: a guide added for
several sources was one row per source. The media sources are now in `epg_source_provider`.

**Migration 19 → 20 (`MIGRATION_19_20`, the one guide source per URL plan → Design M).** The rows of
one hand-added guide — same URL by `GuideUrls.matchKey` (scheme and host case, a default port and a
trailing `/` do not count) — become one row, as `GuideMerge` says: the row with the newest import
keeps its id, guide index rows, stats, validators and offsets; the guide takes the lowest
`source_key` (and that row's label), the offset edited last (highest `sync_version.hlc`), the
shortest refresh interval that is on, and is on when one copy was on, linked to the sources whose
copy was on. Each source's automatic Xtream guide stays its own row, as does a row whose source is
gone (no link; Shrink Database deletes it). The table is built again without `provider_id`, with
the sync triggers held off: nothing is queued. `EpgIndexer.purgeOrphanedSources` (a startup step)
deletes the merged copies' guide index rows at the next start.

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
(`SyncApplier.applyEpgSource`): with a source, the fields go to the guide and that source's link is
added; a deletion removes that link, and the guide when no link is left. Without a source, the
record is the guide. The last writer wins on the newer of the alias key's and the guide key's
`sync_version`. The applier adds an alias when a record names a guide that is here under a key the
server knows already (the same URL by `GuideUrls.matchKey`, or the source's automatic guide). An
alias key is never sent as a record of its own. `EpgSourceDao.deleteGuide` removes every alias of
the guide and `EpgSourceDao.unlink` the aliases of that source; each records an `epg_source`
tombstone for the alias key (`deletedAt` = 0, stamped and queued by `sync_tombstone_insert`), so an
older build deletes its copy. Not while `applying` is set: the device that made the change sends
them.

`last_content_sha256`, `etag` and `last_modified_header` drive refresh change detection — see
`docs/developer/EPG_GUIDE.md` → "Change Detection". `EpgSourceDao.resetAllIngestionState()` clears them with the
other ingest bookkeeping (the failure time and count too) whenever the guide index is destroyed.

### Tables: `sync_version` (v15; `sync_outbox` in v14), `sync_clock` (added v14)
The `providers.db` counterparts of `xtream_v2.db`'s (§3): `sync_version` holds the sync version of
every synced key — the clock of its latest change, local or received, which the merge compares an
incoming record against — with `pending` = 1 for local changes not yet sent. `kind` (`provider`, `profile`, `epg_source`, `provider_login`,
`category_filters`, `setting`), `profileId` (the profile for per-person kinds, `shared` otherwise),
`itemKey` (`providerKey`, profile id, `source_key` or setting key), `hlc`, `pending`; primary key
`(kind, profileId, itemKey)`, indexed on `(pending, hlc)`. `sync_clock` is this database's one-row hybrid
logical clock plus the `applying` flag. Deleting a provider removes its logins' and filters'
entries; deleting a profile removes its entries (their tombstones cover them).

### Sync Triggers (v14, Installed on Every Open)
`SettingsSyncTriggers.install`, in `onOpen`. Each ticks `sync_clock` and writes the key into `sync_version` as pending
in the writing transaction, unless `applying` is set. Updates count only when a synced column
changes, so sync statistics, activation and EPG ingestion bookkeeping are never queued.

| Trigger | Fires on | Queues |
|---|---|---|
| `sync_providers_insert` / `_update` | insert; update changing `name`, `url`, `username`, `type`, `config` or `providerSettings` | `provider` |
| `sync_profiles_insert` / `_update` | insert; update changing `name` or `colorIndex` | `profile` |
| `sync_epg_source_insert` / `_update` | insert; update changing `url`, `label`, `timezone_offset_hours` or `refresh_interval_hours` (`enabled` until 2026-11-13: each device keeps its own on/off state; `provider_id` until v20) | `epg_source` |
| `sync_epg_source_provider_insert` / `_delete` (v20) | a link added or removed, while its guide source exists | the guide source's `epg_source` key |
| `sync_epg_source_delete` | delete | records an `epg_source` tombstone (which queues it) |
| none (v20, in `EpgSourceDao.deleteGuide` / `unlink`) | an alias removed with its guide or its link | records an `epg_source` tombstone for the alias key, unless `applying` is set |
| `sync_tombstone_insert` | a new `sync_tombstone` row | the tombstone's kind; stamps `deletedAt` when it is 0 |

Values kept in SharedPreferences are queued by `SettingsSyncQueue` instead, just after they are
written (no shared transaction): provider passwords (`provider`; a Jellyfin source's login too),
category filters (`category_filters`), and the synced settings (`setting`):
`theme_id` and `ui_style_id` (per profile; a device-wide `theme_id` record from an older build,
profile `shared`, is ignored), `admin` (per profile; a `dev_mode` record from an older build is applied to it, but `dev_mode` is no longer sent), `child_profile` (per profile), `nerd_mode` (per profile), `autoplay_next_episode` (per
profile), `audio_language`, `subtitle_language` and `subtitles_other_audio_only` (per profile; a received language that is not blank, `off` for subtitles or 2 to 3 lower-case letters is dropped), `pin_hash` (per profile; a removed PIN is sent as blank), `ui_theme_id`, `poster_backdrop`, `accent_id`, `ui_language` and `charts_show_missing` (per profile; a blank `accent_id` is dropped; a blank `ui_language` means follow the device, any other value that is not `en`, `fr` or `mg` is dropped), `tmdb_api_key` (shared; the key lives in `tmdb_secure_key`, §6), the five Parental Controls lists (`parental_*`, one shared record per list), each live sync device's name as one shared record per device, `device_name:<deviceId>` = the name, or "" for its server name (the model), stored under the same key in `app_settings`, each live sync device's build as one shared record per device, `device_build:<deviceId>` = a JSON `DeviceBuild` (version, build type, Android release), stored the same way, each live sync device's report as one shared record per device, `device_report:<deviceId>` = a JSON `DeviceReport` (a masked summary of its recent crashes, ANRs, system kills and errors, at most 12,000 characters; a value over 16,000 characters is not kept), stored the same way, and each profile's sources as one record per source, `profile_source:<providerKey>` = true / false (per profile; last writer wins per source, so edits to different sources on two devices both survive; a whole-list `profile_sources` record from an earlier build is ignored). The retired guide auto-refresh keys (`epg_auto_refresh`, `epg_refresh_time`,
`epg_refresh_interval`, §5) are no longer synced: received from an older app version, they are
ignored.

---

## 2. EPG Index Database (`epg_index.db`)
**Version:** 21

Indexed Electronic Program Guide data from XMLTV sources. Utilizes FTS4 for fast schedule searching. This database is derived data (unlike `xtream_v2.db`, it holds no durable user data), so a schema change builds it again empty and every guide source downloads again; there is no migration. Before Room opens the file, `EpgIndexDatabase.deleteIfOlder` reads its version (framework SQLite, read-only) and deletes the file, its `-wal` first, when the version is older than 21; the new file then gets 4 KB pages (`seedPageSize`). `fallbackToDestructiveMigration(true)` covers any other version jump (Room drops every table, the unmanaged `epg_fts_progress` too). After either, `EpgIndexer.initialize` clears the stale flag and calls `EpgSourceDao.resetAllIngestionState`, as Clear All Data does, so every enabled guide source is due at once and no validator (ETag, content hash) skips its download (the guide database footprint plan, GD-Q3). Each rebuild of the search index, and each swap, first deletes the programmes that ended more than 8 days ago (`EpgIndexer.KEEP_ENDED_SECONDS`), then deletes the texts that no programme uses.

v21 (the guide database footprint plan) stores the title, description and category of the airings once per guide source (`epg_text`, GD-Q4), and each airing keeps a text id and its channel's number instead of the text and the channel id. Programmes on a channel that the guide does not list are not stored. On a TV guide of 2 sources, 9,853 channels and 486,868 programmes, the file went from 238 MB to 129 MB (measured on the JVM; `docs/developer/EPG_INDEX_STORAGE.md` §11).

Opened through Requery's SQLite, in WAL mode. Its PRAGMAs, page size and space reclaim are in
`docs/developer/EPG_INDEX_STORAGE.md`; how the staging tables and the swap are used is in `docs/developer/EPG_GUIDE.md` →
"The EPG Index". Times are Unix epoch **seconds**.

### Table: `epg_channel`
| Column | Type | Description |
|--------|------|-------------|
| `xmltv_id` | TEXT (PK) | Unique channel ID from XMLTV (composite PK with `source_id`) |
| `source_id` | INTEGER (PK) | Originating source ID (composite PK with `xmltv_id`) |
| `display_name` | TEXT | Channel name |
| `icon_url` | TEXT | URL to channel logo |
| `channel_ref` | INTEGER | The channel's number in its guide source, which its programmes keep (added v21). The import gives it (`ChannelRefs`): a direct import keeps the numbers the table has for the source and gives the next free number to a new channel id; a staged import numbers its staging rows, and the swap moves channels and programmes together |
| `xmltv_id_lower` | TEXT | `xmltv_id` in lower case (Kotlin `lowercase()`, so letters such as Ä too, which SQLite's `lower()` and `NOCASE` leave). Written when the guide is indexed (added v19) |
| `name_normalized` | TEXT | `display_name` through `ChannelNameNormalizer` (no language prefix, quality word, country code, superscript or accent; NFKC, lower case, then the letters and digits of every script, `\p{L}` and `\p{N}`; can be empty). Written when the guide is indexed (added v19). A change to the normaliser needs a new schema version (the guide downloads again), and a new channel index key rule (§7) |

**Indices:** `idx_channel_ref` on `(source_id, channel_ref)`, UNIQUE (added v21, in place of `idx_channel_source`: it leads with the source, so it also serves the per-source deletes); `idx_channel_id_lower` on `(xmltv_id_lower)` and `idx_channel_name_norm` on `(name_normalized, display_name)` (added v19). The last two serve the guide channel match (`GuideChannelLookup`: the TV Guide, now playing, Search the guide): each level is one lookup for the channels asked for, not a read of every guide channel. When several guide channels have the same key, the order `(source_id, rowid)` decides, as the in-memory maps before v19 did. The contains level scans `idx_channel_name_norm` (narrower than the table).

### Table: `epg_channel_staging`
Mirrors `epg_channel` (same columns, `channel_ref` too; the swap copies them; no match key index). Used as a write target during ingestion when staging is enabled, so the live `epg_channel` table stays queryable until the swap promotes staged rows.

**Index (added v17):** `idx_channel_staging_source` on `(source_id)` — backs `EpgIndexDao`'s per-source staging queries (`clearStagingChannelsForSources`, `transferChannelsFromStaging`, `getStagingChannelRefs`); `source_id` is the second column of the primary key, not the leading one.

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

**Indices (3):** `idx_programme_dedup` (source_id, channel_ref, start_epoch — UNIQUE; it serves every channel lookup and, as it leads with the source, every per-source read and delete; v21 dropped `idx_programme_source`), `idx_programme_end` (end_epoch), `idx_programme_text` (text_id, added v21: from a text that the search index finds to its airings, and the check for unused texts). A direct import drops `idx_programme_end` for its run; the other two stay.

Every read joins the channel (`c.source_id = p.source_id AND c.channel_ref = p.channel_ref`) and the text (`t.id = p.text_id`). `CROSS JOIN` fixes the order where SQLite could otherwise read every airing first: the TV Guide page, now and next and the sports lookup start from the asked channels (`SEARCH c USING INDEX sqlite_autoindex_epg_channel_1`, then `SEARCH p USING INDEX idx_programme_dedup (source_id=? AND channel_ref=? AND start_epoch<?)`); search starts from the search index (`SCAN f VIRTUAL TABLE`, then `SEARCH p2 USING INDEX idx_programme_text`). `GuideQueryPlanTest` checks that no guide query scans `epg_programme`.

### Table: `epg_programme_staging`
Mirrors `epg_programme` (same columns). A `text_id` above 0 is a live text; below 0 it is the staging text `-text_id` (`epg_text_staging`), which the swap gives a live id.

**Index:** `idx_programme_staging_dedup` (source_id, channel_ref, start_epoch — UNIQUE; it leads with the source, so v21 dropped `idx_programme_staging_source`).

### Table: `epg_text` (added v21)
The title, description and category of airings, each distinct text once per guide source (GD-Q4: removing or clearing a source deletes its texts with it).

| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Auto-generated ID (`AUTOINCREMENT`: an id is never given twice, so an index entry left by a delete cannot match a new text) |
| `source_id` | INTEGER | Reference to `epg_source.id` in Settings DB |
| `hash` | INTEGER | `GuideTexts.hash(title, description, category)`, 32 bits: the lookup key. Two texts can have the same hash; a lookup also compares the three columns |
| `title` | TEXT | Programme title |
| `title_lowercase` | TEXT | Lowercase title (Kotlin `lowercase(Locale.ROOT)`), for the title search while the search index is stale |
| `description` | TEXT | Programme description |
| `category` | TEXT | Programme genre/category (the sports match and the search results read it) |

**Index:** `idx_text_hash` on `(source_id, hash)`.

An import finds each airing's text with `idx_text_hash` (`GuideTexts.idOf`): a text the source has already, live or staged, else a new one. A refresh therefore adds only the texts that changed. A text that no programme (live, or staged of its source) uses is deleted after each refresh: in batches with its search index entry (`IncrementalFts.cleanBatch`) on the incremental path, as rows only before a full rebuild (`EpgIndexDao.deleteUnusedTexts`). The texts of a source with staging programmes stay, as those can use a live text.

### Table: `epg_text_staging` (added v21)
Mirrors `epg_text`: the texts that a staged import found and its source does not have yet. The swap moves them to `epg_text` with the id `boundary + id`, where `boundary` is the highest text id given so far (`sqlite_sequence`), and turns the programmes' negative `text_id` into those ids.

**Index:** `idx_text_staging_hash` on `(source_id, hash)`.

### Virtual Table: `epg_text_fts` (FTS4, added v21)
Full-text search over the texts: one entry per text, not per airing (it replaces `epg_programme_fts`).
- **Content Entity:** `EpgTextEntity` (external content)
- **Columns:** `title`, `description` (descriptions stay in the index, a user decision)
- **Tokenizer:** `unicode61`
- **Options:** `matchinfo=fts3`: no `_docsize` table, which only `matchinfo()` and ranking read; search uses neither. Prefix (`word*`) and phrase (`"two words"`) queries work as before

### Table: `epg_index_metadata`
| Column | Type | Description |
|--------|------|-------------|
| `id` | INTEGER (PK) | Always 1 |
| `file_size_bytes` | INTEGER | Always written as 0 (left from the single-file index) |
| `file_last_modified_ms`| INTEGER | Always written as 0 |
| `indexed_at_ms` | INTEGER | When the last FTS rebuild (swap, rebuild or purge) committed. Restored as `EpgIndexState.Indexed.indexedAtMs` at start; the parsed-EPG cache is keyed on it |
| `channel_count` | INTEGER | `epg_channel` rows at that time |
| `programme_count` | INTEGER | `epg_programme` rows at that time; 0 or no row means "not indexed" at start (unless the tables hold rows, which repairs it) |
| `timezone_offset_hours`| INTEGER | Always written as 0 (default 0); offsets are per source, on `epg_source` |

### Table: `epg_fts_progress`
Room does not manage this table (`IncrementalFts`). It has one row (`id` = 1) while an incremental
index update runs: `phase` (ADD, CLEAN or MERGE), `source_ids`, `cursor` (the last text id done)
and `boundary` (the highest text id before the swap). The swap writes it in its own transaction.
Each batch commits its work and this row in one transaction, so a batch never runs twice: an FTS4
entry added or deleted twice damages the index. A staged refresh with a clean index updates the
index in these batches (`swapAndIndexIncrementally`); only a stale index gets the full rebuild.

---

## 3. Xtream Cache Database (`xtream_v2.db`)
**Version:** 34

**Never dropped for a missing migration.** `fallbackToDestructiveMigrationFrom(1..6)` only: those
pre-`MIGRATION_7_8` versions held rebuildable catalogue alone. Every later version holds user data
(`watch_state`, `favorite_state`, sync versions and tombstones), so every version jump needs a real
`Migration`. A file *newer* than the build (an older APK installed over a newer one) is renamed to
`xtream_v2.db.v<N>.bak` (plus `-wal`/`-shm`; only the latest set is kept) before Room opens, and the
app starts with an empty database; the event is recorded in the crash log (Settings → About → Logs).

Persistent cache for Xtream Codes API metadata to enable offline browsing, plus the durable
`watch_state` and `favorite_state` tables. (v10 added FTS4 search tables for streams/series; v11
added `excluded` flags and indexes; v12 added TMDB detail fields; v13 added `xtream_epg_cache` table;
v14 added `plotFetchedAt` for TMDB synopses; v15 added `watch_state` and an index on
`xtream_streams(providerId, tmdbId)`; v16 added `favorite_state`; v17 added `posterPath` on
`xtream_streams` and `xtream_series` for TMDB poster art caching; v18 added indices on
`xtream_series(providerId, tmdbId)` and `xtream_episodes(providerId, season, episodeNum)` for the
TMDB sibling-dedup joins below, which had no covering index on either table; v19 added
`xtream_series.episodesFetchedAt`, a persisted freshness stamp so a series detail screen can skip
the network round trip for its episode list while the stored copy is fresh (see the column below);
v20 added `profileId` to the primary key of
`watch_state` and `favorite_state`, rebuilding both tables and assigning every existing row to the
`default` profile — see the live sync plan → User profiles; v21 added
`sync_tombstone` for live sync; v22 added `sync_outbox` and `sync_clock`, filled by triggers; v23 turned
`sync_outbox` into `sync_version`; v24 dropped the indexes on the stream and series `excluded` flags,
which are no longer used — items follow their category's flag at query time, see
the fast profile switch plan; v25 added `allowed` and an index on
`(providerId, allowed)` to `xtream_streams` and `xtream_series`: a Parental controls exception lets a
child see a film or series in a hidden category, see the parental controls plan;
v26 added `wanted_title` (a profile's Wanted list) and `tmdbId` on `favorite_state`, see
the wanted titles plan; v27 added the ask-once answer and release data to
`wanted_title`, see the wishlist ux plan; v28 added `facts` to `xtream_streams` and `xtream_series`
and cleared their `detailFetchedAt` (and `xtream_series.episodesFetchedAt`), so the next open of
each film or show fetches its facts once; v29 added `followed_sport` (the teams and leagues a
profile follows), see the sports teams plan; v30 added `game_reminder` (game reminders, local
only), see the same plan; v31 added `tags` on `favorite_state`, see the favourite tags plan; v32 added `new_episode` (new
episodes of followed shows, local only), see the new episode alerts plan; v33 added `serverItemId` on
`xtream_streams`, `xtream_series` and `xtream_episodes` (nullable, no default, no index; three
`ADD COLUMN`s, no row is written): a Jellyfin source's films, shows and episodes are stored here too,
see the Jellyfin merge plan and "Jellyfin rows" below; v34 dropped the indexes `xtream_streams
(providerId, type)` and `xtream_series (providerId)`, which start other indexes, and added
`catalogue_image_prefix`: image addresses are stored without their source's common start, see
"Image addresses (v34)" below. The step writes no row.)

**Image addresses (v34).** `xtream_streams.streamIcon`, `xtream_series.cover` and
`xtream_series.backdropPath` are stored without the common start of their source and kind (`LIVE`,
`VOD`, `COVER`, `BACKDROP`), which `catalogue_image_prefix` holds once: the character U+0001 stands
in place of each copy of the start (`replace(address, prefix, char(1))`). An address without the
start, or written while the kind has none, is stored whole. The DAO queries join the start back
(`CatalogueImagePrefix.STREAM_COLUMNS`, `SERIES_COLUMNS`) and `insertAll` takes it out, so every
reader and writer sees whole addresses; a raw query must do the same. The start is the one that
saves the most bytes on a sample of 1,000 addresses: of the starts that end with `/`, the highest
(count) × (length − 1). A source's first write of a kind with at least 50 addresses chooses it;
each full catalogue sync offers its own best start, which takes the place of the stored one only
when that saves less than 3/4 of it. After each sync of a source, `CatalogueImageCompaction`
rewrites the rows a new or changed start leaves: marked rows back to whole addresses when the start
changes, then every row of a pending kind moved to the end of its table (a new rowid; the search
index follows through its triggers) with the marker in place, 1,000 rows per commit. Rows rewritten
in place keep their pages, so they are moved: on the TV emulator's 327 MB catalogue (727,000 rows)
this gave 277 MB in about 20 s on a desktop JVM, with an 11 MB WAL peak.

**Jellyfin rows (v33).** `JellyfinCatalogueSync` copies a Jellyfin source's films (`xtream_streams`,
`type` = `VOD`), shows (`xtream_series`), every episode (`xtream_episodes`) and its film and show
libraries (`xtream_categories`, `categoryId` = the library id; a mixed library is in both `VOD` and
`SERIES`) into these tables. `serverItemId` holds the Jellyfin item id (no dashes, lower case); it is
null on every Xtream row. The integer key (`streamId`, `seriesId`; the episode `id` as decimal text)
is the item's local id (`JellyfinLocalIds`): the first 8 hex digits of the Jellyfin id, AND
0x7FFFFFFF, never 0, the same on every device. When two items give the same value, an item takes
the first of the 8 slots from that value on that holds it already, else the first free one; the
slots are read by primary key, as `serverItemId` has no index. `contentHash` is a hash of the row
the sync wrote: an unchanged item is not written again. Image URLs carry no `api_key`. Merged lists
do not show these rows yet (the plan's Phase 2).

Every connection also gets `PRAGMA synchronous = NORMAL` and `PRAGMA journal_size_limit = 10485760`
(10MB) set on open (added v18, no schema change) — NORMAL trades the fsync-per-transaction durability
FULL gives against an OS-level crash (not an app crash) for throughput under WAL; journal_size_limit
caps how large the WAL file is allowed to sit at after a checkpoint instead of growing unbounded
across this catalogue's frequent syncs.

Despite the file name, neither `watch_state` nor `favorite_state` is Xtream-only — `MediaRepository`
backs Xtream, SMB, Local, and Remote M3U through them. They live here because this is the database
`MediaRepository` already owns; Jellyfin is out of scope (it keeps this state server-side).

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
| `contentHash` | INTEGER | Catalogue fields hash; a sync rewrites the row only when it changes. Excludes `num` (list position). A rewrite keeps the detail-cache columns |
| `description` | TEXT | Enriched VOD plot/summary |
| `cast` | TEXT | Comma-separated cast members |
| `director` | TEXT | Director name |
| `genre` | TEXT | Genre string |
| `releaseDate` | TEXT | Release date |
| `rating` | TEXT | Content rating |
| `duration` | TEXT | Runtime |
| `youtubeTrailer` | TEXT | YouTube video ID |
| `excluded` | INTEGER | Unused since v24 (visibility follows the category); kept because dropping a column needs SQLite 3.35 |
| `contentRating` | TEXT | Age/content classification rating (added v12) |
| `tmdbId` | TEXT | Sourced TMDB ID (added v12) |
| `containerExtension` | TEXT | Extension (e.g. `mp4`, `mkv`) (added v12) |
| `detailFetchedAt` | INTEGER | Timestamp of detail cache fetch (added v12) |
| `posterPath` | TEXT | Sourced TMDB poster path (added v17) |
| `facts` | TEXT? | `TitleFacts` as JSON: countries, original title and language, spoken languages, studios, tagline, from TMDB's details call, else the panel's `country` (added v28). Written with the detail cache, kept by a catalogue rewrite |
| `allowed` | INTEGER | 1: a Parental controls exception lets a child see this film although its category is excluded (added v25, default 0). Set by `XtreamCategoryExclusionSync` for this device's active profile, a child one only; never on a live channel or in an adult category. A sync that rewrites the row resets it, and the recompute after the sync sets it again |
| `serverItemId` | TEXT? | The Jellyfin item id of a Jellyfin source's film, no dashes, lower case (added v33); null for Xtream. `streamId` is then its local id (see "Jellyfin rows" above). No index: read back by primary key |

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
| `contentHash` | INTEGER | Catalogue fields hash; a sync rewrites the row only when it changes. Excludes `num` (list position). A rewrite keeps the detail-cache columns but clears `episodesFetchedAt` |
| `excluded` | INTEGER | Unused since v24 (visibility follows the category); kept because dropping a column needs SQLite 3.35 |
| `contentRating` | TEXT | Age/content classification rating (added v12) |
| `tmdbId` | TEXT | Sourced TMDB ID (added v12) |
| `detailFetchedAt` | INTEGER | Timestamp of detail cache fetch (added v12) |
| `posterPath` | TEXT | Sourced TMDB poster path (added v17) |
| `facts` | TEXT? | As `xtream_streams.facts`, for a show: also its networks, creators, status and TMDB's season and episode counts (added v28) |
| `episodesFetchedAt` | INTEGER | Timestamp episodes were last fetched/persisted for this series; backs the episode-list cache in `XtreamMediaProvider.getSeriesDetail` (30 days; cleared by a catalogue sync when the series changes; added v19) |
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
| `serverItemId` | TEXT? | As `xtream_streams.serverItemId`, for an episode (added v33); `id` is then its local id as text and `seriesId` its show's local id |

**Indices:** `(seriesId, providerId)`, `(providerId)`, `(providerId, season, episodeNum)` (added v18, for the sibling-episode joins below)

### Table: `catalogue_image_prefix` (added v34)
The common start of each source's image addresses of one kind; see "Image addresses (v34)" above.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | Foreign key to `providers.id` |
| `kind` | TEXT (PK) | `LIVE` or `VOD` (`xtream_streams.streamIcon` of that type), `COVER` or `BACKDROP` (`xtream_series.cover`, `.backdropPath`) |
| `prefix` | TEXT | What U+0001 stands for in the rows of this kind. Never replaced while rows use it |
| `nextPrefix` | TEXT? | A start that saves more, found by a full sync. While it is set, rows are written whole and `CatalogueImageCompaction` writes the marked rows back whole; then it becomes `prefix` |
| `pending` | INTEGER | 1: rows of this kind can still hold `prefix` whole (written before it existed, or before a change); `CatalogueImageCompaction` rewrites them and sets 0 |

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
| `isCompleted` | INTEGER | Boolean (0/1). Sticky on progress upserts (`MAX(existing, new)`); only `setWatched(false)` / `setEpisodesWatched(…, false)` clears it |
| `updatedAt` | INTEGER | Last-modified stamp for this row |
| `lastPlayedAt` | INTEGER | Set by playback only; drives the Recent row. Stays null for a manual watched/unwatched mark |
| `seriesId` | TEXT | Owning series, for episodes |
| `episodeId` | TEXT | Episode ID, for episodes |
| `seriesName` | TEXT | Series display name |
| `episodeExtension` | TEXT | Container extension needed to rebuild the episode URL |
| `audioTrackIndex` | INTEGER | Last selected audio track, restored on replay (series-level fallback) |
| `subtitleTrackIndex` | INTEGER | Last selected subtitle track, restored on replay |

**Indices:** `(providerId, profileId, contentType, lastPlayedAt)`, `(providerId, profileId, seriesId)`

Every read and write is for one provider **and** one profile, except the TMDB sibling reads
below, which read one profile's completed rows of several providers. Deleting a provider deletes
every profile's rows.

**TMDB dedup:** a title cached under several catalogue variants (language/quality) is watched once
and reads as watched everywhere. Movies join `xtream_streams` on a shared `tmdbId`. Episodes cannot —
episode-level `tmdbId` is effectively never populated by providers — so the episode query is a
two-level join: `xtream_series` finds sibling series by shared **series-level** `tmdbId`, then
`xtream_episodes` matches each sibling's `(season, episodeNum)`. Dedup is Xtream-only by
construction; other providers have no catalogue table to join against and degrade to no dedup.

The siblings come from every Xtream source of the profile's source list (`watchMarkSourceIds` in
`MediaRepository`; a source outside the list, or Jellyfin, reads only its own rows): the completed
rows are read with `providerId IN (:sourceIds)`, and only the reading source's catalogue rows come
back, in the categories it shows. An episode with a NULL season or `episodeNum = 0` (the panel sent
none) never matches. The reads write nothing, and a watched mark writes only the pressed source's
row. An unwatched mark (`clearGroupCompletion`) clears `isCompleted` on the completed rows of the
whole group in every one of those sources, matched by `(providerId, itemId) IN (…)`; positions stay,
and the sync triggers queue each changed row. The queries fix their join order with `CROSS JOIN` (no `ANALYZE` statistics), so each
drives from the few completed rows or sibling series through existing indexes; no index was added.

### Virtual Table: `xtream_streams_fts` (FTS4, added v10)
Full-text search over `xtream_streams.name`. Content table: `xtream_streams`. Tokenizer: `unicode61`.
Room auto-generates `room_fts_content_sync_xtream_streams_fts_*` triggers (AFTER INSERT/UPDATE,
BEFORE UPDATE/DELETE) for the `@Fts4(contentEntity = ...)` entity, which keep the index in sync on
every insert/update/delete — no manual rebuild call is needed or should be added (a redundant
`INSERT INTO xtream_streams_fts(xtream_streams_fts) VALUES('rebuild')` used to run after every
stream sync; it duplicated what Room's triggers already did and, on this catalog's row count, held
SQLite's single writer connection for 30-60+ seconds, blocking every other write in the app — removed
in `XtreamContentManager.syncStreams`).

### Virtual Table: `xtream_series_fts` (FTS4, added v10)
Full-text search over `xtream_series.name`. Content table: `xtream_series`. Tokenizer: `unicode61`.
Same Room-generated trigger sync as `xtream_streams_fts` above; the redundant post-sync rebuild was
removed from `XtreamContentManager.syncSeries` for the same reason.

---

### Table: `favorite_state` (added v16)
Durable favourites, kept forever. Replaces the `favorites_v2` and `favorite_categories`
SharedPreferences blobs, which were capped at `providerSettings.favoritesMaxSize` (default 100) and
truncated on every write, silently evicting the oldest entry. See
the favorites durable storage plan.

One table serves both blobs; `kind` discriminates. For `CATEGORY` rows, `itemId` **is** the category
id and `parentCategoryId` is NULL.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | Foreign key to `providers.id` |
| `profileId` | TEXT (PK) | Foreign key to `profiles.id` in `providers.db` (added v20) |
| `itemId` | TEXT (PK) | Stream ID, or the category ID when `kind = CATEGORY` |
| `contentType` | TEXT (PK) | `LIVE_TV`, `MOVIES`, or `TV_SHOWS` |
| `kind` | TEXT (PK) | `STREAM` or `CATEGORY` |
| `name` | TEXT | Display name at the time of favouriting |
| `parentCategoryId` | TEXT? | The stream's owning category; NULL for `kind = CATEGORY` |
| `createdAt` | INTEGER | When it was favourited. `FavoriteStateDao` returns rows newest first; the favourites lists themselves are sorted by name |
| `tmdbId` | TEXT? | The film's or show's TMDB id, when the catalogue has one (added v26): a favourite whose item the source dropped follows another copy with the same id. Always NULL for live channels and categories. Travels in the sync payload and the export |
| `tags` | TEXT | The profile's tags on a stream favourite (added v31), a JSON list of free-text names such as `["News","Sat, Sun"]`; `[]` (the default) when it has none, and always for categories. The profile's tag list is the names in use on its favourites across every provider: there is no tag table. Re-favouriting keeps the tags. Travels in the sync payload and the export |

**Index:** `(providerId, profileId, kind, contentType, createdAt)`

**No cap.** Rows are inserted and deleted only — nothing truncates. `MediaRepository` still serves
reads from an in-memory snapshot of this table, because Compose calls `isFavorite()` synchronously
during composition; the snapshot is filled in `setProvider()`, which runs on `Dispatchers.IO`.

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
| `notifiedAt` | INTEGER? | When a banner first said it is available; only ever set, never cleared |
| `seenAt` | INTEGER? | When the user first opened it while it was available; only ever set, never cleared |
| `askedAt` | INTEGER? | When the "remove it now you've watched it?" prompt was answered (added v27); only ever set, so it is asked once on every device |
| `releaseDate` | TEXT? | First release, ISO day, from TMDB (added v27) |
| `digitalDate` | TEXT? | First digital or disc release, ISO day (added v27) |
| `inCinemas` | INTEGER | 1 when TMDB knows a cinema release (added v27) |
| `showStatus` | TEXT? | TMDB's status of a show (`Returning Series`, `Ended`, `In Production`…) (added v27) |
| `releaseCheckedAt` | INTEGER? | When the release data was last read from TMDB (added v27); refreshed at most once a week, only while no source has the title |

Whether a source has the title is not stored: each device works it out from its own catalogue.
Synced as `wanted` (live sync; the release columns stay each device's own and are kept when a record
arrives), exported with favourites, deleted with its profile.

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
| `league` | TEXT? | A team's league key at its source (ESPN `soccer/eng.1`…); NULL for a league |
| `name` | TEXT | The name the source gives |
| `shortName` | TEXT? | The short name or abbreviation |
| `altNames` | TEXT | The other names the source gives (location, nickname…), as a JSON list of strings; `[]` when none. Used to find the team in guide titles and in other sources |
| `sport` | TEXT | The sport, as the source names it (`soccer`, `basketball`…) |
| `logoUrl` | TEXT? | The logo |
| `createdAt` | INTEGER | When the profile first followed it; following it again keeps it |

Synced as `followed_sport` (live sync; every column), exported with favourites, deleted with its
profile. A row whose kind or source the build does not know (written by a newer build) is kept and
not shown.

### Table: `game_reminder` (added v30)
A profile's game reminders: an alarm rings the device's Reminder Time before the game, 10 minutes by default (`GameReminders`, `AppSettings.reminderLeadMinutes`). Local
only: not synced (no triggers, no tombstones), not exported; a reminder rings on the device where
it was set. See the sports teams plan → Reminders.

| Column | Type | Description |
|--------|------|-------------|
| `profileId` | TEXT (PK) | The owner profile |
| `source` | TEXT (PK) | The sports source of the game (`SportsSource.id`) |
| `gameId` | TEXT (PK) | The game id at that source; `team:<teamId>` for a team's standing row (below) |
| `startEpoch` | INTEGER | The game's start, UTC seconds; 0 for a team's standing row; negative (minus the start) for a muted game |
| `homeName` | TEXT | The home team's name (the team's name on a standing row) |
| `awayName` | TEXT? | The away team's name; NULL for an event with one side |
| `competitionName` | TEXT | The competition, as the source names it |
| `teamKey` | TEXT? | `<source>:<teamId>` on the rows of "every game of this team"; NULL for a game set on its own |
| `lookupTeam` | TEXT | The team whose schedule has the game, as JSON (`ReminderTeam`: source, id, name, sport, league): the alarm reads that schedule again when it fires, so a moved game rings at its new time |
| `createdAt` | INTEGER | When the reminder was first set (ms) |

**Index:** `(startEpoch)`

A team's bell writes a standing row (`gameId` `team:<teamId>`, `startEpoch` 0) that is never
scheduled and keeps the choice while the team has no coming game, plus one row per coming game. A
game of that team whose bell is cleared stays as a muted row (start stored negative, no alarm), so
the team's next refresh does not add it again. A reminder is deleted when it rings, when its game
is over, cancelled or postponed, and (muted rows too) once its start has passed. Deleted with its
profile; kept by the backup and restore scripts.

### Table: `new_episode` (added v32)
An episode that a source added to a show that a profile of this device follows. A row is written by
the compare step (`NewEpisodeCompare`), when the episode list of the show from the check after a
catalogue sync or from the open of a show page is compared with the stored `xtream_episodes` rows.
A show with no stored list gets its first list as the baseline, with no row. Catalogue data, local
to the device: not synced (no triggers, no tombstones), not exported, not in the backup and restore
scripts. Whether a row is new for a profile is worked out at read time from `favorite_state` and
`watch_state`; the table has no profile. See the new episode alerts plan.

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | The source |
| `seriesId` | INTEGER (PK) | The Xtream id of the show |
| `episodeId` | TEXT (PK) | The episode id at the source |
| `season` | INTEGER? | The season number; NULL as in `xtream_episodes` |
| `episodeNum` | INTEGER | The episode number |
| `foundAt` | INTEGER | When the episode was found (ms). The first find stays |

Rows go after 30 days, with their show (the catalogue no longer lists it), when their episode leaves
the source's list, and with the source (`ProviderRepository`'s catalogue tables and orphan sweep).

### Table: `sync_tombstone` (added v21)
Removed favourites and cleared watch histories, kept so live sync can tell other devices — without
them the next device to sync would bring the item back. See
the live sync plan → Deletions (tombstones).

| Column | Type | Description |
|--------|------|-------------|
| `providerId` | INTEGER (PK) | The provider, by local id; the sync client sends its `providerKey`. 0 for `wanted` and `followed_sport` (no provider) |
| `profileId` | TEXT (PK) | The profile the favourite, history, Wanted title or followed item belonged to |
| `kind` | TEXT (PK) | `favorite_stream`, `favorite_category`, `watch_clear`, `wanted` (v26) or `followed_sport` (v29) |
| `itemId` | TEXT (PK) | The favourite's `itemId`, the Wanted title's `tmdbId`, or the followed item's `itemId`; empty for `watch_clear` |
| `contentType` | TEXT (PK) | The favourite's `contentType`; for `followed_sport`, `<kind>:<source>` (`TEAM:espn`); empty for `watch_clear` |
| `deletedAt` | INTEGER | When it was removed, on the sync clock (v22); for `watch_clear`, every older watch row of that provider and profile is dropped |

**Index:** `(deletedAt)`

Written by `FavoriteStateDao`, `WatchStateDao`, `WantedTitleDao` and `FollowedSportDao` in the same transaction as the delete, with
`deletedAt = 0`, which the `sync_tombstone_insert` trigger replaces with the sync clock (v22); re-adding
the same favourite (or restoring it from an export or a provider copy) removes its tombstone. Not
written for Jellyfin's history, which it keeps server-side. Deleting a provider or profile removes
its rows here (its own tombstone in `providers.db` covers them). Pruned after 90 days at startup.

### Table: `sync_version` (v23; `sync_outbox` in v22)
The sync version of every synced key: `hlc`, the clock of its latest change, local or received —
what the merge compares an incoming record against (last writer wins) — and `pending` = 1 for a
local change not yet sent (the outbox). Only the key is kept: the sync client reads the current row
(or its tombstone) when it sends, so repeated changes to one item collapse into one entry. Same key
columns as `sync_tombstone`, plus `hlc` and `pending`; indexed on `(pending, hlc)`.
`kind` is `watch`, `favorite_stream`, `favorite_category`, `watch_clear`, `wanted` (v26, with
`providerId` 0 and the TMDB id as `itemId`) or `followed_sport` (v29, with `providerId` 0, the
item's id as `itemId` and `<kind>:<source>` as `contentType`) or `track_choice` (a Jellyfin audio and
subtitle choice kept in the profile's `media_cache` preferences, §4: the item's local id as `itemId`,
the content type, or `TV_SHOWS:series` for a show, as `contentType`; queued by `SyncVersionDao.queue`,
not by a trigger, only when the tracks change; the record carries the item's Jellyfin server id, see
`ServerTrackChoices`). Deleting a provider or profile removes its entries (its own tombstone covers
them).

### Table: `sync_clock` (added v22)
One row (`id` = 1): `hlc`, this database's hybrid logical clock in milliseconds — each local change
moves it to `max(now, hlc + 1)` — and `applying`, set while changes received from another device are
written so they aren't queued straight back.

### Sync Triggers (v22, Installed on Every Open)
Room doesn't manage these; `XtreamSyncTriggers.install` drops and recreates them in the database's
`onOpen`, so fresh installs, migrations and destructive rebuilds all get them, and an app update
that changes one replaces it. They queue with delete-then-insert, never `INSERT OR REPLACE`: inside
a trigger SQLite applies the firing statement's conflict rule, and Room's `@Insert`/`@Update` run as
`OR ABORT`. Each ticks
`sync_clock` and writes the changed key into `sync_version` as pending, in the writing transaction, unless
`applying` is set:

| Trigger | Fires on | Queues |
|---|---|---|
| `sync_watch_state_insert` / `_update` | any insert/update of `watch_state` | `watch` |
| `sync_favorite_state_insert` / `_update` | any insert/update of `favorite_state` | `favorite_stream` / `favorite_category` |
| `sync_wanted_title_insert` / `_update` | any insert/update of `wanted_title` (v26) | `wanted`, with `providerId` 0 |
| `sync_followed_sport_insert` / `_update` | any insert/update of `followed_sport` (v29) | `followed_sport`, with `providerId` 0 and `<kind>:<source>` as `contentType` |
| `sync_tombstone_insert` | a new `sync_tombstone` row | the tombstone's own kind; stamps `deletedAt` when it is 0 |

Row deletions fire nothing: a removal is queued through its tombstone, and rows deleted with their
provider or profile are covered by that one's tombstone.

### Catalogue Lifecycle, Orphan Pruning and Compaction
Catalog entries (`xtream_streams`, `xtream_series`, `xtream_episodes`, `xtream_categories`, `favorite_state`, `xtream_epg_cache`, and `watch_state`) reside in `xtream_v2.db`, while the provider entities that own them live in `providers.db`. Because SQLite cannot enforce cross-database foreign key cascades, deleting a provider in `providers.db` does not automatically purge its rows in `xtream_v2.db`.

1. **Cascaded Provider Deletion:** `ProviderRepository.deleteProvider(id)` cascades through all catalog tables in `xtream_v2.db` (and the provider's `sync_tombstone` / `sync_version` rows), clears its SharedPreferences (`provider_creds_{id}`, `media_cache_{id}`, `xtream_cache_{id}`) and deletes every profile's `provider_creds_{id}_profile_*` / `media_cache_{id}_profile_*`, and removes its EPG sources with their `epg_index.db` rows. Catalogue rows go 1,000 per commit (`deleteInBatches`), and no `VACUUM` follows: see 6.
2. **Orphan Pruning (`pruneOrphanedCatalogData`):** Sweeps only the downloaded catalogue (`xtream_streams`, `xtream_series`, `xtream_episodes`, `new_episode`, `xtream_categories`, `xtream_epg_cache`, `catalogue_image_prefix`) for `providerId NOT IN (valid ids)`, in the same 1,000-row commits, plus orphaned cache SharedPreferences (`media_cache_*`, `xtream_cache_*`). **Never `favorite_state` or `watch_state`**: "orphaned" is inferred from `providers.db`, and whenever the two files disagree (a reset or restored `providers.db`, a provider synced in between the read and the delete) the inference is wrong — it used to delete every favourite and history row. Those go only with `deleteProvider`. Orphaned credential files (`provider_creds_*`) and EPG sources (without sync tombstones) are removed only by the user's "Shrink Database". The provider list is read again before each step. See the next level rock solid resilience plan → R-02.
3. **Safety Circuit Breaker:** If `validProviderIds.isEmpty()`, `pruneOrphanedCatalogData()` immediately aborts and returns `(0, 0)`, preventing accidental deletion if provider loading ever returned empty.
4. **Automatic Background Maintenance:** `sweepOrphanedCatalogData` (never throws; a full disk or locked database is recorded in the crash log and skipped) runs during scheduled `EpgSyncWorker` runs, and at app start only when `orphan_sweep_pending` is set — a provider deletion was interrupted. It used to run unguarded from the nav hosts' composition on every start, a full scan of the catalogue tables competing with Home's first queries, and an exception there crashed every launch (R-03, R-17).
5. **Manual Maintenance ("Shrink Database"):** Exposed in Settings → Sources & Guide → "Shrink Database" (`SettingsViewModel.pruneDatabase()`), passing `userRequested = true` to force compaction and report rows removed and bytes reclaimed.
6. **Space and the WAL:** `xtream_v2.db` runs `auto_vacuum = FULL`, so freed pages go back to the filesystem as rows are deleted — a `VACUUM` only defragments. In WAL mode a `VACUUM` first rewrites the whole database into `xtream_v2.db-wal`: measured 258 MB on a 263 MB database, room a low-storage TV may not have. It therefore runs only for the manual "Shrink Database" (`userRequested = true`, followed by `PRAGMA wal_checkpoint(TRUNCATE)`), never automatically. Deleting in 1,000-row commits keeps the WAL peak at ~13 MB for a 285k-row provider (one unbounded `DELETE`: 70 MB). The image address rewrite after the upgrade to v34 also runs in 1,000-row commits (11 MB WAL peak); one transaction for the whole catalogue (as a Room migration would be) made a 413 MB WAL on a 327 MB database.

---

## 4. Per-Provider Local Storage (SharedPreferences)

Located in `media_cache_{providerId}.xml`. Stores user-specific data that is not provided by the media server.

**Per profile:** `recent_categories_{contentType}` and the `last_*` bookmarks belong to one profile.
The `default` profile keeps them in `media_cache_{providerId}.xml`, where they always lived; any
other profile has its own `media_cache_{providerId}_profile_{profileId}.xml` holding the same keys.
The migration flags stay in the shared file. Provider deletion and the orphan sweep remove the
per-profile files along with the shared one.

**Jellyfin track choices (per profile):** `server_tracks_item_{contentType}_{localId}` (a film or an
episode) and `server_tracks_series_{contentType}_{localId}` (a show: the fallback of its episodes) =
`<audio>|<subtitle>|<updatedAt>`, the player's track indexes (-1 for subtitles off, empty for no
choice; no `updatedAt` from the first build). Written by `MediaRepository.savePlaybackPosition` for a
server-backed source, never in `watch_state`; synced as `track_choice` (§3 `sync_version`). Deleting
the Default profile removes them from the shared file.

### Stored JSON Objects
Data is stored as serialized JSON strings of Kotlin Data Classes.

| Key | Data Class | Description |
|-----|------------|-------------|
| `recent_categories_{contentType}` | `List<RecentCategory>` | Last 20 browsed categories, one key per content type (`LIVE_TV`, `MOVIES`, `TV_SHOWS`). Still a capped blob — see the note below. |

**Retired:** `watch_history_v3` (and its `watch_history_v2` predecessor) no longer exist. Watch
position and completion live in the `watch_state` table (§3). On the first `setProvider()` after
upgrade, `MediaRepository.backfillAndPurgeWatchState()` copies the blob into `watch_state`, sets
`watch_state_migrated_v1`, then removes both keys. The flag is per-provider, never global, so a
provider not opened between the dual-write and purge releases still gets copied before it is purged.

**Retired:** `favorites_v2` and `favorite_categories` no longer exist either. Favourites live in the
`favorite_state` table (§3). `MediaRepository.backfillAndPurgeFavorites()` copies both blobs on the
first `setProvider()` after upgrade, sets `favorites_migrated_v1`, then removes both keys — again
per-provider, never global.

`recent_categories_{contentType}` is the last remaining capped blob (20 entries, and a decode failure
yields an empty list). It is left as-is deliberately: it is a convenience list the user never
curates, so eviction there is the intended behaviour rather than data loss.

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

Located in `app_settings.xml`. Backed by `AppSettings` (`code/core/network/.../AppSettings.kt`).

| Key | Type | Description |
|-----|------|-------------|
| `admin_<profileId>` | BOOLEAN | That profile is an Admin (code: `AppSettings.admin`) (absent = off). Synced per profile; removed with the profile. Replaced `dev_mode_<profileId>` and, before it, the install-wide `dev_mode`: a one-time upgrade at startup copies each `dev_mode_<profileId>` to `admin_<profileId>` (unless it is already there), gives the install-wide `dev_mode` to every other profile, and then removes the old keys (read as the fallback until then) |
| `child_profile_<profileId>` | BOOLEAN | That profile is a child's (absent = off): kids' filters, never Admin or Nerd. Synced per profile; removed with the profile |
| `nerd_mode_<profileId>` | BOOLEAN | That profile is a Nerd (absent = off): it sees the stats and extra information. Read as off for a child. Synced per profile; removed with the profile — see the Nerd role plan |
| `autoplay_next_episode_<profileId>` | BOOLEAN | "Play next episode automatically" for that profile (absent = off): near an episode's end the next one is offered and starts when it ends (Xtream). Synced per profile, like `admin` |
| `audio_language_<profileId>` | TEXT | That profile's audio language for films and episodes with no saved track choice: an ISO 639-1 code; absent or blank = no setting (English first, as before). Synced per profile; removed with the profile — see the preferred track languages plan |
| `subtitle_language_<profileId>` | TEXT | That profile's subtitle language: an ISO 639-1 code, `off`, or absent / blank for the stream's default. Synced per profile; removed with the profile |
| `subtitles_other_audio_only_<profileId>` | BOOLEAN | Subtitles in `subtitle_language` only when the audio is in another language (absent = on). Synced per profile; removed with the profile |
| `pin_hash_<profileId>` | TEXT | That profile's optional 4-digit PIN as `ProfilePins` stores it (`salt:hash`, salted PBKDF2); absent or blank = no PIN. Synced per profile (a removal as blank); removed with the profile — see the profile pin plan |
| `pin_failures_<profileId>`, `pin_wait_until_<profileId>` | INT, LONG | Wrong PINs in a row for that profile on this device, and when it may be tried again (epoch ms; 0 = now). Per device, never synced; removed with the profile |
| `parental_kids_categories`, `parental_kids_film_categories`, `parental_adult_categories`, `parental_hidden_titles`, `parental_exceptions` | TEXT | The five Parental Controls lists, each a JSON array of entries. One for the household, synced as one shared record per list, so the later edit replaces the whole list. Filled once with the app's words (`AppSettings.seedParentalListsOnce`). |
| `child_lock_failures`, `child_lock_wait_until` | INT, LONG | Wrong PINs in a row typed to leave a child profile on this device, and when one may be tried again (epoch ms; 0 = now). The child lock's own count, apart from each profile's. Per device, never synced |
| `last_tab_<profileId>` | TEXT | The tab (`HOME` or a section's `ContentType`) that profile last had open in the phone's bottom bar, opened at the next start. Per device, never synced; removed with the profile |
| `active_profile_id` | TEXT | Profile using this device; absent means `default`. Per device, never synced |
| `last_provider_<profileId>` | TEXT | Retired (multi-source Phase 6): `providerKey` of the provider that profile last picked. No longer written nor synced (a value an older build sends is ignored); read only by the one-time upgrade to per-profile sources (`profile_sources_seeded_v1`) |
| `profile_sources_<profileId>` | TEXT | The sources that profile has: a JSON array of `providerKey`s (sorted). Absent = none stored (a profile from before the upgrade, or one synced from an older build); a key with no provider on this device is kept and skipped (`ProviderRepository.profileSources`). A new provider is added to the profile in use's; a new profile copies the profile in use's; removed with the profile. Synced per profile and per source (`profile_source:<providerKey>` setting records, on or off; linking seeds one for every source on or known here) — see the multi-source search history plan → Phase 2 |
| `profile_sources_seeded_v1` | BOOLEAN | One-time flag, per install (never synced): `AppSettings.seedProfileSourcesOnce` has given each profile without `profile_sources_<profileId>` its last-picked provider (if it still exists here), else the one an older build marked `isActive`. Run at startup and before a provider is added; never overwrites a value received by sync; what it writes isn't sent |
| `profile_source_records_queued_v1` | BOOLEAN | One-time flag, per install (never synced): `ProfileRepository.seedProfileSourceRecordsOnce` has seeded the per-source `profile_source:<providerKey>` records for every profile with stored sources — for a device linked before they existed, which linking would never seed again — at the clock of the whole-list `profile_sources` record it replaces, so a newer change made on another device first still wins. Run at startup, after `profile_sources_seeded_v1` |
| `last_shrink_at_ms`, `last_shrink_duration_ms`, `last_shrink_rows_removed`, `last_shrink_bytes_reclaimed` | LONG | Stats of the last orphan prune (`pruneOrphanedCatalogData`, manual "Shrink Database" or the automatic sweep), shown to a Nerd. Per device |
| `share_now_playing` | BOOLEAN | Live sync: publish what this device is playing to its sync group (default off; turned on when the device joins a group). Per device, never synced — see the live sync now playing plan |
| `share_logs_with_group` | BOOLEAN | Live sync: send this device's report (`device_report:<deviceId>`) to its sync group (default on; off sends one empty report). Per device, never synced — see the device diagnostics sync plan |
| `diagnostics_cleared_at` | LONG | When Logs → Clear last ran on this device (epoch ms; absent = never). The device report leaves out older entries and exits. Per device, never synced — see the device diagnostics sync plan |
| `theme_id_<profileId>` | TEXT | That profile's colour theme (absent = `deep_night`). Synced per profile; a new profile copies the profile in use's; removed with the profile. Replaced the device-wide `theme_id`, which is copied to every profile on upgrade and then removed (read as the fallback until then) |
| `ui_style_id_<profileId>` | TEXT | That profile's Look and Feel, independent of colour (absent = `modern`). Synced, copied, removed and upgraded from the device-wide `ui_style_id` like `theme_id_<profileId>` |
| `ui_theme_id_<profileId>`, `poster_backdrop_<profileId>` | TEXT, BOOLEAN | That profile's UI theme (absent = `custom`; an unknown id reads as Custom) and its Poster in the Background switch (absent = on). Synced per profile; removed with the profile |
| `accent_id_<profileId>` | TEXT | That profile's accent colour (absent = `theme`, the colour theme's own accent; otherwise a preset id such as `blue`; an unknown id reads as `theme`). A packaged UI theme does not change it. Synced per profile, in the settings export, copied to a new profile, removed with the profile. An older app version ignores the synced record and the export field |
| `charts_show_missing_<profileId>` | BOOLEAN | That profile's "Titles not in your sources" switch on the Trending rows and a person's page (absent = off). Synced per profile; removed with the profile |
| `ui_scale` | FLOAT | TV Text & Grid Size as picked: 0.4, 0.6, 0.8 or 1.0; absent = Auto (the TV app works it out from the screen) |
| `auto_xmltv_sources_cleaned_v1` | BOOLEAN | One-time cleanup of duplicate / stale automatic Xtream guide sources has run (set only after it succeeds) |
| `epg_refresh_interval_copied_v1` | BOOLEAN | One-time flag, per install (never synced): `EpgRefreshSchedule.copyLegacyIntervalOnce` has written the retired device-wide interval (`epg_auto_refresh` off or `epg_refresh_interval` -1 → -1, else the interval) into every `epg_source` row whose `refresh_interval_hours` is null. Set only after it succeeds |
| `app_language` | TEXT | This device's app language, ISO 639-1 code (`en`, `fr`, `mg`; default `en`). Never synced or exported: a profile with no `ui_language_<profileId>` uses it |
| `ui_language_<profileId>` | TEXT | That profile's own app language (`en`, `fr`, `mg`); absent or blank = follow `app_language`. Synced per profile (key `ui_language`; a received value that is not blank or one of the three codes is dropped), removed with the profile. The language in use is `AppSettings.effectiveLanguage`: the active profile's, else the device's. A profile switch or an edit of the active profile's language runs `LocaleManager.refresh`, and the activity restarts (`LocaleManager.changes`); a value that arrives by sync for the active profile applies at the next launch |
| `provider_name` | TEXT | Legacy single-provider name. Never written any more; a few screens still read it as a fallback (default `My Provider`) until the active provider's name loads |
| `has_provider_cache` | BOOLEAN | Cached "at least one provider exists" flag for a fast cold start (TV) |
| `orphan_sweep_pending` | BOOLEAN | Set while `deleteProvider` runs, cleared when it finishes; still set at the next start means a deletion was interrupted, and that start sweeps for orphaned catalogue rows. Per device, never synced |
| `favorites_max_size`, `cache_expiry_hours` | INT | Unused: nothing reads or writes them. The live values are per provider, in `providers.providerSettings` (`favoritesMaxSize`, `cacheExpiryHours`) |
| `recent_row_size` | INT | How many cards each Recent row shows on this device (1–100). The rows merge every source, so it is one value for the device. Not synced |
| `per_source_playback_moved_v1` | BOOLEAN | One-time flag, per install (never synced): `AppSettings.movePerSourcePlaybackOnce` has written the largest `providerSettings.watchHistorySize` of the sources into `recent_row_size` (only when that key was absent). `watchHistorySize` is read only by this move |
| `show_clock` | BOOLEAN | The screens' clock at the top right (absent = on on a TV, off on a phone). Per device: not per profile, not synced, not exported |
| `clock_background` | TEXT | Backing plate of the TV clock and the player's top-of-hour clock: `none`, `light` (absent = default, 30 % tint + halo), `medium` (50 % tint + halo) or `glass` (`ClockBackground.key`). Per device: not per profile, not synced, not exported |
| `key_input_until` | LONG | When Show Key Input ends (TV, Settings → This Device), epoch ms; 0 or a past time = off. Per device |
| `reminder_lead_minutes` | INT | How many minutes before the start a game reminder rings on this device: 0, 5, 10, 15, 30 or 60 (absent = 10, `ReminderSchedule.DEFAULT_LEAD_MINUTES`). Set through `GameReminders.setLeadMinutes`, which moves the alarms already set. Per device, not synced |
| `show_tmdb_charts` | BOOLEAN | The TMDB chart rows on Home and the Charts lists (absent = on; they show only with a TMDB key). Off, no chart page is read. Per device, set by an Admin; not synced, not exported |
| `show_sports` | BOOLEAN | The sports teams, leagues and games (absent = on). Off, no sports API is called. Per device, set by an Admin; not synced, not exported |
| `new_episodes_told_at_<profileId>` | LONG | The newest find of new episodes that the Home banner told that profile about on this device (ms). Not synced: each device finds new episodes itself |
| `night_audio` | BOOLEAN | Night Audio (absent = off; `NightAudioProcessor.KEY`): quiet speech louder, loud sounds quieter. Per device, not synced; the player service reads the key directly |
| `match_frame_rate` | BOOLEAN | Match Frame Rate (TV, absent = off): the full-screen player asks the display for a mode at the content's frame rate. Per device: not synced, not exported |
| `doh_service`, `doh_custom_url` | TEXT, TEXT | DNS over HTTPS (Settings → This Device): `off` (absent), `cloudflare`, `google`, `quad9` or `custom` (`DohService.key`), and the Custom https address (kept when another service is chosen; Custom without a valid address works as off). Handed to `SecureDns` at start and on each change. Per device: not synced, not exported |
| `watch_delay_seconds`| INT | Delay before a live channel counts as watched (5-120, default 10) |
| `epg_url` | TEXT | Legacy global XMLTV URL. Read once, by `EpgFileManager`'s migration into an `epg_source` row (`migrated_to_sources_v1`); never written |
| `epg_timezone_offset`| INT | Legacy global XMLTV timezone offset (-12..14), carried into that migrated row; never written |
| `epg_auto_refresh` | BOOLEAN | **Retired** device-wide guide auto-refresh switch (default true). Never written, synced or exported any more (P5b); read only for guide sources without an interval of their own (`epg_source.refresh_interval_hours` null) and by the one-time copy. Settings import still reads an older file's `global.epgAutoRefreshEnabled`, only to set that file's guide sources without an interval to off when it is false — it doesn't write this key |
| `epg_refresh_time` | TEXT | **Retired** device-wide refresh time `HH:mm` (default `02:00`). Nothing reads or writes it any more |
| `epg_refresh_interval`| INT | **Retired** device-wide refresh interval hours: 4/8/12/24/48, or -1 (Never); default 24. Read like `epg_auto_refresh` |
| `content_auto_refresh`| BOOLEAN | Background provider content sync toggle (default true) |
| `content_refresh_time`| TEXT | Content refresh start time `HH:mm` (default `04:00`) |
| `cellular_live_multiplier` | FLOAT | Live buffer multiplier on cellular (0.5-3.0). No longer shown or applied (UX overhaul A-W5); kept for settings export / import |
| `cellular_vod_multiplier` | FLOAT | VOD buffer multiplier on cellular (0.5-3.0). No longer shown or applied; kept for export / import |
| `search_history_<profileId>` | TEXT | That profile's last 20 search terms, U+001F-separated. Per device, never synced. The install-wide `search_history` it replaced goes to the `default` profile on upgrade and is removed |
| `epg_search_history_<profileId>` | TEXT | Same, for "Search the guide"; replaced `epg_search_history` the same way |
| `favorite_category_rows_purged_v1` | BOOLEAN | One-time flag, per install (never synced): `FavoriteCategoryRowCleanup` has removed the bogus `fav_cat_<categoryId>` stream favourites from `favorite_state` (every provider and profile, each with a `sync_tombstone`). Set only after the purge succeeds |

There is no active provider since multi-source Phase 6: each profile's sources are `profile_sources_<profileId>`.

---

## 6. Other Persistent Storage (SharedPreferences)

The application uses several specialized SharedPreferences files for internal state management.

| Filename | Keys | Purpose |
|----------|------|---------|
| `epg_file_manager` | `migrated_to_sources_v1` | One-time flag: the legacy global `epg_url` / `epg_timezone_offset` (§5) have been migrated to an `epg_source` row. |
| `epg_indexer_state` | `fts_stale` | Set while the FTS index doesn't match `epg_programme` (a direct-path ingest or a rebuild in progress). Survives process death: still set at the next start, `EpgFtsRebuildWorker` rebuilds it. |
| `xmltv_cache_{providerId}` | (none) | Retired: the parsed-EPG cache is in memory now. `XmltvEpgService` deletes this file the first time it reads the index. |
| `xtream_cache_{providerId}` | timestamps | Xtream catalogue fetch timestamps (`XtreamCacheKeys`, `XtreamContentManager`); `xtream_epg_prefs_purged` marks the one-time purge of the per-stream EPG blobs older builds kept here. `panel_guide_local_as_utc`: whether the source's own guide stamps its local time as UTC (`PanelGuideTimes`), re-measured against its `xmltv.php`. A Jellyfin source's catalogue sync (`JellyfinCatalogueSync`, v33): `jellyfin_sync_watermark_ms` (the server's clock at the start of the last finished sync; the next one asks for items saved since then minus 1 minute), `jellyfin_full_sync_at_ms` (the last full sync; a full one runs weekly), `jellyfin_sync_login` (a hash of the server address and username; a change makes the next sync full) and `jellyfin_sync_mapping` (the mapping version; a new one makes the next sync full). `xtream_cache` (no id) is the legacy single-provider file. |
| `category_filters` | `{providerId}_{profileId}` | Category filters (`CategoryFilters` JSON) of one profile on one provider, via `CategoryFiltersStore`. No key = no filters. A new profile copies the creating profile's keys; provider and profile deletion remove theirs. |
| `provider_creds_{id}` | per-provider | (Encrypted) The source's login, the same for every profile, via `EncryptedSharedPreferences`: `password` (its username is `providers.username`); for Jellyfin also the session that this device uses, `jellyfin_token` and `jellyfin_user_id`, plus `jellyfin_device_id` only for a session that live sync sent (the device id that the server gave the token to; no value: this device's own session). Live sync sends the session (`SyncPayloads.JellyfinSession`) only for a source with no password (Quick Connect); a device takes it unless it has its own. Xtream extra logins' passwords as `extra_password_<username>` beside the main `password`. |
| `provider_creds_{id}_profile_{profileId}` | per-provider, per-profile | **Retired.** A profile's own Jellyfin login in older builds (`username`, `password`, `jellyfin_token`, `jellyfin_user_id`). At startup `ProviderRepository.moveJellyfinLoginsToSources` keeps one per source in `provider_creds_{id}` and `providers.username` (the admin profile in use, else the oldest admin, else the most recently used profile) and deletes every one of these files. |
| `xtream_secure_credentials_{providerId}` | `url`, `username`, `password`, `auth_response`, `remember_me` | (Encrypted) Xtream login credentials and cached auth response, held by `AccountManager`, one file per provider. `xtream_secure_credentials` (no id) is the legacy pre-multi-provider file. |
| `tmdb_secure_key` | `api_key`, `rejected_key` | (Encrypted) The user's TMDB key (`TmdbKeyStore`), app-wide; an empty `api_key` means removed. `rejected_key` is the key TMDB last answered 401 to: while it equals `api_key`, TMDB is off. Synced as the setting `tmdb_api_key` (sealed like every record); never exported. |
| `credential_store_health` | one key per encrypted file name | Plain flags, never secrets: an encrypted file that could not be decrypted (lost Keystore key) was reset, so a failing login can say why. Cleared when a login is saved again. |

## 7. Channel Index Database (`channel_index.db`)
**Version:** 1

The lookup keys of every live channel of every source, so the sports game matcher and Search the
guide find a channel by key instead of building an in-memory index of every channel
(`ChannelIndexDatabase`, `ChannelIndex`, `core:network` `channelindex` package; the channel index
plan). Derived data, like `epg_index.db`: a `SupportSQLiteOpenHelper` database (not Room) on the
bundled SQLite, in WAL mode, built again from `xtream_v2.db`; a new version drops its tables and starts empty. No user
data, no migration.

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
| `signature` | TEXT | What the keys were built for: `<key rules>:<app version code>:<last catalogue sync>:<live channel count>`. Key rules 2 (guide data plan, Phase 3): the normalized name of the new `ChannelNameNormalizer` rules |

A source's keys are built again after its catalogue sync (`ChannelIndex.refreshAfterSync`) and when
its signature changes; keys of the same key rules stay in use meanwhile. Keys of other key rules
(`ChannelIndex.KEY_RULES`, raised when `channelKeys` or the normaliser changes) are never used: the
source is matched the old way until its keys are built again in the background. A source with no keys is
matched the old way until its keys are built in the background. The keys of a deleted source go on
the next match (`ChannelIndex.prune`).

