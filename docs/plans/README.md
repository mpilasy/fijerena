# Plans

Multi-phase work is planned in writing before it is built. A plan lives in `docs/plans/` while it
is active, partly done or deliberately deferred. When it is finished or dropped it moves to
`docs/plans/archive/`, which is not published. `docs/RELEASE_NOTES.md` stays the record of what shipped.

- **Commit hashes** in plans written before 2026-10-23 refer to the project's earlier history,
  which is kept privately; they don't resolve in the public repository.
- **Naming:** `YYYYMMDD_<kebab-case-topic>-plan.md`, dated the day the plan was written.
- **Status:** every plan opens with a `**Status:**` line, and multi-phase plans keep a Progress
  table. Both are updated as work goes on: mark a phase in progress when it starts and done (with
  the commit) when it lands. The plan's own Status line is the source of truth; this index is a
  summary of it.
- **Finishing a plan:** source comments cite open plans by path and phase. When a plan moves to
  `archive/`, every citation of it becomes its name in words ("the catchup plan", `git grep
  <file name>`), and anything it still records as live moves into the standing docs.

## Next Up

1. **Lower `minSdk` to 28 (Android 9)**, so Sony Xperia XZ1 Compact and XZ2 phones run on their
   own Android (and the TV app on Android 9 boxes): done except the walk on the phones, see the
   [minSdk 28 plan](./20261201_minsdk-28-plan.md).

## Open

| Date | Plan | Goal | Left |
|---|---|---|---|
| 2026-12-01 | [Future UI enhancements](./20261201_future-ui-enhancements-plan.md) | UI ideas from another IPTV app's screenshots that are not planned yet (quality badges, resume chip, name tags as chips, chart rank, all versions, Settings counts and pins) | Ideas only; each needs a user decision |
| 2026-12-01 | [Browse polish](./20261201_browse-polish-plan.md) | Time left on live rows, counts on source rows, a larger clock with the date, key hints on TV, search in Settings | Done 2026-12-01 (all five phases, walked) |
| 2026-12-01 | [minSdk 28](./20261201_minsdk-28-plan.md) | Both apps run on Android 9 and 10: the phone app for the Xperia XZ1 Compact and XZ2, then the TV app | Phone released 2026-12-01; TV done 2026-12-01; left: the walk on the two phones |
| 2026-11-30 | [Engine and UI split](./20261130_engine-ui-split-plan.md) | The engine modules hold no UI-layer code: `PlaybackViewModel` moves to `core:ui`; optionally no Compose in `core:player`; every database on the bundled SQLite | Phases 1 and 3 done 2026-11-30, walked and their instrumented tests passed 2026-12-01; Phase 2 optional |
| 2026-11-29 | [Baseline profile](./20261129_baseline-profile-plan.md) | The first launch after an install or an update is as smooth as after Android's overnight compile: both apps ship a baseline profile made on the emulators | Done 2026-11-29 (Phases 1 to 3): darcy's worst Home frame 0.35–0.7 s after a deploy, from 1.9–2.8 s |
| 2026-11-29 | [Home load](./20261129_home-load-plan.md) | Home's first load freezes fewer frames on a 4-core box and costs less CPU at each launch: sports answers read once, guide channels matched in the database, background loads after the first frame | Planned 2026-11-29; Phases 1 to 3 in progress |
| 2026-11-29 | [Channel index](./20261129_channel-index-plan.md) | Match games and guide channels by asking the catalogue database for the few channels that can match, not by building an in-memory index of every live channel at each Home load (400–500 MB of churn, frame freezes on darcy); results unchanged | Done; released in 0.9.20261129060056 |
| 2026-11-19 | [Mobile data playback](./20261119_mobile-data-playback-plan.md) | Live TV and films play on mobile data as well as in other Xtream players; Wi-Fi unchanged | Phase 1 done 2026-11-19 (Auto live stream format, HLS fallback, live-edge recovery); Phase 3 done 2026-11-19 (reconnect inside a live TS stream, stalls by movement, OkHttp retries a dead connection, 15 s connect timeout on mobile data); Phase 2 (phone logs on mobile data, a check of both) waits for the phone |
| 2026-11-12 | [Catalogue footprint](./20261112_catalogue-footprint-plan.md) | A smaller catalogue database (most of the app's footprint): drop indexes that repeat another, store each source's common image address start once | Parked 2026-11-12, not started; CF-Q1 to CF-Q3 open |
| 2026-11-11 | [Match frame rate](./20261111_match-frame-rate-plan.md) | The TV app plays full-screen video at a display mode that matches the content's frame rate (24 fps at 24 Hz, 50 Hz channels at 50 Hz), with a This Device switch | Done 2026-11-11 (Phases 1 to 3: films and Live TV full screen); TV emulator check 2026-11-12 found FPS "N/A" (black video after Home and back; fixed); device checks on the Shields and the Bravia wait for the user |
| 2026-11-11 | [Preferred track languages](./20261111_preferred-track-languages-plan.md) | Each profile sets a preferred audio and subtitle language, used when the title or series has no saved choice; TV and phone | Phases 1 to 4 done 2026-11-11; emulator checks done 2026-11-12 (live channel not checked) |
| 2026-11-01 | [Home row order](./20261101_home-row-order-plan.md) | Each profile orders (and may hide) its Home rows on TV and phone; the order syncs to every device of the profile | Planned 2026-11-01; open questions HO-Q1 to HO-Q3 |
| 2026-10-31 | [Jellyfin in the merged lists](./20261031_jellyfin-merge-plan.md) | A Jellyfin source's films and shows in the merged lists, Search and Home rows from a local copy of its library; watch history and favourites kept current with the Jellyfin server both ways | Planned 2026-10-31; open questions JM-Q1 (storage) and JM-Q2 (shared login) |
| 2026-10-24 | [Tablet layout](./20261024_tablet-layout-plan.md) | The phone app as a good tablet app: both orientations, a navigation rail, wider grids, and list-and-details panes, without changing the phone | Shelved 2026-10-24; decisions taken, not started |
| 2026-10-24 | [Text fonts and colours](./20261024_text-roles-audit-plan.md) | Every text takes its font and colour from its role: names in the title font, the accent only on what is current or selected, no text unreadable on a light theme or a fill | Built 2026-10-24 (Phases 1–3); left: a few phone accents not reviewed (detail stream-name rows, guide lines, search progress, the sync status line) |
| 2026-10-16 | [Design system](./20261016_design-system-plan.md) | Every look in both apps (text, buttons, fields, rows, chips, dialogs, borders, dock, rail) derived from the colour theme and Look and Feel through one token layer and one style class per element kind; a CI gate stops raw values | Built 2026-10-16: every file at 0 in the gate; full per-screen walk in every theme and Look and Feel left |
| 2026-10-16 | [One button look](./20261016_one-button-look-plan.md) | Every button in both apps looks the same, defined once per app (`ButtonStyle`, `TvButtonStyle`, `PhoneButtonStyle`): three kinds (main, other, danger), the Display style's shape, labels centred | Built 2026-10-16; screens beyond the profile page not walked; the TV look settled 2026-11-19 (quiet at rest, focus the only strong colour) |
| 2026-10-12 | [Multi-source: no current source](./20261012_multi-source-search-history-plan.md) | No current source: each profile has its own sources (opt-in), and browsing, search, Recent, Continue Watching, favourites and the guide search are merged across them; every item plays from its own source | In progress: Phases 1–7 done 2026-10-12; Phase 8 (device walks, docs) not started |
| 2026-09-14 | [Codebase robustness](./20260914_codebase-robustness-plan.md) | Pay down technical debt found in a whole-codebase review | Phase 4 done 2026-10-12 (one accessibility node per channel row); Phase 5 in progress: more Compose UI tests (Robolectric, on the JVM); Phases 2–3 (single-return sweeps) dropped 2026-10-03; SecretStore part of Phase 6 deferred |
| 2026-08-28 | [Secret store migration](./20260828_secret-store-migration-plan.md) | Replace deprecated `EncryptedSharedPreferences` with an owned Keystore-backed `SecretStore` | All five phases; not started, deferred on purpose (the crash loop it cites is already handled) |
