# Build, Deployment & Run Guide

How to build, install and deploy Fijerena on Android TV (NVIDIA Shield, Chromecast with Google TV, Sony Bravia) and on Android phones and tablets.

---

## Prerequisites

- OpenJDK 21.
- The Android SDK, from the command-line tools or Android Studio.
- `minSdk = 28` (Android 9+), `targetSdk = 35` and `compileSdk = 37`.
  - `minSdk` is 28 since 2026-12-01. The phone app went first, for phones such as the Sony Xperia
    XZ1 Compact (Android 9) and XZ2 (Android 10), then the TV app. At 28 the TV app also installs
    on Fire OS 7 devices and Android 9 and 10 boxes, but nobody tests those. Code that calls an API
    newer than 28 needs a version check, and lint finds it (`NewApi`).
    Lint does not check SQL. But every database opens with the bundled SQLite 3.49
    (`docs/developer/DATABASE_SCHEMA.md` → Which SQLite), so the SQL is the same on every Android version.
    Test on the `Phone_API28` and `TV_API28` emulators (Android 9) when a change touches media
    codecs, diagnostics or system APIs. Lint at 26 found 18 calls in 9 files (measured 2026-11-30).
- Gradle 9.8.2 through the `./gradlew` wrapper, with AGP 9.4.1. Sources compile to Java 21. The Gradle root is `code/`: open `code/` in Android Studio.
- On the host: `adb`, `sqlite3` for the backup/restore scripts and `deploy-tv-ip.sh`, and `python3` for the focus walks.
- A TMDB key is optional, and you enter it in the app. Release builds carry no key. Debug builds seed it once from `TMDB_API_KEY` in `code/local.properties`, on a device that has never had a key set or removed. The seeded key is not synced, and a key entered or removed in Settings wins. Otherwise, enter your own key in the running app: Settings → Sources & Guide → Film and Show Details (TMDB) → paste the key (v3 API key or v4 read access token) → Test → Save. On an emulator, the easiest way to type it is over adb while the field is open for editing: `adb shell input text <key>`. With a sync group, the key goes to the group's other devices automatically. Without a key, TMDB lookups are skipped. A git worktree has no `code/local.properties` of its own. Copy or symlink the main checkout's file, which holds the SDK path.

Verify environment:
```bash
javac -version   # Should report 21.x.x
cd code
./gradlew -v     # Verifies Gradle and JVM compatibility
```

---

## Building the Application

Run every `./gradlew` command in this guide in `code/`, the Gradle root. Run the `scripts/` from
the repository root. AGP builds the APKs under each module's standard build directory: the TV APK
at `code/tv/build/outputs/apk/debug/tv-debug.apk`, and the phone APK at
`code/mobile/build/outputs/apk/debug/mobile-debug.apk`.

### Debug Builds (Development)

```bash
# Build both TV and Mobile targets
./gradlew assembleDebug

# Build TV target only (same as scripts/build-tv.sh)
./gradlew :tv:assembleDebug

# Build Mobile target only (same as scripts/build-mobile.sh)
./gradlew :mobile:assembleDebug
```

Debug APKs carry native libraries for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64`, so x86
emulators run the app natively and do not translate its ARM libraries. The TV AVD is a 32-bit x86
image. Timings taken on an emulator are only meaningful on such a build. Release builds stay
ARM-only. `localRelease` also carries `x86` and `x86_64` for emulators.

> [!IMPORTANT]
> The deploy scripts build incrementally, with no `clean` since 2026-10-02, so a repeat deploy takes seconds. After changes across modules (`core:*` used by `:tv`/`:mobile`), a stale intermediate DEX shard can show up as a `NoClassDefFoundError` at runtime. If that happens, clean and deploy again:
> ```bash
> (cd code && ./gradlew clean) && scripts/deploy-tv-emulator.sh   # or whichever deploy script
> ```

### Release Builds (Production)

```bash
./gradlew :tv:assembleRelease
./gradlew :mobile:assembleRelease
```

The release APKs are signed with the release key when one is set up (see Releasing below).
Otherwise they are unsigned (`*-release-unsigned.apk`), and you must sign them before you install
them, for example with `apksigner`. R8 shrinks and optimises the code and keeps the class names
(`-dontobfuscate`). The rules are in each app's `proguard-rules.pro`, the same file in `code/tv/`
and `code/mobile/`.

---

## Quality Control & Verification

Run style checks and tests before committing code:

```bash
cd code
# Code style inspection (ktlint)
./gradlew ktlintCheck

# Auto-format style violations
./gradlew ktlintFormat

# Run Android Lint (each module's lint-baseline.xml lists the warnings that existed when lint was
# added to CI; only new issues fail. Regenerate one with ./gradlew :<module>:updateLintBaseline)
./gradlew lintDebug

# Run unit tests (what CI runs)
./gradlew testDebugUnitTest
cd ..

# Source gates (see CONTRIBUTING.md, constraints 7, 13 and 14, and the TV focus rules)
scripts/check-cancellation.sh       # catch (Exception) in suspend code rethrows CancellationException
scripts/check-viewmodel-launch.sh   # no new bare viewModelScope.launch (use launchGuarded)
scripts/check-init-order.py         # no property with a value below an init block
scripts/check-focus-retry.sh        # no requestFocus() + catch (IllegalStateException)
scripts/check-design-system.sh      # no raw colours, sizes or Material controls outside the theme (per-file allow-list)
scripts/check-fixture-privacy.sh    # no login, provider host, address or token in a test fixture
```

`scripts/check-sports-apis.sh` calls each sports endpoint (ESPN, NHL, MLB) once and prints OK or FAIL. These APIs have no public contract: run it by hand when sports data looks wrong. CI does not run it, because it calls outside services.

CI runs on pushes to `main` and by hand (`workflow_dispatch`). `android-build.yml`, `server.yml` and
`instrumented-tests.yml` have path filters. `checks.yml` runs on every push to `main`, and `release.yml` on tags. The instrumented tests also run nightly. The workflows are under `.github/workflows/`:
- `checks.yml` runs a grep for blanket destructive Room fallbacks, the six gates above, the commit message check, the plan reference check and the self-tests of `next-version.sh` and `wait-android-build.sh`.
- `android-build.yml` runs ktlint, the unit tests, Android Lint, a check that the build left
  `code/core/network/schemas` unchanged, `assembleDebug`, then `assembleDebugAndroidTest` so that
  the instrumented tests keep compiling. It does not run for docs-only, server-only or focus-walk
  changes. It uploads both APKs as artifacts from `main` and manual runs only. Gradle runs on JDK 21
  (`code/gradle/gradle-daemon-jvm.properties`).
- `server.yml` runs the sync server's `npm ci && npm test`, only when `code/server/`, the sync fixtures or the workflow change.
- `instrumented-tests.yml` runs nightly at 06:17 UTC or by hand. It runs `connectedDebugAndroidTest`
  for `core:network` and `mobile` on a phone emulator, and uploads the test reports as artifacts. It
  also runs the TV walk (job `tv-walk`, see "Focus Walks" → "Nightly TV Walk in CI").

Compose UI tests run on the JVM with Robolectric, among the unit tests. `robolectric.properties` is
in `code/tv/src/test/resources`, with a plain `Application` and a 960 × 540 dp TV screen. It is also
in `code/mobile/src/test/resources`, with a plain `Application`, and a test sets its screen with
`@Config(qualifiers)`.

`./gradlew connectedAndroidTest` uninstalls the app and wipes its data on every connected device, so
the build refuses it without `-PallowConnectedTest=true`. Pass the flag only with real devices
disconnected, or with one emulator targeted with `ANDROID_SERIAL`.

### Recording Provider Fixtures

The parser tests read saved provider answers under `src/test/resources/fixtures/`, in `core/player`
for Xtream and in `core/network` for the others (CONTRIBUTING.md → Coding Style).
`scripts/record-provider-fixtures.py` records new `rec-` files from two sources only: the local
jellyxtream bridge (`tools/jellyfin-xtream/`, on 127.0.0.1 or localhost) and the public iptv-org
playlist.

```bash
# The bridge login comes from the environment, never from an argument or a file.
FIXTURE_XTREAM_USER=… FIXTURE_XTREAM_PASS=… scripts/record-provider-fixtures.py --source xtream
scripts/record-provider-fixtures.py --source m3u     # the iptv-org playlist, no login
scripts/record-provider-fixtures.py --out /tmp/rec   # a dry run: writes <out>/<kind>/ instead
```

The script trims each list to a few items, one of each shape first. It cleans the answers: the
login, hosts, ids, titles, plots and names become placeholders. It writes into the fixture folders
only when `scripts/check-fixture-privacy.sh` passes on them. The repository is public, so read the
diff before a commit all the same, and check that the iptv-org playlist is still under the
Unlicense. Then update the tests that read the files, and their recording date in the test KDoc.

The XMLTV, TMDB, Jellyfin and sync fixtures are not recorded. They are `var-` files written by hand
from the XMLTV DTD, the TMDB and Jellyfin API references and the sync server's code. The server's
vitest suite (`code/server/test/samples.test.ts`) also reads the sync samples under
`code/core/network/src/test/resources/fixtures/sync/`. A protocol change updates the samples, and
both the Kotlin and the server tests must pass.

---

## Deployment & Device Targeting

The TV app's `applicationId` is `org.njarasoa.fijerena` and the phone app's is
`org.njarasoa.fijerena.mobile`. The phone app has its own id since 2026-10-23. Before that date it
used the TV app's id. The commands below write `<pkg>` for the id. `scripts/app-package.sh <serial>`
prints the right one for a device.

Use the deploy scripts, not `gradlew` + `adb install` by hand. Each script builds the right APK
incrementally and installs it as an update (`install -r`):

| Script | Target | Notes |
|--------|--------|-------|
| `scripts/deploy-tv-emulator.sh [--release] [serial]` | TV emulator | Picks the first emulator with the leanback feature. Asks before it interrupts playback |
| `scripts/deploy-mobile-emulator.sh [--release] [serial]` | Phone emulator | Picks the first emulator *without* leanback, so a TV emulator is never overwritten |
| `scripts/deploy-all.sh [targets file]` | Every device at once | Reads `scripts/deploy-targets.local`, which is not in git: copy `scripts/deploy-targets.example`. Each line is `<tv\|phone> <debug\|localRelease> <target>`, where a target is a network TV's `<ip>[:port]`, a USB serial, `emulator:tv` or `emulator:phone`. First it connects and checks every device: Wake-on-LAN for a sleeping TV, the right kind of device, and a question before it interrupts playback. It builds every variant needed in one Gradle run, then backs up each debuggable install and installs on all devices in parallel. It prints one line per device |
| `scripts/deploy-tv-ip.sh [--release] <ip>[:port] …` | Network TVs | Port 5555 by default. First it wakes a TV whose network sleeps in standby (a Bravia with Remote start on) with Wake-on-LAN, screen off. It uses the TV's MAC from `scripts/wake-macs.local` (`<ip> <mac>` per line, not in git), else from the ARP cache. It skips devices that are still unreachable and any that do not report `tv` in `ro.build.characteristics`. It asks before it interrupts playback. It builds once, then backs up each device's user data with `backup-app-data.sh` into `backups/*.tar.gz` (kept 7 days) and installs in parallel |
| `scripts/deploy-mobile-usb.sh [--debug] [serial]` | USB phone | Installs `localRelease` by default (`--debug` for the debug build). Uses the only USB device when no serial is given. Like `deploy-tv-ip.sh`, it backs up the phone's user data first while the installed build is debuggable. It does not check for playback. A `localRelease` install cannot be backed up: the script warns and installs (accepted 2026-10-21) |

`--release` builds and installs `localRelease` in place of `debug`. This build has the release
code, shrunk by R8 as in the release build. It is **not debuggable**. It is signed with the debug
key, so it installs over a debug build and keeps the app's data. It is profileable from the shell
(Perfetto). It is for measuring start-up, memory and frames on our own devices, and it is never
published. A non-debuggable install cannot be read with `run-as`. So the deploy scripts back up a
debug install before they replace it, but they cannot back up a `localRelease` install. They say so
and install anyway, with the same key. Database pulls, the debug broadcast receivers and the
`run-as` checks in this guide do not work on it. If the data matters, use Settings → Sync & Backup
→ Back Up to a File first. Or deploy the debug build again before you use those tools: it installs
over `localRelease` and keeps the data.

Every deploy script checks the APK after the build, and installs nothing when the APK is short of
classes. The check (`scripts/check-apk-classes.py <tv|mobile> <variant>`) compares the classes that
the app and the core libraries compiled with the classes in the APK's dex files. Another Gradle
build of the project that runs at the same time, such as an editor's Kotlin extension that imports
it, can rewrite a class folder while this build dexes it. The dex output then lacks classes, the
build cache keeps it, and the app crashes at start with `NoClassDefFoundError`. On 2026-11-11,
localRelease lost core:player's `AppScopes` this way. When the check fails, stop the other build,
then run `./gradlew clean && ./gradlew --no-build-cache <task>` and deploy again. A shrunk APK
(release, `localRelease`) lacks thousands of classes on purpose, so for it the check is different.
Its dex files must all come from the R8 run whose `mapping.txt` is in the build (the same
`pg-map-id`), and every class that the manifest and layouts name must be in them. A class that
other code refers to and that a second build took away stops R8 itself ("Missing class").

A real-device script does not install on a device that has the app but whose backup failed.
`scripts/uninstall-app.sh [serial]` is the only sanctioned uninstall. It asks you to type
`UNINSTALL`.

> [!CAUTION]
> **Strict deployment rules:**
> 1. **Back up before you install to real hardware: `install -r` is NOT a guaranteed data-safe operation.** Never run `adb uninstall` or clear data to solve deployment problems. `adb install -r` usually keeps Room databases, credentials, favourites and watch state. But a signing-key mismatch or another cause can make it install fresh with no warning, and wipe everything. This happened on 2026-09-08 on 3 real TVs, with no warning from `adb`: it reported "Success" on every device. Before you install to any real device (not an emulator), run `scripts/backup-app-data.sh <serial> <out.tar.gz>`, which saves user data only. `scripts/restore-app-data.sh <serial> <backup.tar.gz>` puts it back (see Backup & Restore below). The real-device deploy scripts (`deploy-tv-ip.sh`, `deploy-mobile-usb.sh`, `deploy-all.sh`) run the backup themselves. Do this every time, even when nobody asks. User permission to deploy is not permission to skip the backup.
> 2. **Device detection:** always find the device type with `getprop ro.build.characteristics`, or look at `product:`/`model:` in `adb devices -l`, before you deploy. Never assume which device a target is from port numbers or IP addresses.
> 3. **No auto-launch:** never launch the app automatically after an install (`am start` or monkey intents). Let the user launch the app when ready.

### Backup & Restore

```bash
scripts/backup-app-data.sh  <serial> backups/<name>.tar.gz   # ~50 KB, needs sqlite3 on the host
scripts/restore-app-data.sh <serial> backups/<name>.tar.gz   # force-stops the app first
```

A backup holds user data only: `shared_prefs`, `providers.db` (sources, profiles, guide sources,
live sync) and `xtream_v2_user_data.db`. That last file holds the `watch_state`, `favorite_state`,
`wanted_title`, `followed_sport`, `game_reminder` and `sync_*` tables, copied out of `xtream_v2.db`
on the host. `xtream_v2.db` comes off the device with its `-wal`, so uncommitted pages are not lost.
The `wanted_title`, `followed_sport` and `game_reminder` tables are copied only when the device has
them: they came with v26, v29 and v30. A restore keeps the device's own rows when the backup has
none. Restored reminders get their alarms at the next start of the app. The catalogue is left out,
and a sync downloads it again. Both scripts use `run-as`, so they work with debug builds.

Restore force-stops the app and writes the backup's prefs and `providers.db`. Then it replaces those
tables inside the device's current `xtream_v2.db` and leaves the catalogue as it is. It holds the
sync triggers off (`sync_clock.applying`) and matches columns by name, so an older backup restores
into a newer schema. The app must have been opened once since install, so that `xtream_v2.db`
exists. Saved passwords do not survive an uninstall or `pm clear` either way, because they depend on
the Keystore. The app asks for them again.

Tested on 2026-10-02 on the TV emulator: a backup, then one more favourite (60 → 61), then a
restore. After the restore there were 60 favourites, and the added one was gone. The watch and sync
rows and the 471,796-row catalogue did not change, `integrity_check` was ok, and the app opened.

### 1. Emulator Targets

Emulator port numbers (`emulator-5554`, `emulator-5556`, and so on) come from the launch order, not from the AVD type.

```bash
# Inspect all connected devices and emulators
adb devices -l

# Check characteristics if ambiguous
adb -s <emulator-id> shell getprop ro.build.characteristics
# TV returns "tv", mobile returns "default" or "nosdcard"

# Build and install (each script picks the right emulator when no serial is given)
scripts/deploy-tv-emulator.sh [<tv-emulator-id>]
scripts/deploy-mobile-emulator.sh [<mobile-emulator-id>]
```

HEVC testing on an emulator is limited, and Jellyfin content will be transcoded. On the TV emulator, full screen from the Live TV preview can freeze with a full buffer and no picture. The emulator's decoder causes this, and real TVs do not show it.

#### Test Source: Jellyfin as Xtream

`tools/jellyfin-xtream/xtream_bridge.py` is a development tool, not part of the apps. It is Python 3 with the standard library only. It serves a Jellyfin server as an Xtream panel, so you can test the Xtream code paths against a known library. It holds no credentials: it checks the Xtream username and password that the app sends against Jellyfin. To point it at another Jellyfin server, change `JELLYFIN_URL`.

```bash
tools/jellyfin-xtream/restart.sh          # (re)starts it detached on :8080 for Jellyfin at localhost:8096
JELLYFIN_URL=https://other.host BRIDGE_PORT=8081 tools/jellyfin-xtream/restart.sh
```

In the app, add an Xtream source with the Jellyfin username and password, and Server URL `http://10.0.2.2:8080`. That address goes from the emulator to the host. From real devices, use the host's LAN IP. Movie and TV-show libraries become one category each. Live TV and EPG appear only if Jellyfin has Live TV. Playback redirects to Jellyfin, so the device must reach `JELLYFIN_URL` too. Keep `xtream_ids_<host>.db`, or the file named by `BRIDGE_DB`. It maps Xtream ids to Jellyfin GUIDs. If you lose it, every id changes, and the watch history and favourites lose their items.

As on a real panel, a series' `last_modified` moves when episodes are added. It comes from Jellyfin's `DateLastMediaAdded`, else from `DateCreated`. So when you add an episode in Jellyfin, the app fetches that show's episodes again after its next sync. An item that sits in two Jellyfin libraries is listed once, under the first library by name. After you edit the bridge, run `restart.sh` again.

#### Test Source: Jellyfin Catalogue Sync

A Jellyfin source syncs its films, shows and episodes into `xtream_v2.db`. Add a Jellyfin source with `http://10.0.2.2:8096`, by password or Quick Connect. Its first sync starts at once. Your Sources and Home's status line show "Loading films… N", then "Loading shows… N", then "Updated …". The episodes count with the shows. Edit Source → Sync Now runs the sync again. Each Jellyfin row has its Jellyfin id in `serverItemId`. To look at the rows, copy the database off the device (see Backup & Restore) and run `SELECT streamId, name, categoryId, serverItemId FROM xtream_streams WHERE providerId = <id>`. A later sync asks only for the items saved since the last finished one. A full sync runs weekly, or after the server address or user changes. Logcat tag `JellyfinCatalogueSync` gives each sync's kind and its added, rewritten and deleted rows. The merged lists show these titles (see the next recipe).

#### Test Recipe: Jellyfin and the Bridge on the Same Library

Two sources on one library show each title two times, so the merge is easy to see:

1. Start the bridge with the host's LAN IP as `JELLYFIN_URL` (`JELLYFIN_URL=http://<host LAN IP>:8096 tools/jellyfin-xtream/restart.sh`), so that the Xtream copies play on the emulator.
2. On one emulator profile, add a Jellyfin source `http://10.0.2.2:8096` and an Xtream source `http://10.0.2.2:8080`, with the same Jellyfin user. Wait until both syncs end ("Updated …" on Home's status line).
3. Check:
   - Films, TV Shows and Search show every title two times, each with its source badge. Live TV and the TV guide list only the Xtream source's channels.
   - The TV rail and the phone avatar menu have no **Browse <source>** entry for the Jellyfin source. An M3U source still has one.
   - A film's **Stream Name** menu offers the copy on the other source. TMDB features (More Like This, cast, charts) match both copies.
   - Recent and Favourites show the Jellyfin server's items next to the Xtream ones.
   - A child profile whose content filters hide a Jellyfin library does not see its titles in the lists or Search.

#### Test Source: Fake Xtream

`tools/fake-xtream/server.py` is a fake Xtream panel with fixed data, for the nightly TV walk and
other scripted checks. It is Python 3 with the standard library only (`--art` needs Pillow). It serves:

- 3 live categories (News, Kids, Adult) with 6 channels
- 3 film categories (Drama, Kids, Adult) with 8 films
- 2 series categories (Drama Series, Kids Series) with 4 series of 2 seasons × 3 episodes
- an XMLTV guide (`xmltv.php`, also `get_short_epg`) of half-hour programmes from 2 hours before
  now to 12 hours after, so the guide is never empty

Names are English, and ids never change. The login is `test` / `test`. Stream URLs answer HTTP
404, so nothing plays.

```bash
python3 tools/fake-xtream/server.py --port 8090    # serve until stopped (default port 8090)
python3 tools/fake-xtream/server.py --self-test    # call every endpoint, check the answers, exit 0 or 1
```

In the app, add an Xtream source with Server URL `http://10.0.2.2:8090` (emulator to host) and
`test` / `test`. Or seed a fresh install with `scripts/seed-test-household.sh` (see "Focus Walks").

### 2. Physical Android TV (NVIDIA Shield, Chromecast, Sony Bravia)

TV devices connect through ADB over TCP/IP, on port 5555. TV IP addresses change between sessions
through DHCP, on the development subnet `192.168.1.0/24`. To connect:

1. Find the TV on the network:
   ```bash
   # Query mDNS for broadcasting ADB devices
   adb mdns services
   ```
   If mDNS does not work, use `arp -a | grep 192.168.1.`.

2. Connect and verify:
   ```bash
   adb connect <TV_IP>:5555
   adb -s <TV_IP>:5555 shell getprop ro.build.characteristics  # Confirms "tv"
   ```

3. Deploy the TV APK. The script connects, checks for playback, backs up and installs, on several TVs at once:
   ```bash
   scripts/deploy-tv-ip.sh <TV_IP> [<TV_IP> ...]
   ```

### 3. Physical Android Mobile (Phones / Tablets)

Connect the phone with a USB cable or with Wireless Debugging (Settings → Developer Options). A phone
on Wireless Debugging needs its serial on the command line, because the script picks only USB devices.

```bash
# Verify connection
adb devices -l

# Deploy the mobile localRelease APK (--debug for the debug build; backs up first while the installed build is debuggable; pass the serial when more than one USB device is attached)
scripts/deploy-mobile-usb.sh [<device-id>]
```

---

## Releasing

The `.github/workflows/release.yml` workflow publishes downloadable APKs on the repository's GitHub
Releases page when a tag `v<version>` is pushed. Both apps share one version,
`fijerena.versionName` / `fijerena.versionCode` in `code/gradle.properties`. The workflow refuses a
tag that does not match `versionName`. It builds the TV and the phone app in two parallel jobs, each
`assembleRelease` signed with the release key. Both apps use one key. Then a third job waits for
Android Build and publishes `fijerena-tv-<version>.apk`, `fijerena-phone-<version>.apk` and
`SHA256SUMS`, with the first section of `RELEASE_NOTES.md` (the day's notes, up to this release) as the notes. R8 shrinks the release
build (see Release Builds above). Android Build builds only the debug variants, so an R8 error would
show first in the Release workflow, after the tag. Run `./gradlew assembleRelease` once before a
release whose change touches `proguard-rules.pro`, a library, or code that a library finds by name
(reflection, serialization).

The release key needs a one-time setup. Every release must be signed with the same key, or it will
not install over the last one. If you lose the key, users must uninstall the app, and lose their
data, to update. So keep an encrypted offline backup.

```bash
keytool -genkeypair -keystore fijerena-release.jks -alias fijerena -keyalg RSA -keysize 4096 \
  -validity 10000 -dname "CN=Fijerena"
gh secret set FIJERENA_KEYSTORE_BASE64 < <(base64 -w0 fijerena-release.jks)
gh secret set FIJERENA_KEYSTORE_PASSWORD   # prompts
gh secret set FIJERENA_KEY_ALIAS --body fijerena
gh secret set FIJERENA_KEY_PASSWORD        # prompts (the store password, unless keytool asked for another)
```

To sign release builds locally too, add a `keystore.properties` in `code/`, the Gradle root. Git
ignores this file, and also `*.jks` and `*.keystore`:

```properties
storeFile=/path/to/fijerena-release.jks
storePassword=…
keyAlias=fijerena
keyPassword=…
```

Without the key, that is with no `FIJERENA_*` environment variables and no `keystore.properties`,
`assembleRelease` still builds an unsigned APK (`*-release-unsigned.apk`).

Baseline profiles: each app ships a baseline profile of its start-up, Home and first-screen code.
The profiles are committed in `code/<app>/src/main/generated/baselineProfiles/`. An APK installed outside the Play
Store is not compiled at install. The app writes the profile at its first launch, and Android
compiles with it in idle maintenance, usually at night. The deploy scripts do not wait for that.
After a release or localRelease install on a real device (`deploy-all.sh`, `deploy-tv-ip.sh`, `deploy-mobile-usb.sh`), `scripts/compile-baseline-profile.sh` writes the
profile and compiles with it (5 s on a Shield), so the first launch after an update does not freeze.
The profiles come from journeys in `:tv:baselineprofile` and `:mobile:baselineprofile`, which run
only on the emulators, never on a Shield or a phone. No build needs a device: a build uses the
committed files.

```bash
# Both apps (or: tv, mobile). The TV emulator and the phone emulator must run, API 34 or higher,
# each with the app installed and a source added (a debug or localRelease build).
scripts/generate-baseline-profiles.sh
git diff --stat -- '*/src/main/generated/baselineProfiles'
```

The script runs `:tv:generateBaselineProfile` and `:mobile:generateBaselineProfile`, each on its
own emulator (`ANDROID_SERIAL`). They install the `nonMinifiedLocalRelease` build over the app and
leave it installed. That build has the debug key, so the app's data stays. A profile that is a
little old still helps. Generate it again when start-up, Home or navigation changes much, and at
least once a month.

To make a release:

1. If start-up, Home or navigation changed much since the last baseline profiles, or they are
   older than a month, generate them again and commit them (Baseline profiles above).
2. Raise `fijerena.versionCode` by one. Do this for every release, or the APK will not install over
   the last one. Set `fijerena.versionName` in `code/gradle.properties` to the output of
   `scripts/next-version.sh`: `YYYY.MM.DD.NN`, the UTC date and the day's next stable number from
   `01`, for example `2026.12.04.03`. The script reads the tags and the `## Version:` headings of
   the release notes, so a number is never used again. Android uses the versionCode, not the name,
   as the order for an update.

   A beta is a test build. It is a GitHub pre-release, not the latest release, and it comes before
   the next stable number: `scripts/next-version.sh beta` gives `2026.12.04.04-beta00`, then
   `-beta01`, and the stable release after them is `2026.12.04.04`. Mark the release as a
   pre-release and not latest (`gh release edit v<version> --prerelease --latest=false`). With
   semver rules the beta sorts before its stable release, but a plain text sort puts it after. Set
   `git config versionsort.suffix -beta` for a version-aware `git tag --sort=version:refname`.
3. Retitle `RELEASE_NOTES.md`'s `## Unreleased` heading to `## Version: <version>` with `scripts/merge-release-notes.py <version>`. The notes are one section for each day. When the section below is of the same day, the script merges the two, new notes first, so the last release of a day has all of that day's notes and is the only one in the file. The Release workflow publishes that section.
4. Commit with the message `chore(release): <version>` and push `main`. Wait for that commit's
   Static checks to pass, which takes under a minute. Then tag and push the tag: `git tag
   v<version> && git push origin v<version>`. Do not wait for Android Build first. The Release
   workflow builds the APKs while Android Build runs, and publishes only after Android Build has
   passed on the same code. `scripts/wait-android-build.sh` does this wait. The release commit
   changes only the version and the notes, so its code is the code of the commits before it. If
   Android Build failed, nothing is published and the workflow deletes the tag. Fix the code and
   release again with the next number. The workflow does not run the unit tests. Android Build
   does, so the gate is what keeps untested code out of a release. The workflow skips
   `lintVitalRelease`, which takes about 2.8 of the 9 minutes of the build. `lintDebug` with 0
   errors checks the same code: run `./gradlew lintDebug` on its own before a release.

`scripts/release.sh` does steps 2 to 4 and the rest. Run `scripts/release.sh` for a stable release
and `scripts/release.sh beta` for a beta. It needs the code committed and pushed and the
`## Unreleased` section in the notes. It bumps the version, tags, and waits for the Release workflow,
and stops when that workflow failed. It marks a beta as a pre-release, and for a stable release it
deploys the sync server when `code/server/src` or `code/server/wrangler.toml` changed since the last
stable tag and `code/server/wrangler.local.toml` exists, then runs `scripts/deploy-all.sh`. A beta
skips the sync server unless you pass `--deploy-server`, and deploys only to the devices in
`scripts/deploy-targets.beta.local`, which has the same format as the main targets file and is not
in git. Without that file, a beta is not deployed. Measured on 2026-12-04, before the gate and the
lint skip, the Release workflow took 10.6 min from the tag to the published APKs.

Before any push, `scripts/preflight.sh` runs ktlint and the unit tests of the changed modules and of
the modules that depend on them, then the repository checks. `--all` runs every module. The local
`pre-push` hook calls the script. Re-add the hook in a new clone.

## Logcat & Debugging

Filter logs for app-specific diagnostics:

```bash
# Stream app logs
adb -s <device-id> logcat | grep "fijerena"

# Stream crash logs and unhandled exceptions
adb -s <device-id> logcat *:E

# Clear logcat buffer
adb -s <device-id> logcat -c

# Debug builds: every track's codecs string, format support and chosen decoder (Media3 EventLogger)
adb -s <device-id> logcat -s EventLogger
```

### Crash Log and Logs

Every build records what went wrong on the device itself. So a crash on a TV is still there
afterwards, even when logcat was not attached.

**Logs** (Settings → About → Logs) is open to any profile that has Settings, with no PIN. On the
phone it can also Share as text. It lists, newest first, the app's own crash log and Android's record
of why recent processes ended (ANR, native crash, low-memory kill, package update…). The crash log
holds:

- uncaught exceptions, and exceptions that the app-wide coroutine scopes (`AppScopes`) absorbed
- sync records that could not be applied
- a database set aside on downgrade
- credential files that the app had to reset because they were unreadable after a Keystore reset,
  as `credentials reset: <file>`
- failed server calls of the Xtream, Jellyfin and TMDB clients (no answer, a timeout, an error
  status), as `No answer from <host>` or `HTTP <code> from <host>`, with the address asked and the
  error. Logins are masked. The last 500 stay (`ConnectionLog`, `files/crashlog/connections.log`).
- what the player's streams did, in the same file:
  - `Stream error from <host>`: the error code and its causes
  - `Stream reconnect on <host>`: the reason from the health check, also "connection dropped" or
    "the server ended the stream" for a live MPEG-TS connection
  - `Stream format fallback on <host>`: live HLS was refused and played as MPEG-TS
  - `Stream waited <n> s on <host>`: a wait of 1 s or more during playback or while it recovered,
    with the reason, the load errors and data received during the wait, and what followed
- failed syncs and index work (`CrashLog.record` / `CrashLog.note`): `catalogue sync failed:
  <source>`, `guide source failed: <name>` (address and reason), `guide refresh failed` / `guide
  refresh (background) failed` (no network included), `live sync failed` (an exception or the
  server's HTTP status), `guide search index rebuild failed`, `guide index: dropping / restoring
  indexes … failed` and `Shrink database: VACUUM failed`
- on TV, a dead D-pad as `D-pad did nothing`, with the screen (`screen=<route>`, plus `Live TV
  preview` / `Live TV full screen`) and the keys pressed. `DeadKeyDetector` reports three unhandled
  D-pad presses in at least two directions.

To read the log off the device:

```bash
adb -s <device-id> shell run-as <pkg> cat files/crashlog/crashes.log
```

The log is capped at 256 KB. When it is full, the oldest half is dropped. "Clear log" clears only
the app's own entries. Android's exit history stays.

On the phone, Share writes the log to `cache/shared/` and passes it through the app's FileProvider. Only the last file stays there. A large log sent as the share's text went over Android's 1 MB binder limit and closed the app. A failed server call keeps 40 lines of stack trace. They are not shown, but they are part of a copy and of Share. `TraceCauses` (core/player) makes the one-line root cause and the cause chain.

### Crash-Loop Safe Mode

Each process start appends a timestamp to `files/safemode/launches`, a plain file, not
SharedPreferences or Room. 30 s later, if the process is still alive and not in safe mode, the file
is emptied. Three timestamps within 10 minutes at the next start mean the last three launches died
early, and that launch starts in safe mode (see `docs/user/FEATURES.md`). Background-only processes
(WorkManager, the playback service) count the same way. That is why "healthy" means the process
lifetime, not a screen being shown.

To see it on an emulator, use a debug build so that `run-as` works. Write three recent timestamps
and cold-start:

```bash
NOW=$(date +%s%3N)
adb -s <device-id> shell "run-as <pkg> sh -c 'mkdir -p files/safemode && printf \"$NOW\n$NOW\n$NOW\n\" > files/safemode/launches'"
adb -s <device-id> shell am force-stop <pkg>
# then launch the app; to leave by hand instead of Continue:
adb -s <device-id> shell run-as <pkg> rm files/safemode/launches
```

### Debug Broadcasts

Five receivers exist in debug builds only, in the `src/debug` source sets. They require
`android.permission.DUMP`, which the adb shell holds and other apps do not. So `adb shell am
broadcast …` works, and nothing else on the device can link the sync account or force refreshes.

```bash
# EpgSyncDebugReceiver (core:network): enqueue an immediate, forced EpgSyncWorker run
adb -s <device-id> shell am broadcast -a org.njarasoa.fijerena.DEBUG_EPG_SYNC -p <pkg>

# SyncDebugReceiver (core:ui): drive live sync; results go to logcat under SyncDebug
adb -s <device-id> shell am broadcast -a org.njarasoa.fijerena.DEBUG_SYNC -p <pkg> --es cmd status

# TestHouseholdDebugReceiver (core:network): the TV walk's test household on a fresh install;
# results go to logcat under TestHousehold. Use scripts/seed-test-household.sh, which waits for it.
adb -s <device-id> shell am broadcast --include-stopped-packages -a org.njarasoa.fijerena.DEBUG_TEST_HOUSEHOLD \
    -p <pkg> --es url http://10.0.2.2:8090

# FreeSpaceDebugReceiver (core:network): the storage checks read 100 MB free (the low-storage
# messages without a full disk); without --el mb they read the real value again. Kept in memory
# only: a new process reads the real value. Logcat tag FreeSpaceDebug.
adb -s <device-id> shell am broadcast -a org.njarasoa.fijerena.DEBUG_FREE_SPACE -p <pkg> --el mb 100
adb -s <device-id> shell am broadcast -a org.njarasoa.fijerena.DEBUG_FREE_SPACE -p <pkg>

# ChannelIndexParityReceiver (core:ui): matches each game of Home's saved Upcoming Games row on the
# channel index and on every channel read at once (the old way), and logs every difference and the
# time each way took. The app must be running (start it first). Logcat tags ChannelIndexParity, ChannelIndex.
adb -s <device-id> shell am broadcast -a org.njarasoa.fijerena.DEBUG_CHANNEL_INDEX -p <pkg>
```

`DEBUG_SYNC` takes these commands (`--es cmd …`): `setup --es url <server> [--es secret <setup
secret>] [--es name <device name>]` for a new account, `invite` to log the text of an invite QR
code, `scan --es qr '<qr text>'`, `handoff --es url <server>`, `now` for a sync pass, `status`,
`unlink`, and `test-error [--es msg <text>]` to write an error in Logs and then send the device report
again. The full list is in the receiver's KDoc.

### Game Reminders

A game reminder is an `AlarmManager` alarm at the device's Reminder Time before the game, 10 minutes
by default (`AppSettings.reminderLeadMinutes`, `GameReminders`, in the `core:network` sports
package). The permissions come from the `core:network` manifest:

- `USE_EXACT_ALARM`, on Android 13 and later, granted at install
- `SCHEDULE_EXACT_ALARM`, on Android 12 and 12L only, granted at install. The user can turn off
  "Alarms & reminders".
- `POST_NOTIFICATIONS`, asked when the first bell is set, on Android 13 and later
- `RECEIVE_BOOT_COMPLETED`

So the alarm is exact on every supported version. Android 9 to 11 need no permission. When exact
alarms are not allowed, the alarm has a 10-minute window that ends at the ring time, never a plain
inexact alarm, which Android can deliver up to an hour late. With the default 10 minutes, the window
is 20 to 10 minutes before the game.

There are two receivers. `GameReminderReceiver` takes the alarm and is not exported.
`GameReminderRescheduleReceiver` takes boot, app update, clock and time zone changes, and
exact-alarm permission changes. It is off in the manifest and on only while a reminder is stored,
so that the app does not start at every boot for nothing. On TV, a reminder shows as a banner at
the top while the app is on screen. Otherwise it shows as a notification, in the notification panel
only. On the phone, the notification also has the action **Manage reminders**. It opens the app on
the Reminders page of that profile, through the launch intent with the extra
`org.njarasoa.fijerena.reminder.MANAGE_PROFILE_ID`, and removes the notification
(`GameReminderNotifications.handleLaunchIntent`). The TV notification has no such action.

```bash
# The app's alarms (one per reminder; the intent data is fijerena-reminder://game/<profile>/<source>/<game>).
# An exact alarm shows window=0; window=+10m0s0ms means exact alarms are not allowed (see above);
# window=+1h0m0s0ms is the old inexact alarm, which can ring at the game's start or later.
adb -s <device-id> shell dumpsys alarm | grep -A 3 '<pkg>'
# Whether the app may set exact alarms (USE_EXACT_ALARM / SCHEDULE_EXACT_ALARM granted)
adb -s <device-id> shell dumpsys package <pkg> | grep -i exact_alarm
# Whether the reschedule receiver is on
adb -s <device-id> shell pm dump <pkg> | grep -A 2 GameReminderRescheduleReceiver
```

### Focus Walks

Robolectric focus tests check the focus order of Settings and of the two-pane browse. They are in
`code/tv/src/test`, with the `FocusWalk` helper and one `*FocusTest` class per group or screen. They
need no device and run in CI with the other unit tests. To run them alone:

```bash
./gradlew :tv:testDebugUnitTest --tests '*FocusTest'
```

The Settings walks below keep only the moves no test can make (Back on the rail, Back that closes
a dialog, Back from a screen Settings opens, Live sync linked, Check a source with real data). Run
the remaining emulator walks before a release, in English. They match English text, so set the TV
emulator's app language to English first.

`scripts/tv-focus-walk.sh` drives the TV app with D-pad keys and reads which node has focus after
each key. It runs `uiautomator dump`, then reads the text and content-desc of the `focused="true"`
node and its descendants, and joins the first four with ` / `. It needs `adb` and `python3` on the
host, and nothing on the device.

```bash
scripts/tv-focus-walk.sh scripts/focus-walks/home.txt                 # assert; exit 1 on any mismatch
scripts/tv-focus-walk.sh -s emulator-5554 -d 0.6 scripts/focus-walks/*.txt
scripts/tv-focus-walk.sh -r scripts/focus-walks/home.txt              # record: rewrite the expectations
```

`-s` picks the device. The default is the first `emulator-*` in `adb devices`. `-d` is the pause
after each key in seconds, 0.45 by default. Raise it on a slow emulator. The script prints one line
per step (`N  KEY  →  <focused text>  OK | MISMATCH (expected "…")`) and a summary per file.

A walk file is one step per line, `KEY<TAB>expected`, where KEY is `UP`, `DOWN`, `LEFT`, `RIGHT`,
`CENTER`, `BACK`, `MENU` or `WAIT <seconds>`, and `expected` is a substring of the focused text. A
step with no expectation sends the key without checking. A first line `@start <substring>` asserts
the focus before any key is sent, so a walk can check it started on the right screen. `#` comments
and blank lines are skipped, and kept as they are when recording.

The script has two modes. Without `-r`, the file is a test. Every expectation is checked, all files
are run, and the script exits 1 if any step mismatched. After the first mismatch in a file it stops
sending `CENTER`, because the walk is off its path and OK would press whatever has focus. With `-r`,
the file is a recorder. Every key is sent, and the observed text is printed and written back into
the file as the new expectations, with the comments kept. This is how a change to focus order
updates its walk in the same commit. Record only from a start state that a check run has matched.
In both modes the script never sends `CENTER` while focus is on a destructive control (Delete,
Clear, Remove, Purge, Shrink, Reset, Leave the sync group). It counts a mismatch and stops pressing
OK, because a walk that started in the wrong place once pressed a library-data Clear button while
recording. The one exception is the `REMOVE` step, for removals that the Undo bar takes back. It
presses OK only while focus is on "Remove from Recent", "Remove from Favourites" or an edit-mode
row, whose ✕ reads "Remove". It never presses Clear, Delete or anything else. The walk's next line
must be `MENU`, the undo. On any mismatch while a removal is still undoable, or when a walk ends
without its `MENU`, the script presses Menu itself to undo the removal.

Use one driver per emulator. The script, a person with the remote and any other script that sends
keys must never share a device at the same time. If they do, the focus read after a key can belong
to someone else's key. Put the app on the walk's start screen by hand first, because the script
does not navigate there. Each file's header comments name the start screen, the source it expects
and what it covers.

| Walk | Screen |
|------|--------|
| `home.txt` | Home (main, iptv): opens on the last channel watched, Left to the rail and back, header buttons, Down back to the row |
| `home-rows.txt` | Home (main, jellyxtream): Continue Watching and favourites rows. Left from a first card to the rail and back, Up/Down keep each row's card, Up from the first row to the header |
| `live-tv-browse.txt` | Live TV browse: categories and channels as two panes |
| `live-tv-preview.txt` | Live TV preview: the docked channel panel's tabs and rows. Left on the first tab stays, Back leaves |
| `live-tv-fullscreen.txt` | Live TV full screen: the channel panel over the video |
| `live-tv-osd.txt` | Live TV full screen: the OSD button row |
| `live-tv-back.txt` | Back from the preview to browse, on the playing channel |
| `guide.txt` | TV Guide grid, header, programme details |
| `details.txt` | Movie details and the episodes list |
| `search.txt` | Search field (`TvSearchField`) and recent searches |
| `search-filter.txt` | Search: the filter icon under the field and its dialog (Source, Decade, Genre) |
| `settings.txt` | Settings: the start focus only (the focus tests cover the rail and the panes) |
| `settings-guide.txt` | Settings: the start focus only (`SettingsSourcesGuideFocusTest` covers the rest) |
| `sources.txt` | Sources: the start focus only (`SourcesFocusTest` covers the rows and slots) |
| `edit-source.txt` | Edit Source: the way to Guide sources, and Back to its row |
| `epg-management.txt` | Guide sources of one source: Back to Edit Source |
| `live-sync.txt` | Live sync screen, linked to a sync group |
| `recent-remove.txt` | Live TV browse, Recent (iptv): menu opens on Remove from Recent, removal → next row, Menu undoes. Edit mode (pencil, OK removes, Menu undoes), Back from Clear Recent → the pencil |
| `favorites-remove.txt` | Live TV browse, Favourites (iptv, one favourite): Remove from Favourites with no confirmation, the empty list's Refresh focused, Menu undoes |
| `live-panel-remove.txt` | Live TV preview's channel panel, Recent tab (iptv): removal → next row (not the tabs), Menu undoes |
| `home-card-actions.txt` | Home (iptv): a Channels card's menu, removal → next card, Menu undoes. A Favourite channels card opens on Remove from Favourites, Back keeps focus |
| `home-new-episodes.txt` | Home (main): the New Episodes row at the start of the TV Shows group, its cards, OK opens the show page on the season of the first new episode, Back to the card. Needs a show with a new episode. Written by hand, not recorded yet |
| `kids-home.txt` | Kids' Home (Kid, a child profile): Home opens on the first card. Left to the rail, which has only the avatar, Home and Search |
| `parental-controls.txt` | Settings → Parental Controls: one row per list, a list's pane (Add a word, the words, Reset to the app's list, never pressed), OK removes a word and Menu puts it back, Check a source |
| `reminders.txt` | Sports section → the Reminders page: the bell, the rows' Open and Remove reminder, Reminder Time, Clear all (never pressed), Back to the bell. Written from the focus tests. Record it before you rely on it |
| `sports-section.txt` | The Sports section: Find teams, the followed logos, a game, its bell, its sheet. Written from the focus tests. Record it before you rely on it |
| `sports.txt` | Search → Teams, the team page (Follow, its games), the game sheet, Back to the team row. Written from the plan. Record it before you rely on it |
| `wanted-home.txt` | Home (atr): the Wishlist row in the Films group. Menu opens Remove from Wishlist on Cancel, Back closes it on the card, Left to the rail |
| `ci-settings.txt` | CI only (test household, fake source): the profile picker, the rail to Settings, Settings' rail and every group for Admin, Admin's and Kid's pages |

Each walk file's header says when it was last recorded or run. Run a walk again after a change to
its screen's focus order, and record it with `-r` in the same commit.

#### Nightly TV Walk in CI

The job `tv-walk` of `instrumented-tests.yml` runs nightly, by hand, and on each push to main that
changes `code/tv/`, `code/core/`, the walk files or the walk scripts. A new row does not fail the
walk: the walker skips up to two rows that the walk file does not list, and prints them as a warning
(`::warning::` in the Actions log). Add them to `scripts/focus-walks/ci-settings.txt`. A row that is
removed, renamed or out of order, or three new rows in a row, still fails the walk, on its own commit.

The job runs walks on a TV
emulator (Android TV image, API 34, `tv_1080p`) with fixed data, so it needs no prepared device. It
builds `:tv:assembleDebug`, then checks and starts the fake Xtream server on the runner (port 8090,
see "Test Source: Fake Xtream"). Then it runs `scripts/ci-tv-walk.sh` on the emulator: install the
APK, seed the test household, open the app, and run the walks listed in
`scripts/focus-walks/ci-walks.txt`. On a failure it uploads `walk-output/` (the walk log, a
screenshot, the UI dump and logcat) and the server's log as the artifact `tv-walk-output`.

`scripts/seed-test-household.sh <serial> [server URL]` seeds the test household, on debug builds and
emulators only. The household has the source "Fake Xtream" (`http://10.0.2.2:8090`, `test` /
`test`) and three profiles, all with the source. Admin is the first profile renamed: an admin, in
use, with no PIN. Guest is a grown-up, and Kid is a child profile. The script sends
`TestHouseholdDebugReceiver` its broadcast and waits up to 5 minutes until the catalogue is loaded.
The app refuses when it has a source already, so the script never changes a device that has data.
It does not open the app either. The app's language is English on a fresh install, which the walks
need.

The CI walks start on the profile picker of a fresh start, each where the one before ended. They
assert labels, not values that depend on the build (theme names, the TMDB key). A new CI walk is
recorded the same way as the others, on an emulator seeded like CI. A fresh install there needs an
uninstall first, so ask before you do it on an emulator that has data. To run the same thing
locally on a throwaway TV emulator with the server running, run `./gradlew :tv:assembleDebug`, then
`scripts/ci-tv-walk.sh <serial>`.

---

## Device-Specific Tips

- The NVIDIA Shield supports 4K/HDR with hardware decoding of HEVC and VP9, but not AV1. Use it to stress-test heavy streams.
- The Sony Bravia has a mid-range TV chipset. Test it for overscan compliance (56 dp horizontal and 32 dp vertical margins) and for smooth 60 fps D-pad focus animations.
- Phones are locked to portrait, except in two cases. The Live TV dock follows the sensor while a channel plays. The player is in landscape, either way round, by the sensor.
