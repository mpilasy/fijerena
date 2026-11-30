# darcy: Debug vs Release Build (2026-11-30)

**Result:** on the SHIELD TV "darcy", the release build shows the first screen 9 times faster than the
debug build (5.5 s → 0.6 s). Across the whole walk, the time spent in frozen or jerky frames
falls by 75% (21.4 s → 5.3 s). Every step was faster on release in every run.

## Setup

| Item | Value |
|---|---|
| Device | NVIDIA SHIELD Android TV (darcy), Android 11 |
| App | TV app, main at `c748f058c` (version 0.9.20261130005010) |
| Debug build | `scripts/deploy-tv-ip.sh <serial>`: debuggable, so never compiled ahead of time (interpreter and JIT only) |
| Release build | `scripts/deploy-tv-ip.sh --release <serial>`: `localRelease` (R8, debug signing key), compiled with the baseline profile at deploy (`status=speed-profile`) |
| Runs | 3 walks on each build, from a cold start; the tables give the median of the 3 |
| Data | The household's real provider data. The same data and the same profile for both builds: `localRelease` installs over debug and keeps the app data |
| Timing | 2026-11-29 23:42 to 2026-11-30 00:23 |

## Method

`bench.sh` runs 3 debug walks, deploys the release build, runs 3 release walks, then deploys
the debug build again. `walk.sh` force-stops the app, starts it with `am start -W` (cold start
time), then does the steps below with remote key events. Each step:

1. resets the frame statistics (`dumpsys gfxinfo <pkg> reset`),
2. sends the step's keys,
3. waits (6–15 s, so that loading finishes),
4. reads `dumpsys gfxinfo <pkg>`.

The walk checks focus with `uiautomator dump` between steps, after each measurement, so that
the checks do not count. It stops if a step starts playback.

| Step | What it does |
|---|---|
| `0_picker` | Cold start to "Who's Watching?" |
| `1_home` | Opens the profile: Home loads |
| `2_films_section` | Opens Films |
| `3_film_details_1`, `4_film_details_2` | Opens the details of 2 films |
| `5_search_show` | Searches the catalogue for "simpsons" |
| `6_show_details` | Opens The Simpsons (805 episodes) |
| `7_seasons_10` | Moves through 10 seasons of episodes |
| `8_sports_section` | Opens Sports (channel matching for the games) |
| `9_game_channels` | Opens the channel list of a game |
| `10_team_search` | Searches for the team "arsenal" |
| `11_team_page` | Opens Arsenal's team page |
| `12_team_game_channels` | Opens the channel list of an Arsenal game |

**Stall** is the sum of the time in frames of 50 ms or longer (from the gfxinfo histogram): the
time that the screen looks frozen or jerky. **Worst frame** is the highest histogram bucket
with a frame in it.

## Results

Median of 3 runs, debug → release.

| Step | Janky % | p95 (ms) | Worst frame (ms) | Stall (ms) |
|---|---|---|---|---|
| Cold start (`am start -W` TotalTime) | | | | 5521 → 619 |
| `0_picker` | 41 → 87 | 250 → 150 | 1900 → 300 | 2550 → 515 |
| `1_home` | 44 → 38 | 850 → 105 | 1700 → 400 | 7887 → 2467 |
| `2_films_section` | 58 → 40 | 250 → 85 | 250 → 117 | 2139 → 546 |
| `3_film_details_1` | 34 → 21 | 150 → 42 | 200 → 93 | 626 → 178 |
| `4_film_details_2` | 31 → 16 | 150 → 53 | 200 → 65 | 460 → 171 |
| `5_search_show` | 21 → 9 | 61 → 24 | 150 → 81 | 746 → 146 |
| `6_show_details` | 67 → 33 | 400 → 150 | 400 → 150 | 1403 → 553 |
| `7_seasons_10` | 29 → 10 | 109 → 40 | 121 → 48 | 2176 → 0 |
| `8_sports_section` | 39 → 27 | 200 → 85 | 350 → 150 | 1439 → 417 |
| `9_game_channels` | 16 → 3 | 36 → 11 | 46 → 23 | 0 → 0 |
| `10_team_search` | 24 → 5 | 48 → 15 | 121 → 46 | 954 → 0 |
| `11_team_page` | 38 → 40 | 250 → 93 | 300 → 150 | 844 → 276 |
| `12_team_game_channels` | 15 → 9 | 57 → 24 | 97 → 46 | 154 → 0 |
| **Whole walk (sum of stall)** | | | | **21,378 → 5,269 (−75%)** |

Total stall per run: debug 21,006 / 22,447 / 21,247 ms; release 7,189 / 5,322 / 4,897 ms.

Janky % alone can mislead: the release picker has a higher janky % (87) over a few frames, but its
worst frame is 6 times shorter. Use the worst frame and stall columns to compare.

## Findings

- **Largest gains:** cold start (9× faster) and Home (worst frame 4× shorter, stall 3× less).
  On debug, most of the freezing is in the first 10–15 seconds after the app opens.
- **Release still stalls on:** Home's first load (2.5 s of stall, worst frame 0.4 s) and the
  first open of a large show (The Simpsons: 0.55 s of stall). These are the next app
  optimisations.
- **No real difference:** a game's channel list, which is fast on both builds.
- The debug cost comes from the build type, not from the app code: a debuggable app is never
  compiled ahead of time, and its dex is about 9 times larger (106 MB vs 11.5 MB).

## Limits

- 3 runs on each build, on 1 device. Single runs varied (release total stall 4.9–7.2 s), but
  the ranges of the 2 builds do not overlap on any step that has stall.
- gfxinfo only, no profiler (Perfetto and simpleperf crash darcy's system_server).
- The release build ran directly after its deploy compiled it with the profile. A release
  build that the system has not compiled yet (an `adb install` alone) is slower until the
  background dexopt runs.
- The order of the Films list changed after the first trial run, but it was the same for all 6
  measured walks.

## Files

| File | Content |
|---|---|
| `bench.sh <serial>` | The full benchmark: 3 debug walks, release deploy, 3 release walks, debug deploy |
| `walk.sh <serial> <label>` | One timed walk; writes `walk_<label>.txt` (and `walk_<label>_snaps.txt`, what each step showed) in this folder |
| `ui-dump.sh <serial>` | Lists the on-screen texts and marks the focused node (`F`) |
| `raw/walk_*.txt` | The 6 measured walks. Columns: step, frames, janky %, p90, p95, p99, worst frame (ms), stall (ms) |

The walk depends on the household's catalogue (The Simpsons, Arsenal, a sports game on the
Sports page) and on the rail order (Profile, Home, Search, Live TV, Films, TV Shows, Sports).
On other data, change the search terms and the `move_until` patterns.
