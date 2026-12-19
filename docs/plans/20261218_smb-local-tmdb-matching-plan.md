# TMDB Matching for SMB and Local Files

**Status:** Shelved 2026-12-18. Nothing is built. The decisions below are open. Pick it up from the Backlog in `docs/plans/README.md`.

## Goal

An SMB or Local film shows a TMDB poster, plot, cast and certification on its page, as an Xtream or Jellyfin film does. Today these sources show file names only (decision SL-D1 of the SMB and local playback plan). The file name decides the match, so the work is a parser and a resolver. The TMDB client, the title search and the detail screens exist already.

## What Exists

- `TmdbApiService`: the client, with the user's own TMDB key (Settings) and a rate limiter. No key is built into the app.
- `TmdbTitleSearch` (`core/network/.../wanted`): a search by title and year, also by original title, for Search's "Not in your sources". It returns nothing for a child profile or without a key. A matcher follows the same two rules.
- `parseDisplayTitle` (`core/player/.../TitleLanguage.kt`): removes language prefixes (`EN -`, `4K-NF -`), quality words and the year from an IPTV title.
- The TMDB detail features (More Like This, Cast, keywords, certification) work from a TMDB id. They are in `MediaProvider.getTmdbTitle` and `TmdbCatalogueFeatures`/`CatalogueTmdb`, which a source with a catalogue on the device implements.

## What Is Missing

- **Xtream and Jellyfin items arrive with a TMDB id from the server.** The app never searches for the id. SMB and Local would be the first sources where it must.
- **A release-name parser.** The IPTV cleaner does not read `Office.Space.1999.1080p.BluRay.x264-GRP.mkv` (dots for spaces, a group tag), `S02E05` or `2x05`, or a layout such as `Show/Season 2/`.
- **A store for the id.** The SMB provider scans a share lazily and keeps no catalogue database. A Local source is a phone-only scan of folders.
- **A way to correct a wrong match,** and a way to turn matching off.
- Not checked yet: which fields of `MediaItem` an SMB or Local item can fill (the id, the poster), and how much of the film and show detail screens assume a source with a catalogue.

## Decisions (open)

| Id | Question | Leaning |
|---|---|---|
| MT-D1 | Scope of the first version | Films only. Shows and episode grouping come after (phase 5) |
| MT-D2 | When to match | When the user opens an item, then keep the result. A background pass over a whole NAS is many TMDB calls and is not needed for a first version |
| MT-D3 | Where the match is kept | A table on the device, keyed by source and file path with size and modified time, so a renamed or changed file is matched again. Local never leaves the phone. SMB: does the match sync, or does each device match again? Open |
| MT-D4 | A wrong match | A "Wrong title?" action that opens the TMDB search (reuse `TmdbTitleSearch`) and saves the pick. A per-source switch turns matching off |
| MT-D5 | Privacy | A cleaned file name goes to TMDB, with the user's key, so PRIVACY.md and the Local line ("never sent") need a change. Local files stay on the phone, but their names would go to TMDB |
| MT-D6 | No key, or a child profile | Matching does not run and the file name shows, as now. Same rule as `TmdbTitleSearch` |
| MT-D7 | Merged lists and Search | Unchanged (SL-D4). A matched SMB film still shows only under its own **Browse** entry. A change needs its own decision, because the same title on two sources already shows twice |

## Phases

1. **Release-name parser.** A pure function from a file path to title, year, season and episode, with unit tests on a list of public film and show names. No network. No real library names in fixtures (the fixture privacy check).
2. **Resolver and store.** The parser output goes to the TMDB search. The best match with the right year is saved. Below a score, nothing is saved and the file name shows.
3. **Film details.** A matched SMB or Local film page shows poster, plot, cast and certification through the existing detail features. The first thing to check is which of them need a catalogue on the device.
4. **Correction and switch.** The "Wrong title?" action and the per-source switch, on TV and phone (both apps by default). Update FEATURES.md (the SMB and Local paragraphs), PRIVACY.md and the README.
5. **Shows.** Season and episode grouping from the parser, and episode synopses from TMDB. Later, and only if films work well.

No estimate: the only part I can size is the parser, and the detail-screen work (phase 3) is not checked.

## Not Here

- Merging SMB or Local into Home, Films, TV Shows or global Search (SL-D4).
- Local sources on TV (SL-D5).
- A TMDB key of its own: the existing key is used.
- Artwork from the folder (`poster.jpg`, `folder.jpg`) or NFO files: a separate idea, with no TMDB call.

## Progress

| Phase | Scope | Status |
|---|---|---|
| 1 | Release-name parser | Not started |
| 2 | Resolver and store | Not started |
| 3 | Film details | Not started |
| 4 | Correction and switch, docs | Not started |
| 5 | Shows | Not started |
