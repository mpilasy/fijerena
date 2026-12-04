# Plans

Multi-phase work is planned in writing before it is built. A plan lives in `docs/plans/` while it
is active, partly done or deliberately deferred. When it is finished or dropped it moves to
`docs/plans/archive/`, which is not published. `docs/user/RELEASE_NOTES.md` stays the record of what shipped.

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

1. **Buffering and start-up** (BUF-1 to BUF-3 done 2026-12-04): film and mobile-live start gate 1 s,
   wait after a stall halved, low-memory guard. Open: check the new start gate on a phone and a TV.

2. **Guide database footprint** (Phases 1–2 done 2026-12-02, schema v21, walked on the emulators): each
   title and description stored once per guide source, leaner rows; 238 → 129 MB on a TV guide
   copy. One guide rebuild after the update.

## Backlog

Planned and decided, not scheduled. The user picks the next one.

- **mpv engine** (about 8–11 days; decisions MPV-D1 to MPV-D7 open): libmpv built by us, as
  the fallback engine. Saved only: not to be started (user, 2026-12-02).
- **M3U in the merged lists** (about 2 days; decisions M3U-D1 to M3U-D7 taken 2026-12-02).
- **Jellyfin full Phase 3:** a local copy of the server's watch state, kept current both ways, and
  use with no network. Phase 3 lite covers most of what the user sees.
- **Home row order** (open questions HO-Q1 to HO-Q3), **Tablet layout** (shelved), **Secret store
  migration** (deferred on purpose), and the UI ideas that are not picked yet (the future UI
  enhancements plan).

## Left Over From Finished Plans

Small items that stayed open when their plan was archived (2026-12-01). Each needs a user decision
or a device before it becomes work.

- **No Compose in `core:player`** (the engine and UI split plan, Phase 2): only if the engine must
  build without Compose. A stability configuration file would keep the six model classes stable;
  compare the Compose compiler reports before and after.
- **Logs from a phone on mobile data** (the mobile data playback plan, Phase 2): with them, check the
  network fixes and decide on a live TS buffer of about 10 s.
- **The live channel check of preferred track languages** (the preferred track languages plan): a
  channel with two audio tracks, on an emulator, picks the profile's language.
- **The darcy Home freeze:** see DEVELOPING.md → Known Issues (the home load plan).
- **Haze 2.2.0:** released 2026-12-02; update after 2026-12-16, when it has been out two weeks
  (user, 2026-12-02). Check the live blur on the Pixel emulator.
- Dropped as stale: the device walks and docs of the multi-source search history plan (Phase 8);
  the features shipped and were walked on the emulators since.

## Open

| Date | Plan | Goal | Left |
|---|---|---|---|
| 2026-12-02 | [mpv engine](20261202_mpv-engine-plan.md) | A second player engine, libmpv built from source by us, as the automatic fallback when ExoPlayer cannot play a stream well (mobile data, formats); the rest of the app works with either engine | Saved 2026-12-02, not to be started (user); decisions MPV-D1 to MPV-D7 open; about 8–11 days |
| 2026-12-02 | [Guide database footprint](20261202_guide-database-footprint-plan.md) | A smaller guide database: each text stored once per guide source, leaner rows, the search index over distinct texts; same channels, days and searchable descriptions | Phases 1–2 done 2026-12-02 (schema v21, 238 → 129 MB on the JVM, 116 → 67 MB on the TV emulator); not released |
| 2026-12-02 | [M3U in the merged lists](20261202_m3u-merge-plan.md) | A Remote M3U source's channels and video files in the merged lists, Search and the guide from a local copy of its playlist; Browse goes | Decisions taken 2026-12-02 (M3U-D1 to M3U-D7); not scheduled |
| 2026-12-01 | [Future UI enhancements](20261201_future-ui-enhancements-plan.md) | UI ideas from another IPTV app's screenshots that are not planned yet (quality badges, resume chip, name tags as chips, chart rank, all versions, Settings counts and pins) | Accent picker and frosted glass done 2026-12-02; the other ideas not picked |
| 2026-11-12 | [Catalogue footprint](20261112_catalogue-footprint-plan.md) | A smaller catalogue database (most of the app's footprint): drop indexes that repeat another, store each source's common image address start once | Phases 1–2 done and released 2026-12-02 (about 13–15 MB on each real TV); archive after the release |
| 2026-11-01 | [Home row order](20261101_home-row-order-plan.md) | Each profile orders (and may hide) its Home rows on TV and phone; the order syncs to every device of the profile | Planned 2026-11-01; open questions HO-Q1 to HO-Q3 |
| 2026-10-31 | [Jellyfin in the merged lists](20261031_jellyfin-merge-plan.md) | A Jellyfin source's films and shows in the merged lists, Search and Home rows from a local copy of its library; watch history and favourites kept current with the Jellyfin server both ways | Phases 1–2 and Phase 3 lite released 2026-12-02 (v0.10.20261202181105); full Phase 3 in the backlog |
| 2026-10-24 | [Tablet layout](20261024_tablet-layout-plan.md) | The phone app as a good tablet app: both orientations, a navigation rail, wider grids, and list-and-details panes, without changing the phone | Shelved 2026-10-24; decisions taken, not started |
| 2026-08-28 | [Secret store migration](20260828_secret-store-migration-plan.md) | Replace deprecated `EncryptedSharedPreferences` with an owned Keystore-backed `SecretStore` | All five phases; not started, deferred on purpose (the crash loop it cites is already handled) |
