# Browse polish plan

**Status:** Done 2026-12-01: all five phases, walked on the TV and phone emulators (Android 9 and
the household AVDs). Looks approved 2026-12-01: the large accent clock with the date, the key hints
on one line at the bottom right.

## Goal

Five small changes, ideas taken from another IPTV app's screenshots (Product X in
`docs/COMPARISON_PRODUCT_X.md`):

1. Live channel rows show how long the programme on air has left, with a bar.
2. Settings → Sources rows show how many channels, films and shows each source has.
3. The clock is larger, in the accent colour, with the date under it.
4. TV screens show the remote keys that do something there ("OK Watch · Hold OK Options").
5. Settings has a search field.

## Phases

| Phase | What | Apps | Size | State |
|---|---|---|---|---|
| 1 | Time left and a bar on live channel rows | TV, phone | Small | Done |
| 2 | Counts on source rows | TV, phone | Small | Done |
| 3 | Clock: larger, accent colour, date line | TV, phone | Small | Done |
| 4 | Key hints at the bottom of TV screens | TV | Medium | Done |
| 5 | Search in Settings | TV, phone | Medium to large | Done |

One commit per phase. Phases 1 and 2 can run in parallel; 3 and 4 after the mock-ups are approved;
5 last.

### Phase 1: time left on live rows

Today the rows show "Now: <title>". Every row already gets the full `EpgProgram` (start and end in
epoch seconds; `EpgProgram.elapsedFraction()` in `core:player` `EpgModels.kt`).

- Rows: TV `StreamItem` (`StreamList.kt`: Live TV categories, Recent, Favourites, and the channel
  panel beside the preview and over the player), TV Home `TvLiveChannelCard` (`TvLiveRow.kt`, has
  the bar already), phone `StreamCard` (`MobileCategoryListScreen.kt`), phone Home `ChannelCard`
  (`MobileHomeScreen.kt`).
- Text: "Now: The Core · 4 min left", with `formatDuration` and the existing
  `tv_home_time_left_format` ("%1$s left"), so French and Malagasy exist already.
- Bar: `CinemaProgressBar` with `elapsedFraction()`, under the "Now" line, at
  `resumeBarHeight`; the TV Home card keeps its bar under the thumbnail.
- Ticking: one `rememberNowEpochSeconds()` (`TimeTicker.kt`, each minute) per list, passed to the
  rows, so the minutes and the bar move. When the earliest programme on screen ends,
  `CategoryViewModel` loads now-playing again (today it loads only with the streams, so after an
  hour the list shows old programmes).
- Fix on the way (found while mapping, to confirm on the emulator): the bars under the Live TV
  preview (`LiveTvSplitLayout.kt`) and the phone dock (`MobileCategoryListScreen.kt`) compute their
  fraction once, and the TV Home bar may not redraw after the minute query. They take the same
  ticker.
- Not in scope: the phone player's channel sheets (no guide data there today), search results.
- Tests: the "N min left" text for a programme (start, middle, last minute, ended); the reload when
  a programme ends. Walk: TV and phone emulators, Malagasy.

**Done 2026-12-01.** `programmeTimeLeft` and `liveNowLine` (`core:ui` `LiveNowLine.kt`) make
"Now: The Core · 4m left"; the minutes are rounded up, so the last minute shows "1m", and an ended
programme shows "Now: The Core" only. The four rows take the line and a `CinemaProgressBar`, with
one `rememberNowEpochSecondsState()` per list, read in the rows only. `CategoryViewModel` loads
now-playing again 1 s after the first programme it found ends, drops ended programmes then, and
stops when it found none; a new load cancels the wait. The Live TV preview's bar, the phone dock's
bar and the TV Home bar read the ticker at draw time. Tests: `LiveNowLineTest`,
`NowPlayingReloadTest`. Deviations: the text is "4m left" (`formatDuration`, as on Continue
Watching), not "4 min left"; the phone Home card has its bar under the logo, as the TV Home card
and the phone's resume bars do, not under the Now line; a row shows no bar when the programme has
no valid start and end. The emulator walk is still to do.

**Fix 2026-12-01 (walk finding).** In the preview's narrow channel panel, "Now: City News at 16:00 ·
29m left" was cut, so the time left never showed. Now `LiveProgrammeBar` (`LiveNowLine.kt`) draws
the bar with the time left at its right ("29m left", secondary tone, one line, never cut; the bar
takes the width left): in the TV and phone list rows, under the TV preview's Now line and in the
phone dock. The Now line is "Now: <title>" again; the row's one accessibility node reads the time
left after it. `liveNowLine` is gone; `liveTimeLeft` gives "29m left". Home's channel cards keep
the bar under the logo: it runs to the card's edges, as the resume bars of Continue Watching do, so
no text fits beside it. Their line puts the time left first instead ("29m left • Now: City News"),
so a long title cannot cut it (phone cards are 160 dp wide, TV cards 280 dp).

### Phase 2: counts on source rows

Today: "Xtream IPTV · Expires 31 Dec 2098 · Max connections 1" (`sourceStatusLine`, `core:ui`
`SourceStatusLine.kt`; data in `SourceStatus.kt`, built on IO in `ProviderViewModel.loadProviders`).

- Xtream: add "3,006 channels · 3,008 films · 447 shows" from
  `ProviderRepository.getCacheStatsForProvider` (counts on indexed tables; the edit-source screen
  uses it today), with the existing plurals `browse_channel_count`, `browse_film_count`,
  `browse_show_count`. A type with 0 is left out. Counts include channels hidden by filters: they
  are the catalogue's size.
- Where: a second line under the status line, so the row does not get too long on TV and phone.
- Jellyfin and Remote M3U: no counts (they would need a server call or a playlist parse).
- Tests: `sourceStatusLine` with counts, without counts, with a 0. Walk: Settings → Sources on
  both emulators.

**Done 2026-12-01:** `sourceCountsLine` (`SourceStatusLine.kt`) gives the second line from the
counts that `ProviderViewModel.loadProviders` reads on IO with the statuses (series count for
shows, not episodes). The counts load again when the providers table changes, so also when a sync
ends. The three plurals now take a grouped number (`%1$s`), so the category lists say "3,006
channels" too. Tests: `SourceCountsLineTest` (all three, a 0 left out, all 0).

### Phase 3: the clock (mock-up first)

Today: the time at the top right of every screen when This Device → Show Clock is on
(`TvClock.kt`, `MobileClock.kt`). The player's controls share `TvClockText`.

- The time: a larger text role, in the theme's accent colour (a theme token, not a fixed colour).
- Under it: the date in the device language and order, such as "Tue 1 Dec"
  (`DateFormat.getBestDateTimePattern(locale, "EEEMMMd")`), secondary tone.
- `clearOfTvClock` and `belowTvClock` measure the clock, so screens move out of its way by
  themselves; check every screen with a top-right item (headers, the Live TV channel list).
- The player's clock stays as it is (time only).
- Phone: the same if the date fits beside the top bar's buttons; else the time only, larger.
- No weather: it needs the location and an outside service.
- Walk: every TV screen with the clock in all 4 Look and Feel styles; phone tabs.

**Done 2026-12-01.** The screens' clock (`TvClockOverlay`, `MobileClockOverlay`) shows the time in
`TextTone.Accent` and the date under it in `TextRole.BodySmall`, `TextTone.Secondary`, both with
the halo. The date is `DateText.clockDate` (the system's pattern for "EEEMMMd" in the app
language; Malagasy uses `shortDate`), made again only when the day changes (`TimeFormat.formatClockDate`).
The screen reader reads "time, date". TV: the time is `TextRole.Display`. Phone: the time is
`TextRole.Title`, and the clock is `CinemaSpacing.xs` from the top: with Display, the two lines go
below the lowest top bar (52 dp, Console). `TvClockText` and `MobileClockText` (the player's
controls) show the time only, as before. No new token. Emulator walk still to do.

### Phase 4: key hints on TV (mock-up first)

Today: only the Live TV preview shows a hint ("OK Play · OK again Full screen · Hold OK
Options", `live_preview_hint`); rows show a "⋮" when focused.

- A new `TvKeyHints` component (`tv/ui/components`): key chips ("OK", "◀", "▶", "Hold OK",
  "Menu") and a word each, one line, never focusable, at the bottom right, from theme tokens.
- Screens and hints:
  - Live TV: OK Watch · ◀ Categories · Hold OK Options.
  - Category lists (films, shows): OK Open · ◀ Categories · Hold OK Options.
  - Home: OK Open · Hold OK Options.
  - TV Guide: OK Watch · Channel ▲▼ Page · Hold OK Options.
  - Episodes: OK Play · Hold OK Options.
  - Search: OK Open · Hold OK Options.
- The preview's `live_preview_hint` line becomes this component.
- Not on the player (its controls show their own buttons) or in Settings.
- Keep clear of `TvNoticeHost` (bottom centre) and the undo bar.
- Walk: each screen above, English and Malagasy (Malagasy words are longer).

**Done 2026-12-01.** `TvKeyHints(hints, visible)` with `KeyHint(KeyLabel, word)` (`TvKeyHints.kt`):
each key in a chip (`PanelFill.Raised`, `PanelOutline.Hairline`, `PanelCorner.Control`), its word
in `TextRole.Label`, `TextTone.Secondary`; one description, no focus. It goes in the screen's
column under the list, after the Undo bar, so it never covers a row, and keeps its room while
hidden, so the list does not move. It hides while the Undo bar shows (Hold OK undoes then) and
while `TvNoticeHost` shows a message: the host's state is now `TvNoticeState`, which the nav host
gives to the screens (`LocalTvNotice`). Each screen shows its hints only while there is something
to act on (rows, cards, the grid, results); Hold OK is left out where it opens nothing (a child's
profile; episodes where the source keeps watched state on its server). The preview's hints are at
the bottom of the preview column, right next to the channel panel; `live_preview_hint` is gone.
Episodes: the hero goes to the edges, so the hints are at the bottom end of the screen with the
safe margins, the list ends above them (their measured height), and they show only while an
episode has focus. Test: `TvKeyHintsTest`. Deviations: the Guide and Episodes say "Open", not
"Watch" and "Play" (OK opens a programme's details panel and an episode's panel there); no "▶"
or "Menu" chip (no screen needs one: the design gate fails a "▶" in strings, and Hold OK covers
Menu); an "OK again" chip for the preview. The emulator walk is still to do.

### Phase 5: search in Settings

Settings rows are written inline (about 70 to 90 on TV, 55 to 65 on the phone); there is no list
of them to search.

- A list of searchable entries in `core:ui`: title and description string resources, the page
  they are on (`SettingsGroup` / `AdminGroup`, picker or route), and who sees them (Admin, Nerd, a
  condition such as "has guide sources").
- A search field at the top of Settings (TV `TvSearchField`, phone `CinemaSearchField`). Results
  are a list of rows: the setting's name and its page ("Night Audio · This Device"). OK opens the
  page; an Admin page asks for the PIN first, as today.
- Results respect the gates: a non-Admin profile does not find Admin rows.
- A unit test fails when a Settings title string is not in the list, so the list does not drift.
- Matches ignore case and accents, in the app language.
- TV focus: the field is the first item of the rail; focus tests (`SettingsFocusTest`) updated.
- Walk: TV and phone, Admin and non-Admin profile, English and Malagasy.
- Done 2026-12-01: `settingsSearchEntries` and `searchSettings` in core:ui
  (`settings/SettingsSearchEntries.kt`), with `SettingsSearchTest` and the drift test
  `SettingsSearchEntriesDriftTest`; TV field on the rail and results in the pane
  (`SettingsSearchFocusTest`), phone field and results in the list. Simplified: Terms of Use and
  Open-Source Licences are found as rows of About Fijerena (OK opens that page); the phone opens no
  picker for Text & Grid Size, DNS over HTTPS, Guide Data Maintenance or Check a Source (it has no
  such dialog). Emulator walk not yet done.
- Phase 5 follow-up (2026-12-01): a result opens its page at its row, not at the top. The Settings
  rows (TV `SettingsRow` and `TvSwitchRow`, phone `SettingsListRow` and `CinemaSwitchRow`)
  register by title in `SettingsRowTargets` (core:ui `settings/SettingsRowTargets.kt`). TV moves
  focus to the row (`requestFocusWithRetry`), which scrolls it into view; with no such row, the
  group's first row. The phone scrolls the row into view and, for a picker entry, runs the row's
  tap: DNS over HTTPS opens its choices, Guide Data Maintenance its actions. Check a Source opens
  Parental Controls with the check open (`Screen.ParentalControls(openCheck = true)`). Text & Grid
  Size is a TV row only, so the phone has no result for it. The phone's Shrink Database moved into
  the item of the rest of Sources & Guide, so it is composed with the page. Tests:
  `SettingsSearchFocusTest` (TV), `SettingsAdminTest` (phone). The PIN gate did not change.

## Not in scope

- Poster grids for films and episodes (declined before).
- Multiview, recording, downloads.
- Weather.
