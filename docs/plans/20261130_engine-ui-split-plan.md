# Engine and UI split plan

**Status:** Planned 2026-11-30. Phase 1 not started. Phase 2 optional: do it only if the engine
must build without Compose. Phase 3 (one SQLite for every database) added 2026-11-30, not started.

## Goal

The engine modules (`core:network`, `core:player`) hold no UI-layer code, as in other IPTV apps
that keep a UI-free core (for example Product X's `Product X_Core`: no Compose, no TV library, no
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
| 1 | Move `PlaybackViewModel` to `core:ui` | Planned |
| 2 | Drop Compose from `core:player`; keep the 6 classes stable with a stability configuration file | Optional, not planned |
| 3 | Every database on the bundled SQLite (3.49), not only the guide | Planned |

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

## Not in scope

- Splitting the engine into its own repository, as Product X does: one repository is simpler for one
  team and one release.
- Moving the 26 view models of `core:ui`: they are UI layer, shared by both apps, and are where
  they belong.
