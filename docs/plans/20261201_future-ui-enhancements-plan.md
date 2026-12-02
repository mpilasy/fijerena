# Future UI enhancements

**Status:** Ideas (2026-12-01). Each one needs a user decision before work starts. Accent colour picker done 2026-12-02; real frosted glass in progress 2026-12-02 (user asked for it, including the still-image method for older Android versions).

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
| Real frosted glass (**in progress 2026-12-02**) | TV, phone | Medium | `GlassPanel` blurs only its own flat fill, so it shows a tint, not glass. Phone: blur what is behind it (player controls, bottom bar, sheets) with the Haze library on Android 12+; on Android 9–11, the still-image method below (frosts the backdrop, not the list passing under the panel). TV: Product X's still-image method, which works on every Android version (the Shields run Android 11) and costs no GPU time per frame. When the backdrop image changes (the poster backdrop on Home and the detail pages), shrink it to about 400 px wide, lower its contrast and blur it once on the CPU (a Kotlin stack blur, off the main thread). Each glass panel then draws the part of that blurred image that is under it, plus the tint. Limit: only the still backdrop frosts; video and moving lists behind a panel do not. Neither method can frost full-screen video: it draws on a SurfaceView, which the app cannot read, so the player controls, Up Next and channel toasts (most glass panels) keep the tint. Glass would show on the TV Settings, source and guide screens, and on the phone bottom bar and sheets over lists |

## Not proposed

- Poster grids for films, shows and episodes: declined before; do not propose.
- Multiview (several channels at once): declined before.
- Recording and downloads: large, and not asked for.
- Weather beside the clock: needs the location and an outside service.
