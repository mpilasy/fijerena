# Developing Fijerena

How to build, install, check and change the apps. To use the apps, see the [README](../../README.md)
and the [User Guide](../user/USER_GUIDE.md).

## Building

Prerequisites: JDK 21, the Android SDK with API level 37, and, if you want it, Android Studio in a
release that supports AGP 9.4. The Gradle root is `code/`: open `code/` in Android Studio, and run
`./gradlew` in `code/`. Run the `scripts/` from the repository root.

```bash
git clone https://github.com/mpilasy/fijerena.git
cd fijerena/code
./gradlew assembleDebug            # both apps
./gradlew :tv:assembleDebug        # TV only   (or scripts/build-tv.sh)
./gradlew :mobile:assembleDebug    # phone only (or scripts/build-mobile.sh)
```

Outputs: `code/tv/build/outputs/apk/debug/tv-debug.apk` and
`code/mobile/build/outputs/apk/debug/mobile-debug.apk`. Debug builds also include x86 and x86_64 so
emulators run natively.

Nothing is required to build. No release build carries a TMDB key. A debug build takes the key in
`TMDB_API_KEY` in your `code/local.properties`, if you set one
([docs/developer/RUN_GUIDE.md](RUN_GUIDE.md) → Prerequisites). Otherwise, for TMDB details, enter your
own key in the app: Settings → Sources & Guide → Film and Show Details (TMDB). The key is a v3 API key
or a v4 read access token, free from themoviedb.org → Settings → API. Without a key, nothing is sent
to TMDB.

`./gradlew :tv:assembleRelease` and `:mobile:assembleRelease` build release APKs. They are signed
when the `FIJERENA_*` signing variables or a `keystore.properties` in `code/` provide a key, and unsigned
otherwise. See [docs/developer/RUN_GUIDE.md](RUN_GUIDE.md) → Releasing.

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
real-device scripts back up user data first with `scripts/backup-app-data.sh`. That script needs
`sqlite3` on the host. By default, `deploy-mobile-usb.sh` installs the non-debuggable `localRelease`
build, which cannot be backed up. It gives a warning and installs. With `--debug` it installs the
debug build, and backs up first while the installed build is debuggable.
Device discovery, backup/restore, logs and debugging are in
[docs/developer/RUN_GUIDE.md](RUN_GUIDE.md).

## Checks

```bash
cd code
./gradlew ktlintCheck          # code style (ktlintFormat fixes it)
./gradlew lintDebug            # Android Lint; each module's lint-baseline.xml holds the old warnings
./gradlew testDebugUnitTest    # unit tests
cd ..
scripts/check-cancellation.sh && scripts/check-viewmodel-launch.sh && scripts/check-focus-retry.sh
scripts/check-init-order.py
scripts/check-design-system.sh
scripts/check-fixture-privacy.sh
scripts/check-commit-messages.sh   # commits not yet on origin/main
```

CI runs on every push to `main` and by hand. Other branches run nothing until they are merged.

- `checks.yml` runs the destructive-fallback grep and the six `scripts/check-*` gates.
- `android-build.yml` runs five parallel jobs: `checks` (ktlint, Android Lint), `tests-network`,
  `tests-core` and `tests-apps` (the unit tests by module), and `apks`. The `apks` job runs
  `assembleDebug`, then compiles the instrumented tests. The workflow skips docs-only, server-only and
  focus-walk changes. Each job runs the Room schema check. APKs are uploaded only from the `apks` job
  on `main` or a manual run. The run passes when all five jobs pass.
- `server.yml` runs the sync server's tests, only when `code/server/` changes.
- `release.yml` runs on a `v*` tag that matches `fijerena.versionName` in `code/gradle.properties`. It
  runs `assembleRelease`, signed with the release key from secrets, for the TV and the phone app in
  two parallel jobs. It does not run the unit tests, so tag only code that Android Build passed. Then
  a publish job waits for Android Build and makes a GitHub Release with both APKs and `SHA256SUMS`
  ([RUN_GUIDE.md](RUN_GUIDE.md) → Releasing).
- `instrumented-tests.yml` runs nightly, by hand, and on a push to `main` that changes its own
  workflow file. It runs `connectedDebugAndroidTest` for `core:network` and `mobile` on a phone
  emulator. It also runs the TV walk: the debug TV app on a TV emulator with the fake Xtream source
  and a seeded test household, then the walks in `scripts/focus-walks/ci-walks.txt`.

Compose UI tests are Robolectric unit tests (`src/test`), never `androidTest`. They run in CI and
touch no device.

```bash
# Instrumentation tests (requires a connected device/emulator).
# WARNING: this uninstalls the app and wipes its data on EVERY connected device;
# disconnect real devices first, or target one emulator with ANDROID_SERIAL.
cd code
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
| Sync server | TypeScript on Cloudflare Workers / workerd | see `code/server/package.json` |

`code/gradle/libs.versions.toml` is authoritative. Minimum SDK 28 (Android 9), target SDK 35, compile
SDK 37. The release ABIs are arm64-v8a and armeabi-v7a.

The architecture is multi-module MVVM (ViewModel + StateFlow). Provider types map to shared domain
models, each source has one `MediaRepository`, and `AppContainer` does manual DI. See
[docs/developer/DESIGN.md](DESIGN.md).

## Project Structure

```
fijerena/
├── code/                     # The Gradle root (open it in Android Studio); project paths :tv, :mobile, :core:*
│   ├── mobile/               # Phone app (touch UI)
│   │   └── baselineprofile/  # The phone app's baseline profile journeys (Macrobenchmark, emulator only)
│   ├── tv/                   # Android TV app (10-foot UI)
│   │   └── baselineprofile/  # The TV app's baseline profile journeys (Macrobenchmark, emulator only)
│   ├── core/
│   │   ├── player/           # Media3 player, playback service, domain models, diagnostics (CrashLog, SafeMode, AppScopes)
│   │   ├── network/          # Source implementations, API clients, Room databases, EPG pipeline, live sync client
│   │   ├── ui/               # Shared ViewModels, Compose components, design tokens, strings, AppContainer
│   │   └── navigation/       # Type-safe Screen definitions
│   ├── server/               # Live sync server (Cloudflare Worker / workerd Docker image)
│   ├── config/aboutlibraries/ # Licence texts for the open-source licences list
│   ├── gradle/               # Gradle wrapper, version catalogue (libs.versions.toml)
│   └── settings.gradle.kts   # Also build.gradle.kts, gradle.properties (version), gradlew
├── scripts/                  # Build, deploy, backup/restore, CI checks, TV focus walks
├── tools/                    # Development only: jellyfin-xtream and fake-xtream test panels
├── docs/                     # Technical documentation
├── licenses/fonts/           # Licences of the bundled fonts
└── CONTRIBUTING.md           # Coding rules and conventions
```

## Documentation

[docs/README.md](../README.md) lists every document and what it holds.

## Known Issues

Issues that are known and left alone on purpose. Each says how to see it and why it stays.

- TV: the rail marks Home on a title page opened from Search (seen 2026-12-12). On the TV
  emulator, a "Not in your sources" result opened from Search showed its page with the side rail
  on Home, not on Search. It was seen during the TMDB id check, which did not change that rail.
  Whether the page belongs to Home on purpose is not checked yet.
- TV: the profile picker title is not in the app language (seen 2026-12-11). On the TV emulator in
  English, the "Who's watching?" title showed in French ("Qui regarde ?") one evening and in
  Malagasy ("Iza no mijery?") the next morning. It was seen during the top-of-hour clock check,
  which did not change the picker. Which language the picker uses is not checked yet.

- Phone: a long Jellyfin MP4 takes about 9 s to resume (seen 2026-12-09). On the XZ2 Compact,
  Inception (2h 28m, MP4) resumed at 35:34 showed its picture after 8.9 s. The first byte came after
  0.09 s. Then about 6.5 s passed before the decoder started, while Media3 read the MP4 index
  (`BoxParser.parseTraks`). An MKV on darcy resumed in 2.1 s. It was seen during the buffering
  device check, which did not cause it. Whether the index sits at the end of the file is not checked
  yet.

- Phone: the slow-connection banner goes under Stats for Nerds (seen 2026-12-02). On the phone
  emulator in landscape, with a film that rebuffers on a slow connection, the "Connection too slow
  for this video" banner runs behind the right half of the open Stats for Nerds panel. Its end is
  hard to read. It was seen during the film intake walk, which did not change that layout.

- The TV Guide of a mixed list fails when one source's own EPG fails (seen 2026-12-02). On the TV
  emulator, the TV Guide of Recent showed "Couldn't load the guide", with "Not authenticated" for a
  Nerd. The guide index answered 14 channels. The one channel of a source whose server was down
  (ac5test) went to that source's own EPG, which failed. It was seen during the guide database
  footprint walk, which did not change that path. Whether the page should show the 14 channels is
  not checked yet.
- TV Edit Source: Down from the bottom buttons does nothing (seen 2026-12-02). On the TV Edit
  Source screen, Down from Cancel or Save connection does not move focus. Only Right from Save
  connection reaches the right column (Sync data now). It was seen once on the TV emulator during
  the catalogue footprint walk. It is not checked against the focus contract yet.
- Old Jellyfin history rows in `watch_state` (seen 2026-12-02). Before 2026-12-02,
  `saveLastPlayedItem` also wrote a `watch_state` row for each Jellyfin play, with the play time and
  title but no position. It now writes none for a server-backed source. The old rows stay. Only the
  settings export shows them, and an import puts them back. Recent, Continue Watching and the
  progress marks of a Jellyfin source read the server, the rows have no position or watched mark,
  and live sync skips Jellyfin. The watch state and favourites phase of the Jellyfin merge plan must
  delete or remap them before it reads Jellyfin rows from `watch_state`.

- TV Home kept the old backdrop after Back (seen once 2026-12-02, not seen again). After Back from
  a show page, Home showed the backdrop of the title opened before, not of the card that had focus,
  until focus moved. The trigger was not found again. On 2026-12-02, walks on the TV emulator all
  showed the focused card's art. They covered film and show pages from Continue Watching and the
  chart rows, a quick Back, and Back after a short play that moved the row. One possible cause is
  fixed: the backdrop now follows a focused card whose art changes with no focus event
  (`reportArtOnFocus`). If it shows again, note the row, whether the card had art, and what was
  played before.
- Media3 leaks display listeners (left alone 2026-11-23). In a process that has played video for a
  long time, each display change (the TV turns on or off) writes a burst of `MessageQueue` warnings:
  "Handler (android.hardware.display.DisplayManagerGlobal$DisplayListenerDelegate) … sending message
  to a Handler on a dead thread". There is one warning for each leaked listener, 12 on mdarcy on
  2026-11-23. They are not the app's own listeners: `DisplayModeMatcher` and `TvStatsOverlay`
  register theirs on the main thread, which never ends. They come from Media3's
  `VideoFrameReleaseHelper`. Each `onStarted()` builds a new vsync sampler and registers it as a
  display listener on the playback thread, because in 1.9.0 the `vsyncSampleBuilt` flag is never set.
  A sampler that is replaced before `onStopped()` stays registered after its player and thread are
  released. This is not proven. The cost is a few objects for each leaked player and the warnings.
  Nothing shows on screen, and an app restart clears it. Look again if the count grows fast or
  memory suffers, or after a Media3 update.
- Home freezes for up to 2.3 s on darcy (seen 2026-11-29, reduced 2026-11-29). Home's first load
  after the profile pick froze frames on a 4-core Shield, mostly in code that Android had not
  compiled yet. Since the baseline profile, the worst Home frame after a deploy is 0.35–0.7 s, down
  from 1.9–2.8 s. The home load plan cut the background CPU. This is left alone: a short freeze at
  the first launch after an install is normal until Android compiles the app.
- A game's channel count on Home can differ from Sports by one (seen 2026-11-29, not fixed).
  After a catalogue sync renames the event channels, Home can show one channel more or less than
  the Sports page for the same game. Home keeps its row for 15 minutes, and Sports matches again.
- An NFL game on FOX lists about 130 channels (seen 2026-11-29, not fixed). The game matches
  every local FOX station of the source, by the matcher's rules. Capping or grouping them waits for
  a decision.

## Background to the Rules

Why some rules in [CONTRIBUTING.md](../../CONTRIBUTING.md) exist. The rules themselves are only in
CONTRIBUTING.md. This section gives the reasons and the incidents behind them.

### Libraries and Pins

With the old `createComposeRule` and a dispatcher of its own, Robolectric Compose tests no longer
run the focus retries, so they use the v2 rule. Material 3 is pinned `strictly` so that the compile
and runtime classpaths agree. `tv-material` 1.1.0 removed the toggleable surface and no longer
brings `tv-foundation`. `TvLazyColumn` and `TvLazyRow` come from `tv-foundation` 1.0.0-alpha10,
which calls a prefetch API that Compose 1.9 removed, so they crash on scroll. The bundled requery
SQLite 3.49 gives every device the same SQLite. It can do FTS5, but the app's indexes use FTS4. No
Jellyfin FFmpeg decoder exists yet for a Media3 release later than the player's. ktlint-gradle older
than 14.1 lints nothing under AGP 9.

### Scopes and Cancellation

An exception that escapes a bare `CoroutineScope(...)` kills the process. `AppScopes` logs it and
records it in `CrashLog`. A `catch (e: Exception)` around suspend code also catches
`CancellationException`, so a cancelled job carries on and publishes stale state. The cancellation
gate's allow-list holds legacy files.

### Init Order

Kotlin sets properties and runs `init` blocks in the order they are written. An `init` that starts a
coroutine or collects a flow can read a property declared below it while that property is still
null. Whether that crashes depends on timing: one case passed on a local run and failed on CI.

### Focus Retry

Since Compose 1.10, `requestFocus()` on a requester that is not attached returns `false` and does
not throw. A `try`/`catch (IllegalStateException)` or a `runCatching` around it therefore retries
nothing.

### Player

VOD keeps no back buffer because ExoPlayer counts it against the byte cap: on 4K it starved the
forward buffer. Cellular uses the profile sizes as they are. The user multiplier is gone. TV images
decode at 1080p at most because a 4K Shield lays out at 3840 px.

A film reads on one connection from start to end: Media3 opens a new request only for a seek, a
retry or a resume. The health monitor and its recycles are for live streams only. For a film, only
the stall watchdog acts, after 60 s with no data. When the buffer reaches its maximum, loading
stops and the open connection waits. The read continues on the same connection, or on a new range
request if the server closed it. Media3 sends no `Range` header when it reads from byte 0, so a
film's first request gets "200 OK". `FilmRequest` adds `Range: bytes=0-`, as mpv, VLC and FFmpeg
send, so the server answers "206 Partial Content" as for every seek. It applies to plain-HTTP films,
episodes and live MPEG-TS (`.ts`) streams on mobile data only. It does not apply to HLS or catch-up,
HTTPS, Wi-Fi or Ethernet.

The film request is FFmpeg's, byte for byte (2026-12-04). On mobile data a film from an Xtream
source came in at a flat 1.1 to 1.4 Mbps in the app, while Product X's mpv played the same film on the
same phone at full speed. Months of work on buffers, stream formats, timeouts, an HTTPS redirect,
NAT64, a libmpv proof of concept and address order did not change it. A capture of both apps on the
phone with PCAPdroid, to a PCAP file (see below), showed the same DNS answers, the same Cloudflare
host and the same headers. The request differed in two bytes only. FFmpeg ends a plain-HTTP request
with one extra CRLF after the blank line, and writes the host's port in the Host line after a
redirect (`Host: name:80`). The film client (`NetworkModule.filmClient`) now sends both. `FilmRequest`
sets the headers in FFmpeg's order. `FfmpegTailSocketFactory` appends the CRLF to a whole plain "GET"
head. TLS never starts with "GET ", so HTTPS is untouched. A network interceptor writes the host and
port on a redirect hop. With them the film filled a 74 s buffer in 33 s on mobile data. Which of the
two bytes matters is not known. The cellular streaming client also tries IPv6 addresses first
(`Ipv6FirstDns`), as the system resolver does. A new connection is opened for each film request, and
no idle connection is kept. Wi-Fi, Ethernet and HTTPS use the standard client: with
`Connection: close`, a panel reset a large Matroska film a second after its first byte on Ethernet
and on Wi-Fi (2026-12-04).

Live MPEG-TS has the same request (2026-12-04). On mobile data a live `.ts` channel from two
Cloudflare-fronted Xtream panels came in at 1.4 to 1.6 Mbps and kept stopping. The stream test in
Device Info downloaded the channel four ways: the film-shaped request at 12.1 Mbps, and a plain
OkHttp request, Android's HttpURLConnection and a bare socket at 1.5 to 1.6 Mbps each. An Admin with
Nerd on finds this test as the Test Last Stream button after the speed test. The bare socket sends
the film request's headers without the extra CRLF, so the panels react to the CRLF or to the redirect
Host port, as for films. A live MPEG-TS stream now uses the film client. The live path of another
player, ExoPlayer on OkHttp with no CRLF, was captured on the emulator and has the ordinary request.
What it does on this phone is not known. HLS does not get the film request, and Auto now means
MPEG-TS on every network, so a channel plays as `.ts`. A stream test run while the channel is still
open can read slow: the panel answers a second connection slowly.

How to compare two clients: **capture the raw bytes on the device where the fault is, not the parsed
headers.** An earlier check read the headers through a fake server's HTTP parser and called them
identical. The parser hides a stray CRLF. On the phone, use PCAPdroid with a PCAP file as the target.
Start it over its control intent: `com.emanuelef.remote_capture/.activities.CaptureCtrl`,
`-e action start -e pcap_dump_mode pcap_file -e app_filter <package> -e pcap_name <name>.pcap`. Each
request needs the Authorise tap. Then read the file's TCP payloads. A plain socket from `adb shell`
(`nc`) with the same bytes is a quick test of whether a request is slow in itself. A computer cannot
repeat a provider's test when the provider binds the account to the phone's network (HTTP 460).

Android destroys and recreates `StreamingPlaybackService` (TV `onStop`, a cold start), so a callback
attached to one instance is lost. Position saves go through the process-wide `positionSaves` flow.
When a screen hands the player to the next one, `PlaybackViewModel.stop()` runs in a coroutine that
can land after the next stream started, and `stopAndRelease()` ends the service that the next screen
starts on. That is why the hand-over uses a synchronous `StreamingPlaybackService.getInstance()?.stop()`.

### Watch State

The old `watch_history_v3` SharedPreferences blob truncated to `watchHistorySize` on every write, so
history was lost. Since `xtream_v2.db` v15 the `watch_state` table holds position and completion.
The first `setProvider()` migrates the blob and deletes it. Favourites moved to `favorite_state` in
the same way.

### EPG

On a Shield in Doze, work that runs outside the worker's wake lock can stop at any point, local
SQLite work included. `EpgSyncWorker` runs the refresh inside `doWork()`, so the wake lock covers
download, ingest, swap and FTS rebuild ([EPG_GUIDE.md](EPG_GUIDE.md) → "Background Work"). Clear All
EPG Data with `DELETE FROM` took more than 10 minutes for 4 million rows on a Shield's slow flash
storage. Destroying and recreating the database is fast, and the `_dbGeneration` counter moves the
Room flows to the new instance.

### Database Maintenance

`auto_vacuum = FULL` already gives space back as rows go, and a `VACUUM` in WAL mode needs free
space for a full copy of the database, so the app never runs one by itself. See
[DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) §3.

### Performance Lessons

- The favourites getters read JSON from SharedPreferences on every call with no cache, once for
  each chip in a `LazyRow`. On a large source this made more than 500 reads per recomposition.
  Favourites and watch state now live in Room behind in-memory snapshots.
- `getPlaybackPosition()` scanned the history blob for each stream, inside a loop over every
  stream. `getPlaybackPositions(contentType)` now makes one indexed query into a map.
- `hashCode()` of a data class that included its own `contentHash` (default 0) never matched the
  stored row, so every sync wrote the rows again.
- Xtream's `num` is a position in the provider's list. It moves for tens of thousands of rows when
  the provider adds one: 38,888 of 47,513 series moved between two syncs 3 hours apart. With `num`
  in the hash, each moved row was written again with `@Insert(REPLACE)`, which cleared its detail
  cache (`episodesFetchedAt`, `detailFetchedAt`, `contentRating`, `posterPath`,
  `containerExtension`).
- Search waited about 45 s for "the" on a 250,000-row source. `countExcludedByFts` let SQLite use
  the `(providerId, type, categoryId)` index and probe every excluded category for every FTS row.
  This took 5 to 6 s per query on the host test database. With `+s.categoryId` the FTS rows drive
  the lookup: 0.02 to 0.05 s, with the same counts.
- `collectAsState()` keeps flows active in the background. `Color.copy()`, gradients, button and
  chip colours, and the current time made in a composable body allocate on every frame.
  `AppSettings` read in a tight loop (`EpgFileManager`) was deserialised each time.
- Virtual categories show their entries as `MediaItem`s with
  `providerData["isCategoryRef"] = "true"`. A long press made a stream favourite of every item, also
  of a category.

## Contributing

1. Read [CONTRIBUTING.md](../../CONTRIBUTING.md) for the coding rules: design tokens, TV focus,
   strings in English, French and Malagasy, and database migrations.
2. Work on a branch.
3. Keep TV screens D-pad navigable and inside the safe margins. Use the design tokens.
4. Make ktlint, Android Lint, the unit tests and the `scripts/check-*.sh` gates pass.
5. Test on both TV and phone. Include screenshots or recordings for UI changes.
6. Write commit messages in the [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/)
   format (`fix(epg): …`), with a body that says why, not only what. CONTRIBUTING.md → "Commit
   messages" gives the types and scopes.
7. Sign off each commit (`git commit -s`) to certify the [Developer Certificate of Origin](DCO).

By contributing you agree that your contribution is licensed under the project's licence: [GPL-3.0-or-later](../../LICENSE) for the apps, [AGPL-3.0-or-later](../../code/server/LICENSE) for the sync server in `code/server/`.
