# Plans

Multi-phase work is planned in writing before it is built. A plan lives in `docs/plans/` while it
is active, partly done or deliberately deferred. When it is finished or dropped it moves to
`docs/plans/archive/`, which is not published. `RELEASE_NOTES.md` stays the record of what shipped.

- **Commit hashes** in plans written before 2026-10-23 refer to the project's earlier history,
  which is kept privately; they don't resolve in the public repository.
- **Naming:** `YYYYMMDD_<kebab-case-topic>-plan.md`, dated the day the plan was written.
- **Status:** every plan opens with a `**Status:**` line, and multi-phase plans keep a Progress
  table. Both are updated as work goes on: mark a phase in progress when it starts and done (with
  the date, and the release version once it ships) when it lands. Plans carry no commit hashes: they
  go stale when history changes. The plan's own Status line is the source of truth; this index is a
  summary of it.
- **Finishing a plan:** when a plan moves to `archive/`, anything it still records as live moves
  into the standing docs. Code comments do not name plans (CONTRIBUTING.md → Plans).

## Next Up

1. **Jellyfin bitrate limit** (plan 20261209): JB-1 to JB-4 built and checked on the XZ2 Compact
   and darcy 2026-12-09. Open: release; the server's slow transcode start (JB-Q5).
2. **Buffering and start-up** (BUF-8 released in 2026.12.09.01): open items in the plan.

## Backlog

Planned and decided, not scheduled. The user picks the next one.

- **Liquid glass on newer phones** (plan 20261204; LG-D1 open): a pilot on the phone bottom bar, API 33
  and up, Haze below. Small expected value; after the mobile data fix.
- **M3U in the merged lists** (about 2 days; decisions M3U-D1 to M3U-D7 taken 2026-12-02).
- **Skip intro, chapters and segments** (plan 20261218, planned 2026-12-18): a Skip control from
  Jellyfin media segments, a chapter list for SMB and Local files, and Skip from chapter names.
  Nothing built; decisions SK-D1 to SK-D8 and the check SK-Q2 open.
- **TMDB matching for SMB and Local** (plan 20261218, shelved 2026-12-18): poster, plot and cast for
  an SMB or Local film from its file name, with the user's own TMDB key. Nothing built; decisions
  MT-D1 to MT-D7 open.
- **Emby support** (about 2 to 4 days, noted 2026-12-19; no plan yet): Emby as a flavour of the
  Jellyfin source, not a new provider type. It needs an `/emby` base path, no Quick Connect, and Skip
  from Emby's chapter markers. Needs an Emby test server (the Docker image). Nothing built.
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
- **Live TV on mobile data** (the mobile data playback plan, Phase 2): films, episodes and live MPEG-TS
  channels were solved 2026-12-04 (FFmpeg's extra CRLF and the redirect Host port). Open: HLS
  channels do not get that request, and a live TS buffer of about 10 s is undecided.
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
| 2026-12-18 | [SMB and local file playback](20261218_smb-and-local-playback-plan.md) | 1. Local folders and M3U on phone only, excluded from sync; 2. SMB shares on TV and phone. Browse only, filenames only, no identification, embedded + sidecar subtitles | Stage 1 & Stage 2 built and tested on Xperia XZ2 Compact 2026-12-18; open: merge / release |
| 2026-12-18 | [Skip intro, chapters and segments](20261218_skip-intro-and-chapters-plan.md) | A Skip control from Jellyfin segments and from chapter names, and a chapter list for SMB and Local files | Planned; nothing built; SK-D1 to SK-D8 and SK-Q2 open |
| 2026-12-18 | [TMDB matching for SMB and Local](20261218_smb-local-tmdb-matching-plan.md) | An SMB or Local film shows a TMDB poster, plot and cast, found from its file name | Shelved; nothing built; decisions MT-D1 to MT-D7 open |
| 2026-12-09 | [Jellyfin bitrate limit](20261209_jellyfin-bitrate-limit-plan.md) | A Jellyfin film starts in a few seconds and plays without stops on a line slower than the file: Jellyfin transcodes when the measured line needs it | Built 2026-12-09; open: release, JB-Q5 (server) |
| 2026-12-04 | [Buffering and start-up](20261204_buffering-plan.md) | Films and channels start as fast as in Product X, resume as fast after a stall, and never run the app out of memory while they buffer | BUF-1 to BUF-3 done 2026-12-04; device check done 2026-12-09; BUF-8 released in 2026.12.09.01 |
| 2026-12-02 | [M3U in the merged lists](20261202_m3u-merge-plan.md) | A Remote M3U source's channels and video files in the merged lists, Search and the guide from a local copy of its playlist; Browse goes | Decisions taken 2026-12-02 (M3U-D1 to M3U-D7); not scheduled |
| 2026-12-01 | [Future UI enhancements](20261201_future-ui-enhancements-plan.md) | UI ideas from another IPTV app's screenshots that are not planned yet (quality badges, resume chip, name tags as chips, chart rank, all versions, Settings counts and pins) | Accent picker and frosted glass done 2026-12-02; the other ideas not picked |
| 2026-11-01 | [Home row order](20261101_home-row-order-plan.md) | Each profile orders (and may hide) its Home rows on TV and phone; the order syncs to every device of the profile | Planned 2026-11-01; open questions HO-Q1 to HO-Q3 |
| 2026-10-31 | [Jellyfin in the merged lists](20261031_jellyfin-merge-plan.md) | A Jellyfin source's films and shows in the merged lists, Search and Home rows from a local copy of its library; watch history and favourites kept current with the Jellyfin server both ways | Phases 1–2 and Phase 3 lite released 2026-12-02 (v0.10.20261202181105); full Phase 3 in the backlog |
| 2026-10-24 | [Tablet layout](20261024_tablet-layout-plan.md) | The phone app as a good tablet app: both orientations, a navigation rail, wider grids, and list-and-details panes, without changing the phone | Shelved 2026-10-24; decisions taken, not started |
| 2026-08-28 | [Secret store migration](20260828_secret-store-migration-plan.md) | Replace deprecated `EncryptedSharedPreferences` with an owned Keystore-backed `SecretStore` | All five phases; not started, deferred on purpose (the crash loop it cites is already handled) |
