# EPG (Electronic Program Guide) Implementation Guide

Fijerena has two guide features: the **TV Guide** grid for browsing channel schedules, and **"Search the guide"** (the EPG Browser) for full-text search across the indexed guide. The TV Guide reads the XMLTV guide sources of its source (provider), Search the guide those of every source of the profile in use, all downloaded and indexed into `epg_index.db`; the TV Guide falls back to the source's own EPG (Xtream `get_simple_data_table`) for channels the index doesn't know.

Tables and columns are in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) (`epg_source` and `epg_pipeline_stats` in §1, `epg_index.db` in §2, `xtream_epg_cache` in §3); the index's PRAGMAs, page size and space reclaim in [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md).

---

## Table of Contents

1. [Architecture Overview](#architecture-overview)
2. [XMLTV Pipeline](#xmltv-pipeline)
3. [Background Work](#background-work)
4. [The EPG Index](#the-epg-index)
5. [TV Guide Grid](#tv-guide-grid)
6. [Search the Guide (EPG Browser)](#search-the-guide-epg-browser)
7. [Settings & Configuration](#settings--configuration)
8. [Caching Strategy](#caching-strategy)
9. [File Inventory](#file-inventory)

---

## Architecture Overview

```
     Guide sources (epg_source rows, linked to providers in epg_source_provider)
     hand-added, or the automatic Xtream one (AutoXmltvSources)
                              │
        EpgManagementViewModel / XtreamSessionManager ──► RefreshQueue
        EpgSyncWorker (periodic, foreground) ─────────────┐   │
                              ▼                           ▼   ▼
                 ┌──────────────────────────────────────────────┐
                 │ EpgFileManager (singleton)                   │
                 │  concurrent downloads → Channel → 2 ingesters │
                 │  change detection (304 / content hash)       │
                 └──────────────────────┬───────────────────────┘
                                        ▼
                 ┌──────────────────────────────────────────────┐
                 │ EpgIndexer → epg_index.db (FTS4)             │
                 │  staging tables + swap, or direct;           │
                 │  FTS updated in batches, or rebuilt          │
                 └───────────┬──────────────────────┬───────────┘
                             ▼                      ▼
              TV Guide (EpgViewModel)       Search the guide
              XmltvEpgService, pages of     XmltvSearchService
              30 rows for one day;          → EpgBrowserViewModel
              native EPG fallback           (FTS, max 500 results)
```

---

## XMLTV Pipeline

### EpgFileManager

**Singleton** (`code/core/network/.../xmltv/EpgFileManager.kt`) running the multi-source download-ingest pipeline. One pipeline serves every provider. A run covers a list of guide sources, each one time, also when several providers read it (a shared guide source downloads one time). The run's providers are the links of its guide sources (`epg_source_provider`). Screens read `stateFor(providerId)` or `stateFor(providerIds)`, which shows the run when one of its providers is in the set, and `Idle` for any other run.

**Key design decisions:**
- OkHttp client derived from `NetworkModule.okHttpClient`: 60-second connect timeout, 3-minute read timeout
- **Task retries** (refreshes launched from the screens, through `RefreshQueue`): a failed task is retried up to 5 times, after 1, 2, 4, 8 and 16 minutes, with the state on `Retrying` in between
- **Download retries:** up to 5 attempts per file, waiting 5 s, 10 s, 20 s, 40 s between them (doubling, capped at 60 s)
- **WorkManager retries:** `EpgSyncWorker` (see [Background Work](#background-work))
- **Truncation detection:** `input.read()` returning -1 only means the connection closed, which is indistinguishable from a clean end of body. After the read loop, `totalRead` is compared against the response's `Content-Length` when the server sends one; a mismatch is treated as a download error and takes the retry path, rather than surfacing much later as an `XmlPullParserException` deep in ingestion.
- 128KB I/O buffers
- **One ingestion at a time:** `ingestMutex` serialises runs — the staging tables are a single process-wide pair, and a background sync and a screen's refresh can otherwise overlap
- Task ids carry the provider (`epg_refresh_stale_<providerId>` …), because `RefreshQueue` coalesces same-id submissions

**Staged or direct ingestion:** with at least 1.5× the current `epg_index.db` size and a 50 MB margin free (`shouldUseStaging`, `SpaceNeed.stagedIngest`; a fresh install needs the margin only), a run writes into the staging tables and the live guide stays fully queryable until `EpgIndexer.swapAndRebuildFts` promotes the rows. With less space it writes straight into `epg_programme` / `epg_channel` / `epg_text` (the direct path), each source only when its uncompressed file (10× a `.gz` file) and the margin are free; else that source keeps its guide and a `STORAGE_LOW` error (the low storage plan, LS-Q1). On the direct path `idx_programme_end` is dropped for the run and FTS is stale until the rebuild at the end, so search falls back to a title scan of the texts meanwhile. `REPLACE` only overwrites a programme with the same channel and start, so before writing a source the direct path takes `EpgIndexer.maxProgrammeId()`, and once the source has ingested (and not come back empty) `deleteProgrammesNotRewritten` deletes that source's rows at or under the mark — the listings the new guide no longer has. Without it a changed schedule left the old listings beside the new ones, overlapping in the TV Guide.

**Incremental index update (staged path, clean index):** when the FTS index is not stale, a staged run calls `EpgIndexer.swapAndIndexIncrementally` and does not rebuild the whole index. It works in batches of 5,000 texts (`IncrementalFts.BATCH_ROWS`): the swap in a short transaction (it deletes no text, so the index loses no entry it needs), Add (the FTS entries of the new texts, those above the highest text id before the swap), Clean (the texts that no programme uses any more, with their FTS entries), then Merge. Since v21 the index covers each text once per guide source, so a refresh adds and deletes only the texts that changed. Each batch commits together with its progress row in `epg_fts_progress` (see [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §2), so a batch never runs twice and a stopped run continues at the next start (`resumeIncrementalIndex`, through `EpgFtsRebuildWorker`). Before each batch, `PlaybackPause` waits while video or sound plays, and for one minute after (`PlaybackPause.QUIET_MS`); the state is then `Finalizing` with the phase `Indexing waits`. Until the Add step ends, the refreshed sources are in `pendingIndexSourceIds`, and search reads their rows without FTS (see [Search the Guide](#search-the-guide-epg-browser)). A failed swap rolls back with the previous guide live and its index whole; nothing is marked stale. A run whose index is already stale uses `swapThenMarkIngested` → `swapAndRebuildFts`, the full rebuild in one transaction with the swap.

**Change Detection:**

A refresh that would re-download and re-parse an unchanged source is pure waste. Three mechanisms, in order:

1. **Conditional request.** `downloadSource` sends `If-None-Match` / `If-Modified-Since` from the source's stored `etag` / `last_modified_header`. A `304 Not Modified` short-circuits with no body read at all.
2. **Content hash.** For non-`.gz` sources a SHA-256 is computed in the same read pass and compared to `last_content_sha256`. `.gz` sources cannot be hashed at download time — gzip's mtime header taints the raw bytes even when the decompressed content is identical — so `ingestDownloadedSource` hashes the *decompressed* stream instead (`hashDecompressedGzip`, a read-and-discard pass, not a parse) before committing to a real ingest. A file that starts with the gzip magic bytes (`isGzipFile`) is read as gzip too, whatever its URL: some panels send `xmltv.php` compressed with no `Content-Encoding`.
3. **Staleness guard (`canSkipIngest`).** A hash match only skips ingestion within `STALENESS_FORCE_INGEST_MS` (24h) of the last real ingest. It was there because `ingestFromStream` used to drop programmes ended more than 12h ago, so re-ingesting an identical file cleared them; ingest keeps every programme now, and the daily run just rewrites the same rows.

All three need the live index to actually hold the source's rows (`EpgIndexer.hasProgrammesForSource`, checked once per download and carried on `DownloadedSource.indexHasRows`). With an empty index the validators are not sent (`buildDownloadRequest`) and the hash never skips, so the source is re-downloaded and re-ingested even when the upstream file has not changed. The bookkeeping is kept honest on both sides (G-11): on the staging path `ingestDownloadedSource` returns an `IngestRecord` and `swapThenMarkIngested` writes it (`markIngested`, validators included) only after the swap commits — the direct path marks right after ingest, its rows being live already — and every path that destroys the index (guide settings "Clear All Data", safe mode "Clear caches") calls `EpgSourceDao.resetAllIngestionState()` next to `EpgIndexer.clearAll()`. Those are bookkeeping columns only, so the `sync_epg_source_update` trigger does not queue a live-sync change.

A confirmed-unchanged source:
- skips `EpgIndexer.ingestFromStream` entirely,
- is **excluded** from `swapAndRebuildFts`'s id list at every call site — including it would delete its primary rows and transfer nothing back, since staging was never populated for it,
- carries its last known channel/programme counts forward via `EpgSourceDao.markUnchanged` rather than resetting them to zero,
- is flagged `unchanged = true` in its result, which the EPG management screens render as "Unchanged" in place of download/ingest durations (which would otherwise be stale numbers from whenever it last actually ran).

**Channel-based producer-consumer pipeline (`processAllSourcesInternal`):**

Downloads and ingestion are decoupled via a Kotlin `Channel<DownloadedSource>`.

- **Concurrency:** up to 3 concurrent downloads on phones, 2 on TVs and other fixed devices (a `Semaphore`); 2 ingestion workers
- **Download phase:** each source is downloaded to a cache file (`cacheDir/xmltv_source_<id>_tmp`, on every device). On success the `DownloadedSource` is sent to the ingestion channel; an unchanged one is recorded and skipped.
- **Ingestion phase:** the workers wait for `EpgIndexer.beginBulkIngestion(useStaging)` (started in parallel with the downloads), then ingest each file via `EpgIndexer.ingestFromStream()` in batches of 500 rows on phones, 5000 on TVs.
- **Finalizing:** once nothing is left, `Finalizing("Rebuilding indexes…")`; if any source ingested rows, `Finalizing("Swapping to primary guide…")`, then on the staging path `swapAndIndexIncrementally` (phases `Indexing` / `Indexing waits`; it ends with a full FTS `optimize`, as the merge steps alone kept the removed programmes' entries: 1,662 MB of index for 86 MB of text on darcy) when the index is clean, or `swapThenMarkIngested` when it is stale; on the direct path `rebuildFtsAndUpdateState()`; then `incrementalVacuum()` (2 MB steps that wait while something plays, with no lock held between them) and `endBulkIngestion()`. All inline in the caller's coroutine, so under `EpgSyncWorker` the wake lock covers it. The parsed-EPG cache of every provider linked to a guide source that ingested is cleared.
- **Completion:** `Completed` is emitted only after the swap / rebuild and index restore, and the run summary is written to `epg_pipeline_stats` (`updateLastPipelineStats`).

**Progress tracking (`ActiveSourceProgress`):**

Each active source has real-time progress tracked in a `ConcurrentHashMap<Long, ActiveSourceProgress>`:

| Field | Type | Description |
|-------|------|-------------|
| `sourceId` | Long | The source |
| `label` | String | Source display name |
| `phase` | String | `"Downloading"`, `"Awaiting Ingestion"` or `"Ingesting"` |
| `progressPercent` | Int | 0-100 from bytes read, or -1 if unknown |
| `downloadedBytes` | Long | Bytes downloaded so far |
| `downloadTotalBytes` | Long | Content-Length from server, or -1 |
| `channels` | Int | Channels ingested so far (ingestion phase) |
| `programmes` | Int | Programmes ingested so far (ingestion phase) |

Download progress is computed from `downloadedBytes / contentLength`. Ingestion progress uses a `CountingInputStream` wrapper on the raw file input stream, computing `bytesRead / fileSize`. UI updates are throttled (every 512KB during download, every 50,000 programmes during ingestion).

**State machine (`MultiSourceState` sealed interface):**
| State | Fields | Description |
|-------|--------|-------------|
| `Idle` | — | No processing active |
| `Pending` | — | Task submitted, waiting for the queue or the cellular confirmation |
| `Processing` | `completedCount`, `totalSources`, `activeSourceLabels`, `activeProgress`, `totalChannels`, `totalProgrammes`, `totalDownloadedBytes`, `completedSourceStats` | Actively processing sources with aggregate progress |
| `Retrying` | `attempt`, `maxAttempts`, `nextRetryAtMs`, `reason` | Task failed and is waiting for the next retry attempt |
| `Finalizing` | `phase`, `indexingSourceIds`, `waitingForPlayback`, `totalChannels`, `totalProgrammes`, `totalDownloadBytes`, `durationMs` | Post-ingestion: index rebuild, swap, then the incremental FTS update (`Indexing`, `Indexing waits` while something plays) or the full FTS rebuild |
| `Completed` | `sourcesProcessed`, `errors`, `sourceStats`, `totalChannels`, `totalProgrammes`, `totalDownloadBytes`, `updatedAtMs`, `durationMs` | All sources processed, final stats |
| `Error` | `reason` | Processing failed after all retries |
| `Clearing` | — | "Clear All Data" in progress |

A cancelled run (`CancellationException`) restores the bulk-ingestion state and goes back to `Idle`, not `Error`.

**Lifecycle:**
- `initialize()` — called from `FijerenaApplication.onCreate()`: migrates the legacy global `epg_url` into an `epg_source` row (once), runs the one-time cleanup of automatic Xtream guide sources (below), restores the index state (`EpgIndexer.initialize()`), deletes stray `xmltv_*` cache files, enqueues `EpgFtsRebuildWorker` when a previous session left FTS stale, copies the retired device-wide refresh interval into guide sources without one of their own (once, `epg_refresh_interval_copied_v1`), and then keeps the periodic sync scheduled: it watches `epg_source` and reschedules whenever the shortest interval changes
- `launchRefreshStale(providerId)` / `launchRefreshStale(providerIds)` — one run over the distinct enabled guide sources of the providers (`getEnabledSourcesForProviders`) never ingested or stale by their own interval (`EpgRefreshSchedule.isStale`)
- `launchRefreshFailed(providerIds)` — one run over the distinct guide sources of the providers whose last attempt errored (`getFailedSourcesForProviders`)
- `launchProcessSingleSource(providerId, sourceId)` — one source, same download / staging / swap steps
- `launchClearAllData()` — cancel processing, set `Clearing`, wait for `ingestMutex`, then `EpgIndexer.clearAll()` and `EpgSourceDao.resetAllIngestionState()`
- `setRefreshInterval(sourceId, hours)` — one guide source's auto-refresh interval (`-1` = off); the schedule follows by itself
- `scheduleAutoRefresh(intervalHours)` (private) — one periodic `EpgSyncWorker` (unique work `epg_sync`, `ExistingPeriodicWorkPolicy.UPDATE`, needing a connected network) at the shortest interval among the enabled guide sources of every provider (`EpgRefreshSchedule.workIntervalHours`); no time of day. Cancelled when every source is off (or there are none)
- `refreshOutdatedSources(providerId)` — submits the provider's sources due by their own interval (`EpgRefreshSchedule.isDue`) to `RefreshQueue` as `epg_auto_refresh_<providerId>` (one id per provider, so a second provider's request is not dropped); called by `XtreamSessionManager` when the automatic guide source was added or rewritten
- `processAllSources(sources)` — the pipeline run directly, without `RefreshQueue` or the task retries; used by `EpgSyncWorker`

Each `launch*` call takes an `onCellularConfirm` callback: on a cellular network the EPG management screen asks before downloading.

**Automatic Xtream guide sources** (`xtream/manager/AutoXmltvSources.kt`, GD0c):

An Xtream source gets at most one guide source by itself: `<server>/xmltv.php`, labelled `<host> (Bulk)`. Its row holds no login (since `providers.db` v17): `AutoXmltvSources.fetchUrl` adds `?username=…&password=…` from the encrypted credential store when the guide is downloaded (no password on the device: the guide source shows an error asking for it, without a request). Live sync sends it with the login, inside the encrypted record, because older builds store and fetch it that way; the receiver strips it (`AutoXmltvSources.withoutLogin`). Exports leave it out. No column marks it — `isAutoXmltvSource` recognises the provider's own server (scheme, host, port, path) plus `/xmltv.php` with no query or with credentials (an older row), and the ` (Bulk)` label; anything else is hand-added and never touched (a renamed one included). After every successful login (`login`, `restoreSession`, `updateProviderUrl`) `XtreamSessionManager.reconcileAutoXmltvSource` runs `AutoXmltvSources.reconcile`: the source is rewritten in place when the server changed (a URL change), with its ingest state and validators reset so the next refresh is a real download, and an older row loses its login (nothing else changes); a login with other credentials leaves the row as it is; duplicates are deleted; it is added only when the account has live channels and deleted when it has none. Live channels = any `LIVE` row in this source's catalogue, else one `get_live_categories` request (empty = none; a failure or a 10 s timeout = unknown, which adds and removes nothing). An added or rewritten source is refreshed at once (`refreshOutdatedSources`). A one-time cleanup at start (`AutoXmltvSources.cleanUpOnce`, flag `auto_xmltv_sources_cleaned_v1` in `AppSettings`) collapses what older builds left: per Xtream source it keeps the oldest row (without its login), deletes the rest, and deletes it when no live channels are known (catalogue has films but no live channels after a clean full sync); it adds nothing. Deleted sources lose their guide index rows. All writes go through `EpgSourceDao`, so live sync carries the rewrites and deletions to the group's other devices.

**Provides a guide** (`ProviderSettings.providesGuide`, the sources, guide and profiles plan, D1/P3): null = not decided (on), else the detected or chosen value; `providesGuideSetByUser` marks the viewer's choice, which detection never changes. Off, `reconcile` keeps the automatic source **disabled** (`enabled = false`, never deleted for it, stats kept), adds none and skips the live-channels request; a disabled one also stops a second being added. Detection: after a refresh, a source ingested with 0 channels (no error, not unchanged) that is an Xtream source's automatic source turns the setting off unless the viewer set it (`EpgFileManager.detectEmptyOwnGuides` → `AutoXmltvSources.onEmptyIngest`), which disables the source. Edit Source's switch stores the viewer's choice (`ProviderRepository.setProvidesGuide`) and runs `AutoXmltvSources.reconcileStored`: off disables the source; on enables the same row again (or adds one when the catalogue has live channels) and refreshes it. The guide sources screen labels the disabled automatic source as the source's own guide, off. Its card's switch turns it off on this device only (the row's `enabled`, which does not sync); Provides a guide syncs with the provider row, so turning that off reaches every device. The setting travels with the provider row (sync, export); readers decode with `ignoreUnknownKeys`, so older versions ignore it.

Older builds also created `xtream://<providerId>` sources for an Xtream-API ingest that no longer exists; `EpgIndexer.purgeXtreamApiSources()` deletes any left, with their index rows, at every start.

### RefreshQueue

**Singleton** (`code/core/network/.../queue/RefreshQueue.kt`) providing priority-based task execution with up to 3 tasks running concurrently (`Semaphore(3)`) — not strictly sequential.

- Uses a `PriorityQueue<QueuedTask>` with a `Channel<Unit>(CONFLATED)` trigger
- Tasks are deduplicated by `id` against both the pending queue and already-executing tasks (`activeTasks`, guarded by the same mutex as the queue) — a duplicate submission coalesces into the running task's `Deferred` instead of racing a second execution
- `cancelAll()` cancels every active task's `Job` and clears all pending tasks
- Exposes `isProcessing`, `queuedTaskIds`, and `activeTaskIds` as `StateFlow`

### XmltvParser

**Object** (`code/core/network/.../xmltv/XmltvParser.kt`): streaming XMLTV parsing with `XmlPullParser`, used by `EpgIndexer`.

- `parseChannelForIndex(parser, sourceId)` -> `EpgChannelEntity`
- `parseProgrammeForIndex(parser, sourceId, timezoneOverrideHours)` -> `EpgProgrammeEntity`. A programme without `stop` (the XMLTV DTD lets a feed leave it out) lasts `NO_STOP_LENGTH_SECONDS` (4 hours); `clipOverlaps` then ends it at the next start on its channel. Without `start`, `channel` or a title it is skipped.
- `parseTimestamp(str, timezoneOverrideHours)` — XMLTV timestamp parser. It reads 8 to 14 digits (XMLTV lets a feed leave out the seconds or more; missing digits count as 0) and a zone part with or without a space before it (`splitTimestamp`; the index reads the file's zone with the same split).
- `parse(inputStream, channelFilter, timeWindowSeconds)` — whole-file parse into `XmltvData`; no caller in the app any more

**Timezone override:** a non-zero offset replaces the timezone in XMLTV timestamps, to fix sources that encode local times but label them UTC. It is per source: `ingestDownloadedSource` passes `EpgSourceEntity.timezoneOffsetHours` down to `parseProgrammeForIndex`. The object's own `timezoneOverrideHours` default is never set (0).

---

## Background Work

| Worker / receiver | Work | What it does |
|---|---|---|
| `EpgSyncWorker` | periodic, unique `epg_sync` (all devices) | Runs as a foreground service (`setForeground`, data-sync type on API 34+) so DNS keeps working in Doze. Waits up to 15 s for an active network. Runs at the shortest guide-source interval (see `scheduleAutoRefresh`), so with no guide source on, it doesn't run at all. Works on the sources Search the guide reads (`GuideScope.searchedProviders`: every source of the profile in use that can have channels — all but Jellyfin and SMB): first `ProviderRepository.sweepOrphanedCatalogData(onlyIfPending = false)` (never throws), then each provider's guide sources due by their own interval (`EpgRefreshSchedule.isDue`: never ingested, or older than their interval less one hour; an off source only if never ingested) — or all their enabled sources with input `force=true` — in one `EpgFileManager.processAllSources()` run over the distinct guide sources (`sourcesToRefresh`; a guide source that several providers read is in it one time), directly inside `doWork()`, not `RefreshQueue` and never a launched coroutine, so the wake lock covers download, ingest, swap and FTS rebuild. Retries (`BackoffPolicy.LINEAR`, 10 minutes; WorkManager's ~30 s default just keeps hammering a source that is rate-limiting) when every source of the run failed or the run threw, up to 5 times; a `CancellationException` propagates as a cancellation. |
| `EpgForegroundRefresh` | one-shot `EpgSyncWorker`, unique `epg_sync_foreground` (`KEEP`) | The check while the app is open (`code/core/network/.../xmltv/EpgForegroundRefresh.kt`, installed by `FijerenaApplication`). The periodic work can wait for an idle device (`setRequiresDeviceIdle` on a device with little memory), and a device in use is rarely idle, so its guides ran out. 30 s after the app comes to the foreground (`FIRST_CHECK_DELAY_MS`: start-up and the first screen come first), and then each hour while it stays there, it reads the enabled guide sources of the providers Search the guide reads (`GuideScope.searchedProviders`) through `EpgFileManager.getForegroundDueSources` and applies `EpgRefreshSchedule.isDueInForeground`: due by its interval (`isDue`), or, when its auto-refresh is on and its last fetch is 6 h or more old (`RUNS_OUT_MIN_AGE_MS`, the shortest interval the viewer can pick), its guide runs out soon: the last programme end in the index (`getLatestProgrammeEndTimeForSource`, read only when the stored data does not decide) is less than 12 h away (`RUNS_OUT_SOON_MS`), or the index has no programme of a source whose last fetch had some (`lastProgrammes`). When one is due, it enqueues `EpgSyncWorker` with input `foreground=true` (`KEY_FOREGROUND`), which reads the same rule again when it runs and skips the orphaned catalogue sweep: a network that is not metered (`UNMETERED`: Wi-Fi or Ethernet, never mobile data; the periodic work keeps any connected network) and storage that is not low, no idle device, the same backoff and retries. At most one each hour (`MIN_GAP_MS`, kept in memory), and `KEEP` stops a run that waits, retries or runs from being doubled. The checks stop when the app leaves the foreground. The periodic `epg_sync` does not change. |
| `EpgFtsRebuildWorker` | one-shot, unique `epg_fts_rebuild` (`KEEP`) | Enqueued by `EpgFileManager.initialize()` when `fts_stale` was left set (the process died mid-rebuild) or an incremental update left its row in `epg_fts_progress`. Foreground, like the sync worker. First continues the incremental update where it stopped (`resumeIncrementalIndex`, waiting while something plays); runs the full `rebuildFtsAndUpdateState()` only when the index is stale or nothing was left to continue; then `incrementalVacuum()`; up to 3 retries. |
| `EpgSyncDebugReceiver` | one-shot, unique `epg_sync_debug` (`REPLACE`) | Debug builds only (`code/core/network/src/debug`), guarded by `android.permission.DUMP` so only the adb shell can send it. Enqueues `EpgSyncWorker` with `force=true` and the same backoff. Trigger: `adb shell am broadcast -a org.njarasoa.fijerena.DEBUG_EPG_SYNC -p org.njarasoa.fijerena` |

---

## The EPG Index

`epg_index.db` (schema in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §2, storage in [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md)): channels, programmes, texts (each title, description and category once per guide source), their staging copies, and an FTS4 table (`unicode61`, `matchinfo=fts3`) over the titles and descriptions of the texts. Every query is scoped to the source ids of the enabled guide sources it is asked about (one source's for the TV Guide, `GuideScope.sourceIds` for Search the guide).

### EpgIndexer

**Singleton** (`code/core/network/.../xmltv/epgindex/EpgIndexer.kt`) building the index from XMLTV streams. All writes take its `writeMutex`.

**State machine (`EpgIndexState`):** `NotIndexed` -> `Indexing(progressPercent, channelsIndexed, programmesIndexed)` -> `Optimizing(channelCount, programmeCount)` -> `Indexed(channelCount, programmeCount, indexedAtMs)` | `Failed(reason)`. A refresh of an index that is already `Indexed` stays `Indexed` until its rebuild (`Optimizing`).

**FTS staleness:** `isFtsStale()` is true while the FTS table doesn't match `epg_text`. It is persisted (`fts_stale` in `epg_indexer_state`) so that a rebuild killed mid-way is redone at the next start (`EpgFtsRebuildWorker`). The direct path and standalone rebuilds set it; the staging path never does.

**Key functions:**
- `initialize()` — restores `Indexed` from `epg_index_metadata` (repairing the row from actual counts when it's missing), restores the `fts_stale` flag and returns it. When the index was built again for a new schema version (`EpgIndexDatabase.takeRebuilt`), it first clears the flag and resets every guide source's import record, so the guide downloads again at once
- `setIndexing()` — sets `Indexing` unless already `Indexed`; called once before parallel ingestion begins
- `beginBulkIngestion(useStaging)` / `endBulkIngestion(useStaging)` — drop Room's FTS sync triggers for the run (a single rebuild at the end is far cheaper than per-row FTS maintenance) and restore them after; on the direct path also drop and recreate `idx_programme_end` (the unique dedup index stays, `REPLACE` needs it; `idx_programme_text` stays for the clean-up of unused texts and the stale search) and mark FTS stale
- `ingestFromStream(inputStream, sourceId, timezoneOverrideHours, batchSize, useStaging, isPlaybackActive, onProgress)` — returns `IngestionStats(channelsIngested, programmesIngested)`. Batches of `batchSize` rows, each its own `withTransaction`; channels inserted with `IGNORE`, each with its number in the source (`ChannelRefs`: a direct import keeps the numbers it gave before); programmes with `REPLACE` on the unique `(source_id, channel_ref, start_epoch)`, each with the id of its text (`GuideTexts`: found through `idx_text_hash`, else a new text; a staged import also finds its source's live texts and writes only the new ones to `epg_text_staging`, as negative ids). A programme on a channel the file never lists is deleted at the end of the import and not counted (no screen can show it). Writes the staging tables when `useStaging`. Keeps every programme, past or future; no date filter. After a source ingests, `EpgIndexer.clipOverlaps` ends each of its programmes at the next start on the same channel where it runs past it (`EpgIndexDao.clipOverlaps` / `clipOverlapsStaging`: one `UPDATE` through the dedup index, on the staging rows before the swap or, on the direct path, after the stale-row delete). Programmes sharing a start both end at the next later one. See the guide overlaps plan. Sleeps between batches (5 ms for channels, 100 ms for programmes) only while video is playing. An `OutOfMemoryError` is rethrown as an `IOException`, failing that source.
- `swapAndRebuildFts(sourceIds)` — staging path: in **one** transaction, `EpgIndexDao.executeSwap` (delete those sources' primary channels and programmes, copy their staging rows in with the staging texts given ids above the highest text id, clear their staging), the delete of unused texts, the FTS rebuild and the metadata row. WAL readers see the old guide + old FTS until the commit, then the new pair, so nothing is marked stale and search keeps working through the refresh. Failure rolls both back and restores the previous state; throws.
- `rebuildFtsAndUpdateState()` — direct path and standalone rebuilds (`EpgFtsRebuildWorker`, `purgeXtreamApiSources`): marks FTS stale at entry, checkpoints the WAL (`PASSIVE`), deletes the ended programmes and the unused texts, runs `INSERT INTO epg_text_fts(epg_text_fts) VALUES('rebuild')` and `optimize`, writes the metadata row, marks FTS clean and publishes `Indexed`; `Failed` on error
- `clearAll()` — deletes the database file with its WAL/SHM (`EpgIndexDatabase.destroy`) and reopens it empty: instant, where `DELETE FROM` took 10+ minutes on 4M+ rows. Guide sources live in `providers.db` and are not touched; the callers reset their ingest state
- `purgeOldProgrammes(cutoffEpoch)` — delete programmes ended before the cutoff and the texts no programme uses, rebuild FTS, update metadata, incremental vacuum
- `incrementalVacuum()` — reclaims free pages; see [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md) §3
- `hasProgrammesForSource(sourceId)` — whether the live (primary) tables hold any programme of the source; false on failure
- `purgeXtreamApiSources()` — see "Automatic Xtream guide sources" above

---

## TV Guide Grid

A one-day channel schedule for one list of live channels: a category, or Recent / Favourites.

### XmltvEpgService

**Class** (`code/core/network/.../xmltv/XmltvEpgService.kt`, one per provider) bridging the index into `EpgResponse`.

**Guide pages (GD4):** `MediaRepository.getGuideForItemsInWindow(items, dayStart, dayEnd)` answers one page of rows for the selected day: `XmltvEpgService.getEpgForChannelsInWindow` matches the page's channels and runs **one** index query, `EpgIndexDao.getProgrammesInWindow` (the asked channels `xmltv_id IN (…) AND source_id IN (…)`, then their programmes with `end_epoch > :windowStart AND start_epoch < :windowEnd` and their texts, only the columns a cell draws; plan: `SEARCH c USING INDEX sqlite_autoindex_epg_channel_1`, `SEARCH p USING INDEX idx_programme_dedup (source_id=? AND channel_ref=? AND start_epoch<?)`, `SEARCH t USING INTEGER PRIMARY KEY`). A programme straddling either edge of the day is in; one ending exactly at midnight or starting exactly at the next is not. A channel indexed from several sources keeps one programme per start time. No parsed cache on this path (the ViewModel caches pages). The index answers whenever it knows these channels — rows in the window, or, when the window is empty, `getLatestEndForChannels` finds programmes elsewhere (the answer then carries `GuideData.latestEndSec`, "the data stops before this day"); only when it knows nothing about them does the page go to the source's native EPG (`provider.getEpgBulk`, cached in `xtream_epg_cache`), fetched whole and cut to the window (`windowListings`, the same predicate). `GuideData.source` says which answered (`XMLTV` or `NATIVE`), `updatedAtMs` the index build time or the newest `xtream_epg_cache` row. Debug builds log each page: `GuidePage: guide page: 30 channels from the index in N ms` (or `from the source EPG`).

**Outside the grid:** `MediaRepository.getGuideForItems` / `getEpgBulkForItems` (the player) read the index for now − 24 h to now + 24 h through the parsed-EPG cache (see [Caching Strategy](#caching-strategy)), then fall back to the native EPG; `getNowPlayingFromIndex` answers the Live TV list's "what's on now".

**Channel matching** (`GuideChannelLookup`, 6-tier fallback): exact `epgChannelId` -> case-insensitive `epgChannelId` -> exact display name -> normalized name -> normalized `epgChannelId` against normalized names -> contains match (`ChannelNameNormalizer.holds`). The normalized name keeps the letters and digits of every script without accents ("GR: ΣΚΑΪ HD" → `σκαι`, "FR| TÉVA FHD" → `frteva`). The contains tier needs the shorter name to have 4 characters or more, the same digit runs when both names have digits ("Sky Sports 1" is not in "Sky Sports 10"), and the shorter name to be 40 % of the longer one or more, or to start it and have a digit; the guide channel → stream match (`EpgChannelMatcher`, the channel index) uses the same rule. Each tier is one `epg_index.db` lookup for the channels asked for (the match keys `xmltv_id_lower` and `name_normalized` are written when the guide is indexed, see `docs/developer/DATABASE_SCHEMA.md` §2); nothing reads or normalises every guide channel. The contains tier is one scan of the name index for each channel, or one read of the names for more than 8 channels at once. `XmltvEpgService` keeps up to 1,000 results (misses too) for the current index build and guide sources; `dropChannelMaps` (background, film start) and `clearCache` clear them. `matchGuideChannels` exposes the result (item id → xmltv id) for "Search the guide".

### EpgViewModel

**ViewModel** (`code/core/ui/.../viewmodels/EpgViewModel.kt`) driving both grids.

**State (GD1):**
- `Loading`
- `Ready(channelRows, timeSlots, currentTimeSlot, selectedDate, listedCount, totalCount, source, updatedAtMs, devStats, loadedCount, lastListingEndSec)` — `channelRows` holds **every** channel of the list (GD4, no cap); rows of a page not loaded yet have no programmes. `listedCount` counts loaded rows with at least one programme on the day (a channel that answered `[]` is not listed), `loadedCount` the rows on loaded pages, `totalCount` all channels. Both screens show "N of M channels have listings · <XMLTV guide|source EPG> · updated <relative>" under the title once every page is loaded, and "N of K loaded channels have listings · M in all · …" until then; `devStats` ("x/y channels answered · p/P pages · first Nms") as a dimmed line beneath it for a Nerd only — never in the title. `source` is the layer behind the first page with listings. `lastListingEndSec` is the latest end among the loaded day's listings ("Listings end at …").
- `NoListings(reason, selectedDate, source?, updatedAtMs?)` — every row empty for the day; replaces the blank grid with a centred message. `reason`: `STALE` (listings exist but stop before the day), `INDEX_EMPTY` (index built, nothing for these channels), `NONE` (no index, no native data).
- `NoGuide` — decided **per source** (GD4, `MediaRepository.hasGuideForSource`): the source has no native EPG and no enabled guide source of its own; another source's indexed guide does not count. The message points at Edit Source → Guide sources.
- `Error(message)` — channels or guide failed to load.

**Flow (GD4, paged):**
1. Loads the channel set once (kept across day changes, reloaded by Refresh): `recent` / `favorites` resolve through `CategoryViewModel.virtualCategoryItems` (the repository's Recent list / favourites snapshot), any other id through `repository.getItems`; category-marker rows (`##### 4K #####`, `MediaItem.isCategoryMarker`) are dropped (`guideChannels`). Every channel is kept — ids, names, logos are cheap.
2. Listings load per **page of `PAGE_SIZE` = 30 rows**, for the selected day only (`repository.getGuideForItemsInWindow`, one index query per page), through `GuidePager`, which caches pages per (day, page) for the screen's life; Refresh (`forceRefresh`) clears it along with the native EPG and parsed-EPG caches. A day revisited, or rows scrolled back to, come from the cache.
3. On open (and on a day change) it loads the pages of the rows last on screen (first open: page 0). If none of them has a listing it reads on, up to `PROBE_PAGES` = 4 pages, before deciding: every channel loaded and none listed → `NoListings` (reason from `GuideData.latestEndSec`: data that stops before the day → `STALE`); otherwise `Ready`, empty rows and all, with the partial status line.
4. The grids report the rows on screen (`onRowsVisible(first, last)`): the VM loads the pages they fall on, plus the next page once they come within `PREFETCH_ROWS` = 5 rows of it (`pagesToLoad`). Each page that arrives re-emits `Ready`; a page that fails stays empty (no error screen) and is asked for again when its rows next come into view. A day change cancels the old day's page loads.
5. Generates 48 x 30-minute `TimeSlot` objects covering the full day.

**Row actions (GD6):** `isFavoriteChannel`, `toggleFavoriteChannel` (removing one in the Favourites guide reloads the rows without it) and, in the Recent guide of a source that keeps its own history, `removeFromRecent`.

There is no in-grid search (GD5, G-9): the grid's Search opens "Search the guide" with this guide's list as `Screen.EpgBrowser(categoryId, categoryName)`.

**Entry points (GD5):** the category header's TV Guide (that category); Search the guide's TV Guide button (`recent`, the sources, guide and profiles plan, D7; Home has no TV Guide button since P7); on TV, the full-screen OSD's Guide button (the list being zapped through, `focusChannelId` = the playing channel — entry focus lands on its row; the mobile grid scrolls to it).

### Grid Layout

**Layout engine** (`code/core/ui/.../guide/GuideLayout.kt`, GD2, unit-tested in `GuideLayoutTest`): pure Kotlin, shared by both platforms. One horizontal scale per platform (TV 1 h = 240 dp, `DP_PER_MINUTE`; phone 1 h = 160 dp, `PHONE_DP_PER_MINUTE`; the caller converts with its density and UI scale) maps epoch seconds onto a canvas whose x = 0 is the selected day's local midnight: `xFor`, `timeAt`, `widthFor` (true duration — a short programme is never stretched to fit its label; `GuideCell.labelFits` is false below the minimum label width and the label is dropped, the slot keeps its width), `visibleRange` / `composeRange` (the viewport ± one viewport, quantised to half-viewport steps, empty until the viewport is measured), `cellsIn` (a row's programmes overlapping a range, clipped to the day, so a programme straddling midnight starts at x = 0), `tickMarks` (every 30 min on the clock's half-hours), and `programAt` (the programme on at a time, else the nearest — the Up/Down rule).

**TV** (`code/tv/.../feature/epg/TvEpgGuideScreen.kt` + `TvGuideGrid.kt`, GD2): `TvEpgGuideScreen` renders `Loading`, `Ready` and `NoListings` inside `TvGuideGrid`'s chrome and only `NoGuide` / `Error` as `TvErrorState`. The header holds the title, a "date · N of M channels have listings · source · updated …" line (plus the dev-stats line for a Nerd), a line with the focused programme's title · time (a short cell drops its label, GD4 — this is where it can always be read) and, on the right of it, "Listings end at <time>" when now is on the day shown and past its last listing (instead of rows that go silently empty), and a row of labelled buttons — Previous Day, Now, Next Day, Search, Refresh — that keep their icon and text visible when focused. Below it a fixed channel column (`epgChannelColumnWidth`) and a time canvas: the ruler and every row are placed by `GuideLayout` and scrolled by **one** `ScrollState` (each row is a `Layout` of cells at `xFor(start)`, never a `LazyRow`, never a shared `LazyListState`), in a vertical `LazyColumn` under the pinned ruler. Rows compose only the cells in `composeRange`. A vertical now line is drawn across the ruler and the rows, past cells are dimmed, the on-air cell has an accent bar and accent title. The canvas ignores bring-into-view (`LocalBringIntoViewSpec` set to a no-op), so only the grid's own moves scroll it. `NoListings` shows "No listings", the reason and Refresh in the same chrome, so day navigation stays available.

Focus (decided by `GuideFocus` in `onPreviewKeyEvent`, not by geometric search): first open lands on the on-air cell of the first channel with a programme on now (else the first channel with listings), with now about a third in from the canvas's left edge. Left/Right move by programme and scroll the canvas so the new cell's start is on screen; Left from a row's first programme goes to its channel cell, Left on a channel cell goes to the navigation rail, Right from a channel cell goes to the on-air cell when now is on screen, else the cell at the canvas's left edge. Up/Down keep the **time**: the target row's cell containing the focused cell's start (its visible start when it began off-screen), else the nearest; the time sticks across rows until a horizontal move, and a row without listings lands on its channel cell without losing it. Channel Up/Down page by the visible row count. **Paging (GD4):** a row whose page has not loaded is its channel cell over an empty track, so Up/Down and Channel Up/Down walk it like a row without listings — focus lands on the channel cell and the kept time survives; the move scrolls the row on screen, which asks for its page, and when the page arrives (focus still on that channel cell, inside the grid) focus moves on to the cell at the kept time. Up from the first row is the only way into the header (lands on the last button used, else Previous Day); Down from the header returns to the last cell. "Now" on today scrolls to now and focuses the on-air cell of the current row; on another day it reloads today and then does the same. Day changes keep focus on the button pressed. Opened with a `focusChannelId`, first open lands in that channel's row instead (on its channel cell while its page loads, then on the on-air cell). Search opens "Search the guide" on this guide's channels; Back from it lands on the Search button (`NavReturnFocus`). Back on the grid leaves the guide — intercepted in `onPreviewKeyEvent` on the root. **OK (GD6):** on a programme it opens the programme's details panel, whose "Watch channel" opens the Live TV preview on that channel — and "Watch from start", first and focused, replays it from the channel's archive when `CatchupAvailability.isPlayable` says so (catch-up; past cells it holds carry a replay mark); on a channel cell it opens the preview directly. Long-press OK or the Menu key on either kind of cell opens the channel's row actions (favourite, and Remove from Recent in the Recent guide). Both are dialogs: Back closes them and focus returns to the cell (`NavReturnFocus`). `scripts/focus-walks/guide.txt` walks it.

**Mobile** (`code/mobile/.../feature/epg/MobileEpgGuideScreen.kt` + `MobileGuideGrid.kt`, GD3): the top bar's title is "TV Guide · <category>" on one line (ellipsized) with the "N of M channels have listings · source · updated …" line beneath it (dev stats, for a Nerd, sit dimmed under the bar). Below it date tabs — past days back to the longest archive among the channels (catch-up, at most a week; the row opens on Today), Today, Tomorrow, then the next five weekdays (`DAY_TAB_COUNT` = 7; a tab calls `EpgViewModel.loadEpgData(date)`) — and a "Now" chip; the tabs stay while a day loads and in `NoListings` (message + Refresh). The grid is the TV's construction at phone scale: a fixed channel column (`posterWidth`; logo with the name beneath, or the name alone) and a time canvas where the pinned ruler and every row are `horizontalScroll` windows onto **one** `ScrollState`, each row a `Layout` of cells at `xFor(start)` with their true width (label dropped below `minLabelWidthPx`), composing only `composeRange`, in a vertical `LazyColumn`; a horizontal drag on any row or the ruler moves them all. Each row has a dimmed track, so a channel without listings is its channel cell and an empty track. Now line, dimmed past cells, on-air cell with an accent bar and accent title. First open puts now a third in from the left edge; "Now" scrolls there (animated) on today, or loads today and then does. The scroll and list states live in the screen and are saveable, so a day change keeps the time of day and a return from the dock keeps the position. Tap a programme → `ModalBottomSheet` with title, channel, day and time, description, Close and "Watch channel" (`onProgramSelected` → the Live TV dock), and "Watch from start" when the archive holds it (catch-up); replayable past cells carry a replay mark; tap a channel → tune (`onChannelSelected`). Pull-to-refresh (`PullToRefreshBox`) runs `forceRefresh`. **Paging (GD4):** the grid reports the `LazyListState`'s visible rows to `EpgViewModel.onRowsVisible`; rows of pages not loaded yet are their channel cell and an empty track until the page lands. "Listings end at <time>" sits above the grid when now is on the day shown and past its last listing. The top bar's Search opens "Search the guide" on this guide's channels (GD5); a `focusChannelId` scrolls the grid to that row on first open.

---

## Search the Guide (EPG Browser)

Full-text search across the indexed guide of every source of the profile in use (`GuideScope`: its sources that can have channels — all but Jellyfin and SMB; multi-source plan, Phase 7). Opened from Home's "Search the guide" button (book icon, shown only while `EpgIndexer.state` is `Indexed`) as `Screen.EpgBrowser()`, or from a TV Guide's Search as `Screen.EpgBrowser(categoryId, categoryName)`.

### XmltvSearchService

**Class** (`code/core/network/.../xmltv/XmltvSearchService.kt`). Searches the enabled guide sources it is given (`GuideScope.sourceIds`; `GuideScope.providerIdsBySourceId` maps each guide source to the searched providers that read it, in the profile's source order); returns `null` when the index is `NotIndexed`. Each programme-search step has a 10 s timeout.

**Programme search (`search`), in order; no XML-scan fallback exists:**
1. **Raw FTS query** — preserves user-provided FTS operators (AND/OR/NOT/NEAR, as whole words) and quotes; otherwise appends a prefix wildcard `*` to the last token. Typically <100ms. (`EpgSearchPath.FTS_PHRASE`)
2. **Safe FTS retry** — if the raw query returns nothing, fails (e.g. malformed syntax) or times out, strips `" * ( ) :` and retries as one quoted phrase with a prefix wildcard (`"…"*`; reported as `FTS_AND`).

If the FTS index is stale (`isFtsStale()` — direct-path refresh, or an interrupted rebuild being redone), both FTS steps are skipped for a title-only `LIKE '%…%'` scan of `epg_text.title_lowercase` (`EpgIndexDao.searchByTitleLike`, `EpgSearchPath.LIKE_FALLBACK`; `\ % _` escaped), each text once, then its programmes through `idx_programme_text` — under a second on 190,000 texts, same timeout. Only if that times out or fails does it throw `EpgIndexBusyException`; `EpgBrowserViewModel` shows why (`UiState.IndexBusy`) and reruns the query once the index is `Indexed`. The staging path never marks it stale.

While an incremental update runs, the refreshed sources (`EpgIndexer.pendingIndexSourceIds`) are not in the FTS index yet. Search then reads the texts of those sources with a `LIKE` scan of title and description (`EpgIndexDao.searchByTextLike`, `LIKE_FALLBACK`), and the other sources with FTS as usual, and joins the two results.

Programme search covers every programme that hasn't ended yet, with no upper limit (ingest has none either). Max 500 results. There is no channel-name search (removed in P7).

### EpgBrowserViewModel

**ViewModel** (`code/core/ui/.../viewmodels/EpgBrowserViewModel.kt`) orchestrating search and paging. One mode, programme titles; queries shorter than 2 characters are ignored; each search is added to the profile's EPG search history.

**States:** `Idle` | `NoEpgFile` | `Searching` | `IndexBusy(query, refreshing)` | `Results(query, dateGroups, totalPrograms, totalAirings, truncated, searchTimeMs, searchedFromIndex, searchPath)` | `Error(message)`

Results are grouped by start date (Today, Tomorrow, weekday name, or full date for later days); within each date group, programmes are grouped by normalized title+description and sorted by earliest airing time. Each airing is matched to a stream of each source that reads its guide source — a guide source can serve more than one provider (the one guide per URL plan, Design G) — through `GuideAiringMatcher`. `matchAll` gives one match per linked source that has the channel, and `performSearch` makes one `EpgBrowserAiring` per match; an airing with no match goes on the guide source's first source. The matcher uses one `EpgChannelMatcher` per provider (the cache is keyed by provider; `warmCache` after a catalogue sync, cleared on memory trim or a provider change), so the same channel id on two sources matches each source's own stream. `EpgBrowserAiring.providerId` / `EpgBrowserMatchedStream.providerId` carry the source; with more than one source searched, each airing shows a `SourceBadge`. Airings on excluded channels, or in a live category their own source hides for the profile, are dropped. `isHidden` is checked per match, so a child's filter on one source is not bypassed through another source that reads the same guide. The paged results keep a row when no source has its channel, or when at least one source has it not hidden (`GuideAiringMatcher.isShown`). The sports guide lookup (`EpgGuideLookup`) also gives one `GuideProgramme` per linked source. Opening an airing opens `Screen.CategoryList(LIVE_TV, …, providerId)` on the airing's source. Paging 3 serves the large result sets (`searchByTitleFtsPaged`, `getPagedNowPlaying`, 50 per page).

**Filters (screen side):** "Matched only" (`filterMatchedOnly`) keeps airings matched to a stream on any of the searched sources. It is always on: its toggle was removed 2026-10-13 (`matchedOnly = true` in both screens) until a later change gives it a home. Opened from a TV Guide (GD5, `Screen.EpgBrowser(categoryId, categoryName, providerId)` — the guide's source), the ViewModel resolves that guide's channels on that source the way the guide does (`CategoryViewModel.virtualCategoryItems`, else `getItems`) into `contextChannels: GuideChannels` — their stream ids, and the same streams by the guide channel (`MediaRepository.matchGuideChannels`, xmltv id lowercased). Both screens then show an "In <category> only" toggle, on by default, applied after "Matched only" (`filterToStreams`): an airing is kept when its matched stream is one of the guide's, or when it is on one of the guide's guide channels — then it is pointed at the guide's own stream, so it shows and plays the channel the guide shows. Only airings of the guide's own source are kept (`GuideChannels.providerId`).

**Header:** the freshness line, stale / never-run counts and the progress state cover the guide sources of every searched source (`EpgFileManager.stateFor(providerIds)`); Refresh stale refreshes them all in one run (`launchRefreshStale(providerIds)`, each guide source one time). The paged now-playing list reads the same guide sources.

### Search UI

**Search's Guide tab** (2026-10-13, the search guide tab plan): the body of both screens is a pane of its own (`TvGuideSearchPane`, `MobileGuideSearchPane`, the field's text hoisted to the host), which Search's Guide tab hosts with no category context and its own `EpgBrowserViewModel` made when the tab is first shown; the tab shows when `SearchViewModel.hasGuide` (a profile source with live channels, followed on every write to the profile's sources, so a local source's playlist added later shows it). The rules for when the tabs show and what a switch runs are shared from core/ui (`SearchTabs.kt`).

**TV** (`code/tv/.../feature/epgbrowser/TvEpgBrowserScreen.kt`): GlassPanel search, LazyColumn with date group headers, D-pad navigable, search source indicator, an "In <category> only" toggle. The header has **TV Guide** (`EpgGuide` for Recent; Back from the grid lands on it), Refresh, then **Guide sources** (when the profile has a source with live channels, `EpgBrowserViewModel.guideSourceOwners`) opening the one Guide Sources page (`EpgManagement()`, providerId 0, no source chooser); Back lands on that button (its own `NavReturnFocus`, which also holds off the search field's first-open focus).

**Mobile** (`code/mobile/.../feature/epgbrowser/MobileEpgBrowserScreen.kt`): Scaffold, LazyColumn with sticky date headers and expandable programme cards, the same toggles; the top bar's actions are TV Guide, Refresh and Guide sources, as on TV.

---

## Settings & Configuration

**Guide sources** (`Screen.EpgManagement(providerId = 0)`, titled "Guide Sources"; `TvEpgManagementScreen` / `MobileEpgManagementScreen`, `EpgManagementViewModel`): one page for every source on the device that can have live channels (`EpgManagementViewModel.groups`, one `GuideGroup` per source, in the Sources list's order, with `usedByProfile` for the "Not used by this profile" line). Settings → Sources & Guide → Guide Sources and Search the guide's Guide sources button open it at the top (0); the source's Edit Source (Guide sources ›, with the count and last refresh as its value) and the Sources list's Guide button open it on that source's group. Back returns focus to the control that opened it. A guide source is one row per URL; `epg_source_provider` links it to every source that reads it. Several XMLTV sources can be added, edited, enabled/disabled and deleted. Add has a "Use for" check list of the sources (two or more): `addSource(…, providerIds, …)` adds one row linked to each checked source, or links them to the hand-added guide source that already has that URL. Fields: see `epg_source` in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §1.

**Actions:** Refresh Stale (N), Retry Failed (N) (over every group), and per guide source an on/off switch (`setSourceEnabled`; for this device only, as the on/off state does not sync: a source's own guide is turned off on its row, not through Provides a guide, and turning it on sets Provides a guide too when that is off), Refresh, Edit, Auto-refresh and Delete.

**Auto-refresh per row:** each row shows its interval ("Refreshes daily", "Refreshes every 6 hours", "Auto-refresh off"; `EpgManagementViewModel.refreshIntervalHours(source)`, i.e. `EpgRefreshSchedule.intervalHours` with the retired device-wide interval for a not-set row). Its **Auto-refresh** button opens a picker — TV: `SettingsPickerPane` in place of the list, opening on the current value, Left/Back closing it onto the button; phone: `SettingsPickerDialog` — with Off, every 6 h, 12 h, daily and weekly (`REFRESH_INTERVAL_CHOICES`). A value that isn't one of them (4, 8 or 48 h copied from the old setting) is added as an extra checked option (`refreshIntervalOptions`), so it stays until another is picked. Picking calls `EpgFileManager.setRefreshInterval(sourceId, hours)`.

**Status indicators:** green = ingested within the source's stale threshold (`EpgManagementViewModel.staleThresholdMs(source)`), yellow = older than that, red = last attempt errored, gray = disabled or never ingested. A source refreshed as "unchanged" shows "Unchanged" in place of its durations.

**Per-source progress:** percentage, phase ("Downloading" / "Awaiting Ingestion" / "Ingesting", then the finalizing phases, "Indexing" and "Indexing waits" included), byte counts, and channel/programme counts.

**Guide settings** (`GuideSettingsRows`): no device-wide auto-refresh any more (P5b of the sources guide profiles plan: each guide source has its own, above). The retired keys `epg_auto_refresh` / `epg_refresh_interval` are only read, for a guide source without an interval of its own (one synced from an older app version) and by the one-time copy; `epg_refresh_time` is unused. Under Settings → Sources & Guide, **Guide Data Maintenance** — the pipeline's current status and last run (`epg_pipeline_stats`), Cleanup (delete stray `xmltv_*` cache files), Purge (programmes ended more than two days ago) and Clear All Data (with confirmation; status shows "Clearing" while it runs).

**Refresh scheduling (per guide source):** each `epg_source` row has its own `refresh_interval_hours` (`-1` = off; null = not set, which uses the retired device-wide interval; new sources start at 24). `EpgRefreshSchedule` (`xmltv/EpgRefreshSchedule.kt`) holds the rules. A source counts as stale after **its own interval** (`staleAfterMs`); an automatic run takes it up to an hour early (`isDue`), so the periodic `EpgSyncWorker` firing slightly off-schedule doesn't skip a whole cycle; an off source counts as stale after 24h for Refresh stale and the status colour, but an automatic run (the worker, `refreshOutdatedSources`) refreshes it only while it has never been ingested. The one periodic `epg_sync` runs at the shortest interval among enabled sources of every provider and refreshes the due sources of the providers Search the guide reads (`GuideScope.searchedProviders`); adding, removing, switching or changing the interval of a source reschedules it. While the app is open, `EpgForegroundRefresh` also refreshes a source that is due or whose guide runs out in less than 12 h (`EpgRefreshSchedule.isDueInForeground`, see [Background Work](#background-work)). The interval syncs (`SyncPayloads.EpgSource.refreshIntervalHours`, absent = keep the local value) and is exported (`ExportedEpgSource.refreshIntervalHours`; an older file's sources take off when its `epgAutoRefreshEnabled` was off, else stay not set). The retired device-wide keys are neither synced nor exported any more (P5b).

**Source deletion cleanup:** deleting a source also removes its channels and programmes from the index database.

**Import date filter:** none — every programme the guide file lists is ingested, however far in the past or ahead. **Catch-up's past:** a guide page for a day entirely in the past fills, for the channels with an archive (`MediaRepository.getCatchupDays`), the hours before the index's first programme from the source's own guide (`MediaRepository.withArchivePast` / `archivePast`); today's page asks nothing more. The player does the same for a channel with an archive when the index has nothing at the time it needs. The source's own guide (`get_simple_data_table`) is read from `start_timestamp` / `stop_timestamp` with base64 titles decoded (`XtreamEpgAnswer`). **Panel time labelled as UTC:** some panels compute those timestamps from their wall time as if it were UTC (panel-a, Europe/Amsterdam: two hours late, while its `xmltv.php` is right and the archive follows real time). `XtreamEpgManager` compares fresh answers — and, once per process, cached ones — with the same source's automatic `xmltv.php` rows in the index (`OwnXmltvIndex`, never a guide source the user added): exact channel + title + start matches as sent versus read as wall time in the panel's zone (`XtreamPanelClock`). One reading with ≥ 20 matches and ≥ 4× the other wins (`PanelGuideTimes.labelsLocalAsUtc`); the verdict is kept in `xtream_cache_<id>` (`panel_guide_local_as_utc`) and, when true, every listing leaving the manager is read as panel wall time (`PanelGuideTimes.corrected`, per listing so DST is right). The cache keeps the raw answer. No verdict, no change.

**Timezone override:** the per-source offset (-12 to +14) is applied at parse time. Changing it requires re-ingesting the source, because the stored epoch values depend on it.

**EpgSourceDao notable queries:**
- `resetAllIngestionState()` — zeroes every source's ingest stats and error and clears its validators and content hash
- `markIngested()` — records a successful ingest with stats and validators
- `markUnchanged()` — records a confirmed-unchanged refresh (timestamp, error cleared)
- `markError()` — records an error for a source
- `getEnabledSourcesForProvider(providerId)`, and for several providers, each guide source one time: `getEnabledSourcesForProviders(ids)`, `getFailedSourcesForProviders(ids)` (stale sources are picked in `EpgFileManager.getStaleSources(providerId)` by each source's own interval)

---

## Caching Strategy

| Cache | Location | TTL | Purpose |
|-------|----------|-----|---------|
| XMLTV temp file | `cacheDir/xmltv_source_<id>_tmp` | Deleted after ingest; leftovers removed at start and by Delete leftover downloads (Guide data maintenance) | Download staging |
| SQLite index | `databases/epg_index.db` | Until next refresh | Guide data + FTS4 search index |
| Parsed EPG results | In memory, per `XmltvEpgService`, at most 32 channels (least recently used goes first) | 12h, and only for the index build it was parsed from (`indexedAtMs`); cleared after a sync that ingested the provider's sources and by the guide's Refresh | `XmltvEpgService.getEpgForChannels` (player); not the grid since GD4 |
| Native EPG | `xtream_epg_cache` table in `xtream_v2.db` | 6h | The source's own EPG, the fallback when the index has nothing for a channel |
| Guide pages | In-memory (`GuidePager` in `EpgViewModel`), per (day, page of 30 rows) | The guide screen's life; Refresh clears it | TV Guide grid listings |
| Channel matcher | In-memory (`EpgChannelMatcher`), per provider | Until cleared on a provider change | Guide channel → stream matching for "Search the guide"; warmed after each catalogue sync (`ProviderSyncRunner`) |

No XMLTV file is kept: every device downloads to the temp file, ingests from it, then deletes it.

A disk-backed tier for `EpgChannelMatcher` (a `providers.db` table so a cold start skips the ~300-500 ms rebuild on a Shield) was considered and deferred: warming the in-memory cache right after a sync covers most real use, without the schema and serialization cost.

**Network constraints:**
- Refreshes started from the screens ask for confirmation on a cellular network; the periodic worker needs any connected network
- Streaming downloads (128KB buffers, zero in-memory buffering)
- Retries: see [EpgFileManager](#epgfilemanager)

**Memory safety:**
- OkHttp with streaming response body
- Streaming `XmlPullParser` (no in-memory DOM tree)
- Batched INSERTs (500 rows on phones, 5000 on TVs), each in its own `withTransaction`
- `OutOfMemoryError` during ingest is caught in `EpgIndexer.ingestFromStream` (with `System.gc()`) and fails that source as an `IOException`; in "Search the guide" it shows an error ("EPG file too large for search")
- Sleeps between batches (`delay(5)` for channels, `delay(100)` for programmes) while video is playing, to avoid starving playback

---

## File Inventory

### Core Services (`code/core/network/.../xmltv/`)

| File | Type | Description |
|------|------|-------------|
| `EpgFileManager.kt` | Singleton | Channel-based download-ingest pipeline manager |
| `XmltvParser.kt` | Object | Streaming XMLTV parser with per-source timezone override |
| `XmltvSearchService.kt` | Class | Two-tier FTS search (raw query, then sanitized phrase retry); title-only LIKE scan while FTS is stale |
| `XmltvEpgService.kt` | Class | Index -> `EpgResponse` adapter: guide pages, player EPG, now playing, channel matching |
| `EpgChannelMatcher.kt` | Class | Guide channel → stream matching for "Search the guide", one cached per provider |
| `GuideScope.kt` | Class | The guide sources Search the guide reads and `EpgSyncWorker` refreshes (the profile's sources), each mapped to its provider; `GuideAiringMatcher` matches an airing on its own source |
| `XmltvModels.kt` | Data | `XmltvChannel`, `XmltvProgramme`, `XmltvData`, `XmltvSearchResult`, `EpgSearchPath` |
| `EpgBrowserModels.kt` | Data | Browser models (`EpgBrowserProgram`, `EpgBrowserAiring`, `EpgBrowserMatchedStream`, `EpgBrowserDateGroup`, `GuideChannels`) and filters (`filterMatchedOnly`, `filterToStreams`) |
| `EpgSyncWorker.kt` | CoroutineWorker | Periodic background sync — see [Background Work](#background-work) |
| `EpgForegroundRefresh.kt` | Class | The check while the app is open that refreshes a guide that runs out soon — see [Background Work](#background-work) |
| `EpgRefreshSchedule.kt` | Object | Per-source auto-refresh rules: stale / due, due while the app is open, the periodic work's interval, the one-time copy of the retired device-wide interval |
| `EpgFtsRebuildWorker.kt` | CoroutineWorker | FTS rebuild after an interrupted one |
| `src/debug/.../EpgSyncDebugReceiver.kt` | BroadcastReceiver | Debug-only adb trigger for `EpgSyncWorker` |

`EpgSourceEntity.kt`, `EpgSourceDao.kt`, `EpgPipelineStatsEntity.kt` and `EpgPipelineStatsDao.kt` live in `code/core/network/.../provider/`, since their tables are in `providers.db`. `AutoXmltvSources.kt` and `XtreamSessionManager.kt` (automatic guide source) and `XtreamEpgManager.kt` (native EPG, `xtream_epg_cache`) are in `code/core/network/.../xtream/manager/`.

### Queue (`code/core/network/.../queue/`)

| File | Type | Description |
|------|------|-------------|
| `RefreshQueue.kt` | Singleton | Priority-based task executor, up to 3 tasks at once, de-duplicated by id, with cancel support |
| `RefreshTask.kt` | Interface + object | Task contract (id, priority, execute) and the `RefreshPriority` constants |

### SQLite Indexing (`code/core/network/.../xmltv/epgindex/`)

| File | Type | Description |
|------|------|-------------|
| `EpgIndexer.kt` | Singleton | Index builder (streaming, batched, staging swap, FTS rebuild, vacuum); `execPragma` |
| `EpgIndexDatabase.kt` | Room DB | Database singleton (v19, WAL, page-size seeding, incremental auto-vacuum, destroy/recreate) |
| `EpgIndexDao.kt` | DAO | Staging swap, FTS MATCH, LIKE, paged and window queries; `EpgWindowRow` |
| `EpgProgrammeEntity.kt` | Entity | Programme table (channel number, text id, times) |
| `EpgTextEntity.kt` | Entity | Text table, its staging copy and the FTS4 virtual table over the texts |
| `EpgChannelEntity.kt` | Entity | Channel table |
| `EpgProgrammeStagingEntity.kt`, `EpgChannelStagingEntity.kt` | Entity | Staging tables |
| `EpgIndexMetadata.kt` | Entity | Last build's counts and time |
| `EpgIndexState.kt` | Sealed | Indexing state machine |
| `IncrementalFts.kt` | Object | The batched steps of an incremental index update (Add, Clean, Merge) and the `epg_fts_progress` row |
| `GuideTexts.kt` | Classes | `GuideTexts` (each airing's text id: a text the source has, else a new one) and `ChannelRefs` (the channel numbers of one import) |
| `PlaybackPause.kt` | Class | Holds guide indexing back while video or sound plays, and for one minute after |
| `EpgSearchResultRow.kt` | Data | JOIN query result model |

### Models Elsewhere

`code/core/player/.../model/EpgModels.kt`: `EpgProgram`, `EpgResponse`, `EpgChannelRow`, `TimeSlot`. `MediaRepository.kt`: `GuideData`, `GuideSource`.

### ViewModels (`code/core/ui/.../viewmodels/`)

| File | Type | Description |
|------|------|-------------|
| `EpgViewModel.kt` | ViewModel | TV Guide: paging (`GuidePager`), day navigation, row actions |
| `EpgViewModelFactory.kt` | Factory | Creates `EpgViewModel` for a category |
| `EpgBrowserViewModel.kt` | ViewModel | "Search the guide": programme search, matching, context filter, Paging 3 |
| `EpgBrowserViewModelFactory.kt` | Factory | Creates `EpgBrowserViewModel` |
| `EpgManagementViewModel.kt` | ViewModel | Guide sources screen (each source's auto-refresh choices) and guide maintenance |

### UI Screens

| File | Platform | Description |
|------|----------|-------------|
| `code/core/ui/.../guide/GuideLayout.kt` | Shared | Time → x layout engine for the guide grids |
| `code/tv/.../feature/epg/TvEpgGuideScreen.kt` | TV | TV Guide screen |
| `code/tv/.../feature/epg/TvGuideGrid.kt` | TV | Grid (header, channels + time canvas, focus, details panel, row actions) |
| `code/tv/.../feature/epgbrowser/TvEpgBrowserScreen.kt` | TV | "Search the guide" |
| `code/tv/.../feature/epg/TvEpgManagementScreen.kt` | TV | Guide sources |
| `code/tv/.../feature/settings/components/GuideSettingsRows.kt` | TV | Guide data maintenance row and sub-pane |
| `code/mobile/.../feature/epg/MobileEpgGuideScreen.kt` | Mobile | TV Guide screen (date tabs, details sheet) |
| `code/mobile/.../feature/epg/MobileGuideGrid.kt` | Mobile | Grid (channel column + time canvas on `GuideLayout`) |
| `code/mobile/.../feature/epgbrowser/MobileEpgBrowserScreen.kt` | Mobile | "Search the guide" |
| `code/mobile/.../feature/epg/MobileEpgManagementScreen.kt` | Mobile | Guide sources |
| `code/mobile/.../feature/settings/components/GuideSettingsRows.kt` | Mobile | Guide data maintenance row and dialog |

### Integration Points

| File | How EPG is used |
|------|-----------------|
| `MediaRepository.kt` | `getGuideForItemsInWindow()` (guide pages), `getGuideForItems()` / `getEpgBulkForItems()` (index, then native EPG), `getNowPlayingFromIndex()`, `hasGuideForSource()`, `matchGuideChannels()` |
| `CategoryViewModel.kt` | Live TV "what's on now": `getNowPlayingFromIndex()` for the first 50 channels, then the native EPG for the unmatched ones |
| `StreamLoaderViewModel.kt` | Player EPG via `getEpgBulkForItems()` |
| `AppSettings.kt` | `epgAutoRefreshEnabled`, `epgRefreshInterval` (retired, read only); `epgUrl` / `epgTimezoneOffsetHours` only for the one-time migration |
| `FijerenaApplication.kt` | `EpgFileManager.initialize()`, `EpgIndexer.purgeXtreamApiSources()` at start |
| `Screen.kt` (navigation) | `Screen.EpgGuide(categoryId, categoryName, focusChannelId?, providerId)`, `Screen.EpgBrowser(categoryId?, categoryName?, providerId)`, `Screen.EpgManagement(providerId = 0)` |
