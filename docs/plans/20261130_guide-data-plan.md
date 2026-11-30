# Guide data plan

**Status:** Phase 0 done and released (0.9.20261130211551). Phases 1 and 2 done 2026-11-30, not
released yet. Phase 3 planned; Phase 4 maybe.

## Goal

The guide uses less storage and finds the right channel for each programme, and no change makes a
game (Bayern Munich, the Madagascar national team, or any followed team) lose a channel that it has
today.

## Why

Measured on darcy (Shield) on 2026-11-30, from its pulled databases:

| Fact | Value |
|---|---|
| `epg_index.db` | 1,834 MB: 1,662 MB search index, 131 MB programmes, 86 MB of programme text |
| Guide channels / matched by a live channel | 9,853 / 4,203 (43%) |
| Programmes / on matched channels / already ended | 486,868 / 196,098 (40%) / 245,880 (50%) |
| Live channels with a guide match | 17,060 of 49,165; 9,815 of them (58%) only at level 6 ("one name holds the other") |
| Level-6 matches that look wrong | 3,323 live channels on ESPN.us, 652 on prime.hu, "NIG: METRO TV" → Metro.pl |
| Names that can never match | Greek and Cyrillic: `ChannelNameNormalizer` keeps only `a-z0-9` |

Product X (GPL-3.0, `ahXN00/Product X_Core`) was compared on 2026-11-30: it parses the same way (streaming,
pull parsers), and skips a bad guide entry, retries catch-up with `timeshift.php`, keeps all scripts
in names with a digit guard, and stores only the channels the user has.

## Decisions (2026-11-30)

- **No channel pruning.** The user does not know which channels carry a Madagascar game, and a guide
  dropped by a wrong match is invisible until the game is missed. After Phase 0 the gain was about
  150 MB only.
- **Matching changes are guarded by a snapshot,** not by knowledge of the channels (Phase 3).
- **Trimming, if any, is by time and never by channel** (Phase 4): future programmes stay on every
  guide channel.

## Phases

| Phase | What | State |
|---|---|---|
| 0 | Full FTS `optimize` at the end of the incremental refresh; the vacuum after a refresh waits while something plays | **Done** (`ad392d0de`): darcy 1,834 MB → 246 MB; released 0.9.20261130211551 |
| 1 | Skip one bad guide entry: the parser in relaxed mode, and a `<channel>` or `<programme>` that cannot be read is skipped, not the whole source | **Done** (`b6c26ad43`): relaxed KXml; up to 1,000 unreadable entries skipped per file; `EpgIndexerBrokenXmlTest` |
| 2 | Catch-up fallback: when the panel refuses `/timeshift/…/<id>.m3u8` before the first frame, try `…/streaming/timeshift.php?…` once before "not available" | **Done** (`f5dafbc61`): `XtreamStreamUrl.timeshiftPhpFor`, `StreamingPlaybackService.fallBackToTimeshiftPhp`; URL tests; the player hook has no test (it repeats the HLS-to-TS fallback's pattern) |
| 3 | Stricter matching: names in all scripts (Unicode letters and digits), a digit guard on level 6 ("Sky Sports 1" is not in "Sky Sports 10"), a migration that writes `name_normalized` again | Planned |
| 4 | Time trim: ended programmes kept only on channels with catch-up (their archive days), else a few hours | Maybe |

### Phase 3 safety net

- **Snapshot:** `MatchSnapshotTest` (core/network, skipped unless `MATCH_SNAPSHOT_DIR` is set) runs
  the app's own matching on pulled device databases and writes every live channel's guide match,
  every guide channel's live channel, and the followed teams' games for a week with their channels.
  `scripts/diff-match-snapshot.py` lists what changed and fails when a game lost a channel. The
  BEFORE snapshot of darcy is taken (2026-11-30). The tool is in a worktree branch until Phase 3
  brings it into `main`.
- **Watch list:** a lost match on a channel whose name or category looks African, Malagasy or sports
  ("AFRICA", "MG|", "CANAL+", "beIN", "SPORT", …) fails the check, found from the data, so no one
  has to know which channel shows which game.
- **Untouched paths:** event channels named after the game, and the broadcasters ESPN gives, do not
  use guide matching.
- Limits of the BEFORE snapshot: the pulled guide ends on 2026-12-01, so one game (Bayern–Hertha)
  is found through the guide; Madagascar had no game in the week.
