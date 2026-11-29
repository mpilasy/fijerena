# Home load plan

**Status:** Phases 1 to 3 done 2026-11-29 and merged; they cut background CPU but do not remove the freeze. The freeze comes from code that Android has not compiled yet: the fix is a baseline profile (the baseline profile plan).

## Goal

Home's first load after the profile pick freezes fewer frames on a 4-core box (darcy), and costs
less CPU at each launch on every device. What Home shows does not change.

## Why

Measured on darcy (Shield, debug build) on 2026-11-29, 10 s from OK on "Who's Watching?":

- Without a profiler, the worst frame takes 0.9 s to 2.3 s, depending on the launch (two runs:
  19 frames, 63% late, 95th percentile 900 ms; 47 frames, 68% late, 95th percentile 2,200 ms).
- With simpleperf (`--app`, 1,000 Hz, call graphs), the main thread composes every Home row at
  once in one frame of 2.45 s, while about 2 of the 4 cores do background work for the whole 10 s:

| Background work | CPU | What it does |
|---|---|---|
| Followed-team games (Upcoming Games) | 2.9 s | `SportsCache.get` reads each request's file, decodes the JSON wrapper around the raw answer (1.5 s), parses the raw ESPN answer again (1.2 s), and writes the file again when it is out of date (0.65 s). It runs on `Dispatchers.IO` with no limit, so it can take every core. |
| Guide match maps (now playing on the live row) | 1.2 s | `XmltvEpgService.buildChannelMatchMaps` loads every guide channel of the source's guide sources and normalises each name. The maps are dropped when the app goes to the background and when a film starts, so the build runs again after each. |
| Images | 0.95 s | Coil fetch and decode; normal. |
| TMDB chart pages | 0.3 s | Small. |

Not in this plan:

- **The debug build:** the debug build's `ContentTypeSelectionScreen` is 17,978 dex code units, above
  ART's limit of 16,383, so it always runs in the interpreter. The R8 release build's is 8,413 and
  is compiled. darcy is the only device on the debug build.
- **Accessibility:** darcy runs an accessibility service (flar2.homebutton), so Compose does
  accessibility work on the main thread (about 5%).
- **Profilers on darcy:** Perfetto with atrace, and later simpleperf alone, each made darcy's system server abort on
  2026-11-29 (Android soft-restarted, no data lost). Use only `dumpsys gfxinfo` and logcat on darcy.

## Phases

1. **Sports answers (A).** `SportsCache`:
   - keep each parsed answer in memory, with its fetch time, so a second read in the same process
     reads no file;
   - store the raw answer without a JSON wrapper;
   - keep a parsed copy of the games, valid only for the app version that wrote it, so a launch
     does not parse the raw answer again (a parser change comes with a new app version);
   - parse on at most 2 threads, so sports work cannot take every core.

   Same games and the same freshness rules as now.

   **Done 2026-11-29** (branch `home-load-sports`). `SportsCache` now keeps:
   - in memory, the parsed answers of the last 64 requests with their fetch times: a second read
     in the same process reads no file and parses nothing; `expireAll` and `clear` apply to it;
   - `<key>.raw`: the fetch time on the first line, then the raw answer (no JSON wrapper);
   - `<key>.parsed`: the parsed games as JSON, for the team schedules, scoreboards, results and
     the NHL's and MLB's schedules. The first line is the app build (version code and install
     time) and the fetch time; another build parses the raw answer once and writes its own copy.
     The league and team lists have no parsed copy (7 days fresh, not on Home's path).

   A file of the old format (`<key>.json`) is read once and written again in the new format, so a
   failed call after the update still falls back to it. Parse and JSON work runs on
   `Dispatchers.Default.limitedParallelism(2)`, file work on `Dispatchers.IO`.

   Tests: `SportsCacheTest` (memory hit with no file, out of date → called again, failure → stored
   answer, `expireAll`, `clear`, old-format file read once and as the fallback, parsed copy used by
   the same build and ignored by another, an unreadable parsed copy, the same games after a
   round trip of 7 saved real answers); `:core:network:testDebugUnitTest` 1,456 tests, 0
   failures; `:tv` and `:mobile` compile; the static check scripts pass.

   JVM cost of one read of the saved real answers (the fixtures are cut down, so a device's real
   answers cost more), before (decode the wrapper, then parse) → after (decode the parsed copy):
   ESPN soccer schedule 189 → 39 µs, NHL schedule 297 → 41 µs, NBA schedule 121 → 6 µs, NHL
   scoreboard 134 → 14 µs, NHL club schedule 97 → 27 µs. A second read in the same process costs
   nothing. Device measure: after the merge (see below).
2. **Guide channel matching (B).** Store each guide channel's normalised name when the guide is
   indexed. Match the few items asked for with database lookups, as the channel index does. Do not
   build the maps of every guide channel in memory. Same matches as now (a parity test against the
   old maps).

   **Done 2026-11-29:** `epg_index.db` 18 → 19 (`MIGRATION_18_19`) adds `xmltv_id_lower` and
   `name_normalized` to both channel tables, calculates them for the rows already there (no new
   download) and indexes them. Indexing writes them for each new channel. `GuideChannelLookup`
   matches the items asked for with one query per level (id, id in lower case, name, normalised
   name and normalised id); the contains level scans the name index for each item, or reads the
   names once for more than 8 items. Several channels with one key: the order (source id, row id)
   decides, as the maps did. `XmltvEpgService` keeps up to 1,000 results for the index build and
   guide sources in use; `dropChannelMaps` and `clearCache` clear them. Parity test
   (`GuideChannelLookupParityTest`, the old maps code in the test, a fixture and random guides,
   both contains paths): no difference. JVM, 100,000 guide channels, 20 items of which 5 match no
   channel: the old read and normalise took about 340 ms before the maps were built; the lookups
   take about 75 ms (the 5 contains scans are most of it), then the kept results answer.
3. **Home waits for its first frame (C).** Home's background loads (followed games, chart rows,
   now playing and the like) start after Home has drawn its first frame. TV, and the phone where it
   has the same pattern.

   **Done 2026-11-29** (branch `home-load-first-frame`). One gate in core/ui
   (`home/FirstFrameGate.kt`): `FirstFrameGate` opens once and does not close; `OpenAfterFirstFrame`
   opens it one frame after the frame that composes the rows (the placeholder rows go when the
   rows are read, or at the 3 s cap; at once on a return to Home). The effect starts when that
   frame's composition is applied, so the next frame starts only after that frame was laid out and
   drawn. No extra delay. The loads that wait call `await()` at their call sites.

   | Load at Home's start | TV | Phone |
   |---|---|---|
   | Sections and merged lists (`ProfileSections`, `MergedLists.forSections`) | At once | At once |
   | Continue Watching, Channels, Favourite Channels, favourite films and shows | At once | At once |
   | Backdrop poster (`getRecentlyPlayed`, one database read) | At once | (none) |
   | Saved Upcoming Games row (`UpcomingGames.saved`, no call) | At once | At once |
   | Upcoming Games read (`UpcomingGames.load`: sports sources, `SportsCache`, channel match) | Waits when the saved row shows; without one, the rows wait for the read (as before) | Same |
   | Chart rows (`ChartRows.load`, TMDB) | Waits when a row is above them; else at once, as the first show waits for them | Same; the phone now starts them after its rows are read, not at the same time |
   | Now lines (`getNowPlayingFromIndex` → `XmltvEpgService.getNowPlayingForItems`) | Waits | Waits |
   | ON_RESUME reloads (sections, Continue Watching, channels, favourites, Upcoming Games) | Wait: on the first show they read the same rows again | The rows' reload is the rows' own load (at once); the sports read waits as above |
   | Held state (profiles, sync states, first syncs, guide index state, Wanted, New Episodes, game bells, switches) | At once: a small Room flow or a value held in memory; Wanted and New Episodes are worked out at the profile switch (`AppContainer`), not by Home | Same |

   Not changed: `CategoryViewModel.loadCharts` (the Films and TV Shows section lists, not Home);
   the game sheet's `matchAgain` (it runs when the user opens a sheet).

   Tests: `HomeFirstFrameTest` (mobile, Robolectric; the phone's `rememberHomeRowsShown` with the
   gate): no start while the placeholder rows show, a start in the frame after the frame that
   shows the rows (when the rows are read and at the 3 s cap; without the frame wait, the test
   fails), an open gate holds nothing. `:core:ui`, `:tv` and `:mobile` unit tests: 667, 290 and
   153 tests, 0 failures; ktlint, both apps compile, the static check scripts pass. Device
   measure: after the merge (see below).

After each phase merges: the debug build on darcy, the same 10 s measure (gfxinfo only; see the
profiler note above).

## Results (darcy, 2026-11-29)

10 s from OK on "Who's Watching?", `dumpsys gfxinfo` and logcat `Davey!`:

| Build | Worst frame | 95th percentile |
|---|---|---|
| Debug, before Phase 1 | 0.9–2.3 s | 900–2,200 ms |
| Debug, Phase 1 merged | 2.7–3.2 s | 450–600 ms |
| Release (localRelease), fresh install, Phase 1 merged | 1.9–2.8 s | 400–1,100 ms |
| The same release build after `cmd package compile -m speed-profile` | 0.65–0.7 s | 113–250 ms |

- After Phase 1 the sports work dropped as planned, but the main thread is still 70–100% busy for
  about 6 s after OK: it is slow by itself, not waiting for cores. So Phases 1 to 3 cut CPU at
  each launch but do not remove the freeze.
- The freeze is the cost of code that is not compiled yet. After an install or an update Android
  runs the app in the interpreter and the JIT until idle maintenance compiles it (usually at
  night). Each release starts this again on every device, and the debug build (darcy) never leaves
  it. A baseline profile in the APK makes Android compile the start-up and Home code at install.

## Progress

| Phase | Status | Commit |
|---|---|---|
| 1. Sports answers | Done 2026-11-29 (device measure after the merge) | branch `home-load-sports` |
| 2. Guide channel matching | Done 2026-11-29 | branch `home-load-guide` |
| 3. Home waits for its first frame | Done 2026-11-29 (device measure after the merge) | branch `home-load-first-frame` |
