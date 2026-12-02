# Future UI enhancements

**Status:** Ideas, not planned (2026-12-01). Each one needs a user decision before a plan.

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
| Accent colour picker | TV, phone | Small | An "Accent Colour" row in each profile's look, with about 8 preset swatches that replace the theme's accent; the text on the accent follows (white or black). Today each of the 15 themes has one fixed accent |
| Real frosted glass | Phone | Medium | `GlassPanel` blurs only its own flat fill, so it shows a tint, not glass. Blur what is behind it (player controls, bottom bar, sheets) with the Haze library. Android 12+ only; Android 9–11 keep the tint. Not on TV: the Shields run Android 11, and the blur costs GPU time on TV boxes |

## Not proposed

- Poster grids for films, shows and episodes: declined before; do not propose.
- Multiview (several channels at once): declined before.
- Recording and downloads: large, and not asked for.
- Weather beside the clock: needs the location and an outside service.
