# EPG Index Storage and Reclaim

How `epg_index.db` is configured, how it reclaims space, and the 2026-08-20/21 investigation
(phone-a, phone-b and the TV emulator) that led there. Tables and columns: `docs/developer/DATABASE_SCHEMA.md` §2.
How ingestion, the staging swap and the FTS rebuild use it: `docs/developer/EPG_GUIDE.md`.

---

## 0. Current Configuration

All in `EpgIndexDatabase.kt` and `EpgIndexer.kt`.

| Setting | Where | Value |
|---|---|---|
| Page size | `seedPageSize()`, only when the file does not exist yet | 4096 (§5) |
| `auto_vacuum` | `CreationPragmaFactory.onConfigure`, before Room creates the schema | `INCREMENTAL` (§4) |
| `temp_store` | same, set once per connection | `FILE`: temp B-trees of a large ingest or FTS rebuild stay off the native heap. Switching it per ingest dropped Room's TEMP `room_table_modification_log` |
| Journal mode | Room builder | WAL |
| `synchronous` | `onOpen`, and again around every bulk step | `NORMAL`, never `OFF`, because a power cut mid-write could corrupt the file |
| `cache_size` | `onOpen` | 8 MB per pooled connection (`-8000`). 32 MB during bulk ingest, 16 MB for an FTS rebuild, 2 MB on that connection after a rebuild, 8 MB again after `endBulkIngestion`. On a device with 2.5 GiB of RAM or less the steady value is 4 MB (`-4000`) and the bulk value 12 MB (`-12000`). `endBulkIngestion` also runs `PRAGMA shrink_memory` and `BundledSqlite.releaseMemory()`, and `AppContainer` calls `releaseMemory()` when it drops the guide caches |
| `journal_size_limit` | `onOpen`, through `execPragma` | 10 MB |
| Reclaim | `EpgIndexer.incrementalVacuum()`, after every refresh that ingested rows, after a purge and after `EpgFtsRebuildWorker`'s rebuild | 2000-page batches, `wal_checkpoint(TRUNCATE)` and one retry when a batch frees nothing (§3). It always ends with `wal_checkpoint(TRUNCATE)`, so the WAL file shrinks also when there are no free pages |
| WAL checkpoint before an FTS rebuild | `rebuildFtsAndUpdateState`, `swapAndRebuildFts` | `PASSIVE`: `TRUNCATE` blocked every reader for the length of the rebuild |
| Free space before a write | `EpgFileManager.shouldUseStaging` and `ingestDownloadedSource`, `EpgIndexer.ftsRebuildShortfall` (in `rebuildFtsAndUpdateState` and `EpgFtsRebuildWorker`) | `StorageSpace.shortfall`: the need (`SpaceNeed`) and a 50 MB margin. A staged ingest needs 1.5 × this file, else the ingest is direct. A direct ingest needs the uncompressed source (10 × a `.gz` file). An FTS rebuild needs 0.5 × this file. Without the space, the step does not start: the source keeps its rows and a `STORAGE_LOW` error, and a rebuild leaves an `Indexed` state as it was (the low storage plan) |
| A full disk during a write | `EpgFileManager.freeStagingAfterFullDisk`, `EpgIndexer.writeBatch` | Staging: the staging rows of the source (all of them when the swap fails) are deleted and `incrementalVacuum` runs at once, not at the next run. A batch keeps its `SQLiteFullException` when SQLite rolled the transaction back by itself and the closing ROLLBACK fails ("cannot rollback - no transaction is active"), so the source shows `STORAGE_LOW` |

`mmap_size` is not set (§6). Clearing the guide (`EpgIndexer.clearAll()`) deletes the file and its
`-wal`/`-shm` and lets Room recreate it, so a cleared index also gets a fresh 4 KB page size. So does
a schema change: `EpgIndexDatabase.deleteIfOlder` deletes an index of an older version before Room
opens it (§11).

---

## 1. The Symptom

`epg_index.db` had grown larger than the entire Xtream catalogue on both devices (phone-a and phone-b), and phone-a was
at 81% disk usage with 2.1 GB free.

| Device | `epg_index.db` | pages | page size | free pages | dead space |
|---|---|---|---|---|---|
| phone-b | 1.70 GB | 1,782,121 | 1024 | 1,562,995 | **1.49 GB (87.7%)** |
| phone-a | 1.59 GB | 1,670,552 | 1024 | 1,445,207 | **1.38 GB (86.5%)** |
| `xtream_v2.db` (phone-b) | 1.24 GB | 324,759 | 4096 | 0 | 0% |

The EPG index was 87% empty. Auto-vacuum was enabled, `incrementalVacuum()` was called after every
purge and every ingest, and none of it was reclaiming anything.

---

## 2. Root Cause: PRAGMAs Issued Through `query()` Never Execute

```kotlin
db.openHelper.writableDatabase
    .query("PRAGMA incremental_vacuum")
    .close()                                   // never runs
```

Android's `SQLiteCursor` is lazy. The statement is not executed until something fills the cursor
window, so closing the cursor without stepping it discards the PRAGMA silently. No exception, no
log, no effect.

The same pattern silently disabled three more statements:

| Statement | Location | Consequence |
|---|---|---|
| `incremental_vacuum` | `EpgIndexer.incrementalVacuum()` | freelist never reclaimed |
| `wal_checkpoint(TRUNCATE)` | `EpgIndexer.rebuildFtsAndUpdateState()` | WAL not checkpointed before rebuild (now `PASSIVE`, §0) |
| `mmap_size = 268435456` | `EpgIndexDatabase.onOpen` | never took effect (see §6) |
| `journal_size_limit` | `EpgIndexDatabase.onOpen` | WAL size cap not applied |

`execPragma()` in `EpgIndexer.kt` is the fix: it steps the cursor so the statement actually runs.
`execSQL` is not an option for these: Requery rejects it for any statement that can return rows.

**Rule for this codebase:** a PRAGMA that can return rows goes through `execPragma`, never through
`query(...).close()`.

---

## 3. Second Cause: The Reclaim Stalls in WAL Mode

With the cursor fixed, the first real run on phone-a reclaimed 41,998 of 1,431,134 free pages and
stopped. A batch that frees nothing is not the end of the freelist: in WAL mode the moved pages
only leave the file when the log is checkpointed, and once the log reaches `journal_size_limit`
with a reader holding it open, the vacuum stops making progress.

`incrementalVacuum()` now forces a checkpoint and retries the batch before concluding there is
nothing left. It also walks the freelist in `VACUUM_CHUNK_PAGES` (2000) batches rather than one
unbounded pass, which on a million-page freelist would hold the database for minutes.

Every run logs its outcome:

```
I EpgIndexer: Incremental vacuum reclaimed 121337 of 121337 free pages
```

---

## 4. `auto_vacuum` Was Set Too Late

`auto_vacuum` can only be enabled on a database with no tables in it. Room's
`RoomDatabase.Callback.onOpen` fires *after* Room creates the schema, so the old placement could
never have taken effect on a fresh file. It now runs from `CreationPragmaFactory`, a wrapping
`SupportSQLiteOpenHelper.Factory` whose `onConfigure` runs before Room touches the file.

---

## 5. Page Size: Requery Hardcodes 1024

`epg_index.db` runs on 1 KB pages while every Room-default database in the app is on 4 KB.
This gives deeper B-trees and four times the page lookups per scan, on the largest database that the app owns.

Decompiled from `sqlite-android-3.49.0`:

```
public static int getDefaultPageSize();
   ...
   21: invokevirtual  StatFs.getBlockSize:()I
   24: putstatic      sDefaultPageSize:I
   27: sipush         1024
   32: ireturn                      // returns the literal, discards what it just computed
```

Requery measures the filesystem block size, throws the result away, returns 1024, and applies it
per connection before any callback of ours runs. There is no configuration hook for it.

Two approaches that **do not work**, both tried on hardware first:

- `PRAGMA page_size = 4096` + `VACUUM`: inert on a WAL database. SQLite documents this. phone-b
  spent 77 s vacuuming 506 MB and stayed on 1024.
- Seeding the file through Requery before Room opens it: Requery stamps its own size on the
  connection first.

What works is `EpgIndexDatabase.seedPageSize()`: create the file with the **framework**
`android.database.sqlite.SQLiteDatabase`, which honours the requested size, and create then drop a
throwaway table to force the header out. By the time Room and Requery open it the file is no
longer empty, so nothing can change the page size back.

It only runs when the file is absent. **There is no in-place route for an existing index.** A Room
migration cannot change it, and a VACUUM cannot change it.

Since 2026-11-30 the other databases also open with Requery, and `BundledSqlite.createFile` seeds
them the same way (4 KB pages, `auto_vacuum = FULL`), so they keep the header that the system
SQLite gave them.

---

## 6. `mmap_size` Deliberately Not Restored

The `mmap_size = 268435456` pragma had never once executed. Repairing it along with the others
would have switched on a 256 MB mapping in a process that already sits at ~497 MB against a 512 MB
per-app ceiling. It was removed, not fixed. To enable it is a memory decision, and not a bug
fix. `cache_size` did apply, because it goes through `execSQL`. It was 64 MB then and is 8 MB per
connection now (§0).

---

## 7. How These Reach a Device

None of this is a Room migration, and a migration would be the wrong tool: migrations only run on
a schema version change and never on a fresh install, while Requery stamps 1024 on databases it
creates. The mechanisms are version-independent instead.

| Fix | Reaches an existing install | Reaches a new install |
|---|---|---|
| Working `incremental_vacuum` | next EPG sync | yes |
| WAL checkpoint before FTS rebuild | next FTS rebuild | yes |
| `journal_size_limit` | next open | yes |
| `auto_vacuum` at creation | no (already set on existing files) | yes |
| 4 KB page size | **only via delete-and-rebuild** (v21 deletes every older index once, §11) | yes |

The first sync after upgrading is slower than usual on a neglected index. It walks the whole
accumulated freelist once. Every later sync is short.

---

## 8. Results

| | before | after |
|---|---|---|
| phone-a `epg_index.db` | 1.60 GB, 86.5% free | 261 MB |
| phone-a `/data` free | 2.1 GB (81% used) | 3.4 GB (69% used) |
| phone-b `epg_index.db` | 1.70 GB, 87.7% free | deleted, 5.1 GB free |
| emulator (rebuilt, 4 KB pages) | 396 MB, 49.2% free | 198 MB, **0% free** |

The index settles at a few tens of MB of slack rather than zero, because the vacuum runs
mid-pipeline and later sources free more pages afterwards. That is steady state, not a leak.

As of 2026-08-21, both devices were still on 1 KB pages. To convert one needs a delete-and-rebuild.
"Clear All Data" in the guide settings does it.

---

## 9. Reading the State Without Pulling the Database

The first 100 bytes of any SQLite file answer most questions, which matters when the file is
gigabytes and the device is on the far end of adb:

```bash
adb -s "$D" shell "run-as org.njarasoa.fijerena \
  dd if=databases/epg_index.db bs=100 count=1 2>/dev/null | base64"
```

| Offset | Bytes | Meaning |
|---|---|---|
| 16 | 2 | page size (1 means 65536) |
| 28 | 4 | database size in pages |
| 36 | 4 | total free pages |
| 52 | 4 | largest root b-tree page (non-zero iff auto-vacuum) |
| 64 | 4 | incremental-vacuum flag |

Free pages × page size is the dead space. Note the header reflects the last checkpoint, so it can
lag during heavy WAL activity.

Do not use `dumpsys meminfo` to sample a running process during playback investigation: it forces
an `Explicit` GC in the target and dumps DB stats, which shows up as app activity that isn't real.

---

## 10. Related Memory Findings (2026-08-20, phone-b, Live Playback)

Measured while chasing GC-related playback stutter. Recorded here because they bound what the app
can afford, and they are not derivable from the code.

- Process sits at **~497 MB PSS against a 512 MB per-app ceiling**: native heap 208 MB live in a
  533 MB arena, Dalvik 45 MB live.
- GC pauses are **71–117 µs**. These are not stop-the-world stalls. Each GC does 360–630 ms of *concurrent*
  work, and they are `NativeAlloc`-triggered, i.e. native pressure rather than Java pressure.
- 14 minutes of steady playback produced **zero** app GCs. They come in bursts tied to catalogue
  and EPG work, not to playback.
- The Stats-for-Nerds `GC nn runs, nnnnn ms` figure comes from `Debug.getRuntimeStat("art.gc.*")`
  and is **cumulative since process start**. It includes startup and indexing, and cannot tell
  you whether GC is happening now.
- Coil's memory cache was `maxSizePercent(0.25)`. With `largeHeap` on a 512 MB heap class that is a
  **128 MB** bitmap cache. It has since been lowered to 15% of the heap class, at most 64 MB (10% and 32 MB on a device with 2.5 GiB of RAM or less), with `allowRgb565` on (`FijerenaApplication`, `ImageCache`). The full-screen player also empties it when it opens (`ImageCache.clearMemory`), because video shows no posters.

---

## 11. Each Text Stored Once (v21, 2026-12-02)

The guide database footprint plan. A TV guide copy (2 sources, 9,853 channels, 486,868
programmes) imported on the JVM by `EpgIndexBenchmarkTest` into each schema, then `VACUUM INTO`
and `dbstat`:

| Part | v20 (MiB) | v21 (MiB) |
|---|---|---|
| `epg_programme` rows | 124.7 | 12.3 |
| Search index segments (`epg_programme_fts`, then `epg_text_fts`) | 70.1 | 34.8 |
| Search index `_docsize` | 5.1 | none (`matchinfo=fts3`) |
| `epg_text` (189,114 texts) | none | 51.0 |
| `idx_programme_dedup` | 13.8 | 8.2 |
| `idx_programme_end` | 6.1 | 6.0 |
| `idx_programme_source` | 4.7 | dropped |
| `idx_programme_text` | none | 5.4 |
| `idx_text_hash` | none | 2.7 |
| `epg_channel` and its indexes | 2.2 | 2.2 |
| File | 238.1 MB | 128.9 MB (−46%) |

- Each airing keeps a channel number (`channel_ref`) and a text id (`text_id`) and no text.
- Each distinct (title, description, category) is one `epg_text` row per guide source.
  The search index has one entry per text.
- The 8,541 programmes on channels the guide does not list (1.75%) are not stored.
- No migration: the file of an older version is deleted before Room opens it, and the guide
  downloads again once. The new file gets 4 KB pages, and the old file's space goes back
  at once.

The numbers come from Robolectric's SQLite, not Requery's on a device, and without `auto_vacuum`.
The file was vacuumed before `dbstat`. On the TV emulator (Requery), the rebuilt file has
version 21, 4 KB pages, `auto_vacuum = INCREMENTAL` and `matchinfo=fts3` (no `_docsize`).
Device Info shows `epg_index.db` at 66.5 MB for 227,211 programmes of one guide source, where the
v20 file had 116.2 MB for 231,839.

