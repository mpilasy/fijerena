# TV Playback Memory Reduction

**Status:** Phases 1 and 2 built and unit-tested 2026-12-18. Phase 3 (Onn 4K Plus verification) open.

## Goal

Lower Fijerena's steady-state playback memory on 2 GB Android TV boxes (such as the Onn 4K Plus) from ~360 MB PSS toward ~200 MB PSS, and keep live playback free from background EPG sync CPU and native-memory spikes.

## Measured Baseline (Onn 4K Plus, 2 GB RAM, 2026-12-18)

Five-minute live stream comparison on the same channel and device:

| Metric | Reference IPTV app | Fijerena (before) | Root cause |
|---|---:|---:|---|
| Steady playback CPU (`/proc/stat`) | 25.9% of 1 core | 25.0% of 1 core | Launch spike (101.6%) came from foreground EPG sync during playback |
| Total PSS (steady) | 196.4 MB | 359.5 MB | +163.1 MB total gap |
| Graphics (`GL mtrack`) | 36.6 MB | 102.9 MB | 84.74 MB across 50 purgeable Skia `Scratch RenderTarget` FBOs from 1080p `RenderEffect` blur in `AmbientBackdrop` |
| Native Heap | 80.1 MB | 181.4 MB | Bundled Requery SQLite 32 MB bulk cache + staging swap during playback, with no `PRAGMA shrink_memory` / `releaseMemory()` |
| Java Heap | 27.1 MB | 38.5 MB | Mostly 23.4 MB ExoPlayer live buffer in `.LOS` (healthy) |
| System RAM available | 430 – 442 MB | 252 – 278 MB | ~160 MB less headroom |

## Phases

### Phase 1: Remove 1080p GPU `RenderEffect` Blur on TV

- On Android TV, `ProvideGlassFrost(isTv = true)` already runs `GlassFrostMode.StillImage` on every Android version and renders a small CPU-blurred backdrop bitmap (~83 KB) in `GlassStillImage`.
- `AmbientBackdrop` on API 31+ bypassed `GlassStillWash` and ran a redundant `RenderEffect.createBlurEffect(140f, 140f)` on a full-resolution 1080p `AsyncImage` inside `Crossfade`, filling Skia's scratch `RenderTarget` pool to 84.74 MB (50 entries) that stays pinned in GPU memory throughout fullscreen playback.
- Remove the API 31+ GPU `RenderEffect` blur path from `AmbientBackdrop` so TV uses `GlassStillWash` (plus the `.size(64)` Palette tint) on every Android version.

### Phase 2: Defer Foreground EPG Refresh During Playback & Shrink Bundled SQLite Memory

- **Defer during playback:** Pass an `isPlaybackActive` check into `EpgForegroundRefresh` (from `FijerenaApplication`). When playback is active (`Playing` or `Buffering`), skip enqueueing `EpgSyncWorker` and retry after 5 minutes (`DEFER_WHILE_PLAYING_MS`) instead of waiting a full hour.
- **Shrink bundled SQLite native caches:**
  - Add `BundledSqlite.releaseMemory()` (calls `io.requery.android.database.sqlite.SQLiteDatabase.releaseMemory()`, no-op on JVM tests).
  - In `EpgIndexer.endBulkIngestion()`, run `PRAGMA shrink_memory` and call `BundledSqlite.releaseMemory()`.
  - Also call `BundledSqlite.releaseMemory()` from `AppContainer.trimMemory()` and `AppContainer.dropGuideAndSportsCaches()`.
- **Scale EPG SQLite `cache_size` to device RAM:** On devices with `totalMem <= 2.5 GB` (such as 2 GB TV boxes), use 12 MB (`-12000`) during bulk ingest and 4 MB (`-4000`) steady-state instead of 32 MB / 8 MB; keep 32 MB / 8 MB on devices with more RAM.
- **Image cache & player buffer caps for ≤ 2.5 GiB devices:**
  - Enable Coil `.allowRgb565(true)` (halves decoded RAM for opaque posters while keeping ARGB_8888 alpha for transparent PNG logos and SVGs) and bound Coil's memory cache to `15%` capped at `64 MB` (`10%` capped at `32 MB` on low-RAM / ≤ 2.5 GiB devices).
  - Cap Media3 `vodTargetBufferBytes` at `64 MB` and `liveTargetBufferBytes` at `24 MB` on ≤ 2.5 GiB devices even when `largeHeap` reports 512 MB.

### Phase 3: On-Device Verification

- Deploy to the Onn 4K Plus (`coffey`) and re-run the same 5-minute live-stream monitor.
- Verify `GL mtrack` drops from ~103 MB toward ~35–45 MB, Native Heap drops significantly, and foreground EPG sync stays deferred while video plays.

### Darcy Comparison (SHIELD, 3 GB, 2026-12-18)

Same film (bears "NF - Office Space"), 5 minutes each, OwnTV 5.2.3 (`dada`) then Fijerena localRelease with Phases 1 and 2 (`test`). CPU and RSS from `/proc` every 10 s; one `dumpsys meminfo` at the end. Darcy has more than 2.5 GiB, so the low-RAM image and buffer caps do not apply here.

| Metric | OwnTV | Fijerena |
|---|---:|---:|
| App CPU (% of 1 core) | 18.0 | 16.2 |
| Busiest 10 s (% of 1 core) | 28.6 | 18.6 |
| Total PSS at end (MB) | 345.7 | 357.4 |
| Native Heap (MB) | 139.5 | 96.0 |
| Java Heap (MB) | 47.6 | 73.7 |
| Graphics (MB) | 33.3 | 46.2 |
| Private Other (MB) | 47.2 | 90.9 |
| RSS peak (MB) | 434 | 371 |

Open: Fijerena's Java Heap, Graphics and Private Other are higher than OwnTV's. The low-RAM caps are not measured yet (they need a box with 2.5 GiB or less).

After freeing the image memory cache on full-screen playback (resume, 2 min in): Total PSS 317 MB, EGL mtrack 17 MB (was 47), Other mtrack 56 MB (was 86). Not a clean A/B: other entry path and earlier in the film. Other mtrack is the decoder's 1920x2048 output buffers on the SurfaceView (about 10 of them here).

## Progress

| Phase | Scope | Status |
|---|---|---|
| 1 | Remove 1080p GPU `RenderEffect` blur in `AmbientBackdrop` | Done 2026-12-18 (built and verified) |
| 2 | Defer `EpgForegroundRefresh` during playback + SQLite cache scaling & `shrink_memory` / `releaseMemory()` | Done 2026-12-18 (built and unit-tested) |
| 3 | Onn 4K Plus 5-minute verification | Open |
