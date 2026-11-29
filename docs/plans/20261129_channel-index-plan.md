# Channel index plan

**Status:** Phases 1 to 4 done 2026-11-29 on branch `channel-index` (not on main yet); Phase 5 walkthrough done 2026-11-29 (both emulators, darcy, the Xperia); merge and release wait for the user. Design change in Phase 1: a separate key database, not the catalogue's full-text table (see Design change).

## Goal

Find the channels of a game (Upcoming Games on Home, the Sports section, team and league pages,
game reminders) and match guide channels to streams (Search the guide) by asking the catalogue
database for the few channels that can match, not by building an in-memory index of every live
channel of every source. The results stay the same: which channels a game shows, in which order,
and how each was found.

## Why

Measured on 2026-11-28 (TV emulator, sources of 54,000 + 54,000 + 21,000 live channels; and darcy,
a Shield, after an app update):

- Every Home load reads every live channel of every searched source (`SportsChannels.get`) and
  builds `GameChannelMatcher.Prepared` from them: the visible list, a parsed broadcaster form and a
  folded name per channel, three word-to-channel maps, and one `EpgChannelMatcher` per source
  (`GuideChannelResolver`, which also copies each channel into an `XtreamStreamEntity`).
- That makes about 400–500 MB of short-lived objects in about 5 s, with 1.4–2.3 s of garbage
  collection. On darcy, frames froze for up to 3 s while Home loaded.
- The result (40–70 MB for a large source) is kept, but dropped when the app goes to the background
  and when a film starts (`SportsChannels.drop`), so the full build runs again after each.
- Search the guide builds the same kind of matcher over all live channels
  (`EpgChannelMatcher.getOrCreate`, `EpgBrowserViewModel`).
- On a 1.5–2 GB box (Chromecast HD, onn 4K Plus) this churn means stutter and more background
  restarts.

Already done (commit c6879b440): the read takes 6 columns, not 30. It cut the read itself, not the
build.

## How it works now

`GameChannelMatcher.match(game, channels)` runs four steps over `Prepared`:

1. **Guide on a broadcaster's channel:** the game's broadcasters → channels whose first word, or
   all words joined, is a broadcaster token (`byFirstWord`, `byJoined`), checked by
   `BroadcasterChannels.matches`; then the guide programmes of those channels' guide ids.
2. **Guide anywhere:** guide programmes found by the team names (the guide's own index); each
   programme's guide channel → a stream of its source (`GuideChannelResolver` →
   `EpgChannelMatcher`: guide id, guide id in any case, exact name, normalized name, then a
   normalized name that contains the other).
3. **Channel name:** channels with a word of each team (`byWord`), checked by
   `GameText.namesGame` and `ChannelNameDates.agrees`.
4. **Broadcaster channel, no programme:** the channels from step 1, ranked by
   `BroadcasterChannels.likelyChannels`.

A game needs only a few dozen channels at most, but every step reads from an index of all of them.

## The change

Keep every matching rule as it is. Change only where the candidates come from: a small database
query per step and game, then the same Kotlin checks on those few rows.

- **A channel source interface** (`LiveChannelSource`): `byBroadcasterTokens(tokens)`,
  `withWordsOfBoth(homeWords, awayWords)`, `byGuideIds(providerId, ids)`, `byNames(providerId,
  names)`. Two implementations:
  - `ListChannelSource`: today's in-memory index, over a list. The existing unit tests keep using
    it, so they keep checking the rules.
  - `DbChannelSource`: queries on `xtream_streams` and its full-text table `xtream_streams_fts`
    (FTS4, `unicode61`, already built for search, already holds every live channel's name).
- **Candidates must be a superset.** A full-text query can only add or miss candidates; the Kotlin
  check decides. So each query asks wider than the check: any of the words (`OR`), prefixes for the
  joined broadcaster form (`skysports*`), both the folded and the raw word where `SportsText.fold`
  and the `unicode61` tokenizer differ (special letters such as ß, ø; words with dots or dashes).
  A test lists those differences and checks the query covers them.
- **Step 1 and 4:** `byBroadcasterTokens`: full-text `first OR joined*`, live channels of the
  searched sources, not hidden; then `BroadcasterChannels.matches` as now.
- **Step 3:** `withWordsOfBoth`: full-text `(home words) AND (away words)`; then `namesGame` and
  `ChannelNameDates.agrees` as now.
- **Step 2 (resolver):** for the few programmes found, `byGuideIds` (`epgChannelId IN (...)`, any
  case) on the programme's source, then `byNames` for the rest (exact and normalized name through
  full-text candidates, then `ChannelNameNormalizer` and the contains rule in Kotlin, as
  `EpgChannelMatcher` does).
- **Hidden channels and order:** the queries keep `excluded`, the hidden live categories and
  `ORDER BY num`, and the source order of the profile, so "a channel name shows once" keeps the
  same first channel.
- **Nothing kept per process:** `SportsChannels`' list, `Prepared` and `drop()` go. A small cache
  of results per game (game id + catalogue key) may stay where Home asks again within seconds.
- **Search the guide:** the same `DbChannelSource` answers `EpgChannelMatcher`'s lookups for the
  airings it shows, in place of a matcher over all channels of each source (Phase 4).

Expected effect: no 400–500 MB build at each Home load, nothing of 40–70 MB kept, and no rebuild
after a film or a return to the app. Each game costs a handful of indexed queries returning tens of
rows. To be measured: Home with 10–20 upcoming games must not take longer than now on darcy.

## Design change (Phase 1, 2026-11-29)

The full-text table cannot give a superset of the old candidates: the matcher's words rewrite names
in ways the `unicode61` tokenizer does not ("sports" is "sport", "st" is "saint", "+" is "plus",
"espn2" is "espn" and "2", quality words go), and no full-text query can undo them. So the index
keeps the matcher's own keys instead, built by the same functions (`channelKeys`: the broadcaster
words, the folded name words, the guide id as written and in lower case, the name, the normalized
name), in a database of its own: `channel_index.db` (`ChannelIndexDatabase`), derived data like
`epg_index.db`. A lookup by key finds exactly the channels the old index found. No catalogue
migration (CI-Q1 not needed).

- **Keys fresh:** a source's keys are built after its catalogue sync, and again when its signature
  (key rules, app version, last sync, live channel count) changes. Keys of the same key rules stay
  in use while new ones are built in the background; a source with no keys yet is matched the old
  way for that call while its keys are built. No screen waits for a build.
- **Build:** a page of 5,000 channels at a time, keys worked out on every core, written in one
  transaction.

## Measurements (2026-11-29)

| | Old way (every channel in memory) | Channel index |
|---|---|---|
| TV emulator, 54,570 channels, 2 games: matching | 4.6–4.8 s | 0.10–0.16 s |
| darcy (Shield), 49,165 channels, 2 games: matching | 25.6–27.5 s | 2.9 s |
| Differences found by the parity check | | 0 on both |
| Key build, once per sync (background) | | emulator 6.1 s for 54,558 channels; darcy 17.6 s and 16.3 s for 25,231 and 23,934 |

The matcher tests now match every game both ways (`DbChannelParity.matchBothWays`) and require the
same result; `GuideChannelParityTest` checks the guide channel levels against `EpgChannelMatcher`.

## Walkthrough (Phase 5, 2026-11-29)

| Device | Parity (games, differences) | Index match / old match | Key build |
|---|---|---|---|
| TV emulator | 2 games, 0 | 76–92 ms / 4.7 s | 6.3 s (54,558) |
| Phone emulator | 2 games, 0 | 32–43 ms / 3.6–3.9 s | 5.8–8.8 s (54,558) |
| darcy (debug) | 2 games (130 and 1 channels), 0 | 2.5 s / 26.1 s | 16–18 s per source (about 24,000–25,000 each) |
| Xperia (localRelease, R8) | (no debug receiver) | — | 5.1 s and 4.6 s (25,231 and 23,775) |

Seen, not caused by the index: a game's channel count on Home can differ from Sports by an event
channel when a catalogue sync renames the event channels between the two matches (Home keeps its
row 15 minutes); Home's first load after the profile pick still freezes frames for up to about 3 s
on darcy, with the matching already on the index (other start-up work, to be profiled); an NFL game
on FOX matches about 130 local FOX stations, by the matcher's rules.

## Risks

- **A match lost or gained:** a candidate query narrower than the old index. Guarded by the
  superset rule, the existing tests (`GameChannelMatcherTest`, `GameChannelRealNamesTest`,
  `GameChannelNameMatchTest`, `GameChannelGuideLookupTest`), new tests for the queries, and the
  parity check on real catalogues (Phase 1).
- **Guide id lookups without an index:** `epgChannelId` has no index; `providerId, type` narrows to
  one source's live channels (54,000 rows) per query. One `IN` query per game and source is
  probably fast enough; Phase 1 measures it. If not, see CI-Q1.
- **The full-text table out of step:** it is a content table of `xtream_streams`, kept by Room's
  triggers; search already depends on it. A test checks a synced catalogue finds its channels.

## Decisions (taken 2026-11-29: all as proposed)

- **CI-Q1:** If the guide id lookup is too slow without an index, may Phase 2 add one (a Room
  migration 32 → 33: `xtream_streams(providerId, type, epgChannelId)`, the schema doc, the rollback
  helpers)? **Decided: yes, only if Phase 1 measures a need.**
- **CI-Q2:** Must the results be identical on the real catalogues, or may a difference stay where
  the new result is clearly better (a channel the old index missed)? Proposed: identical, except
  differences the user agrees to one by one. **Decided: identical, except differences the user
  agrees to one by one.**
- **CI-Q3:** Search the guide in the same plan (Phase 4), or a later one? Proposed: same plan,
  after the sports phases. **Decided: same plan, after the sports phases.**

## Phases

1. **Measure and parity tool.** Baseline on darcy (debug build) and the TV emulator: Home load time,
   memory churn (GC lines), frames, matcher time per game. A debug-only receiver that runs the old
   and the new matcher side by side on the device's own catalogue and upcoming games and logs every
   difference. `DbChannelSource` queries written and measured (including guide ids without an
   index).
2. **Sports on the database.** `LiveChannelSource`; `GameChannelMatcher` takes it;
   `DbChannelSource` for Home, the Sports section, team and league pages and reminders;
   `ListChannelSource` for the tests. Parity on the emulator and darcy: no difference (CI-Q2).
3. **Remove the kept list.** `SportsChannels` list cache, `Prepared` and `drop()` go; a per-game
   result cache if Home needs it. Measure again on darcy and the TV emulator.
4. **Search the guide.** `EpgChannelMatcher`'s lookups through `DbChannelSource`; its per-source
   matcher cache goes. Walk Search the guide on the emulator.
5. **Walk and release.** Home, Sports, team and league pages, reminders and Search the guide on
   both emulators, darcy and the Xperia; release notes; RUN_GUIDE and DESIGN updated.

## Progress

| Phase | Status | Commit |
|---|---|---|
| 1. Measure and parity tool | Done 2026-11-29 (parity receiver, measurements above) | branch `channel-index` |
| 2. Sports on the database | Done 2026-11-29 | branch `channel-index` |
| 3. Remove the kept list | Done 2026-11-29 (with Phase 2: `SportsChannels` keeps no list) | branch `channel-index` |
| 4. Search the guide | Done 2026-11-29 (matching moved off the main thread) | branch `channel-index` |
| 5. Walk and release | Walk done 2026-11-29: parity 0 differences on every device; Home, Sports, team and league pages, game sheets, reminders and Search the guide fine; no crash or database error (the Xperia on the R8 build). Release waits for the user | |
