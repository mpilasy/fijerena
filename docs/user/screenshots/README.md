# Screenshots

Six screens of each app, in English, from the 2026-12-01 build (0.9.20261201164150 plus the Settings
search follow-up).

| | TV (1280×720) | Phone (540×1080) |
|---|---|---|
| Home | [tv/01-home.png](tv/01-home.png) | [phone/01-home.png](phone/01-home.png) |
| Live TV | [tv/02-live-tv.png](tv/02-live-tv.png) | [phone/02-live-tv.png](phone/02-live-tv.png) |
| Films | [tv/03-films.png](tv/03-films.png) | [phone/03-films.png](phone/03-films.png) |
| A film's page | [tv/04-film-details.png](tv/04-film-details.png) | [phone/04-film-details.png](phone/04-film-details.png) |
| TV Guide | [tv/05-tv-guide.png](tv/05-tv-guide.png) | [phone/05-tv-guide.png](phone/05-tv-guide.png) |
| Search in Settings | [tv/06-settings-search.png](tv/06-settings-search.png) | [phone/06-settings-search.png](phone/06-settings-search.png) |

## What They Show

Made-up content only: no real provider, channel, film, logo or poster, and no household data.

- **Source:** the fake Xtream panel in `tools/fake-xtream/server.py`, started with
  `--art --showcase --live-file <clip.ts> --film-mbps 80 --film-file <clip.ts>`. `--art` draws the
  logos, posters and backdrops; `--showcase` gives neutral names, stories and programme titles. The
  live picture is a test card.
- **Devices:** the `TV_API28` (Android TV 9) and `Phone_API28` (Android 9) emulators, debug build,
  Show Clock on, TMDB Charts off, one profile. The Settings search on TV comes from the household TV
  emulator (Admin profile).

## Making Them Again

1. Start the fake panel as above on a free port, and add it as the only source (user `test`,
   password `test`; from an emulator the host is `10.0.2.2`).
2. Play a film for half a minute and two or three channels for more than 10 s each, so Home has
   Continue Watching and Recent Channels.
3. Capture with `adb exec-out screencap -p`, then resize to the sizes above. Keep full colour (no
   palette reduction: it shifts the theme colours and bands the gradients).
