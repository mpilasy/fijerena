# Guide data plan

**Status:** Finished 2026-12-01. Phases 0–3 done and released (Phase 3 in 0.9.20261201000201).
Phase 4 measured on darcy's data and dropped: see "Phase 4 result".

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
| 3 | Stricter matching: names in all scripts (Unicode letters and digits), a digit guard on level 6 ("Sky Sports 1" is not in "Sky Sports 10"), a migration that writes `name_normalized` again | **Done**, released 0.9.20261201000201: see "Phase 3 result" |
| 4 | Time trim: ended programmes kept only on channels with catch-up (their archive days), else a few hours | **Dropped** 2026-12-01: measured, not shipped; see "Phase 4 result" |

### Phase 3 safety net

- **Snapshot:** `MatchSnapshotTest` (core/network, skipped unless `MATCH_SNAPSHOT_DIR` is set) runs
  the app's own matching on pulled device databases and writes every live channel's guide match,
  every guide channel's live channel, and the followed teams' games for a week with their channels.
  `scripts/diff-match-snapshot.py` lists what changed and fails when a game lost a channel. The
  BEFORE snapshot of darcy is taken (2026-11-30). Phase 3 brings the tool into `main`.
- **Watch list:** a lost match on a channel whose name or category looks African, Malagasy or sports
  ("AFRICA", "MG|", "CANAL+", "beIN", "SPORT", …) fails the check, found from the data, so no one
  has to know which channel shows which game.
- **Untouched paths:** event channels named after the game, and the broadcasters ESPN gives, do not
  use guide matching.
- Limits of the BEFORE snapshot: the pulled guide ends on 2026-12-01, so one game (Bayern–Hertha)
  is found through the guide; Madagascar had no game in the week.

### Phase 3 result

- **Normaliser:** NFKC, lower case, accents off (NFD without marks), then the letters and digits of
  every script. More superscripts are removed first (¹²³, the modifier letters "ʰᵉᵛᶜ", "ⱽ"), else
  NFKC turns them into letters of the key. Accents off or kept, each against the old rules with
  the old contains level: kept gains no match; off gains 26 correct ones ("FR| TEVA" → "FR| TÉVA",
  "CHERIE 25", "ARAGON TV"). Both lose the same 40 wrong ones (Arabic names that were only their
  number, "2", and matched "ΒΟΥΛΉ ΤΗΛΕΌΡΑΣΗ 2"). Off is the choice.
- **Contains rule** (`ChannelNameNormalizer.holds`, levels 6 and 5 and the channel index): the
  shorter key has 4 characters or more; when both keys have digits, the digit runs are the same;
  the shorter key is 40 % of the longer key or more, or starts it and has a digit. Measured: the
  digit guard alone kept the 3,323 ESPN.us matches (event names without digits on the guide side);
  the 40 % rule removed them (31 left) and most of prime.hu (94 left); 30 % and 50 % lost more
  correct matches; a country prefix rule lost 41 correct matches ("FR| TFX" ↔ "AFR| TFX"); the
  "starts it and has a digit" part keeps "DE| SKY SPORT 3 HD" ↔ "DE| SKY SPORT 3 HD (NUR WÄHREND
  DER LIVE SPIELE)", a Bundesliga channel.
- **Snapshot (darcy data):** live channels with a guide channel 17,060 → 10,896 (level 6: 9,815 →
  3,669; level 4: 1,827 → 1,809); 6,183 lost, 22 gained, 219 changed; guide channel → live channel
  247 lost, 2 gained, 89 changed; no game lost or gained a channel. Watch list (12,334 African,
  Malagasy or sports channels): 3,872 lost and 113 changed, all old matches wrong except a few
  doubtful ones: "DSTV: CNN INTERNATIONAL" (was "TV: CNN INT"), "AFR| M6 INTERNATIONAL" (was
  "FR| M6"), "FR: Foot24 HD" (was "FOOT 24/24 +"), "NCAAF 01: ESPN" (was "US: ESPN HD").
- **Left:** "NIG: METRO TV" → Metro.pl and "UGA: UBC STAR" → CStar.fr still match: no simple rule
  removes them without losing correct matches.
- **Migrations:** `epg_index.db` 19 → 20 writes `name_normalized` again; the channel index key
  rules go to 2, so each source's keys are built again in the background.

### Phase 4 result

Built on a branch and measured on darcy's guide database, then dropped (user decision, 2026-12-01).

- **Gain:** 242 MB → 201 MB, at darcy's time of day (US Central). The guide files hold only about
  one day of past programmes, so the time of the refresh decides the gain: in Europe or Madagascar
  time the same data trims only 7,000 to 22,000 of 487,000 programmes.
- **Cost:** the past days in the guide (TV "Previous day", the phone's past tabs) go empty on
  channels without catch-up; a Room migration and a new table; about 2 s of matching and trimming
  per refresh.
- **Why dropped:** about 40 MB is not worth a visible loss and a migration after Phase 0 took the
  database from 1,834 MB to 246 MB. The 8-day limit for ended programmes stays.
