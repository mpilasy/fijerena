# EPG (Electronic Program Guide) Implementation Guide

Fijerena has two guide features. The **TV Guide** grid shows channel schedules. **"Search the guide"** (the EPG Browser) is a full-text search across the indexed guide. The TV Guide reads the XMLTV guide sources of its source (provider). Search the guide reads those of every source of the profile in use. All are downloaded and indexed into `epg_index.db`. For channels that the index does not know, the TV Guide falls back to the source's own EPG (Xtream `get_simple_data_table`).

Tables and columns are in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md): `epg_source` and `epg_pipeline_stats` in §1, `epg_index.db` in §2, `xtream_epg_cache` in §3. The PRAGMAs, page size and space reclaim of the index are in [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md).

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

`EpgFileManager` is a singleton (`code/core/network/.../xmltv/EpgFileManager.kt`) that runs the multi-source download-ingest pipeline. One pipeline serves every provider. A run covers a list of guide sources, each one time, also when several providers read it. Thus a shared guide source downloads one time. The run's providers are the links of its guide sources (`epg_source_provider`). Screens read `stateFor(providerId)` or `stateFor(providerIds)`. This shows the run when one of its providers is in the set, and `Idle` for any other run.

Key design decisions:
- OkHttp client derived from `NetworkModule.okHttpClient`: 60-second connect timeout, 3-minute read timeout
- A failed task (a refresh launched from the screens, through `RefreshQueue`) is retried up to 5 times, after 1, 2, 4, 8 and 16 minutes. The state is `Retrying` in between.
- A download is tried up to 5 times per file, with waits of 5 s, 10 s, 20 s and 40 s between the attempts (doubling, capped at 60 s).
- `EpgSyncWorker` has its own WorkManager retries (see [Background Work](#background-work)).
- The download detects truncation. `input.read()` returns -1 only when the connection closed, and a clean end of body looks the same. After the read loop, `totalRead` is compared against the response's `Content-Length` when the server sends one. A mismatch is a download error and takes the retry path. Otherwise it would show much later as an `XmlPullParserException` deep in ingestion.
- 128KB I/O buffers
- One ingestion runs at a time. `ingestMutex` serialises runs, because the staging tables are a single process-wide pair, and a background sync and a screen's refresh can otherwise overlap.
- Task ids carry the provider (`epg_refresh_stale_<providerId>` …), because `RefreshQueue` coalesces same-id submissions

Staged or direct ingestion: a run writes into the staging tables when at least 1.5× the current `epg_index.db` size and a 50 MB margin are free (`shouldUseStaging`, `SpaceNeed.stagedIngest`). A fresh install needs the margin only. On the staging path, the live guide stays fully queryable until `EpgIndexer.swapAndRebuildFts` promotes the rows. With less space, the run writes straight into `epg_programme` / `epg_channel` / `epg_text` (the direct path). It writes each source only when the source's uncompressed file (10× a `.gz` file) and the margin are free. Else that source keeps its guide and gets a `STORAGE_LOW` error (the low storage plan). On the direct path, `idx_programme_end` is dropped for the run, and FTS is stale until the rebuild at the end. Meanwhile, search falls back to a title scan of the texts. `REPLACE` only overwrites a programme with the same channel and start. Thus, before it writes a source, the direct path takes `EpgIndexer.maxProgrammeId()`. Once the source has ingested and has not come back empty, `deleteProgrammesNotRewritten` deletes that source's rows at or under the mark. These are the listings that the new guide no longer has. Without this delete, a changed schedule left the old listings beside the new ones, overlapping in the TV Guide.

Incremental index update (staged path, clean index): when the FTS index is not stale, a staged run calls `EpgIndexer.swapAndIndexIncrementally` and does not rebuild the whole index. It works in batches of 5,000 texts (`IncrementalFts.BATCH_ROWS`), in these steps:

1. The swap, in a short transaction. It deletes no text, so the index loses no entry it needs.
2. Add: the FTS entries of the new texts, those above the highest text id before the swap.
3. Clean: the texts that no programme uses any more, with their FTS entries.
4. Merge.

Since v21, the index covers each text once per guide source, so a refresh adds and deletes only the texts that changed. Each batch commits together with its progress row in `epg_fts_progress` (see [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §2). Thus a batch never runs twice, and a stopped run continues at the next start (`resumeIncrementalIndex`, through `EpgFtsRebuildWorker`). Before each batch, `PlaybackPause` waits while video or sound plays, and for one minute after (`PlaybackPause.QUIET_MS`). The state is then `Finalizing` with the phase `Indexing waits`. Until the Add step ends, the refreshed sources are in `pendingIndexSourceIds`, and search reads their rows without FTS (see [Search the Guide](#search-the-guide-epg-browser)). A failed swap rolls back, with the previous guide live and its index whole. Nothing is marked stale. A run whose index is already stale uses `swapThenMarkIngested` → `swapAndRebuildFts`, the full rebuild in one transaction with the swap.

Change detection:

A refresh that would download and parse an unchanged source again is pure waste. Three mechanisms prevent it, in this order:

1. Conditional request. `downloadSource` sends `If-None-Match` / `If-Modified-Since` from the source's stored `etag` / `last_modified_header`. A `304 Not Modified` short-circuits with no body read at all.
2. Content hash. For sources that are not `.gz`, a SHA-256 is computed in the same read pass and compared to `last_content_sha256`. `.gz` sources cannot be hashed at download time, because gzip's mtime header taints the raw bytes even when the decompressed content is identical. Thus `ingestDownloadedSource` hashes the *decompressed* stream instead (`hashDecompressedGzip`, a read-and-discard pass, not a parse) before it commits to a real ingest. A file that starts with the gzip magic bytes (`isGzipFile`) is read as gzip too, whatever its URL. Some panels send `xmltv.php` compressed with no `Content-Encoding`.
3. Staleness guard (`canSkipIngest`). A hash match only skips ingestion within `STALENESS_FORCE_INGEST_MS` (24h) of the last real ingest. The guard was there because `ingestFromStream` used to drop programmes that ended more than 12h ago, so an ingest of an identical file cleared them. Ingest now keeps every programme, and the daily run just writes the same rows again.

All three need the live index to actually hold the source's rows (`EpgIndexer.hasProgrammesForSource`, checked once per download and carried on `DownloadedSource.indexHasRows`). With an empty index, the validators are not sent (`buildDownloadRequest`) and the hash never skips. Thus the source is downloaded and ingested again even when the upstream file has not changed. The bookkeeping stays correct on both sides. On the staging path, `ingestDownloadedSource` returns an `IngestRecord`, and `swapThenMarkIngested` writes it (`markIngested`, validators included) only after the swap commits. The direct path marks right after ingest, because its rows are live already. Every path that destroys the index (guide settings "Clear All Data", safe mode "Clear caches") calls `EpgSourceDao.resetAllIngestionState()` next to `EpgIndexer.clearAll()`. Those are bookkeeping columns only, so the `sync_epg_source_update` trigger does not queue a live-sync change.

A source confirmed as unchanged:
- Skips `EpgIndexer.ingestFromStream` entirely.
- Is **excluded** from the id list of `swapAndRebuildFts` at every call site. If it were included, the swap would delete its primary rows and transfer nothing back, because staging was never populated for it.
- Carries its last known channel and programme counts forward through `EpgSourceDao.markUnchanged`, and does not reset them to zero.
- Is flagged `unchanged = true` in its result. The EPG management screens then show "Unchanged" in place of the download and ingest durations. Those durations would otherwise be stale numbers from the last real run.

Channel-based producer-consumer pipeline (`processAllSourcesInternal`):

Downloads and ingestion are decoupled through a Kotlin `Channel<DownloadedSource>`.

- Up to 3 downloads run at the same time on phones, and 2 on TVs and other fixed devices (a `Semaphore`). There are 2 ingestion workers.
- In the download phase, each source is downloaded to a cache file (`cacheDir/xmltv_source_<id>_tmp`, on every device). On success, the `DownloadedSource` is sent to the ingestion channel. An unchanged source is recorded and skipped.
- In the ingestion phase, the workers wait for `EpgIndexer.beginBulkIngestion(useStaging)`, which starts in parallel with the downloads. Then they ingest each file through `EpgIndexer.ingestFromStream()`, in batches of 500 rows on phones and 5000 on TVs.
- When nothing is left, the state is `Finalizing("Rebuilding indexes…")`. If any source ingested rows on the staging path, it is `Finalizing("Swapping to primary guide…")`. Then:
  - On the staging path with a clean index, `swapAndIndexIncrementally` runs (phases `Indexing` / `Indexing waits`). It ends with a full FTS `optimize`, because the merge steps alone kept the entries of the removed programmes: 1,662 MB of index for 86 MB of text on darcy.
  - On the staging path with a stale index, `swapThenMarkIngested` runs.
  - On the direct path, `rebuildFtsAndUpdateState()` runs.
  - Then `incrementalVacuum()` runs (2 MB steps that wait while something plays, with no lock held between them), and `endBulkIngestion()`.

  All of this runs inline in the caller's coroutine, so under `EpgSyncWorker` the wake lock covers it. The parsed-EPG cache of every provider linked to a guide source that ingested is cleared.
- `Completed` is emitted only after the swap or rebuild and the index restore. The run summary is written to `epg_pipeline_stats` (`updateLastPipelineStats`).

Progress tracking (`ActiveSourceProgress`):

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

Download progress is computed from `downloadedBytes / contentLength`. Ingestion progress uses a `CountingInputStream` wrapper on the raw file input stream, and computes `bytesRead / fileSize`. UI updates are throttled: every 512KB during download, and every 50,000 programmes during ingestion.

State machine (`MultiSourceState` sealed interface):
| State | Fields | Description |
|-------|--------|-------------|
| `Idle` | None | No processing active |
| `Pending` | None | Task submitted, waiting for the queue or the cellular confirmation |
| `Processing` | `completedCount`, `totalSources`, `activeSourceLabels`, `activeProgress`, `totalChannels`, `totalProgrammes`, `totalDownloadedBytes`, `completedSourceStats` | Actively processing sources with aggregate progress |
| `Retrying` | `attempt`, `maxAttempts`, `nextRetryAtMs`, `reason` | Task failed and is waiting for the next retry attempt |
| `Finalizing` | `phase`, `indexingSourceIds`, `waitingForPlayback`, `totalChannels`, `totalProgrammes`, `totalDownloadBytes`, `durationMs` | Post-ingestion: index rebuild, swap, then the incremental FTS update (`Indexing`, `Indexing waits` while something plays) or the full FTS rebuild |
| `Completed` | `sourcesProcessed`, `errors`, `sourceStats`, `totalChannels`, `totalProgrammes`, `totalDownloadBytes`, `updatedAtMs`, `durationMs` | All sources processed, final stats |
| `Error` | `reason` | Processing failed after all retries |
| `Clearing` | None | "Clear All Data" in progress |

A cancelled run (`CancellationException`) restores the bulk-ingestion state and goes back to `Idle`, not to `Error`.

Lifecycle:
- `initialize()` is called from `FijerenaApplication.onCreate()`. It moves the legacy global `epg_url` into an `epg_source` row (once), runs the one-time cleanup of automatic Xtream guide sources (below), and copies the retired device-wide refresh interval into guide sources without one of their own (once, `epg_refresh_interval_copied_v1`). Then it restores the index state (`EpgIndexer.initialize()`), deletes stray `xmltv_*` cache files, and enqueues `EpgFtsRebuildWorker` when a previous session left FTS stale. Then it keeps the periodic sync scheduled: it watches `epg_source` and reschedules whenever the shortest interval changes.
- `launchRefreshStale(providerId)` / `launchRefreshStale(providerIds)`: one run over the distinct enabled guide sources of the providers (`getEnabledSourcesForProviders`) that were never ingested or are stale by their own interval (`EpgRefreshSchedule.isStale`).
- `launchRefreshFailed(providerIds)`: one run over the distinct guide sources of the providers whose last attempt failed (`getFailedSourcesForProviders`).
- `launchProcessSingleSource(providerId, sourceId)`: one source, with the same download, staging and swap steps.
- `launchClearAllData()`: cancels processing, sets `Clearing`, waits for `ingestMutex`, then calls `EpgIndexer.clearAll()` and `EpgSourceDao.resetAllIngestionState()`.
- `setRefreshInterval(sourceId, hours)`: the auto-refresh interval of one guide source (`-1` = off). The schedule follows by itself.
- `scheduleAutoRefresh(intervalHours)` (private): one periodic `EpgSyncWorker` (unique work `epg_sync`, `ExistingPeriodicWorkPolicy.UPDATE`, needs a connected network and storage that is not low). It runs at the shortest interval among the enabled guide sources of every provider (`EpgRefreshSchedule.workIntervalHours`), with no time of day. It is cancelled when every source is off, or when there are no sources.
- `refreshOutdatedSources(providerId)`: submits the provider's sources that are due by their own interval (`EpgRefreshSchedule.isDue`) to `RefreshQueue` as `epg_auto_refresh_<providerId>`. There is one id per provider, so the request of a second provider is not dropped. `XtreamSessionManager` calls it when the automatic guide source was added or rewritten.
- `processAllSources(sources)`: the pipeline run directly, without `RefreshQueue` or the task retries. `EpgSyncWorker` uses it.

Each `launch*` call takes an `onCellularConfirm` callback: on a cellular network the EPG management screen asks before downloading.

Automatic Xtream guide sources (`xtream/manager/AutoXmltvSources.kt`):

An Xtream source gets at most one guide source by itself: `<server>/xmltv.php`, labelled `<host> (Bulk)`. Since `providers.db` v17, its row holds no login. `AutoXmltvSources.fetchUrl` adds `?username=…&password=…` from the encrypted credential store when the guide is downloaded. With no password on the device, the guide source shows an error that asks for it, and sends no request. Live sync sends the URL with the login, inside the encrypted record, because older builds store and fetch it that way. The receiver removes the login (`AutoXmltvSources.withoutLogin`). Exports leave it out.

No column marks the automatic source. `isAutoXmltvSource` recognises the provider's own server (scheme, host, port, path) plus `/xmltv.php`, with no query or with credentials (an older row), and the ` (Bulk)` label. Any other source is hand-added and never touched, also a renamed automatic source.

After every successful login (`login`, `restoreSession`, `updateProviderUrl`), `XtreamSessionManager.reconcileAutoXmltvSource` runs `AutoXmltvSources.reconcile`:

- When the server changed (a URL change), the source is rewritten in place. Its ingest state and validators are reset, so the next refresh is a real download.
- An older row loses its login, and nothing else changes.
- A login with other credentials leaves the row as it is.
- Duplicates are deleted.
- The source is added only when the account has live channels, and deleted when it has none.

Live channels means any `LIVE` row in the catalogue of this source. With no such row, one `get_live_categories` request decides: empty means none. A failure or a 10 s timeout means unknown, which adds and removes nothing. An added or rewritten source is refreshed at once (`refreshOutdatedSources`).

A one-time cleanup at start (`AutoXmltvSources.cleanUpOnce`, flag `auto_xmltv_sources_cleaned_v1` in `AppSettings`) collapses what older builds left. For each Xtream source, it keeps the oldest row (without its login) and deletes the rest. It deletes the kept row too when no live channels are known, that is when the catalogue has films but no live channels after a clean full sync. It adds nothing. Deleted sources lose their guide index rows. All writes go through `EpgSourceDao`, so live sync carries the rewrites and deletions to the other devices of the group.

Provides a guide (`ProviderSettings.providesGuide`, the sources, guide and profiles plan): null means not decided, which counts as on. Else the value is the detected or chosen value. `providesGuideSetByUser` marks the viewer's choice, which detection never changes. When the setting is off, `reconcile` keeps the automatic source disabled (`enabled = false`). It never deletes the source for this, and keeps the stats. It adds none and skips the live-channels request. A disabled source also stops a second one from being added.

Detection: after a refresh, the setting turns off when the automatic source of an Xtream source ingested 0 channels, with no error and not unchanged, unless the viewer set the value (`EpgFileManager.detectEmptyOwnGuides` → `AutoXmltvSources.onEmptyIngest`). This disables the source. The switch in Edit Source stores the viewer's choice (`ProviderRepository.setProvidesGuide`) and runs `AutoXmltvSources.reconcileStored`. Off disables the source. On enables the same row again, or adds one when the catalogue has live channels, and refreshes it.

The guide sources screen labels the disabled automatic source as the source's own guide, off. The switch on its card turns it off on this device only (the row's `enabled`, which does not sync). Provides a guide syncs with the provider row, so when you turn it off, the change reaches every device. The setting travels with the provider row (sync, export). Readers decode with `ignoreUnknownKeys`, so older versions ignore it.

Older builds also created `xtream://<providerId>` sources for an Xtream-API ingest that no longer exists. At every start, `EpgIndexer.purgeXtreamApiSources()` deletes any that are left, with their index rows.

### RefreshQueue

`RefreshQueue` is a singleton (`code/core/network/.../queue/RefreshQueue.kt`) that runs tasks by priority, up to 3 at the same time (`Semaphore(3)`). It is not strictly sequential.

- It uses a `PriorityQueue<QueuedTask>` with a `Channel<Unit>(CONFLATED)` trigger.
- Tasks are deduplicated by `id`, against both the pending queue and the tasks that already run (`activeTasks`, guarded by the same mutex as the queue). A duplicate submission joins the `Deferred` of the running task and does not start a second execution.
- `cancelAll()` cancels the `Job` of every active task and clears all pending tasks.
- It exposes `isProcessing`, `queuedTaskIds` and `activeTaskIds` as `StateFlow`.

### XmltvParser

`XmltvParser` is an object (`code/core/network/.../xmltv/XmltvParser.kt`) that parses XMLTV as a stream with `XmlPullParser`. `EpgIndexer` uses it.

- `parseChannelForIndex(parser)` -> `XmltvChannel?`
- `parseProgrammeForIndex(parser, timezoneOverrideHours)` -> `XmltvProgramme?`. `EpgIndexer` builds the entities from them. The XMLTV DTD lets a feed leave out `stop`. A programme without `stop` lasts `NO_STOP_LENGTH_SECONDS` (4 hours), and `clipOverlaps` then ends it at the next start on its channel. A programme without `start`, `channel` or a title is skipped.
- `parseTimestamp(str, timezoneOverrideHours)`: the XMLTV timestamp parser. It reads 8 to 14 digits, because XMLTV lets a feed leave out the seconds or more. Missing digits count as 0. It reads a zone part with or without a space before it (`splitTimestamp`). The index reads the zone of the file with the same split.
- `parse(inputStream, channelFilter, timeWindowSeconds)`: whole-file parse into `XmltvData`. No caller in the app uses it any more.

Timezone override: a non-zero offset replaces the timezone in XMLTV timestamps, to fix sources that encode local times but label them UTC. It is per source: `ingestDownloadedSource` passes `EpgSourceEntity.timezoneOffsetHours` down to `parseProgrammeForIndex`. The object's own `timezoneOverrideHours` default is never set (0).

---

## Background Work

| Worker / receiver | Work | What it does |
|---|---|---|
| `EpgSyncWorker` | periodic, unique `epg_sync` (all devices) | Runs as a foreground service (`setForeground`, data-sync type on API 34+), so DNS keeps working in Doze. Waits up to 15 s for an active network. Runs at the shortest guide-source interval (see `scheduleAutoRefresh`), so with no guide source on, it does not run at all. Works on the sources that Search the guide reads (`GuideScope.searchedProviders`): every source of the profile in use that can have channels, which is all but Jellyfin and SMB. First it runs `ProviderRepository.sweepOrphanedCatalogData(onlyIfPending = false)`, which never throws. Then it takes the guide sources of each provider that are due by their own interval (`EpgRefreshSchedule.isDue`: never ingested, or older than their interval less one hour). It takes an off source only if it was never ingested. With input `force=true`, it takes all their enabled sources. It refreshes them in one `EpgFileManager.processAllSources()` run over the distinct guide sources (`sourcesToRefresh`). A guide source that several providers read is in it one time. The run is directly inside `doWork()`, not in `RefreshQueue` and never in a launched coroutine, so the wake lock covers download, ingest, swap and FTS rebuild. It retries (`BackoffPolicy.LINEAR`, 10 minutes) up to 5 times when every source of the run failed or the run threw. The WorkManager default of about 30 s just keeps hammering a source that is rate-limiting. On a device with little memory the periodic work waits for an idle device, and an idle-only job cannot set a backoff, so the WorkManager default applies there. A `CancellationException` propagates as a cancellation. |
| `EpgForegroundRefresh` | one-shot `EpgSyncWorker`, unique `epg_sync_foreground` (`KEEP`) | The check while the app is open (`code/core/network/.../xmltv/EpgForegroundRefresh.kt`, installed by `FijerenaApplication`). The periodic work can wait for an idle device (`setRequiresDeviceIdle` on a device with little memory). A device in use is rarely idle, so its guides ran out. The check runs 30 s after the app comes to the foreground (`FIRST_CHECK_DELAY_MS`), so start-up and the first screen come first. Then it runs each hour while the app stays there. While video plays (`Playing` or `Buffering`), it enqueues nothing and checks again after 5 minutes (`DEFER_WHILE_PLAYING_MS`), so a guide refresh does not use CPU or memory during playback. It reads the enabled guide sources of the providers that Search the guide reads (`GuideScope.searchedProviders`) through `EpgFileManager.getForegroundDueSources`, and applies `EpgRefreshSchedule.isDueInForeground`. A source is due when it is due by its interval (`isDue`). It is also due when its auto-refresh is on, its last fetch is 6 h old or more (`RUNS_OUT_MIN_AGE_MS`, the shortest interval the viewer can pick), and its guide runs out soon. The guide runs out soon when the last programme end in the index is less than 12 h away (`RUNS_OUT_SOON_MS`), or when the index has no programme of a source whose last fetch had some (`lastProgrammes`). The last programme end (`getLatestProgrammeEndTimeForSource`) is read only when the stored data does not decide. When one source is due, the check enqueues `EpgSyncWorker` with input `foreground=true` (`KEY_FOREGROUND`). That run reads the same rule again and skips the orphaned catalogue sweep. It needs a network that is not metered (`UNMETERED`: Wi-Fi or Ethernet) and storage that is not low. The exception is a due source that was never downloaded: then any connected network will do, so a new source does not wait for Wi-Fi. A run that waits for Wi-Fi is replaced by that run (`REPLACE`). The periodic work keeps any connected network. It needs no idle device, and has the same backoff and retries. At most one run starts each hour (`MIN_GAP_MS`, kept in memory). `KEEP` prevents a second run while one waits, retries or runs. The checks stop when the app leaves the foreground. The periodic `epg_sync` does not change. |
| `EpgFtsRebuildWorker` | one-shot, unique `epg_fts_rebuild` (`KEEP`) | Enqueued by `EpgFileManager.initialize()` when `fts_stale` was left set (the process died mid-rebuild), or when an incremental update left its row in `epg_fts_progress`. Foreground, like the sync worker. First it continues the incremental update where it stopped (`resumeIncrementalIndex`, waiting while something plays). It runs the full `rebuildFtsAndUpdateState()` only when the index is stale or nothing was left to continue. Then it runs `incrementalVacuum()`. Up to 3 retries. |
| `EpgSyncDebugReceiver` | one-shot, unique `epg_sync_debug` (`REPLACE`) | Debug builds only (`code/core/network/src/debug`), guarded by `android.permission.DUMP` so only the adb shell can send it. Enqueues `EpgSyncWorker` with `force=true` and the same backoff. Trigger: `adb shell am broadcast -a org.njarasoa.fijerena.DEBUG_EPG_SYNC -p org.njarasoa.fijerena` |

---

## The EPG Index

`epg_index.db` holds channels, programmes, texts, their staging copies, and an FTS4 table (`unicode61`, `matchinfo=fts3`) over the titles and descriptions of the texts. A text is a title, a description or a category, kept once per guide source. The schema is in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §2, and the storage in [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md). Every query is scoped to the source ids of the enabled guide sources it is asked about: those of one source for the TV Guide, and `GuideScope.sourceIds` for Search the guide.

### EpgIndexer

`EpgIndexer` is a singleton (`code/core/network/.../xmltv/epgindex/EpgIndexer.kt`) that builds the index from XMLTV streams. All writes take its `writeMutex`.

State machine (`EpgIndexState`): `NotIndexed` -> `Indexing(progressPercent, channelsIndexed, programmesIndexed)` -> `Optimizing(channelCount, programmeCount)` -> `Indexed(channelCount, programmeCount, indexedAtMs)` | `Failed(reason)`. A refresh of an index that is already `Indexed` stays `Indexed` until its rebuild (`Optimizing`).

FTS staleness: `isFtsStale()` is true while the FTS table does not match `epg_text`. It is persisted (`fts_stale` in `epg_indexer_state`), so a rebuild killed mid-way is done again at the next start (`EpgFtsRebuildWorker`). The direct path and standalone rebuilds set it. The staging path never does.

Key functions:
- `initialize()`: restores `Indexed` from `epg_index_metadata`, and repairs the row from actual counts when it is missing. It restores the `fts_stale` flag and returns it. When the index was built again for a new schema version (`EpgIndexDatabase.takeRebuilt`), it first clears the flag and resets the import record of every guide source, so the guide downloads again at once.
- `setIndexing()`: sets `Indexing` unless the state is already `Indexed`. It is called once before parallel ingestion begins.
- `beginBulkIngestion(useStaging)` / `endBulkIngestion(useStaging)`: drop Room's FTS sync triggers for the run and restore them after. A single rebuild at the end is far cheaper than FTS maintenance per row. On the direct path, they also drop and recreate `idx_programme_end` and mark FTS stale. The unique dedup index stays, because `REPLACE` needs it. `idx_programme_text` stays for the clean-up of unused texts and the stale search.
- `ingestFromStream(inputStream, sourceId, timezoneOverrideHours, batchSize, useStaging, isPlaybackActive, onProgress)`: returns `IngestionStats(channelsIngested, programmesIngested)`. It writes batches of `batchSize` rows, each in its own `withTransaction`. Channels are inserted with `IGNORE`, each with its number in the source (`ChannelRefs`). A direct import keeps the numbers it gave before. Programmes are inserted with `REPLACE` on the unique `(source_id, channel_ref, start_epoch)`, each with the id of its text (`GuideTexts`). The text is found through `idx_text_hash`, else it is a new text. A staged import also finds the live texts of its source and writes only the new ones to `epg_text_staging`, as negative ids. A programme on a channel that the file never lists is deleted at the end of the import and not counted, because no screen can show it. It writes the staging tables when `useStaging`. It keeps every programme, past or future, with no date filter.

  After a source ingests, `EpgIndexer.clipOverlaps` ends each of its programmes at the next start on the same channel where it runs past it. `EpgIndexDao.clipOverlaps` / `clipOverlapsStaging` do this in one `UPDATE` through the dedup index: on the staging rows before the swap, or on the direct path after the stale-row delete. Programmes that share a start both end at the next later one. See the guide overlaps plan. The ingest sleeps between batches (5 ms for channels, 100 ms for programmes) only while video plays. An `OutOfMemoryError` is thrown again as an `IOException`, and that source fails.
- `swapAndRebuildFts(sourceIds)`: the staging path. In one transaction, it runs `EpgIndexDao.executeSwap`, the delete of unused texts, the FTS rebuild and the metadata row. `executeSwap` deletes the primary channels and programmes of those sources, copies their staging rows in, with the staging texts given ids above the highest text id, and clears their staging. WAL readers see the old guide and old FTS until the commit, then the new pair. Thus nothing is marked stale, and search keeps working through the refresh. A failure rolls both back and restores the previous state, and the function throws.
- `rebuildFtsAndUpdateState()`: the direct path and standalone rebuilds (`EpgFtsRebuildWorker`, `purgeXtreamApiSources`). It marks FTS stale at entry, checkpoints the WAL (`PASSIVE`), and deletes the ended programmes and the unused texts. It runs `INSERT INTO epg_text_fts(epg_text_fts) VALUES('rebuild')` and `optimize`, writes the metadata row, marks FTS clean and publishes `Indexed`. On error, it publishes `Failed`.
- `clearAll()`: deletes the database file with its WAL/SHM (`EpgIndexDatabase.destroy`) and opens it again empty. This is instant, where `DELETE FROM` took 10+ minutes on 4M+ rows. Guide sources live in `providers.db` and are not touched. The callers reset their ingest state.
- `purgeOldProgrammes(cutoffEpoch)`: deletes the programmes that ended before the cutoff and the texts that no programme uses, rebuilds FTS, updates the metadata and runs an incremental vacuum.
- `incrementalVacuum()`: reclaims free pages. See [EPG_INDEX_STORAGE.md](EPG_INDEX_STORAGE.md) §3.
- `hasProgrammesForSource(sourceId)`: whether the live (primary) tables hold any programme of the source. False on failure.
- `purgeXtreamApiSources()`: see "Automatic Xtream guide sources" above.

---

## TV Guide Grid

A one-day channel schedule for one list of live channels: a category, or Recent / Favourites.

### XmltvEpgService

`XmltvEpgService` is a class (`code/core/network/.../xmltv/XmltvEpgService.kt`, one per provider) that bridges the index into `EpgResponse`.

Guide pages: `MediaRepository.getGuideForItemsInWindow(items, dayStart, dayEnd)` answers one page of rows for the selected day. `XmltvEpgService.getEpgForChannelsInWindow` matches the channels of the page and runs one index query, `EpgIndexDao.getProgrammesInWindow`. The query takes the asked channels (`xmltv_id IN (…) AND source_id IN (…)`), then their programmes with `end_epoch > :windowStart AND start_epoch < :windowEnd` and their texts, only the columns that a cell draws. The query plan is `SEARCH c USING INDEX sqlite_autoindex_epg_channel_1`, `SEARCH p USING INDEX idx_programme_dedup (source_id=? AND channel_ref=? AND start_epoch<?)`, `SEARCH t USING INTEGER PRIMARY KEY`. A programme that straddles either edge of the day is in. A programme that ends exactly at midnight, or starts exactly at the next midnight, is not. A channel indexed from several sources keeps one programme per start time. This path has no parsed cache, because the ViewModel caches pages.

The index answers whenever it knows these channels. It answers with rows in the window, or, when the window is empty, `getLatestEndForChannels` finds programmes elsewhere. The answer then carries `GuideData.latestEndSec`, which means "the data stops before this day". Only when the index knows nothing about the channels does the page go to the source's native EPG (`provider.getEpgBulk`, cached in `xtream_epg_cache`). The native EPG is fetched whole and cut to the window (`windowListings`, the same predicate). `GuideData.source` tells which layer answered (`XMLTV` or `NATIVE`). `updatedAtMs` is the index build time, or the time of the newest `xtream_epg_cache` row. Debug builds log each page: `GuidePage: guide page: 30 channels from the index in N ms` (or `from the source EPG`).

Outside the grid: `MediaRepository.getGuideForItems` / `getEpgBulkForItems` (the player) read the index for now − 24 h to now + 24 h through the parsed-EPG cache (see [Caching Strategy](#caching-strategy)), then fall back to the native EPG. `getNowPlayingFromIndex` answers the "what's on now" of the Live TV list.

Channel matching (`GuideChannelLookup`, 6-tier fallback): exact `epgChannelId` -> case-insensitive `epgChannelId` -> exact display name -> normalized name -> normalized `epgChannelId` against normalized names -> contains match (`ChannelNameNormalizer.holds`). The normalized name keeps the letters and digits of every script without accents ("GR: ΣΚΑΪ HD" → `σκαι`, "FR| TÉVA FHD" → `frteva`). The contains tier has three conditions. The shorter name must have 4 characters or more. When both names have digits, they must have the same digit runs ("Sky Sports 1" is not in "Sky Sports 10"). The shorter name must be 40 % of the longer one or more, or start the longer one and have a digit. The guide channel → stream match (`EpgChannelMatcher`, the channel index) uses the same rule. Each tier is one `epg_index.db` lookup for the channels asked for. The match keys `xmltv_id_lower` and `name_normalized` are written when the guide is indexed (see `docs/developer/DATABASE_SCHEMA.md` §2). Nothing reads or normalises every guide channel. The contains tier is one scan of the name index for each channel, or one read of the names for more than 8 channels at once. `XmltvEpgService` keeps up to 1,000 results, misses too, for the current index build and guide sources. `dropChannelMaps` (background, film start) and `clearCache` clear them. `matchGuideChannels` exposes the result (item id → xmltv id) for "Search the guide".

### EpgViewModel

`EpgViewModel` (`code/core/ui/.../viewmodels/EpgViewModel.kt`) drives both grids.

State:
- `Loading`
- `Ready(channelRows, timeSlots, currentTimeSlot, selectedDate, listedCount, totalCount, source, updatedAtMs, devStats, loadedCount, lastListingEndSec)`: `channelRows` holds every channel of the list, with no cap. Rows of a page that has not loaded yet have no programmes. `listedCount` counts the loaded rows with at least one programme on the day. A channel that answered `[]` is not listed. `loadedCount` counts the rows on loaded pages, and `totalCount` all channels. Once every page is loaded, both screens show "N of M channels have listings · <XMLTV guide|source EPG> · updated <relative>" under the title. Until then, they show "N of K loaded channels have listings · M in all · …". For a Nerd only, `devStats` ("x/y channels answered · p/P pages · first Nms") shows as a dimmed line beneath it, never in the title. `source` is the layer behind the first page with listings. `lastListingEndSec` is the latest end among the listings of the loaded day ("Listings end at …").
- `NoListings(reason, selectedDate, source?, updatedAtMs?)`: every row is empty for the day. A centred message replaces the blank grid. `reason` is `STALE` (listings exist but stop before the day), `INDEX_EMPTY` (index built, nothing for these channels) or `NONE` (no index, no native data).
- `NoGuide`: decided per source (`MediaRepository.hasGuideForSource`). The source has no native EPG and no enabled guide source of its own. The indexed guide of another source does not count. The message points at Edit Source → Guide sources.
- `Error(message)`: the channels or the guide failed to load.

Flow (paged):
1. Loads the channel set once. The set is kept across day changes, and Refresh loads it again. `recent` / `favorites` resolve through `CategoryViewModel.virtualCategoryItems` (the repository's Recent list or favourites snapshot), and any other id through `repository.getItems`. Category-marker rows (`##### 4K #####`, `MediaItem.isCategoryMarker`) are dropped (`guideChannels`). Every channel is kept, because ids, names and logos are cheap.
2. Listings load per page of `PAGE_SIZE` = 30 rows, for the selected day only (`repository.getGuideForItemsInWindow`, one index query per page). They go through `GuidePager`, which caches pages per (day, page) for the life of the screen. Refresh (`forceRefresh`) clears it, with the native EPG and parsed-EPG caches. A day opened again, or rows scrolled back to, come from the cache.
3. On open and on a day change, it loads the pages of the rows that were last on screen (first open: page 0). If none of them has a listing, it reads on, up to `PROBE_PAGES` = 4 pages, before it decides. When every channel is loaded and none is listed, the state is `NoListings`, with the reason from `GuideData.latestEndSec` (data that stops before the day → `STALE`). Otherwise the state is `Ready`, empty rows included, with the partial status line.
4. The grids report the rows on screen (`onRowsVisible(first, last)`). The VM loads the pages they fall on, and the next page once they come within `PREFETCH_ROWS` = 5 rows of it (`pagesToLoad`). Each page that arrives emits `Ready` again. A page that fails stays empty, with no error screen, and is asked for again when its rows next come into view. A day change cancels the page loads of the old day.
5. Generates 48 x 30-minute `TimeSlot` objects covering the full day.

Row actions: `isFavoriteChannel` and `toggleFavoriteChannel`. When you remove a favourite in the Favourites guide, the rows load again without it. In the Recent guide of a source that keeps its own history, there is also `removeFromRecent`.

There is no in-grid search. The grid's Search opens "Search the guide" with the list of this guide as `Screen.EpgBrowser(categoryId, categoryName)`.

Entry points:

- The TV Guide button in the category header (that category).
- The TV Guide button of Search the guide (`recent`, the sources, guide and profiles plan). Home has no TV Guide button.
- On TV, the Guide button of the full-screen OSD: the list being zapped through, with `focusChannelId` = the playing channel. Entry focus lands on its row. The mobile grid scrolls to it.

### Grid Layout

Layout engine (`code/core/ui/.../guide/GuideLayout.kt`, unit-tested in `GuideLayoutTest`): pure Kotlin, shared by both platforms. One horizontal scale per platform maps epoch seconds onto a canvas whose x = 0 is the local midnight of the selected day. TV uses 1 h = 240 dp (`DP_PER_MINUTE`), and the phone 1 h = 160 dp (`PHONE_DP_PER_MINUTE`). The caller converts with its density and UI scale. The functions are:

- `xFor`, `timeAt`.
- `widthFor`: the true duration. A short programme is never stretched to fit its label. `GuideCell.labelFits` is false below the minimum label width, and then the label is dropped, but the slot keeps its width.
- `visibleRange` / `composeRange`: the viewport ± one viewport, quantised to half-viewport steps. They are empty until the viewport is measured.
- `cellsIn`: the programmes of a row that overlap a range, clipped to the day. Thus a programme that straddles midnight starts at x = 0.
- `tickMarks`: every 30 min on the half-hours of the clock.
- `programAt`: the programme on at a time, else the nearest. This is the Up/Down rule.

TV (`code/tv/.../feature/epg/TvEpgGuideScreen.kt` + `TvGuideGrid.kt`): `TvEpgGuideScreen` renders `Loading`, `Ready` and `NoListings` inside the chrome of `TvGuideGrid`, and only `NoGuide` / `Error` as `TvErrorState`. The header holds:

- The title.
- A "date · N of M channels have listings · source · updated …" line, plus the dev-stats line for a Nerd.
- A line with the title · time of the focused programme. A short cell drops its label, so this is where the label can always be read.
- On the right of that line, "Listings end at <time>" when now is on the day shown and past its last listing. Without it, rows would go empty with no explanation.
- A row of labelled buttons (Previous Day, Now, Next Day, Search, Refresh) that keep their icon and text visible when focused.

Below the header are a fixed channel column (`epgChannelColumnWidth`) and a time canvas. `GuideLayout` places the ruler and every row, and one `ScrollState` scrolls them. Each row is a `Layout` of cells at `xFor(start)`, never a `LazyRow`, and never on a shared `LazyListState`. The rows are in a vertical `LazyColumn` under the pinned ruler. Rows compose only the cells in `composeRange`. A vertical now line is drawn across the ruler and the rows. Past cells are dimmed. The on-air cell has an accent bar and an accent title. The canvas ignores bring-into-view (`LocalBringIntoViewSpec` set to a no-op), so only the grid's own moves scroll it. `NoListings` shows "No listings", the reason and Refresh in the same chrome, so day navigation stays available.

Focus is decided by `GuideFocus` in `onPreviewKeyEvent`, not by geometric search. First open lands on the on-air cell of the first channel with a programme on now, else on the first channel with listings. Now is about a third in from the left edge of the canvas. Left/Right move by programme, and scroll the canvas so that the start of the new cell is on screen. Left from the first programme of a row goes to its channel cell. Left on a channel cell goes to the navigation rail. Right from a channel cell goes to the on-air cell when now is on screen, else to the cell at the left edge of the canvas. Up/Down keep the time. They go to the cell of the target row that contains the start of the focused cell, or its visible start when it began off screen, else to the nearest cell. The time sticks across rows until a horizontal move. A row without listings lands on its channel cell and keeps the time. Channel Up/Down page by the visible row count.

Paging: a row whose page has not loaded is its channel cell over an empty track. Up/Down and Channel Up/Down walk it like a row without listings: focus lands on the channel cell, and the kept time survives. The move scrolls the row on screen, which asks for its page. When the page arrives, with focus still on that channel cell inside the grid, focus moves on to the cell at the kept time.

Up from the first row is the only way into the header. It lands on the last button used, else on Previous Day. Down from the header returns to the last cell. "Now" on today scrolls to now and focuses the on-air cell of the current row. On another day, it loads today and then does the same. Day changes keep focus on the button pressed. When the guide opens with a `focusChannelId`, first open lands in the row of that channel instead: on its channel cell while its page loads, then on the on-air cell. Search opens "Search the guide" on the channels of this guide. Back from it lands on the Search button (`NavReturnFocus`). Back on the grid leaves the guide. `onPreviewKeyEvent` on the root intercepts it.

OK on a programme opens the details panel of the programme. Its "Watch channel" opens the Live TV preview on that channel. Its "Watch from start", first and focused, replays the programme from the channel's archive when `CatchupAvailability.isPlayable` says so (catch-up). Past cells that the archive holds carry a replay mark. OK on a channel cell opens the preview directly. Long-press OK or the Menu key on either kind of cell opens the channel's row actions: favourite, and Remove from Recent in the Recent guide. Both are dialogs. Back closes them, and focus returns to the cell (`NavReturnFocus`). `scripts/focus-walks/guide.txt` walks it.

Mobile (`code/mobile/.../feature/epg/MobileEpgGuideScreen.kt` + `MobileGuideGrid.kt`): the title of the top bar is "TV Guide · <category>" on one line (ellipsized). The "N of M channels have listings · source · updated …" line is beneath it. For a Nerd, the dev stats sit dimmed under the bar. Below the bar are date tabs and a "Now" chip. The date tabs are the past days back to the longest archive among the channels (catch-up, at most a week), Today, Tomorrow, then the next five weekdays (`DAY_TAB_COUNT` = 7). The row opens on Today. A tab calls `EpgViewModel.loadEpgData(date)`. The tabs stay while a day loads, and in `NoListings` (message + Refresh).

The grid is the TV construction at phone scale. It has a fixed channel column (`posterWidth`: the logo with the name beneath, or the name alone) and a time canvas. The pinned ruler and every row are `horizontalScroll` windows onto one `ScrollState`. Each row is a `Layout` of cells at `xFor(start)` with their true width, and drops the label below `minLabelWidthPx`. Rows compose only `composeRange`, in a vertical `LazyColumn`. A horizontal drag on any row or the ruler moves them all. Each row has a dimmed track, so a channel without listings is its channel cell and an empty track. The grid has the now line, dimmed past cells, and the on-air cell with an accent bar and accent title. First open puts now a third in from the left edge. On today, "Now" scrolls there (animated). On another day, it loads today and then scrolls. The scroll and list states live in the screen and are saveable. Thus a day change keeps the time of day, and a return from the dock keeps the position.

A tap on a programme opens a `ModalBottomSheet` with the title, channel, day and time, description, Close and "Watch channel" (`onProgramSelected` → the Live TV dock). It also has "Watch from start" when the archive holds the programme (catch-up). Past cells that can play again carry a replay mark. A tap on a channel tunes it (`onChannelSelected`). Pull-to-refresh (`PullToRefreshBox`) runs `forceRefresh`. Paging: the grid reports the visible rows of the `LazyListState` to `EpgViewModel.onRowsVisible`. Rows of pages that have not loaded yet are their channel cell and an empty track until the page lands. "Listings end at <time>" sits above the grid when now is on the day shown and past its last listing. The Search of the top bar opens "Search the guide" on the channels of this guide. A `focusChannelId` scrolls the grid to that row on first open.

---

## Search the Guide (EPG Browser)

Full-text search across the indexed guide of every source of the profile in use (`GuideScope`, multi-source plan, Phase 7). `GuideScope` holds the sources that can have channels: all but Jellyfin and SMB. The "Search the guide" button opens it as `Screen.EpgBrowser()`. On TV the button is on Home. On the phone it is in the top bar of the Live TV tab, and in the top bar of Home only when the profile has Live TV. The button has a book icon and shows only while `EpgIndexer.state` is `Indexed`. The Search of a TV Guide opens it as `Screen.EpgBrowser(categoryId, categoryName)`.

### XmltvSearchService

`XmltvSearchService` is a class (`code/core/network/.../xmltv/XmltvSearchService.kt`). It searches the enabled guide sources it is given (`GuideScope.sourceIds`). `GuideScope.providerIdsBySourceId` maps each guide source to the searched providers that read it, in the source order of the profile. It returns `null` when the index is `NotIndexed`. Each programme-search step has a 10 s timeout.

Programme search (`search`) has these steps, in order. There is no XML-scan fallback.
1. Raw FTS query: keeps the FTS operators that the user typed (AND/OR/NOT/NEAR, as whole words) and quotes. Otherwise, it appends a prefix wildcard `*` to the last token. It typically takes <100ms (`EpgSearchPath.FTS_PHRASE`).
2. Safe FTS retry: if the raw query returns nothing, fails (for example on malformed syntax) or times out, the search strips `" * ( ) :` and tries again with one quoted phrase and a prefix wildcard (`"…"*`). This is reported as `FTS_AND`.

If the FTS index is stale, both FTS steps are skipped. The index is stale after a direct-path refresh, or while an interrupted rebuild is done again (`isFtsStale()`). The search then does a title-only `LIKE '%…%'` scan of `epg_text.title_lowercase` (`EpgIndexDao.searchByTitleLike`, `EpgSearchPath.LIKE_FALLBACK`, with `\ % _` escaped). It reads each text once, then its programmes through `idx_programme_text`. This takes under a second on 190,000 texts, with the same timeout. Only if that scan times out or fails does the search throw `EpgIndexBusyException`. `EpgBrowserViewModel` then shows why (`UiState.IndexBusy`) and runs the query again once the index is `Indexed`. The staging path never marks the index stale.

While an incremental update runs, the refreshed sources (`EpgIndexer.pendingIndexSourceIds`) are not in the FTS index yet. Search then reads the texts of those sources with a `LIKE` scan of title and description (`EpgIndexDao.searchByTextLike`, `LIKE_FALLBACK`), and the other sources with FTS as usual, and joins the two results.

Programme search covers every programme that has not ended yet, with no upper limit. Ingest has none either. Max 500 results. There is no channel-name search any more.

### EpgBrowserViewModel

`EpgBrowserViewModel` (`code/core/ui/.../viewmodels/EpgBrowserViewModel.kt`) runs search and paging. It has one mode, programme titles. Queries shorter than 2 characters are ignored. Each search is added to the EPG search history of the profile.

States: `Idle` | `NoEpgFile` | `Searching` | `IndexBusy(query, refreshing)` | `Results(query, dateGroups, totalPrograms, totalAirings, truncated, searchTimeMs, searchedFromIndex, searchPath)` | `Error(message, query)`

Results are grouped by start date: Today, Tomorrow, the weekday name, or the full date for later days. Within each date group, programmes are grouped by normalized title+description and sorted by earliest airing time. `GuideAiringMatcher` matches each airing to a stream of each source that reads its guide source. A guide source can serve more than one provider (the one guide per URL plan). `matchAll` gives one match per linked source that has the channel, and `performSearch` makes one `EpgBrowserAiring` per match. An airing with no match goes on the first source of the guide source. Each source uses its channel index (`IndexedGuideStreamMatcher`). A source whose index keys are not built yet falls back to an `EpgChannelMatcher`, cached per provider. A catalogue sync drops that source's matcher (`EpgChannelMatcher.remove`), and the next search builds it again. The matchers are cleared on memory trim or a provider change. Thus the same channel id on two sources matches the stream of each source. `EpgBrowserAiring.providerId` / `EpgBrowserMatchedStream.providerId` carry the source. With more than one source searched, each airing shows a `SourceBadge`. Airings on excluded channels, or in a live category that their own source hides for the profile, are dropped. `isHidden` is checked per match, so a child's filter on one source cannot be bypassed through another source that reads the same guide. The paged results keep a row when no source has its channel, or when at least one source has it and does not hide it (`GuideAiringMatcher.isShown`). The sports guide lookup (`EpgGuideLookup`) also gives one `GuideProgramme` per linked source. Opening an airing opens `Screen.CategoryList(LIVE_TV, …, providerId)` on the source of the airing. Paging 3 serves the large result sets (`searchByTitleFtsPaged`, `getPagedNowPlaying`, 50 per page).

Filters (screen side): "Matched only" (`filterMatchedOnly`) keeps airings matched to a stream on any of the searched sources. It is always on. Its toggle was removed 2026-10-13 (`matchedOnly = true` in both screens) until a later change gives it a home.

When "Search the guide" opens from a TV Guide, the route is `Screen.EpgBrowser(categoryId, categoryName, providerId)`, with the source of the guide. The ViewModel then resolves the channels of that guide on that source the way the guide does (`CategoryViewModel.virtualCategoryItems`, else `getItems`) into `contextChannels: GuideChannels`. These are their stream ids, and the same streams by the guide channel (`MediaRepository.matchGuideChannels`, xmltv id lowercased). Both screens then show an "In <category> only" toggle, on by default, applied after "Matched only" (`filterToStreams`). An airing is kept when its matched stream is one of the guide's streams, or when it is on one of the guide's guide channels. In the second case, the airing is pointed at the guide's own stream, so it shows and plays the channel that the guide shows. Only airings of the guide's own source are kept (`GuideChannels.providerId`).

Header: the freshness line, the stale and never-run counts and the progress state cover the guide sources of every searched source (`EpgFileManager.stateFor(providerIds)`). Refresh stale refreshes them all in one run (`launchRefreshStale(providerIds)`, each guide source one time). The paged now-playing list reads the same guide sources.

### Search UI

Search's Guide tab (2026-10-13, the search guide tab plan): the body of both screens is a pane of its own (`TvGuideSearchPane`, `MobileGuideSearchPane`), with the text of the field hoisted to the host. Search's Guide tab hosts this pane with no category context, and with its own `EpgBrowserViewModel` made when the tab first shows. The tab shows when `SearchViewModel.hasGuide`: a source of the profile has live channels. This is followed on every write to the profile's sources, so a playlist of a local source added later shows the tab. The rules for when the tabs show and what a switch runs are shared from core/ui (`SearchTabs.kt`).

TV (`code/tv/.../feature/epgbrowser/TvEpgBrowserScreen.kt`): GlassPanel search, LazyColumn with date group headers, D-pad navigation, a search source indicator, and an "In <category> only" toggle. The header has **TV Guide** (`EpgGuide` for Recent), Refresh, then **Guide sources**. Back from the grid lands on **TV Guide**. **Guide sources** shows when the profile has a source with live channels (`EpgBrowserViewModel.guideSourceOwners`). It opens the one Guide Sources page (`EpgManagement()`, providerId 0, no source chooser). Back lands on that button. The button has its own `NavReturnFocus`, which also holds off the first-open focus of the search field.

Mobile (`code/mobile/.../feature/epgbrowser/MobileEpgBrowserScreen.kt`): Scaffold, LazyColumn with sticky date headers and expandable programme cards, and the same toggles. The actions of the top bar are TV Guide, Refresh and Guide sources, as on TV.

---

## Settings & Configuration

**Guide sources** (`Screen.EpgManagement(providerId = 0)`, titled "Guide Sources", in `TvEpgManagementScreen` / `MobileEpgManagementScreen` with `EpgManagementViewModel`) is one page for every source on the device that can have live channels. `EpgManagementViewModel.page` (a `GuidePage`) has one `GuideCard` per guide source, with the sources that read it (`usedBy`) and `usedByProfile` for the "Not used by this profile" line, then the sources with no guide (`sourcesWithoutGuide`). Settings → Sources & Guide → Guide Sources and the Guide sources button of Search the guide open it at the top (0). The Edit Source page of a source (Guide sources ›, with the count and last refresh as its value) and the Guide button of the Sources list open it on the group of that source. Back returns focus to the control that opened it. A guide source is one row per URL. `epg_source_provider` links it to every source that reads it. You can add, edit, enable, disable and delete several XMLTV sources. Add has a "Use for" check list of the sources (two or more). `addSource(…, providerIds, …)` adds one row linked to each checked source, or links them to the hand-added guide source that already has that URL. Fields: see `epg_source` in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §1.

Actions: Refresh Stale (N) and Retry Failed (N), over every group. For each guide source: an on/off switch (`setSourceEnabled`), Refresh, Edit, Auto-refresh and Delete. The switch is for this device only, because the on/off state does not sync. A source's own guide is turned off on its row, not through Provides a guide. Turning it on sets Provides a guide too when that is off.

Auto-refresh per row: each row shows its interval ("Refreshes daily", "Refreshes every 6 hours", "Auto-refresh off"). The value comes from `EpgManagementViewModel.refreshIntervalHours(source)`, that is `EpgRefreshSchedule.intervalHours`, with the retired device-wide interval for a row that has no value. Its **Auto-refresh** button opens a picker with Off, every 6 h, 12 h, daily and weekly (`REFRESH_INTERVAL_CHOICES`). On TV, the picker is a `SettingsPickerPane` in place of the list. It opens on the current value, and Left/Back close it onto the button. On the phone, it is a `SettingsPickerDialog`. A value that is not one of the choices (4, 8 or 48 h copied from the old setting) is added as an extra checked option (`refreshIntervalOptions`), so it stays until another is picked. A pick calls `EpgFileManager.setRefreshInterval(sourceId, hours)`.

Status indicators: green = ingested within the source's stale threshold (`EpgManagementViewModel.staleThresholdMs(source)`), yellow = older than that, red = last attempt failed, gray = disabled or never ingested. A source refreshed as "unchanged" shows "Unchanged" in place of its durations.

Per-source progress: percentage, phase ("Downloading" / "Awaiting Ingestion" / "Ingesting", then the finalizing phases, "Indexing" and "Indexing waits" included), byte counts, and channel and programme counts.

Guide settings (`GuideSettingsRows`): there is no device-wide auto-refresh any more (the sources guide profiles plan). Each guide source has its own, above. The retired keys `epg_auto_refresh` / `epg_refresh_interval` are only read for a guide source without an interval of its own (one synced from an older app version) and by the one-time copy. `epg_refresh_time` is unused. Under Settings → Sources & Guide, **Guide Data Maintenance** has the current status and last run of the pipeline (`epg_pipeline_stats`), Cleanup (delete stray `xmltv_*` cache files), Purge (programmes that ended more than two days ago) and Clear All Data. Clear All Data asks for confirmation, and the status shows "Clearing" while it runs.

Refresh scheduling (per guide source): each `epg_source` row has its own `refresh_interval_hours`. `-1` is off. Null is not set, which uses the retired device-wide interval. New sources start at 24. `EpgRefreshSchedule` (`xmltv/EpgRefreshSchedule.kt`) holds the rules. A source counts as stale after its own interval (`staleAfterMs`). An automatic run takes it up to an hour early (`isDue`), so a periodic `EpgSyncWorker` that fires slightly off schedule does not skip a whole cycle. An off source counts as stale after 24h for Refresh stale and the status colour. But an automatic run (the worker, `refreshOutdatedSources`) refreshes an off source only while it has never been ingested. The one periodic `epg_sync` runs at the shortest interval among the enabled sources of every provider. It refreshes the due sources of the providers that Search the guide reads (`GuideScope.searchedProviders`). When you add or remove a source, switch it, or change its interval, the work is scheduled again. While the app is open, `EpgForegroundRefresh` also refreshes a source that is due or whose guide runs out in less than 12 h (`EpgRefreshSchedule.isDueInForeground`, see [Background Work](#background-work)). The interval syncs (`SyncPayloads.EpgSource.refreshIntervalHours`, absent = keep the local value) and is exported (`ExportedEpgSource.refreshIntervalHours`). In an older file, the sources take off when its `epgAutoRefreshEnabled` was off, else they stay not set. The retired device-wide keys are neither synced nor exported any more.

Source deletion cleanup: deleting a source also removes its channels and programmes from the index database.

Import date filter: there is none. Every programme that the guide file lists is ingested, however far in the past or ahead.

Catch-up's past: for a day entirely in the past, a guide page fills the hours before the first programme of the index from the source's own guide, for the channels with an archive (`MediaRepository.getCatchupDays`, `MediaRepository.withArchivePast` / `archivePast`). The page for today asks nothing more. The player does the same for a channel with an archive when the index has nothing at the time it needs. The source's own guide (`get_simple_data_table`) is read from `start_timestamp` / `stop_timestamp`, with base64 titles decoded (`XtreamEpgAnswer`).

Panel time labelled as UTC: some panels compute those timestamps from their wall time as if it were UTC. An example is panel-a, Europe/Amsterdam: two hours late, while its `xmltv.php` is right and the archive follows real time. `XtreamEpgManager` compares fresh answers, and once per process cached ones, with the rows of the automatic `xmltv.php` of the same source in the index (`OwnXmltvIndex`, never a guide source that the user added). It counts exact channel + title + start matches, as sent and as read as wall time in the zone of the panel (`XtreamPanelClock`). One reading with ≥ 20 matches and ≥ 4× the other wins (`PanelGuideTimes.labelsLocalAsUtc`). The verdict is kept in `xtream_cache_<id>` (`panel_guide_local_as_utc`). When it is true, every listing that leaves the manager is read as panel wall time (`PanelGuideTimes.corrected`, per listing, so DST is right). The cache keeps the raw answer. With no verdict, nothing changes.

Timezone override: the per-source offset (-12 to +14) is applied at parse time. A change requires a new ingest of the source, because the stored epoch values depend on it.

Notable `EpgSourceDao` queries:
- `resetAllIngestionState()`: zeroes the ingest stats and error of every source, and clears its validators and content hash.
- `markIngested()`: records a successful ingest with stats and validators.
- `markUnchanged()`: records a refresh confirmed as unchanged (timestamp, error cleared).
- `markError()`: records an error for a source.
- `getEnabledSourcesForProvider(providerId)`, and for several providers, each guide source one time: `getEnabledSourcesForProviders(ids)`, `getFailedSourcesForProviders(ids)`. `EpgFileManager.getStaleSources(providerId)` picks the stale sources by the interval of each source.

---

## Caching Strategy

| Cache | Location | TTL | Purpose |
|-------|----------|-----|---------|
| XMLTV temp file | `cacheDir/xmltv_source_<id>_tmp` | Deleted after ingest. Leftovers are removed at start and by Delete leftover downloads (Guide data maintenance) | Download staging |
| SQLite index | `databases/epg_index.db` | Until next refresh | Guide data + FTS4 search index |
| Parsed EPG results | In memory, per `XmltvEpgService`, at most 32 channels (least recently used goes first) | 12h, and only for the index build it was parsed from (`indexedAtMs`). Cleared after a sync that ingested the provider's sources, and by the guide's Refresh | `XmltvEpgService.getEpgForChannels` (player). The grid does not use it |
| Native EPG | `xtream_epg_cache` table in `xtream_v2.db` | 6h | The source's own EPG, the fallback when the index has nothing for a channel |
| Guide pages | In-memory (`GuidePager` in `EpgViewModel`), per (day, page of 30 rows) | The guide screen's life. Refresh clears it | TV Guide grid listings |
| Channel matcher | In-memory (`EpgChannelMatcher`), per provider | Until cleared on a provider change | Guide channel → stream matching for "Search the guide", when the channel index cannot serve the source. Dropped after each catalogue sync (`ProviderSyncRunner`) and built again at the next search |

No XMLTV file is kept: every device downloads to the temp file, ingests from it, then deletes it.

A disk-backed tier for `EpgChannelMatcher` was considered and deferred. It would be a `providers.db` table, so that a cold start skips the ~300-500 ms rebuild on a Shield. The in-memory cache, built at the first search after a sync, covers most real use without the cost of the schema and serialization.

Network constraints:
- Refreshes started from the screens ask for confirmation on a cellular network. The periodic worker needs any connected network.
- Streaming downloads (128KB buffers, zero in-memory buffering)
- Retries: see [EpgFileManager](#epgfilemanager)

Memory safety:
- OkHttp with streaming response body
- Streaming `XmlPullParser` (no in-memory DOM tree)
- Batched INSERTs (500 rows on phones, 5000 on TVs), each in its own `withTransaction`
- `EpgIndexer.ingestFromStream` catches an `OutOfMemoryError` during ingest, and that source fails with an `IOException`. An `OutOfMemoryError` during a search in "Search the guide" shows "The guide is too large to search this way. Try a more specific search."
- Sleeps between batches (`delay(5)` for channels, `delay(100)` for programmes) while video is playing, to avoid starving playback

---

## File Inventory

### Core Services (`code/core/network/.../xmltv/`)

| File | Type | Description |
|------|------|-------------|
| `EpgFileManager.kt` | Singleton | Channel-based download-ingest pipeline manager |
| `XmltvParser.kt` | Object | Streaming XMLTV parser with per-source timezone override |
| `XmltvSearchService.kt` | Class | Two-tier FTS search (raw query, then sanitized phrase retry). Title-only LIKE scan while FTS is stale |
| `XmltvEpgService.kt` | Class | Index -> `EpgResponse` adapter: guide pages, player EPG, now playing, channel matching |
| `EpgChannelMatcher.kt` | Class | Guide channel → stream matching for "Search the guide", one cached per provider |
| `GuideScope.kt` | Class | The guide sources Search the guide reads and `EpgSyncWorker` refreshes (the profile's sources), each mapped to its provider. `GuideAiringMatcher` matches an airing on its own source |
| `XmltvModels.kt` | Data | `XmltvChannel`, `XmltvProgramme`, `XmltvData`, `XmltvSearchResult`, `EpgSearchPath` |
| `EpgBrowserModels.kt` | Data | Browser models (`EpgBrowserProgram`, `EpgBrowserAiring`, `EpgBrowserMatchedStream`, `EpgBrowserDateGroup`, `GuideChannels`) and filters (`filterMatchedOnly`, `filterToStreams`) |
| `EpgSyncWorker.kt` | CoroutineWorker | Periodic background sync. See [Background Work](#background-work) |
| `EpgForegroundRefresh.kt` | Class | The check while the app is open that refreshes a guide that runs out soon. See [Background Work](#background-work) |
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
| `EpgIndexer.kt` | Singleton | Index builder (streaming, batched, staging swap, FTS rebuild, vacuum). `execPragma` |
| `EpgIndexDatabase.kt` | Room DB | Database singleton (v21, WAL, page-size seeding, incremental auto-vacuum, destroy/recreate) |
| `EpgIndexDao.kt` | DAO | Staging swap, FTS MATCH, LIKE, paged and window queries. `EpgWindowRow` |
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
| `AppSettings.kt` | `epgAutoRefreshEnabled`, `epgRefreshInterval` (retired, read only). `epgUrl` / `epgTimezoneOffsetHours` only for the one-time migration |
| `FijerenaApplication.kt` | `EpgFileManager.initialize()`, `EpgIndexer.purgeXtreamApiSources()` at start |
| `Screen.kt` (navigation) | `Screen.EpgGuide(categoryId, categoryName, focusChannelId?, providerId)`, `Screen.EpgBrowser(categoryId?, categoryName?, providerId)`, `Screen.EpgManagement(providerId = 0)` |
