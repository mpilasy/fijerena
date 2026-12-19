# Skip Intro, Chapters and Segments

**Status:** Phase A1 started 2026-12-18. Decisions SK-D1 to SK-D5 are taken (below). SK-D6 to SK-D8 stay as leaned. SK-Q1 and SK-Q2 are answered.

## Goal

1. A Jellyfin episode shows a **Skip** control during its intro, recap, preview and credits, from the server's media segments.
2. An SMB or Local file shows its own chapters in the player, as the TV Chapters button is meant to do.
3. A chapter named like an intro, a recap or credits gives the same Skip control (in the sample files only credits are named, see SK-Q1), for SMB and Local files, and for a Jellyfin item that has no segments.

## What Exists (checked in the code, 2026-12-18)

- The TV player has a Chapters button and `ChapterSelectorDialog`. They show only when `PlaybackViewModel.getChapters()` finds `chapterTitles` and `chapterStartTimesMs` in the media item's metadata extras. **No code writes those extras.** So the button shows for no source today. The phone has no chapter UI at all.
- Media3 1.9.0: the Matroska and MP4 extractors do not parse chapters (checked in the library). Only MP3's ID3 chapter frames are handled.
- Up Next (`core/ui/.../UpNext.kt`): the card shows when at most `upNextLeadMs` (the watched tail, at most 4 min) is left. `providerSupportsAutoplay` is true for Xtream and Jellyfin only, so SMB and Local never show it.
- Jellyfin: `JellyfinApiService` has `getItemById` and the item models. There is no chapter or media-segment model.
- SMB plays through `SmbDataSource` (`smb://<providerId>/<path>`, range reads). Local plays from a `content://` URI that the folder picker granted.

## Facts To Confirm On The Server (from my knowledge, not checked)

- Jellyfin 10.10 and later has `GET /MediaSegments/{itemId}`. A segment has a type (Intro, Outro, Recap, Preview, Commercial) and start and end times in ticks.
- A plugin (Intro Skipper) or the server's chapter-name matching fills the list. A server with neither returns an empty list.
- An item's `Chapters` array has `Name` and `StartPositionTicks`.

## Decisions (open)

| Id | Question | Leaning |
|---|---|---|
| SK-D1 | Look of the Skip control | **Taken: a text chip** ("Skip Intro", "Skip Credits"), shown only while a segment plays |
| SK-D2 | An auto-skip switch | **Taken: no.** Button only |
| SK-D3 | Types to skip | **Taken:** Intro, Outro (credits), Recap and Preview. Not Commercial |
| SK-D4 | An Outro segment starts the Up Next card at its start | **Taken: yes** when a segment exists. Otherwise the time rule stays |
| SK-D5 | A Chapters UI on the phone (it has none) | **Taken: yes**, in phase A1, because phase B feeds it too |
| SK-D6 | One model for every source: `SkipSegment(type, startMs, endMs)`. Segments from the server win. Chapters fill in only where there are none | Yes |
| SK-D7 | Chapter-name matching: English and French names, whole words, a length guard (an intro is 15 s to 3 min), and a position guard (an outro in the last third). A wrong skip loses content, so a doubtful chapter gives no Skip control | Strict |
| SK-D8 | Reading cost on SMB: only the start of the file and the places the file's index points to, with a timeout, in the background. Playback never waits | Yes |

Open checks:
- **SK-Q1, answered 2026-12-18:** four TV files on the NAS, read with `ffprobe`:

  | File | Chapters |
  |---|---|
  | Breaking Bad S01E01 (mkv, 58 min) | 6, titled "01" to "06". No intro or recap name. The last one is 54 s |
  | Pluribus S01E01 (mkv, 56 min) | 2: "Chapter 01" (0 to 3291 s) and "End Credits" (the last 97 s) |
  | Shogun S01E01 (mkv, 70 min) | 1: "Credits" from 4062 s. **Nothing covers 0 to 4062 s**: a chapter list can start late |
  | Severance S01E01 (mp4) | none |

  No anime on the NAS. So in this sample, 2 of 4 files name their credits, and none names an intro or a recap. Chapter names give "Skip Credits" at best, and never "Skip Intro". Phase C therefore has little value for these files (see the order below). Phase B1 is still useful: the files do carry chapters. The reader must handle numeric titles ("01") and a first chapter that does not start at 0.
- **SK-Q2, answered 2026-12-18:** the user's Jellyfin server is 12.4.0 with the Intro Skipper plugin (12.0.8.0) active. Of the 25 newest episodes, 24 have segments (Intro and Outro in the sample, for example an intro at 0 to 70 s). Only 20 have a Jellyfin chapter list, with 0 or 1 chapter each, so phase A1 gives little for episodes and more for films. Recap and Preview did not appear in the sample, so the types still need a test on a server that has them. Phase A2 and A3 have data to show, and they are where the value is.

## Phases

**A. Jellyfin**
1. **Chapters.** Read `Chapters` from the item, and write `chapterTitles` and `chapterStartTimesMs` where `getChapters()` reads them. This revives the TV Chapters button. Add the Chapters list to the phone player (SK-D5).
2. **Segments.** A model and call for `/MediaSegments/{itemId}`, made once when playback starts. A failure or an old server gives an empty list and no message. Unit tests for the parsing of ticks to milliseconds.
3. **Skip control.** One overlay in the TV and phone players: while the position is inside a skip segment, a Skip control shows, and it seeks to the segment's end. On TV the control does not take focus from the player, and OK or the key it shows presses it (the focus contract in CONTRIBUTING.md). The Outro start feeds `showUpNext` (SK-D4).

**B. Chapters from SMB and Local files**
1. **MKV reader.** A small EBML reader for Segment, SeekHead, Chapters, ChapterAtom, ChapterTimeStart and ChapterString. It follows the SeekHead to the Chapters element, which can be at the start or after the clusters. It reads through the same data source as playback. Unit tests build the bytes in the test, with no real files.
2. **MP4 reader.** The Nero `chpl` box, and the QuickTime chapter text track. The `moov` box can be at the start or the end.
3. **Wiring.** A background read when playback starts (SK-D8). The result goes into the same extras as A1. A cache keyed by source, path, size and modified time, kept on the device (Local never leaves the phone).

**C. Skip from chapter names** (low value for the user's files: credits only, see SK-Q1; and on SMB and Local, skipping the credits ends the episode, because Up Next does not run for them. Build it only if the user's files change, or Up Next is allowed for SMB and Local)
1. A name matcher with a test list of real chapter names (SK-D7), giving `SkipSegment` values.
2. Use it for SMB and Local files, and for a Jellyfin item that has chapters but no segments (SK-D6).
3. The Skip overlay from A3 shows them with no change.

## Order

A1, then SK-Q2, then A2 and A3, since they need a server with segments. B1 and B3 come next: they give SMB and Local files a chapter list, which the sample files support (3 of 4 carry chapters). C comes last and is probably not built.

No estimate. The data calls and the seek are small. The overlays on two apps, the TV focus and the file readers are most of the work, and I have not measured them.

## Tests And Checks

- Unit tests: tick conversion, the EBML and MP4 readers on built bytes, the name matcher, `SkipSegment` selection and the Up Next trigger.
- Both apps by default: the phone on its emulator or the XZ2 Compact, the TV on darcy (test profile). Text checks over screenshots.
- Docs in the same commits: FEATURES.md (player controls, Chapters, Skip), NAVIGATION_GUIDE.md (the TV control and its focus). PRIVACY.md needs no change: phase A calls only the user's own Jellyfin server.

## Not Here

- Auto-skip, Commercial segments, Trickplay thumbnails.
- Finding an intro by audio or by comparing episodes.
- Xtream sources (they have no such data) and Live TV.
- Up Next for SMB and Local (`providerSupportsAutoplay` stays as it is).

## Progress

| Phase | Scope | Status |
|---|---|---|
| A1 | Jellyfin chapters to the player, phone Chapters list | In progress 2026-12-18 |
| A2 | Jellyfin media segments call | Not started (SK-Q2 answered: the server has segments) |
| A3 | Skip control on TV and phone | Not started (SK-D1 taken: a text chip) |
| B1 | MKV chapter reader | Not started (SK-Q1 answered: the sample files carry chapters) |
| B2 | MP4 chapter reader | Not started |
| B3 | Background read, cache, wiring | Not started |
| C | Chapter-name matcher and use | Kept as planned, last, low value for the sample files (SK-Q1: credits names only) |
