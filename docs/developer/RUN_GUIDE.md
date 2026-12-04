# Build, Deployment & Run Guide

Unified guide for building, installing, and deploying Fijerena across both **Android TV** (NVIDIA Shield, Chromecast with Google TV, Sony Bravia) and **Android Mobile** (phones and tablets).

---

## Prerequisites

- **JDK:** OpenJDK 21
- **Android SDK:** Command-line tools or Android Studio
- **API Targets:** `minSdk = 28` (Android 9+), `targetSdk = 35`, `compileSdk = 37`
  - **28 since 2026-12-01** (the minSdk 28 plan): the phone app first, for
    phones such as the Sony Xperia XZ1 Compact (Android 9) and XZ2 (Android 10), then the TV app.
    At 28 the TV app also installs on Fire OS 7 devices and Android 9 and 10 boxes; nobody tests
    those. Code that calls an API newer than 28 needs a version check: lint finds it (`NewApi`).
    Lint does not check SQL, but every database opens with the bundled SQLite 3.49
    (`docs/developer/DATABASE_SCHEMA.md` → Which SQLite), so the SQL is the same on every Android version.
    Test on the `Phone_API28` and `TV_API28` emulators (Android 9) when a change touches media
    codecs, diagnostics or system APIs. Lint at 26 (measured 2026-11-30): 18 calls in 9 files.
- **Gradle:** 9.8.2 via the `./gradlew` wrapper (AGP 9.4.1); sources compile to Java 21. The Gradle root is `code/`: open `code/` in Android Studio
- **Host tools:** `adb`; `sqlite3` for the backup/restore scripts and `deploy-tv-ip.sh`; `python3` for the focus walks
- **TMDB key (optional, entered in the app):** release builds carry no key. Debug builds seed it once from `TMDB_API_KEY` in `code/local.properties` on a device that has never had a key set or removed (not synced; a key entered or removed in Settings wins). Otherwise enter your own in the running app: Settings → Sources & Guide → Film and Show Details (TMDB) → paste the key (v3 API key or v4 read access token) → Test → Save. On an emulator, typing it is easiest over adb while the field is open for editing: `adb shell input text <key>`. With a sync group it reaches the group's other devices on its own. Without a key TMDB lookups are skipped. A git worktree has no `code/local.properties` of its own — copy or symlink the main checkout's (the SDK path).

Verify environment:
```bash
javac -version   # Should report 21.x.x
cd code
./gradlew -v     # Verifies Gradle and JVM compatibility
```

---

## Building the Application

Run every `./gradlew` command in this guide in `code/`, the Gradle root. Run the `scripts/` from
the repository root. AGP builds APKs under each module's standard build directory:
- **TV APK:** `code/tv/build/outputs/apk/debug/tv-debug.apk`
- **Mobile APK:** `code/mobile/build/outputs/apk/debug/mobile-debug.apk`

### Debug Builds (Development)

```bash
# Build both TV and Mobile targets
./gradlew assembleDebug

# Build TV target only (same as scripts/build-tv.sh)
./gradlew :tv:assembleDebug

# Build Mobile target only (same as scripts/build-mobile.sh)
./gradlew :mobile:assembleDebug
```

Debug APKs carry native libraries for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64`, so x86 emulators
(the TV AVD is a 32-bit x86 image) run the app natively instead of translating its ARM libraries —
timings taken on an emulator are only meaningful on such a build. Release builds stay ARM-only;
`localRelease` also carries `x86` and `x86_64` for emulators.

> [!IMPORTANT]
> **Incremental deploys, clean on demand:** the deploy scripts build incrementally (no `clean`, since 2026-10-02), so a repeat deploy takes seconds. A stale intermediate DEX shard after changes across modules (`core:*` consumed by `:tv`/`:mobile`) shows up as a `NoClassDefFoundError` at runtime; if that happens, clean and deploy again:
> ```bash
> (cd code && ./gradlew clean) && scripts/deploy-tv-emulator.sh   # or whichever deploy script
> ```

### Release Builds (Production)

```bash
./gradlew :tv:assembleRelease
./gradlew :mobile:assembleRelease
```

Signed with the release key when one is configured (see Releasing below), otherwise unsigned
(`*-release-unsigned.apk`; sign them, e.g. with `apksigner`, before installing). R8 shrinks and
optimises the code and keeps the class names (`-dontobfuscate`); the rules are in each app's
`proguard-rules.pro` (the same file in `code/tv/` and `code/mobile/`).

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

CI runs on pushes to `main` (each workflow has its own path filter) and by hand (`workflow_dispatch`);
the instrumented tests also run nightly. The workflows are under `.github/workflows/`:
- `checks.yml`: a grep for blanket destructive Room fallbacks and the six gates above.
- `android-build.yml` (not for docs-only, server-only or focus-walk changes): ktlint, unit tests,
  Android Lint, a check that the build left `code/core/network/schemas` unchanged, `assembleDebug`, then
  `assembleDebugAndroidTest` so the instrumented tests keep compiling.
  Both APKs are uploaded as artifacts from `main` and manual runs only. Gradle runs on JDK 21
  (`code/gradle/gradle-daemon-jvm.properties`).
- `server.yml` (only when `code/server/` changes): the sync server's `npm ci && npm test`.
- `instrumented-tests.yml`, nightly at 06:17 UTC or by hand: `connectedDebugAndroidTest` for
  `core:network` and `mobile` on a phone emulator, with the test reports uploaded as artifacts; and
  the TV walk (job `tv-walk`, see "Focus Walks" → "Nightly TV Walk in CI").
  Compose UI tests run on the JVM with Robolectric, among the unit tests: `robolectric.properties`
  in `code/tv/src/test/resources` (a plain `Application`, a 960 × 540 dp TV screen) and
  `code/mobile/src/test/resources` (a plain `Application`; a test sets its screen with `@Config(qualifiers)`).

`./gradlew connectedAndroidTest` uninstalls the app and wipes its data on every connected device, so
the build refuses it without `-PallowConnectedTest=true`. Pass the flag only with real devices
disconnected, or with one emulator targeted with `ANDROID_SERIAL`.

### Recording Provider Fixtures

The parser tests read saved provider answers under `src/test/resources/fixtures/` (Xtream in
`core/player`, the others in `core/network`; CONTRIBUTING.md → Coding Style).
`scripts/record-provider-fixtures.py` records new `rec-` files from two sources only: the local
jellyxtream bridge (`tools/jellyfin-xtream/`, on 127.0.0.1 or localhost) and the public iptv-org
playlist.

```bash
# The bridge login comes from the environment, never from an argument or a file.
FIXTURE_XTREAM_USER=… FIXTURE_XTREAM_PASS=… scripts/record-provider-fixtures.py --source xtream
scripts/record-provider-fixtures.py --source m3u     # the iptv-org playlist, no login
scripts/record-provider-fixtures.py --out /tmp/rec   # a dry run: writes <out>/<kind>/ instead
```

The script trims each list to a few items (one of each shape first), cleans the answers (login,
hosts, ids, titles, plots and names become placeholders) and writes into the fixture folders only
when `scripts/check-fixture-privacy.sh` passes on them. The repository is public: read the diff
before a commit all the same, and check that the iptv-org playlist is still under the Unlicense.
Then update the tests that read the files, and their recording date in the test KDoc.

The XMLTV, TMDB, Jellyfin and sync fixtures are not recorded: they are `var-` files written by
hand (from the XMLTV DTD, the TMDB and Jellyfin API references and the sync server's code). The
sync samples under `code/core/network/src/test/resources/fixtures/sync/` are read by the server's
vitest suite too (`code/server/test/samples.test.ts`): a protocol change updates the samples, and both
the Kotlin and the server tests must pass.

---

## Deployment & Device Targeting

The TV app's `applicationId` is `org.njarasoa.fijerena` and the phone app's
`org.njarasoa.fijerena.mobile` (since 2026-10-23; before, the phone app used the TV app's id).
The commands below write `<pkg>` for it; `scripts/app-package.sh <serial>` prints the right one
for a device.

Use the deploy scripts rather than hand-run `gradlew` + `adb install`; each builds the right APK
incrementally and installs it as an update (`install -r`):

| Script | Target | Notes |
|--------|--------|-------|
| `scripts/deploy-tv-emulator.sh [--release] [serial]` | TV emulator | Picks the first emulator with the leanback feature; asks before interrupting playback |
| `scripts/deploy-mobile-emulator.sh [--release] [serial]` | Phone emulator | Picks the first emulator *without* leanback, so a TV emulator is never overwritten |
| `scripts/deploy-all.sh [targets file]` | Every device at once | Reads `scripts/deploy-targets.local` (not in git; copy `scripts/deploy-targets.example`): one `<tv\|phone> <debug\|localRelease> <target>` per line, a target being a network TV's `<ip>[:port]`, a USB serial, `emulator:tv` or `emulator:phone`. Connects and checks every device first (Wake-on-LAN for a sleeping TV, the right kind of device, a question before interrupting playback), builds every variant needed in one Gradle run, then backs up each debuggable install and installs on all devices in parallel; prints one line per device |
| `scripts/deploy-tv-ip.sh [--release] <ip>[:port] …` | Network TVs | Port 5555 by default; wakes a TV whose network sleeps in standby (a Bravia with Remote start on) with Wake-on-LAN first, screen off, using its MAC from `scripts/wake-macs.local` (`<ip> <mac>` per line, not in git), else from the ARP cache; skips devices still unreachable and any that don't report `tv` in `ro.build.characteristics`; asks before interrupting playback; builds once, then backs up each device's user data with `backup-app-data.sh` into `backups/*.tar.gz` (kept 7 days) and installs in parallel |
| `scripts/deploy-mobile-usb.sh [--debug] [serial]` | USB phone | Installs `localRelease` by default (`--debug` for the debug build). Uses the only USB device when no serial is given; backs up the phone's user data first while the installed build is debuggable, like `deploy-tv-ip.sh` (no playback check). A `localRelease` install cannot be backed up: the script warns and installs (accepted, 2026-10-21) |

**`--release`** builds and installs `localRelease` instead of `debug`: the release code (shrunk by
R8, as the release build), **not debuggable**, signed with the debug key so it installs over a debug build
and keeps the app's data, and profileable from the shell (Perfetto). It is for measuring start-up,
memory and frames on our own devices; it is never published. A non-debuggable install can't be read
with `run-as`, so: the deploy scripts back up a debug install before replacing it, but they can't
back up a `localRelease` install (they say so and install anyway, with the same key); database
pulls, the debug broadcast receivers and the `run-as` checks in this guide don't work on it. Use
Settings → Sync & Backup → Back Up to a File first if the data matters, or deploy the debug build
again (it installs over `localRelease` and keeps the data) before using those tools.

Every deploy script checks the APK after the build and installs nothing when it is short of classes
(`scripts/check-apk-classes.py <tv|mobile> <variant>`): it compares the classes that the app and the
core libraries compiled with the classes in the APK's dex files. Another Gradle build of the project
running at the same time, such as an editor's Kotlin extension importing it, can rewrite a class
folder while this build dexes it; the dex output then lacks classes, the build cache keeps it, and
the app crashes at start with `NoClassDefFoundError` (2026-11-11: localRelease lost core:player's
`AppScopes`). When the check fails, stop the other build, then run
`./gradlew clean && ./gradlew --no-build-cache <task>` and deploy again. A shrunk APK (release,
`localRelease`) lacks thousands of classes on purpose, so for it the check is different: its dex
files must all come from the R8 run whose `mapping.txt` is in the build (the same `pg-map-id`), and
every class that the manifest and layouts name must be in them. A class that other code refers to
and that a second build took away stops R8 itself ("Missing class").

A real-device script doesn't install on a device that has the app but whose backup failed. Other
scripts: `scripts/uninstall-app.sh [serial]` is the only sanctioned uninstall (it asks you to type
`UNINSTALL`).

> [!CAUTION]
> **Strict Deployment Rules:**
> 1. **Back Up Before Installing to Real Hardware — `install -r` is NOT a guaranteed data-safe operation.** Never run `adb uninstall` or clear data to resolve deployment issues. `adb install -r` *usually* preserves Room databases, credentials, favorites, and watch state — but a signing-key mismatch (or other cause) can make it install fresh with no warning, silently wiping everything. This happened for real on 2026-09-08 across 3 real TVs with zero warning from `adb` (it reported "Success" on every device). Before installing to any real device — not an emulator — run `scripts/backup-app-data.sh <serial> <out.tar.gz>` (user data only); `scripts/restore-app-data.sh <serial> <backup.tar.gz>` puts it back — see Backup & Restore below. The real-device deploy scripts (`deploy-tv-ip.sh`, `deploy-mobile-usb.sh`, `deploy-all.sh`) run the backup themselves. Do this every time, unprompted — user permission to deploy is not permission to skip the backup.
> 2. **Device Detection:** Always detect device type via `getprop ro.build.characteristics` (or inspect `product:`/`model:` in `adb devices -l`) before deploying. Never assume target identity from port numbers or IPs.
> 3. **No Auto-Launch:** Never automatically launch the app (`am start` or monkey intents) after install. Let the user launch the app manually when ready.

### Backup & Restore

```bash
scripts/backup-app-data.sh  <serial> backups/<name>.tar.gz   # ~50 KB, needs sqlite3 on the host
scripts/restore-app-data.sh <serial> backups/<name>.tar.gz   # force-stops the app first
```

A backup holds user data only: `shared_prefs`, `providers.db` (sources, profiles, guide sources,
live sync) and `xtream_v2_user_data.db` — the `watch_state`, `favorite_state`, `wanted_title`,
`followed_sport`, `game_reminder` and `sync_*` tables, copied out of `xtream_v2.db` on the host
(`wanted_title`, `followed_sport` and `game_reminder` only when the device has them: they came with
v26, v29 and v30; a restore keeps the device's own rows when the backup has none; restored
reminders get their alarms at the next start of the app) (its `-wal` comes off the device with it, so uncommitted
pages aren't lost). The catalogue is left out; a sync downloads it again. Both scripts use `run-as`,
so they work with debug builds.

Restore force-stops the app, writes the backup's prefs and `providers.db`, and replaces those tables
inside the device's current `xtream_v2.db` (catalogue untouched), with the sync triggers held off
(`sync_clock.applying`) and columns matched by name, so an older backup restores into a newer
schema. The app must have been opened once since install so `xtream_v2.db` exists. Saved passwords
don't survive an uninstall or `pm clear` either way (Keystore); the app asks for them again.

Tested 2026-10-02 on the TV emulator: back up, add a favourite (60 → 61), restore → 60, the added
one gone, watch/sync rows and the 471,796-row catalogue unchanged, `integrity_check` ok, app opens.

### 1. Emulator Targets

Emulator port numbers (`emulator-5554`, `emulator-5556`, etc.) are assigned by **launch order**, not by AVD type.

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

HEVC testing on an emulator is limited, and Jellyfin content will be transcoded. On the TV emulator, full screen from the Live TV preview can freeze with a full buffer and no picture: the emulator's decoder causes this, and real TVs do not show it.

#### Test Source: Jellyfin as Xtream

A development tool, not part of the apps: `tools/jellyfin-xtream/xtream_bridge.py` (Python 3, stdlib only) serves a Jellyfin server as an Xtream panel, so the Xtream code paths can be tested against a known library. It holds no credentials: the Xtream username/password the app sends are checked against Jellyfin. Pointing it at another Jellyfin server only means changing `JELLYFIN_URL`.

```bash
tools/jellyfin-xtream/restart.sh          # (re)starts it detached on :8080 for Jellyfin at localhost:8096
JELLYFIN_URL=https://other.host BRIDGE_PORT=8081 tools/jellyfin-xtream/restart.sh
```

In the app, add an Xtream source with Server URL `http://10.0.2.2:8080` (emulator → host; use the host's LAN IP from real devices) and the Jellyfin username/password. Movie and TV-show libraries become one category each; Live TV and EPG appear only if Jellyfin has Live TV. Playback redirects to Jellyfin, so the device must reach `JELLYFIN_URL` too. Keep `xtream_ids_<host>.db` (or the file named by `BRIDGE_DB`): it maps Xtream ids to Jellyfin GUIDs, and losing it changes every id (orphaning watch history and favourites).

Like a real panel, a series' `last_modified` moves when episodes are added (Jellyfin's `DateLastMediaAdded`, else `DateCreated`), so adding an episode in Jellyfin makes the app fetch that show's episodes again after its next sync. An item that sits in two Jellyfin libraries is listed once, under the first library by name. After editing the bridge, rerun `restart.sh`.

#### Test Source: Jellyfin Catalogue Sync

A Jellyfin source syncs its films, shows and episodes into `xtream_v2.db` (the Jellyfin merge plan, Phase 1). Add a Jellyfin source with `http://10.0.2.2:8096` (password or Quick Connect): its first sync starts at once. Your Sources and Home's status line show "Loading films… N", then "Loading shows… N" (episodes count with the shows), then "Updated …"; Edit Source → Sync Now runs it again. Each Jellyfin row has its Jellyfin id in `serverItemId`; to look at them, copy the database off the device (see Backup & Restore) and run `SELECT streamId, name, categoryId, serverItemId FROM xtream_streams WHERE providerId = <id>`. A later sync asks only for the items saved since the last finished one, and a full sync runs weekly or after the server address or user changes. Logcat tag `JellyfinCatalogueSync` gives each sync's kind and its added, rewritten and deleted rows. From Phase 2 the merged lists show these titles (next recipe).

#### Test Recipe: Jellyfin and the Bridge on the Same Library

Two sources on one library show each title two times, so the merge is easy to see (the Jellyfin merge plan, Phase 2):

1. Start the bridge with the host's LAN IP as `JELLYFIN_URL` (`JELLYFIN_URL=http://<host LAN IP>:8096 tools/jellyfin-xtream/restart.sh`), so the Xtream copies play on the emulator.
2. On one emulator profile, add a Jellyfin source `http://10.0.2.2:8096` and an Xtream source `http://10.0.2.2:8080`, with the same Jellyfin user. Wait until both syncs end ("Updated …" on Home's status line).
3. Check:
   - Films, TV Shows and Search show every title two times, each with its source badge; Live TV and the TV guide list only the Xtream source's channels.
   - The TV rail and the phone avatar menu have no **Browse <source>** entry for the Jellyfin source; an M3U source still has one.
   - A film's **Stream Name** menu offers the copy on the other source; TMDB features (More Like This, cast, charts) match both copies.
   - Recent and Favourites show the Jellyfin server's items next to the Xtream ones.
   - A child profile whose content filters hide a Jellyfin library does not see its titles in the lists or Search.

#### Test Source: Fake Xtream

`tools/fake-xtream/server.py` (Python 3, stdlib only) is a fake Xtream panel with fixed data, for
the nightly TV walk and other scripted checks: 3 live categories (News, Kids, Adult) with 6
channels, 3 film categories (Drama, Kids, Adult) with 8 films, 2 series categories (Drama Series,
Kids Series) with 4 series of 2 seasons × 3 episodes, and an XMLTV guide (`xmltv.php`, also
`get_short_epg`) of half-hour programmes from 2 hours before now to 12 hours after, so the guide
is never empty. Names are English, ids never change. Login `test` / `test`. Stream URLs answer HTTP
404: nothing plays.

```bash
python3 tools/fake-xtream/server.py --port 8090    # serve until stopped (default port 8090)
python3 tools/fake-xtream/server.py --self-test    # call every endpoint, check the answers, exit 0 or 1
```

In the app, add an Xtream source with Server URL `http://10.0.2.2:8090` (emulator → host) and
`test` / `test`, or seed a fresh install with `scripts/seed-test-household.sh` (see "Focus Walks").

### 2. Physical Android TV (NVIDIA Shield, Chromecast, Sony Bravia)

TV devices connect via ADB over TCP/IP (port 5555). Because TV IP addresses drift across sessions via DHCP (on development subnet `192.168.1.0/24`):

1. **Find TV on Network:**
   ```bash
   # Query mDNS for broadcasting ADB devices
   adb mdns services
   ```
   *(Falls back to `arp -a | grep 192.168.1.` if mDNS is unavailable)*

2. **Connect & Verify:**
   ```bash
   adb connect <TV_IP>:5555
   adb -s <TV_IP>:5555 shell getprop ro.build.characteristics  # Confirms "tv"
   ```

3. **Deploy TV APK** (connects, checks for playback, backs up, installs; several TVs at once):
   ```bash
   scripts/deploy-tv-ip.sh <TV_IP> [<TV_IP> ...]
   ```

### 3. Physical Android Mobile (Phones / Tablets)

Connect the phone with a USB cable or with Wireless Debugging (Settings → Developer Options). A phone
on Wireless Debugging needs its serial on the command line: the script picks only USB devices.

```bash
# Verify connection
adb devices -l

# Deploy the mobile localRelease APK (--debug for the debug build; backs up first while the installed build is debuggable; pass the serial when more than one USB device is attached)
scripts/deploy-mobile-usb.sh [<device-id>]
```

---

## Releasing

Downloadable APKs are published on the repository's GitHub Releases page by
`.github/workflows/release.yml`, when a tag `v<version>` is pushed. Both apps share one version,
`fijerena.versionName` / `fijerena.versionCode` in `code/gradle.properties`; the workflow refuses a tag
that doesn't match `versionName`. It builds the TV and the phone app in two parallel jobs, each
`assembleRelease` signed with the release key (release plan D7: one key for both apps), then a third
job waits for Android Build and publishes `fijerena-tv-<version>.apk`,
`fijerena-phone-<version>.apk` and `SHA256SUMS`, with `docs/user/RELEASE_NOTES.md`'s first section as
the notes. R8 shrinks the release build (see Release Builds above). Android Build builds only the
debug variants, so an R8 error would show first in the Release workflow, after the tag: run
`./gradlew assembleRelease` once before a release whose change touches `proguard-rules.pro`, a
library, or code that a library finds by name (reflection, serialization).

**One-time setup: the release key.** Every release must be signed with the same key, or it won't
install over the last one. Lose it and users must uninstall (losing their data) to update, so keep
an encrypted offline backup.

```bash
keytool -genkeypair -keystore fijerena-release.jks -alias fijerena -keyalg RSA -keysize 4096 \
  -validity 10000 -dname "CN=Fijerena"
gh secret set FIJERENA_KEYSTORE_BASE64 < <(base64 -w0 fijerena-release.jks)
gh secret set FIJERENA_KEYSTORE_PASSWORD   # prompts
gh secret set FIJERENA_KEY_ALIAS --body fijerena
gh secret set FIJERENA_KEY_PASSWORD        # prompts (the store password, unless keytool asked for another)
```

To sign release builds locally too, add a `keystore.properties` in `code/` (the Gradle root; ignored by
git, as are `*.jks` and `*.keystore`):

```properties
storeFile=/path/to/fijerena-release.jks
storePassword=…
keyAlias=fijerena
keyPassword=…
```

Without the key (no `FIJERENA_*` environment variables, no `keystore.properties`), `assembleRelease`
still builds, unsigned (`*-release-unsigned.apk`).

**Baseline profiles.** Each app ships a baseline profile
(`code/<app>/src/main/generated/baselineProfiles/`, committed) of its start-up, Home and first-screen
code. An APK installed outside the Play Store is not compiled at install: the app writes the profile
at its first launch, and Android compiles with it in idle maintenance (usually at night). The deploy
scripts do not wait for that: after they install a release or localRelease build,
`scripts/compile-baseline-profile.sh` writes the profile and compiles with it (5 s on a Shield), so
the first launch after an update does not freeze. The profiles
come from journeys in `:tv:baselineprofile` and `:mobile:baselineprofile`, which run only on the
emulators, never on a Shield or a phone. No build needs a device: a build uses the committed files.

```bash
# Both apps (or: tv, mobile). The TV emulator and the phone emulator must run, API 34 or higher,
# each with the app installed and a source added (a debug or localRelease build).
scripts/generate-baseline-profiles.sh
git diff --stat -- '*/src/main/generated/baselineProfiles'
```

The script runs `:tv:generateBaselineProfile` and `:mobile:generateBaselineProfile`, each on its
own emulator (`ANDROID_SERIAL`). They install the `nonMinifiedLocalRelease` build over the app
(debug key: the app's data stays) and leave it installed. A profile that is a little old still
helps; generate it again when start-up, Home or navigation changes much, and at least once a month.

**A release.**

1. If start-up, Home or navigation changed much since the last baseline profiles, or they are
   older than a month, generate them again and commit them (Baseline profiles above).
2. Raise `fijerena.versionCode` by one (every release, or the APK won't install over the last one)
   and set `fijerena.versionName` in `code/gradle.properties` to the output of
   `scripts/next-version.sh`: `YYYY.MM.DD.NN`, the UTC date and the day's next stable number from
   `01` (for example `2026.12.04.03`). The script reads the tags and the `## Version:` headings of
   the release notes, so a number is never reused. The versionCode, not the name, is the order
   Android uses for an update.

   **A beta** (a test build; a GitHub pre-release, not the latest) is a pre-release of the next
   stable number: `scripts/next-version.sh beta` gives `2026.12.04.04-beta00`, then `-beta01`, and
   the stable release after them is `2026.12.04.04`. Mark the release as a pre-release and not
   latest (`gh release edit v<version> --prerelease --latest=false`). With semver rules the beta
   sorts before its stable release; a plain text sort puts it after. Set
   `git config versionsort.suffix -beta` for a version-aware `git tag --sort=version:refname`.
3. Retitle `docs/user/RELEASE_NOTES.md`'s `## Unreleased` heading to `## Version: <version>`.
4. Commit with the message `chore(release): <version>`, push `main`, wait for that commit's
   Static checks to pass (under a minute), then tag and push the tag: `git tag v<version> && git push
   origin v<version>`. Do not wait for Android Build first. The Release workflow builds the APKs while
   Android Build runs, and publishes only after Android Build has passed on the same code
   (`scripts/wait-android-build.sh`: the release commit changes only the version and the notes, so the
   code is the one of the commits before it). If Android Build failed, nothing is published and the
   workflow deletes the tag; fix the code and release again with the next number. The workflow does
   not run the unit tests; Android Build does, so the gate is what keeps untested code out of a release.
   It skips `lintVitalRelease` (about 2.8 of the 9 minutes of the build), because `lintDebug` with 0
   errors, run on its own before a release (`./gradlew lintDebug`), checks the same code.

**`scripts/release.sh`** does steps 2 to 4 and the rest: `scripts/release.sh` for a stable release,
Before any push, `scripts/preflight.sh` (the local `pre-push` hook calls it; re-add the hook in a new clone) runs ktlint and the unit tests of the changed modules and of the modules that depend on them, then the repository checks. `--all` runs every module. `scripts/release.sh beta` for a beta. It needs the code committed and pushed and the `## Unreleased`
section in the notes; it bumps, tags, waits for the Release workflow (stopping when it failed),
marks a beta as a pre-release, and for a stable release runs `scripts/deploy-all.sh`. A beta deploys only to the devices in `scripts/deploy-targets.beta.local` (same format as the main targets file, not in git); without that file a beta is not deployed. Measured on 2026-12-04, the Release
workflow took 10.6 min from the tag to the published APKs before the gate and the lint skip.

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

Every build records what went wrong on the device itself, so a crash on a TV is still there after
the fact without logcat having been attached:

- **Logs** (Settings → About → Logs, any profile that has Settings, no PIN; mobile's can also
  Share as text) lists, newest
  first, the app's own crash log — uncaught exceptions, and exceptions absorbed by the app-wide
  coroutine scopes (`AppScopes`), sync records that couldn't be applied, a database set aside on
  downgrade — together with Android's record of why recent processes ended (ANR, native crash,
  low-memory kill, package update…). Credential files the app had to reset (unreadable after a
  Keystore reset) appear as `credentials reset: <file>`. Server calls that failed (no answer, a
  timeout, an error status) from the Xtream, Jellyfin and TMDB clients appear as `No answer from
  <host>` or `HTTP <code> from <host>`, with the address asked and the error, logins masked — the
  last 500 (`ConnectionLog`, `files/crashlog/connections.log`). The same file keeps what the
  player's streams did: `Stream error from <host>` (the error code and its causes), `Stream
  reconnect on <host>` (the health check's reason, also "connection dropped" or "the server ended
  the stream" for a live MPEG-TS connection), `Stream format fallback
  on <host>` (live HLS refused, played as MPEG-TS) and `Stream waited <n> s on <host>` (a wait of
  1 s or more during playback, or while it recovered: why, the load errors and data received
  during it, and what followed). Failed syncs and index work appear too
  (`CrashLog.record` / `CrashLog.note`): `catalogue sync failed: <source>`, `guide source failed:
  <name>` (address and reason), `guide refresh failed` / `guide refresh (background) failed` (no
  network included), `live sync failed` (an exception or the server's HTTP status), `guide search
  index rebuild failed`, `guide index: dropping / restoring indexes … failed` and `Shrink database:
  VACUUM failed`. On TV, a dead D-pad appears as `D-pad did nothing` (`DeadKeyDetector`: three
  unhandled D-pad presses in at least two directions), with the screen (`screen=<route>`, plus
  `Live TV preview` / `Live TV full screen`) and the keys pressed.
- Off-device:

```bash
adb -s <device-id> shell run-as <pkg> cat files/crashlog/crashes.log
```

The log is capped at 256 KB (oldest half dropped). "Clear log" clears only the app's own entries;
Android's exit history stays.

Mobile's Share writes the log to `cache/shared/` (only the last file stays) and passes it through the app's FileProvider: a large log as the share's text went over Android's 1 MB binder limit and closed the app. A failed server call keeps 40 lines of stack trace, not shown but part of a copy and of Share; `TraceCauses` (core/player) makes the one-line root cause and the cause chain.

### Crash-Loop Safe Mode

Each process start appends a timestamp to `files/safemode/launches` (a plain file, not
SharedPreferences or Room); 30 s later, if the process is still alive and not in safe mode, the file
is emptied. Three timestamps within 10 minutes at the next start mean the last three launches died
early, and that launch starts in safe mode (see `docs/user/FEATURES.md`). Background-only processes
(WorkManager, the playback service) count the same way, which is why "healthy" is process lifetime,
not a screen being shown.

To see it on an emulator (debug build, so `run-as` works), write three recent timestamps and
cold-start:

```bash
NOW=$(date +%s%3N)
adb -s <device-id> shell "run-as <pkg> sh -c 'mkdir -p files/safemode && printf \"$NOW\n$NOW\n$NOW\n\" > files/safemode/launches'"
adb -s <device-id> shell am force-stop org.njarasoa.fijerena
# then launch the app; to leave by hand instead of Continue:
adb -s <device-id> shell run-as <pkg> rm files/safemode/launches
```

### Debug Broadcasts

Five receivers exist in debug builds only (`src/debug` source sets) and require
`android.permission.DUMP`, which the adb shell holds and other apps don't — so `adb shell am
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

`DEBUG_SYNC` commands (`--es cmd …`): `setup --es url <server> [--es secret <setup secret>] [--es name
<device name>]` (new account), `invite` (logs an invite QR code's text), `scan --es qr '<qr text>'`,
`handoff --es url <server>`, `now` (a sync pass), `status`, `unlink`, `test-error [--es msg <text>]` (an error in
Logs, then the device report again: the device diagnostics sync plan). The full list is in the
receiver's KDoc.

### Game Reminders

A game reminder is an `AlarmManager` alarm at the device's Reminder Time before the game (10 minutes
by default; `AppSettings.reminderLeadMinutes`, `GameReminders`,
`core:network` sports package). The permissions come from the `core:network` manifest:
`USE_EXACT_ALARM` (Android 13 and later, granted at install) and `SCHEDULE_EXACT_ALARM` (Android 12
and 12L only, granted at install; the user can turn off "Alarms & reminders"), so the alarm is exact
on every supported version (Android 9 to 11 need no permission). When exact alarms are not allowed, the
alarm has a 10-minute window that ends at the ring time (with the default 10 minutes, 20 to 10 minutes before the game), never a plain inexact alarm,
which Android can deliver up to an hour late; `POST_NOTIFICATIONS`
(asked when the first bell is set, Android 13 and later) and `RECEIVE_BOOT_COMPLETED`. Two
receivers: `GameReminderReceiver` (the alarm, not exported) and `GameReminderRescheduleReceiver`
(boot, app update, clock and time zone changes, exact-alarm permission changes), which is off in the
manifest and turned on only while a reminder is stored, so the app is not started at every boot for
nothing. On TV, a reminder shows as a banner at the top while the app is on screen, else as a
notification (in the notification panel only). On the phone, the notification also has the action
**Manage reminders**: it opens the app (the launch intent with the extra
`org.njarasoa.fijerena.reminder.MANAGE_PROFILE_ID`) on the Reminders page of that profile, and
removes the notification (`GameReminderNotifications.handleLaunchIntent`). The TV notification has
no such action.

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

Settings' and the two-pane browse's focus order is checked by Robolectric focus tests
(`code/tv/src/test`, the `FocusWalk` helper, one `*FocusTest` class per group or screen). They need no
device and run in CI with the other unit tests. To run them alone:

```bash
./gradlew :tv:testDebugUnitTest --tests '*FocusTest'
```

The Settings walks below keep only the moves no test can make (Back on the rail, Back that closes
a dialog, Back from a screen Settings opens, Live sync linked, Check a source with real data). Run
the remaining emulator walks before a release, in English: they match English text, so set the TV
emulator's app language to English first.

`scripts/tv-focus-walk.sh` drives the TV app with D-pad keys and reads which node has focus after
each one (`uiautomator dump`, then the `focused="true"` node's text and content-desc plus its
descendants', first four joined by ` / `). It needs `adb` and `python3` on the host, nothing on the
device.

```bash
scripts/tv-focus-walk.sh scripts/focus-walks/home.txt                 # assert; exit 1 on any mismatch
scripts/tv-focus-walk.sh -s emulator-5554 -d 0.6 scripts/focus-walks/*.txt
scripts/tv-focus-walk.sh -r scripts/focus-walks/home.txt              # record: rewrite the expectations
```

`-s` picks the device (default: the first `emulator-*` in `adb devices`); `-d` is the pause after
each key in seconds (default 0.45, raise it on a slow emulator). The script prints one line per step
(`N  KEY  →  <focused text>  OK | MISMATCH (expected "…")`) and a summary per file.

A walk file is one step per line, `KEY<TAB>expected`, where KEY is `UP`, `DOWN`, `LEFT`, `RIGHT`,
`CENTER`, `BACK`, `MENU` or `WAIT <seconds>`, and `expected` is a substring of the focused text. A
step with no expectation sends the key without checking. A first line `@start <substring>` asserts
the focus before any key is sent, so a walk can check it started on the right screen. `#` comments
and blank lines are skipped, and kept as they are when recording.

Two modes: without `-r` the file is a test — every expectation is checked, all files are run, and
the script exits 1 if any step mismatched. After the first mismatch in a file it stops sending
`CENTER` (the walk is off its path, and OK would press whatever has focus). With `-r` it is a
recorder — every key is sent, and the observed text is printed and written back into the file as the
new expectations (comments kept), which is how a change to focus order updates its walk in the same
commit. Record only from a start state a check run has matched. In both modes it never sends `CENTER` while focus
is on a destructive control (Delete, Clear, Remove, Purge, Shrink, Reset, Leave the sync group): it
counts a mismatch and stops pressing OK, since a walk started in the wrong place once pressed a
library-data Clear button while recording. The one exception is the `REMOVE` step, for removals the
Undo bar takes back: it presses OK only while focus is on "Remove from Recent", "Remove from
Favourites" or an edit-mode row (its ✕ reads "Remove") — never Clear / Delete / anything else — the
walk's next line must be `MENU` (the undo), and on any mismatch while a removal is still undoable,
or a walk ending without its `MENU`, the script presses Menu itself to undo it.

One driver per emulator: the script, a person with the remote, and any other script sending keys
must never share a device at the same time, or the focus read after each key belongs to someone
else's key. Put the app on the walk's start screen by hand first; the script does not navigate
there. Each file's header comments name the start screen, the source it expects and what it covers.

| Walk | Screen |
|------|--------|
| `home.txt` | Home (main, iptv): opens on the last channel watched, Left to the rail and back, header buttons, Down back to the row |
| `home-rows.txt` | Home (main, jellyxtream): Continue Watching and favourites rows — Left from a first card to the rail and back, Up/Down keep each row's card, Up from the first row to the header |
| `live-tv-browse.txt` | Live TV browse: categories and channels as two panes |
| `live-tv-preview.txt` | Live TV preview: the docked channel panel's tabs and rows; Left on the first tab stays, Back leaves |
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
| `recent-remove.txt` | Live TV browse, Recent (iptv): menu opens on Remove from Recent, removal → next row, Menu undoes; edit mode (pencil, OK removes, Menu undoes), Back from Clear Recent → the pencil |
| `favorites-remove.txt` | Live TV browse, Favourites (iptv, one favourite): Remove from Favourites with no confirmation, the empty list's Refresh focused, Menu undoes |
| `live-panel-remove.txt` | Live TV preview's channel panel, Recent tab (iptv): removal → next row (not the tabs), Menu undoes |
| `home-card-actions.txt` | Home (iptv): a Channels card's menu, removal → next card, Menu undoes; a Favourite channels card opens on Remove from Favourites, Back keeps focus |
| `home-new-episodes.txt` | Home (main): the New Episodes row at the start of the TV Shows group, its cards, OK opens the show page on the season of the first new episode, Back to the card. Needs a show with a new episode; written by hand, not recorded yet |
| `kids-home.txt` | Kids' Home (Kid, a child profile): Home opens on the first card; Left to the rail, which has only the avatar, Home and Search |
| `parental-controls.txt` | Settings → Parental Controls: one row per list, a list's pane (Add a word, the words, Reset to the app's list, never pressed), OK removes a word and Menu puts it back, Check a source |
| `reminders.txt` | Sports section → the Reminders page: the bell, the rows' Open and Remove reminder, Reminder Time, Clear all (never pressed), Back to the bell. Written from the focus tests; record it before you rely on it |
| `sports-section.txt` | The Sports section: Find teams, the followed logos, a game, its bell, its sheet. Written from the focus tests; record it before you rely on it |
| `sports.txt` | Search → Teams, the team page (Follow, its games), the game sheet, Back to the team row. Written from the plan; record it before you rely on it |
| `wanted-home.txt` | Home (atr): the Wishlist row in the Films group; Menu opens Remove from Wishlist on Cancel, Back closes it on the card, Left to the rail |
| `ci-settings.txt` | CI only (test household, fake source): the profile picker, the rail to Settings, Settings' rail and every group for Admin, Admin's and Kid's pages |

Each walk file's header says when it was last recorded or run. Run a walk again after a change to
its screen's focus order, and record it with `-r` in the same commit.

#### Nightly TV Walk in CI

`instrumented-tests.yml`'s job `tv-walk` (nightly and by hand) runs walks on a TV emulator
(Android TV image, API 34, `tv_1080p`) with fixed data, so it needs no prepared device. It builds
`:tv:assembleDebug`, checks and starts the fake Xtream server on the runner (port 8090, see "Test
Source: Fake Xtream"), then on the emulator runs `scripts/ci-tv-walk.sh`: install the APK, seed the
test household, open the app, run the walks listed in `scripts/focus-walks/ci-walks.txt`. On a
failure it uploads `walk-output/` (the walk log, a screenshot, the UI dump and logcat) and the
server's log as the artifact `tv-walk-output`.

The test household (`scripts/seed-test-household.sh <serial> [server URL]`, debug builds only,
emulators only): the source "Fake Xtream" (`http://10.0.2.2:8090`, `test` / `test`) and the
profiles Admin (the first profile renamed, an admin, in use, no PIN), Guest (a grown-up) and Kid (a
child profile), all with the source. The script sends `TestHouseholdDebugReceiver` its broadcast
and waits (up to 5 minutes) until the catalogue is loaded. The app refuses when it has a source
already, so the script never changes a device that has data; it does not open the app either. The
app's language is English on a fresh install, which the walks need.

The CI walks start on the profile picker of a fresh start, each where the one before ended, and
assert labels, not values that depend on the build (theme names, the TMDB key). A new CI walk is
recorded the same way as the others, on an emulator seeded like CI: a fresh install there needs an
uninstall first, so ask before doing it on an emulator that has data. To run the same thing
locally on a throwaway TV emulator with the server running: `./gradlew :tv:assembleDebug`, then
`scripts/ci-tv-walk.sh <serial>`.

---

## Device-Specific Tips

- **NVIDIA Shield:** Supports 4K/HDR with HEVC and VP9 hardware decoding (no AV1). Ideal for stress-testing heavy streams.
- **Sony Bravia:** Features mid-range TV chipsets. Test for overscan compliance (56dp horizontal, 32dp vertical margins) and smooth 60fps D-pad focus animations.
- **Mobile Devices:** Locked to portrait, except the Live TV dock while a channel plays (it follows the sensor) and the player (landscape, either way round, by sensor).
