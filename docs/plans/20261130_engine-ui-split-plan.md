# Engine and UI split plan

**Status:** Phase 1 done 2026-11-30 (`92f0d10fe`). Phase 3 done 2026-11-30 (`f6463ad52`), walked
2026-12-01 (upgrade on three emulators with data, and a clean install); its two new instrumented
tests passed on CI on 2026-12-01 (run 46699694645). Phase 2 optional: do it only if the engine must build without
Compose.

## Goal

The engine modules (`core:network`, `core:player`) hold no UI-layer code, as in other IPTV apps
that keep a UI-free core (for example Product X's engine repository: no Compose, no TV library, no
navigation). Users see no change.

## Why

A check on 2026-11-30 found the split clean except for two leaks, both in `core:player`:

- `core:network`: no Compose, no `androidx.tv`, no navigation, no view model. Clean.
- `core:ui`: no `androidx.tv`; 26 shared view models, so both apps share their logic (the apps
  have 3 and 2 view models of their own). Clean.
- `core:player` leak 1: `PlaybackViewModel` (618 lines, an `AndroidViewModel`) is UI-layer code.
- `core:player` leak 2: it applies the Compose compiler plugin and has `api` on the Compose BOM and
  `compose.runtime`, only for `@Immutable` on 6 model classes (`PlaybackState`, `EpgModels`,
  `MediaItem`, `ContinueWatchingItem`, `BrowseTarget`, `TitleFacts`).

## Phases

| Phase | What | State |
|---|---|---|
| 1 | Move `PlaybackViewModel` to `core:ui` | **Done** (`92f0d10fe`): 20 imports, the generated phone baseline profile, the seek test moved with it; `@file:OptIn(UnstableApi)` in the file, where `core:player` turns the lint check off for the whole module; the lifecycle dependency left `core:player` |
| 2 | Drop Compose from `core:player`; keep the 6 classes stable with a stability configuration file | Optional, not planned |
| 3 | Every database on the bundled SQLite (3.49), not only the guide | **Done** (`f6463ad52`); upgrade and clean-install walks done: see "Phase 3 result" |

### Phase 1: move `PlaybackViewModel` (about 30 minutes)

1. Move `core/player/.../viewmodel/PlaybackViewModel.kt` to
   `core/ui/src/main/java/org/njarasoa/fijerena/core/ui/viewmodel/PlaybackViewModel.kt`; the
   package becomes `org.njarasoa.fijerena.core.ui.viewmodel`. `core:ui` already depends on
   `core:player`, so every import the class uses stays available.
2. Change the import in the 20 files that use it: 13 in `tv`, 7 in `mobile`.
3. `StreamingPlaybackService` names it in two comments. Line 423 is a KDoc link with the full
   class name: `core:player` cannot link to a `core:ui` class, so write "the app's player view
   model" in words. Line 446 is plain text: keep it.
4. If no other `core:player` code uses `androidx.lifecycle.AndroidViewModel`, remove the lifecycle
   view model dependency from `core/player/build.gradle.kts`.
5. Checks: `ktlintCheck` (main and test) on `core:player`, `core:ui`, `tv`, `mobile`; their unit
   tests; `lintDebug` with 0 errors; the static check scripts. No emulator walk: nothing a user
   sees changes, and the compiler finds every missed import.
6. Docs: `docs/DESIGN.md` names the class's module twice (the `core:player` file list, line 138,
   and the Key Classes table, line 344): move it to `core:ui` in both. No release note: users see
   no change.

One commit: `refactor(player): move PlaybackViewModel to core:ui`.

### Phase 2 (optional): no Compose in `core:player` (about 45 to 60 minutes)

1. Remove `@Immutable` from the 6 classes, the `kotlin.compose` plugin, and the Compose BOM and
   `compose.runtime` dependencies from `core/player/build.gradle.kts`.
2. Add `compose-stability.conf` at the repository root, listing the 6 classes by full name, and
   point the Compose compiler of `core:ui`, `tv` and `mobile` at it
   (`composeCompiler { stabilityConfigurationFiles.add(...) }`).
3. Prove no change: build the Compose compiler reports (`reportsDestination`,
   `metricsDestination`) for `core:ui`, `tv` and `mobile` before and after, and compare the
   stability of every composable that takes one of the 6 classes. Any composable that changes from
   skippable to not skippable stops the phase.
4. Risk: a class left out of the file makes Compose recompose more, which costs smoothness in long
   lists on the Shield. Step 3 is the guard.

Do Phase 2 only if the engine must build without Compose (for example, a module with no UI that
reuses it). It brings users nothing.

### Phase 3: one SQLite for every database (about 1 to 1.5 hours)

**Why:** only `epg_index.db` uses the bundled SQLite (requery `sqlite-android` 3.49, for FTS5).
`xtream_v2.db`, `providers.db` and `channel_index.db` use the system SQLite, whose version depends
on the device (3.28 on Android 11). `WatchStateDao` already needs 3.24 (upsert, 3 queries) and 3.25
(`ROW_NUMBER() OVER`, 2 queries), and lint does not check SQL: a query that needs a newer SQLite
than some Android 11 device has fails only on that device. The bundled library is in the APK
already, so this adds no size. Users see no change.

1. `XtreamDatabase` and `SettingsDatabase`: add
   `.openHelperFactory(RequerySQLiteOpenHelperFactory())` to their `Room.databaseBuilder`, as
   `EpgIndexDatabase` does (without its `CreationPragmaFactory`, which only the guide needs). The
   file format is the same, so existing databases open as they are: no migration.
2. `ChannelIndexDatabase` extends the framework `SQLiteOpenHelper`: change it to
   `io.requery.android.database.sqlite.SQLiteOpenHelper` and `SQLiteDatabase` (same API).
3. `ProvidersDbGuard` reads `providers.db`'s version with the framework `SQLiteDatabase`: read it
   with the requery class, so one library reads every file.
4. `FriendlyError` finds a full disk by `android.database.sqlite.SQLiteFullException`. Check which
   class the requery library throws for SQLITE_FULL; if it is its own, match both. `DiskFullTest`
   and `DebugFreeSpaceTest` must pass, and a new test opens a requery database and checks the
   class.
5. Migration tests (`XtreamDatabaseMigration*Test`, `SettingsDatabaseMigration*Test`,
   `XtreamDatabaseUpgradeTest`): give `MigrationTestHelper` the same requery factory, so the tests
   run the SQLite the app runs.
   A new test proves no data is lost: it writes `xtream_v2.db` and `providers.db` with the
   framework SQLite (as installs do today), with watch state, favourites and sources, then opens
   them with the requery factory and reads every row back.
6. Checks: `ktlintCheck` (main and test) and the unit tests of `core:network`; `lintDebug` with 0
   errors; the static check scripts; the nightly instrumented tests on the next run.
7. Walk: install over an existing install on the TV and phone emulators (with data), then open
   Home, Continue Watching, a film's resume point, favourites, sync and Settings → Sources. Then a
   clean install with one source added. Back up the emulators' data first
   (`scripts/backup-app-data.sh`).
8. Docs: `docs/DATABASE_SCHEMA.md` (which SQLite each database uses), `docs/RUN_GUIDE.md` (the
   "lower `minSdk`" note: the SQLite blocker is gone), `docs/DESIGN.md` if it names the SQLite.

One commit: `refactor(db): open every database with the bundled SQLite`.

#### Phase 3 result (2026-11-30)

- `BundledSqlite` (`core:network`) is the one place that picks the SQLite: `factory()` (requery),
  `version(path)` (reads `user_version` read-only), `createFile(file)`. `XtreamDatabase.build`,
  `SettingsDatabase.build` (new, `getInstance` calls it) and `ChannelIndexDatabase` use it;
  `ProvidersDbGuard` and `XtreamDatabase.setAsideIfNewer` read the version through it.
  `EpgIndexDatabase` is unchanged.
- **Found: requery gives every new file 1 KB pages.** Its `SQLiteGlobal.getDefaultPageSize()`
  returns 1024 (see `docs/EPG_INDEX_STORAGE.md` §5), and a file that requery creates may also get
  no `auto_vacuum`, which `xtream_v2.db` needs. `BundledSqlite.createFile` writes the header of a
  new file first with the framework SQLite (4 KB pages, `auto_vacuum = FULL`, as installs have
  today), as `EpgIndexDatabase.seedPageSize` does. Files that exist are not changed.
- **Changed from step 2:** `ChannelIndexDatabase` is a `SupportSQLiteOpenHelper.Callback` on
  `BundledSqlite.factory()`, not a subclass of requery's `SQLiteOpenHelper`. Requery's native
  library does not load under Robolectric, and the channel index tests run there.
- **Robolectric:** requery cannot load on the JVM, so on the JVM (VM name not `Dalvik`)
  `BundledSqlite` gives the framework SQLite. On a device (ART) it always gives requery. So step 5 applies to the instrumented tests only: `XtreamDatabaseMigrationTest`,
  `SettingsDatabaseMigrationTest`, `XtreamDatabaseUpgradeTest` (its `MigrationTestHelper`) and
  `CategoryVisibilityTest` now use `BundledSqlite.factory()`. The JVM migration tests are unchanged.
- **FriendlyError:** requery has no exception classes of its own; its native code throws the
  framework `android.database.sqlite.SQLiteFullException` for SQLITE_FULL (the class names are in
  `libsqlite3x.so`). No code change; `BundledSqliteDiskFullTest` (instrumented) fills a requery
  database to its `max_page_count` and checks the class, `isDiskFull` and `STORAGE_LOW`.
- **No-data-loss test:** `BundledSqliteUpgradeTest` (instrumented) writes `xtream_v2.db` (watch
  state, favourites) and `providers.db` (a profile, two sources, a guide source) with the framework
  factory, then opens each with the app's `build`, checks that it runs SQLite 3.49, and compares
  every row of every table (FTS tables too) with what was written; also `PRAGMA integrity_check`
  and the upsert. It also checks that a new file gets 4 KB pages and `auto_vacuum = FULL`.
- Checks: `:core:network:testDebugUnitTest` 1496 tests, 0 failed (2 skipped); the tv and mobile
  tests that open the real databases (`SettingsFocusTest`, `GuideSourcesFocusTest`,
  `SettingsAdminTest`) pass; `ktlintCheck` and `lintDebug` (0 errors) on `core:network`; `:tv` and
  `:mobile` compile; the static check scripts pass. The instrumented tests compile; they run in the
  next nightly instrumented run. A plain JVM test (`ProviderSyncRunnerRunningTest`) first failed:
  requery throws `UnsatisfiedLinkError`, an `Error` that no `catch (e: Exception)` stops, so the JVM
  is found by the VM name, not by the Robolectric fingerprint.

## Not in scope

- Splitting the engine into its own repository, as Product X does: one repository is simpler for one
  team and one release.
- Moving the 26 view models of `core:ui`: they are UI layer, shared by both apps, and are where
  they belong.

#### Phase 3 walk (2026-12-01)

Three emulators with data (TV x86_64, TV x86, phone), each backed up with
`scripts/backup-app-data.sh`, then the new debug build installed over it:

- Rows before and after: `watch_state` 301/301, 351/351, 351/351; `favorite_state` 80/80 on each;
  8 sources and 4 profiles kept; `xtream_v2.db` keeps 4 KB pages; `PRAGMA quick_check` ok.
- No `SQLiteException` and no crash in the logs. Home and Continue Watching, a film's resume point
  (The Godfather opened at 778 s, its saved 12:58), a live sync pass and the phone's tabs work.
- Clean install (TV x86_64, data cleared with the user's yes, then restored from the backup): one
  source added (the fake Xtream server); the app went to Home by itself. `xtream_v2.db`,
  `providers.db` and `channel_index.db` have 4 KB pages and `auto_vacuum = FULL`; `epg_index.db`
  has 4 KB pages and `INCREMENTAL`, as before. `quick_check` ok on each. The process maps
  `libsqlite3x.so` (from the APK). No `SQLiteException`, `UnsatisfiedLinkError` or crash in the log.

