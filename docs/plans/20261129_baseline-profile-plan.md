# Baseline profile plan

**Status:** Done 2026-11-29 (Phases 1 to 3). On darcy (release build, fresh install, compiled at deploy) the worst Home frame is 0.35–0.7 s, from 1.9–2.8 s.

## Goal

The first launch after an install or an update is as smooth as a launch after Android's
overnight compile. Both apps ship a baseline profile, so Android compiles the start-up, Home and
first-screen code at install.

## Why

Measured on darcy (Shield, release build `localRelease`) on 2026-11-29, 10 s from OK on "Who's
Watching?" (see the Home load plan → Results):

| State | Worst frame | 95th percentile |
|---|---|---|
| Fresh install (as after every update) | 1.9–2.8 s | 400–1,100 ms |
| After `cmd package compile -m speed-profile` | 0.65–0.7 s | 113–250 ms |

After an install, ART runs the app in the interpreter and the JIT until idle maintenance compiles
it with the profile it collected, usually at night while the device is idle. Each release starts
this again on every device. A baseline profile in the APK gives ART that profile at install.

## Design

- **Modules:** a producer module per app, `:tv:baselineprofile` and `:mobile:baselineprofile`
  (`com.android.test`, `androidx.baselineprofile` plugin, Macrobenchmark + UI Automator). The apps
  apply the `androidx.baselineprofile` consumer plugin and depend on `androidx.profileinstaller`,
  so a side-loaded APK (all our devices) installs the profile too.
- **Journeys** (the code that runs on every launch):
  - cold start, then the profile picker, then a profile (the first one), then Home until its rows
    show, then a scroll down through every Home row;
  - TV: the rail to Films, TV Shows, Sports and Search; phone: the bottom bar's Films, TV Shows
    and Sports. Not Live TV: it plays a preview of the last channel.
  The journeys need no particular source: they wait for screens by their structure, not by
  titles.
- **Where it runs:** only on the emulators (TV AVD API 36, phone AVD API 37; non-rooted API 33+ is
  enough), never on the Shields. `scripts/generate-baseline-profiles.sh` runs both.
- **The result is committed:** the generated `baseline-prof.txt` (and startup profile) of each app
  goes into git under `src/main/generated/baselineProfiles/`, so CI and the Release workflow build
  with it and need no emulator.
- **Freshness:** a profile that is a little old still helps (rules that match nothing are
  ignored). Generate it again when start-up, Home or navigation changes much, and at least once a
  month; RUN_GUIDE → Releasing gets the step.
- **R8:** the plugin generates on a non-minified release variant and R8 rewrites the rules; with
  `-dontobfuscate` the names stay the same.

Not in this plan: the debug build. ART does not use baseline profiles for a debuggable app, so
darcy (debug build) keeps the freeze. Moving darcy to `localRelease` is a separate decision.

## Phases

1. **Producer modules and journeys:** both modules, the consumer plugin, profileinstaller; journeys
   that pass on both emulators; the script.
   **Done 2026-11-29** (branch `baseline-profile`, code only: the journeys run for the first time in
   Phase 2). What was built:
   - Versions (newest stable): the `androidx.baselineprofile` plugin and Macrobenchmark 1.5.0 (the
     first line that supports AGP 9 without `newDsl=false`), UI Automator 2.4.1, profileinstaller
     1.4.1.
   - `:tv:baselineprofile` and `:mobile:baselineprofile` (`com.android.test`). Each has a
     `localRelease` build type, so the plugin makes `nonMinifiedLocalRelease`.
   - The apps: the consumer plugin with `automaticGenerationDuringBuild = false` and
     `mergeIntoMain = true`; only the `localRelease` variant takes the producer (`from(...)`). That
     build is signed with the debug key: it installs over the emulators' debug build and keeps the
     app's data, which the journeys need. The release build has the release key and cannot install
     over it. The profile goes to `src/main/generated/baselineProfiles`, which release and
     localRelease both use. No build needs a device.
   - Journeys, two tests for each app: `startup` (cold start to Home's rows, also in the start-up
     profile) and `browse` (Home's rows, then the sections). TV: "Who's Watching?" (OK on the
     focused profile) when it shows, Home, Down through the rows, then Films, TV Shows, Sports and
     Search on the rail. Phone: the Home tab, swipes up, then the bottom bar's Films, TV Shows and
     Sports. A section that the source or the profile does not have is skipped.
   - No Live TV: it plays a preview of the last channel, and a journey never plays.
   - Test tags (no visual change), each with `testTagsAsResourceId`: `profile_picker` (TV
     ProfilePickerScreen), `rail_<item>` (TvNavRail), `tab_<tab>` (MobileBottomBar).
   - `scripts/generate-baseline-profiles.sh [tv|mobile]`: emulators only (`emulator-*` and
     `ro.kernel.qemu=1`), API 34 or higher (below it Macrobenchmark uninstalls the app to reset
     it), the app installed; `ANDROID_SERIAL` for each run, and
     `android.injected.androidTest.leaveApksInstalledAfterRun=true`, without which AGP uninstalls
     the app (and its data) when the tests end. Tasks: `:tv:generateBaselineProfile`,
     `:mobile:generateBaselineProfile`.
2. **Generate and commit:** both profiles generated on the emulators and committed; release and
   localRelease APKs hold `assets/dexopt/baseline.prof`.
3. **Measure:** the localRelease build with the profile on darcy, fresh install, the same 10 s
   measure (gfxinfo only); then darcy back on the debug build. Docs: RUN_GUIDE (generate step),
   DEVELOPING (modules), RELEASE_NOTES.

   **Phase 2, done 2026-11-29.** Generated on the TV emulator (API 36) and the phone emulator
   (API 37). TV: 44,275 rules (12,281 of the app's own, 603 of `ContentTypeSelectionScreen`),
   41,025 start-up rules; phone: 42,780 and 38,540. Two fixes came from the first runs:
   - The app went into safe mode: the rule stops the app after each run, and 3 launches in a row
     that end within 30 s start safe mode. Each run now keeps the app open 31 s.
   - On a section screen UI Automator read the rail's focus late, and the TV journey went past
     the item. It now counts the steps: Up to the top of the rail (Profile), then Down to the item.

   **Phase 3, done 2026-11-29.** An APK installed with `adb install` is only verified
   (`status=verify`): Android compiles with the profile in idle maintenance, after the app has
   written it at its first launch. A `.dm` file next to the APK fails (the APK's profile is in the
   format ProfileInstaller converts at run time). So the deploy scripts now call
   `scripts/compile-baseline-profile.sh` after each install of a release or localRelease build:
   ProfileInstaller's `INSTALL_PROFILE` broadcast, then `cmd package compile -f -m speed-profile`
   (5 s on darcy). An APK installed by hand from GitHub gets the profile compiled in idle
   maintenance, as before.

   darcy, localRelease with the profile, compiled as the deploy scripts do it, 10 s from OK on
   "Who's Watching?" (three runs, gfxinfo):

   | darcy, release build | Worst frame | 95th percentile |
   |---|---|---|
   | Fresh install, no profile | 1.9–2.8 s | 400–1,100 ms |
   | After `cmd package compile -m speed-profile` (the overnight compile) | 0.65–0.7 s | 113–250 ms |
   | Fresh install with the profile, compiled at deploy | 0.35–0.7 s | 105–250 ms |

   darcy is back on the debug build, which Android does not compile with a profile.

## Progress

| Phase | Status | Commit |
|---|---|---|
| 1. Producer modules and journeys | Done 2026-11-29 | branch `baseline-profile` |
| 2. Generate and commit | Done 2026-11-29 | branch `baseline-profile` |
| 3. Measure | Done 2026-11-29 | branch `baseline-profile` |
