# Future UI enhancements

**Status:** Ideas (2026-12-01). Each one needs a user decision before work starts. Accent colour picker done 2026-12-02; real frosted glass done 2026-12-02 (user asked for it, including the still-image method for older Android versions); the TV surfaces over the backdrop (rail, card strips, detail panels) done 2026-12-02.

Ideas from the TV and phone screenshots of another open-source IPTV app (Product X in
`docs/user/COMPARISON_PRODUCT_X.md`), checked against Fijerena on 2026-12-01. The ones the user picked
are in the browse polish plan (archived); this file keeps the others.

## Picked (in the browse polish plan)

| Idea | Where |
|---|---|
| Time left and a bar on live channel rows | Phase 1 |
| Channel, film and show counts on source rows | Phase 2 |
| A larger clock in the accent colour, with the date | Phase 3 |
| Remote key hints at the bottom of TV screens | Phase 4 |
| Search in Settings | Phase 5 |

## Done

- **Accent colour picker** (TV, phone; commit `feat(theme): let each profile choose an accent
  colour`): an **Accent Colour** row after Look and Feel in each profile's Look rows. Theme Default
  or 8 presets, each with a dark-theme and a light-theme tone and stated black or white text
  (AccentColoursTest checks 4.5:1). Stored per profile in `accent_id_<profileId>`, synced and
  exported; a packaged UI theme does not lock it, like the poster background.
- **Real frosted glass** (TV, phone; commit `feat(ui): frost glass panels over the backdrop`):
  every glass surface takes its fill from `Modifier.glassFill` (core:ui `GlassFrost.kt`, values in
  `CinemaGlass`). Phone on Android 12+: the Haze library (2.1.0) blurs live; the bottom bar, the
  sheets and the dialogs frost the screen under them (the nav host is the one Haze source; tint at
  most 0.6 opaque on the bar, 0.7 on sheets and dialogs so secondary text keeps 4.5:1). Phone on Android 9 to 11 and TV on every version: the still-image method, our own
  code. When the backdrop image changes (300 ms debounce, cancelled by a newer one), a 400 px copy
  in the backdrop's shape is cut at the centre, its contrast lowered to 0.82 and stack-blurred once
  on `Dispatchers.Default`; each panel draws the slice under its bounds. Before Android 12 the same
  image is the backdrop's wash. Panels over video keep the tint (`overVideo`). The theme's glass
  colour and edge stay; FrostTintContrastTest checks 4.5:1 in every theme. Limit: the still image
  frosts the backdrop, not a list under a panel.
- **Frosted glass on more TV surfaces** (TV; commit `feat(tv): frost the rail, card strips and
  detail panels`): done 2026-12-02. The open navigation rail, the text strip of each Home shelf
  card and the detail pages' info panel are frosted glass; the detail art is the backdrop there.
  The still-image tint is at most 0.6 opaque; each panel makes the image's colours 2.2 times as
  strong and dims it (dark themes keep 0.45 of each channel, light themes 0.4 of its distance from
  white), so secondary text keeps 4.5:1 and the backdrop's wash keeps its look (commits
  `feat(tv): dim the frost image, not the tint` and `feat(ui): stronger colours in the frost`).
  Screens without a backdrop image, banners and panels over video stay plain.

## Not picked yet

| Idea | App | Size | What it is |
|---|---|---|---|
| Quality badges on the live preview | Phone (TV too) | Small | "1080p · 30 FPS" at the top right of the preview, from the stream's real format |
| Resume chip | Phone (TV too) | Small to medium | A chip at the top of Home with the last title or channel watched; one tap plays it again |
| Tags in channel names as chips | TV, phone | Medium | Tags at the end of channel names (RAW, 60FPS, 4K, FHD, GOLD) shown as small chips; the name gets shorter |
| Chart rank on Home's top title | TV, phone | Small | "#3 in Trending · Films" above the title that Home shows large, from the TMDB charts already read |
| "All versions" on a title | TV, phone | Medium | A button with the number of copies of a title across sources ("All versions 3"), to pick one |
| Counts beside Settings sections | TV | Small | The number of items in each Settings section, and the number of entries beside Logs |
| Pin a setting to a quick list | TV | Medium | Hold OK on a Settings row to put it in a short list at the top |

## Not proposed

- Poster grids for films, shows and episodes: declined before; do not propose.
- Multiview (several channels at once): declined before.
- Recording and downloads: large, and not asked for.
- Weather beside the clock: needs the location and an outside service.
