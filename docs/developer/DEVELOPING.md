# Developing Fijerena

How to build, install, check and change the apps. To use the apps, see the [README](../../README.md)
and the [User Guide](../user/USER_GUIDE.md).

## Building

Prerequisites: **JDK 21**, the **Android SDK** (API level 37), and optionally Android Studio (a
release that supports AGP 9.4).

```bash
git clone https://github.com/mpilasy/fijerena.git
cd fijerena
./gradlew assembleDebug            # both apps
./gradlew :tv:assembleDebug        # TV only   (or scripts/build-tv.sh)
./gradlew :mobile:assembleDebug    # phone only (or scripts/build-mobile.sh)
```

Outputs: `tv/build/outputs/apk/debug/tv-debug.apk` and
`mobile/build/outputs/apk/debug/mobile-debug.apk`. Debug builds also include x86 and x86_64 so
emulators run natively.

Nothing is required to build. No release build carries a TMDB key. A debug build takes the key in
`TMDB_API_KEY` in your `local.properties`, if you set one (see
[docs/developer/RUN_GUIDE.md](RUN_GUIDE.md) → Prerequisites). Otherwise, for TMDB details, enter your own
key (v3 API key or v4 read access token, free from themoviedb.org → Settings → API) in the app:
Settings → Sources & Guide → Film and Show Details (TMDB). Without a key, nothing is sent to TMDB.

`./gradlew :tv:assembleRelease` and `:mobile:assembleRelease` build release APKs, signed when the
`FIJERENA_*` signing variables or a `keystore.properties` provide a key, unsigned otherwise (see
[docs/developer/RUN_GUIDE.md](RUN_GUIDE.md) → Releasing).

## Installing a Development Build

The deploy scripts build the right APK and install it as an update:

```bash
scripts/deploy-tv-emulator.sh [serial]       # TV emulator
scripts/deploy-mobile-emulator.sh [serial]   # phone emulator
scripts/deploy-tv-ip.sh <ip>[:port] ...      # network TVs
scripts/deploy-mobile-usb.sh [--debug] [serial]   # phone over USB
```

The TV app is `org.njarasoa.fijerena` and the phone app `org.njarasoa.fijerena.mobile`, so one
APK never replaces the other. `adb install -r` can wipe the app's data without warning, so the
real-device scripts back up user data first (`scripts/backup-app-data.sh`, which needs `sqlite3` on
the host). `deploy-mobile-usb.sh` installs the non-debuggable `localRelease` build by default, which
cannot be backed up; it gives a warning and installs. With `--debug` it installs the debug build, and
backs up first while the installed build is debuggable.
Device discovery, backup/restore, logs and debugging are in
**[docs/developer/RUN_GUIDE.md](RUN_GUIDE.md)**.

## Checks

```bash
./gradlew ktlintCheck          # code style (ktlintFormat fixes it)
./gradlew lintDebug            # Android Lint; each module's lint-baseline.xml holds the old warnings
./gradlew testDebugUnitTest    # unit tests
scripts/check-cancellation.sh && scripts/check-viewmodel-launch.sh && scripts/check-focus-retry.sh
scripts/check-init-order.py
scripts/check-design-system.sh
scripts/check-fixture-privacy.sh
scripts/check-commit-messages.sh   # commits not yet on origin/main
```

CI runs on every push to `main` (and by hand); other branches run nothing until merged. `checks.yml`: the destructive-fallback grep and the six `scripts/check-*` gates. `android-build.yml` (skipped for docs-only, server-only and focus-walk changes): ktlint, unit tests, Android Lint, the Room schema check, `assembleDebug`, then compiles the instrumented tests; APKs are uploaded only from `main` or a manual run. `server.yml` (only when `server/` changes): the sync server's tests. `release.yml` runs on a `v*` tag matching `fijerena.versionName` in `gradle.properties`: `assembleRelease` signed with the release key from secrets (no unit tests: tag only code that Android Build passed), and a GitHub Release with both APKs and `SHA256SUMS` ([RUN_GUIDE.md](RUN_GUIDE.md) → Releasing). `instrumented-tests.yml` runs nightly, by hand, and on a push to `main` that changes its own workflow file: `connectedDebugAndroidTest` for `core:network` and `mobile` on a phone emulator, and the TV walk: the debug TV app on a TV emulator with the fake Xtream source and a seeded test household, then the walks in `scripts/focus-walks/ci-walks.txt`. Compose UI tests are Robolectric unit tests (`src/test`), never `androidTest`: they run in CI and touch no device.

```bash
# Instrumentation tests (requires a connected device/emulator).
# WARNING: this uninstalls the app and wipes its data on EVERY connected device;
# disconnect real devices first, or target one emulator with ANDROID_SERIAL.
./gradlew connectedAndroidTest
```

## Tech Stack

| Component | Technology | Version |
|-----------|-----------|---------|
| Language | Kotlin | 2.4.21 |
| Build System | Gradle | 9.8.2 |
| Build System | Android Gradle Plugin (AGP) | 9.4.1 |
| UI Framework | Jetpack Compose | 2026.09.00 BOM (ui/foundation/runtime/animation 1.12.1) |
| Material Design | Material 3 | 1.4.0 (`strictly`) |
| TV Components | androidx.tv.material3 (lists are plain LazyColumn/LazyRow) | 1.1.0 |
| Video Player | Media3 (ExoPlayer), Jellyfin FFmpeg decoder | 1.9.0 |
| Trailer Player | android-youtube-player (YouTube's embedded player in the system WebView, MIT) | 13.0.0 |
| Networking | Ktor (OkHttp engine) | 3.6.0 |
| Serialization | kotlinx.serialization | 1.12.0 |
| Database | Room (FTS4) | 2.8.5 |
| SQLite | Bundled requery build (FTS5 capable) | 3.49.0 |
| Background Work | WorkManager | 2.12.0 |
| Paging | androidx.paging | 3.5.3 |
| Image Loading | Coil | 3.6.3 |
| Navigation | Navigation Compose | 2.10.2 |
| Coroutines | kotlinx.coroutines | 1.11.0 |
| SMB Client | smbj (Hierynomus) | 0.15.0 |
| Sync server | TypeScript on Cloudflare Workers / workerd | see `server/package.json` |

`gradle/libs.versions.toml` is authoritative. Minimum SDK 28 (Android 9), target SDK 35, compile SDK 37; release ABIs arm64-v8a and armeabi-v7a.

Architecture in one line: multi-module MVVM (ViewModel + StateFlow), provider types mapped to shared
domain models, one `MediaRepository` per source, manual DI through `AppContainer`. See
[docs/developer/DESIGN.md](DESIGN.md).

## Project Structure

```
fijerena/
├── mobile/                    # Phone app (touch UI)
│   └── baselineprofile/      # The phone app's baseline profile journeys (Macrobenchmark, emulator only)
├── tv/                        # Android TV app (10-foot UI)
│   └── baselineprofile/      # The TV app's baseline profile journeys (Macrobenchmark, emulator only)
├── core/
│   ├── player/               # Media3 player, playback service, domain models, diagnostics (CrashLog, SafeMode, AppScopes)
│   ├── network/              # Source implementations, API clients, Room databases, EPG pipeline, live sync client
│   ├── ui/                   # Shared ViewModels, Compose components, design tokens, strings, AppContainer
│   └── navigation/           # Type-safe Screen definitions
├── server/                   # Live sync server (Cloudflare Worker / workerd Docker image)
├── scripts/                  # Build, deploy, backup/restore, CI checks, TV focus walks
├── tools/                    # Development only: jellyfin-xtream and fake-xtream test panels
├── docs/                     # Technical documentation
├── gradle/                   # Version catalogue (libs.versions.toml)
├── licenses/fonts/           # Licences of the bundled fonts
└── CONTRIBUTING.md           # Coding rules and conventions
```

## Documentation

[docs/README.md](../README.md) lists every document and what it holds.

## Known Issues

Issues that are known and left alone on purpose. Each says how to see it and why it stays.

- **Media3 leaks display listeners (left alone 2026-11-23).** In a process that has played video
  for a long time, each display change (the TV turns on or off) writes a burst of
  `MessageQueue` warnings: "Handler (android.hardware.display.DisplayManagerGlobal$DisplayListenerDelegate)
  … sending message to a Handler on a dead thread", one for each leaked listener (12 on mdarcy,
  2026-11-23). They are not the app's own listeners: `DisplayModeMatcher` and `TvStatsOverlay`
  register theirs on the main thread, which never ends. They come from Media3's
  `VideoFrameReleaseHelper`: each `onStarted()` builds a new vsync sampler and registers it as a
  display listener on the playback thread (in 1.9.0 the `vsyncSampleBuilt` flag is never set),
  and a sampler that is replaced before `onStopped()` stays registered after its player and
  thread are released. Not proven. The cost is a few objects for each leaked player and the
  warnings; nothing shows on screen, and an app restart clears it. Look again if the count
  grows fast or memory suffers, or after a Media3 update.
- **Home freezes for up to 2.3 s on darcy (seen 2026-11-29, reduced 2026-11-29).** Home's first
  load after the profile pick froze frames on a 4-core Shield, mostly in code that Android had not
  compiled yet. Since the baseline profile (the baseline profile plan) the worst Home frame after a
  deploy is 0.35–0.7 s, from 1.9–2.8 s; the home load plan cut the background CPU. Left alone: a
  short freeze at the first launch after an install is normal until Android compiles the app.
- **A game's channel count on Home can differ from Sports by one (seen 2026-11-29, not fixed).**
  After a catalogue sync renames the event channels, Home can show one channel more or less than
  the Sports page for the same game. Home keeps its row for 15 minutes, and Sports matches again.
- **An NFL game on FOX lists about 130 channels (seen 2026-11-29, not fixed).** The game matches
  every local FOX station of the source, by the matcher's rules. Capping or grouping them waits for
  a decision.

## Contributing

1. Read [CONTRIBUTING.md](../../CONTRIBUTING.md) for the coding rules (design tokens, TV focus, strings in English,
   French and Malagasy, database migrations).
2. Work on a branch.
3. Keep TV screens D-pad navigable and inside the safe margins; use the design tokens.
4. Make ktlint, Android Lint, the unit tests and the `scripts/check-*.sh` gates pass.
5. Test on both TV and phone; include screenshots or recordings for UI changes.
6. Write commit messages in the [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/)
   format (`fix(epg): …`), with a body that says why, not only what. CONTRIBUTING.md → "Commit
   messages" gives the types and scopes.
7. Sign off each commit (`git commit -s`) to certify the [Developer Certificate of Origin](DCO).

By contributing you agree that your contribution is licensed under the project's licence: [GPL-3.0-or-later](../../LICENSE) for the apps, [AGPL-3.0-or-later](../../server/LICENSE) for the sync server in `server/`.
