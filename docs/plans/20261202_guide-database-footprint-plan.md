# Guide database footprint

**Status:** Planned 2026-12-02; decisions taken the same day (GD-Q1 to GD-Q4). Not scheduled.

## Goal

A smaller guide database (`epg_index.db`) on the TVs and phones, with no change to what the user
sees: the same channels, the same days, and descriptions still searchable.

On the real TVs (2026-12-02, Device Info → Storage), `epg_index.db` is 247.4 MB on mdarcy and
242.6 MB on the Bravia, 2.5 times the catalogue database. The Bravia has 1.3 GB free of 4.1 GB.

## Rules that stay (user decisions)

- **Never drop descriptions from the search index** (the pausable guide indexing plan, archived).
- **No channel pruning:** every channel of the guide stays, matched or not; trimming, if any, is by
  time and never by channel (the guide data plan, archived, 2026-11-30).
- **The 8-day limit for ended programmes stays:** the time trim (Phase 4 of the guide data plan) was
  dropped on 2026-12-01.

## Where the space goes (survey 2026-12-02)

Measured with `dbstat` on a read-only copy of a TV guide database already on the host (242 MB,
schema v19, 4 KB pages, no free pages; 2 guide sources, 486,868 programmes, 9,853 channels). The
real TVs today have the same size.

| Part | Size (MiB) | Share |
|---|---|---|
| `epg_programme` rows | 125.2 | 54% |
| Search index (FTS4 segments 71.5 + `_docsize` 5.6) | 77.1 | 33% |
| `idx_programme_dedup` | 14.3 | 6% |
| `idx_programme_end` | 6.5 | 3% |
| `idx_programme_source` | 5.1 | 2% |
| `epg_channel` and its indexes | 2.2 | 1% |

- **The same text is stored again and again.** Each airing keeps its own copy of its title and
  description, and the search index has one entry per airing. The 486,868 programmes have only
  131,249 different (title, description) pairs. Descriptions take 81.0 MB, of which 24.5 MB is
  distinct text (one news description repeats 5,416 times). Titles take 9.1 MB, twice
  (`title` and `title_lowercase`), with 1.6 MB distinct.
- **Each row repeats its channel id** (13.5 characters on average), in the row and again in the
  dedup index: 6.3 MB and 5.4 MB.
- `category` is empty in every row. 8,541 programmes (1.75%) have no channel row, so no screen shows
  them (about 4 MB).
- Nothing is left to win from vacuum settings: `auto_vacuum = INCREMENTAL` runs after each refresh
  and there are no free pages.
- Search ("Search the guide", the sports lookup) uses FTS4 `MATCH` with prefix and phrase queries,
  and never uses `matchinfo`, `snippet`, `offsets` or `bm25`.

## Phases

| Phase | What | Saves (on the 242 MB copy) | Risk |
|---|---|---|---|
| 1 | **Leaner rows.** An integer channel reference in each programme in place of the channel id text; the dedup index reordered to `(source_id, channel_ref, start_epoch)`; `idx_programme_source` dropped (the dedup index leads with the source); FTS4 with `matchinfo=fts3` (no `_docsize`); programmes with no channel row are not stored. | About 25 MB | Low to medium |
| 2 | **Each text stored once.** A text table (source, hash, title, title_lowercase, description), per guide source (GD-Q4); each programme keeps a `text_id`; the search index covers the text table only, so each text is indexed once. Texts that no programme uses any more are deleted after each refresh. | About 110 MB in all with Phase 1 (242 → about 125 to 130 MB, −47%) | Medium to high: rewrites the import, the staging tables, the step-by-step index building, every guide query and the search fallbacks |

- Descriptions stay in the search index; channels and days do not change.
- Every query plan is checked with `EXPLAIN QUERY PLAN` (as in the catalogue footprint work), and
  the import keeps its speed and memory limits on weak TVs (the work runs inline in the worker, as
  the guide worker rules require).
- `docs/developer/DATABASE_SCHEMA.md` (section 2) and `docs/developer/EPG_INDEX_STORAGE.md` change
  with the code.

## Not planned

- **Only matched channels** (about 136 MB): forbidden by the no-channel-pruning rule.
- **Fewer past days** (41 MB): dropped by the user on 2026-12-01.
- **Descriptions out of the search index**: forbidden.
- **FTS5:** the same size as FTS4, unless `detail=column`, which breaks phrase search.
- **Compression of long text:** under 8 MB once texts are stored once, and it breaks the search
  index and the fallbacks.

## Decisions (user, 2026-12-02)

| # | Question | Options | Decision |
|---|----------|---------|----------|
| GD-Q1 | Do Phase 1? | (a) yes; (b) no | **(a) Yes.** |
| GD-Q2 | Do Phase 2? | (a) yes; (b) no, stop after Phase 1 | **(a) Yes.** It is most of the gain. |
| GD-Q3 | How do devices get the new form? | (a) the guide database is built again empty after the update and downloads again (the guide is derived data; on mdarcy a refresh took 660 s, with an empty guide meanwhile); (b) a migration that converts the rows in place | **(a) Rebuild**, once: Phases 1 and 2 go out in one release, so devices rebuild one time. A migration would need a second copy of the data on a TV with little free space. |
| GD-Q4 | Texts shared by all guide sources, or kept per source? | (a) shared (about 25 MB more saved: the two sources share 61,000 texts); (b) per source (simpler clean-up when a source is removed) | **(b) Per source** (the recommendation was (a)). Each guide source keeps its own texts, so removing or clearing a source deletes its texts with it. About 25 MB less saving: Phases 1 and 2 give about 242 → 125 to 130 MB. |

## Size

About 1.5 to 2 days: Phase 1 about half a day, Phase 2 about 1 to 1.5 days (import, index
building, queries, clean-up, tests, a walk on the TV and phone emulators with the guide refreshed).

## Progress

| Phase | Status |
|---|---|
| 1 | Not started |
| 2 | Not started |
