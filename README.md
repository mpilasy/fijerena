# Fijerena

<div align="center">

<img src="code/core/ui/src/main/res/drawable-xxxhdpi/app_logo.png" alt="Fijerena logo" width="160">

**Watch Live TV, films and TV shows from your own sources, on your Android TV and your phone.**

Free and open source. The app has no ads and no tracking, and you need no account.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Android 9+](https://img.shields.io/badge/Android-9+-green.svg)](#will-it-run-on-my-device)
[![Latest release](https://img.shields.io/github/v/release/mpilasy/fijerena)](https://github.com/mpilasy/fijerena/releases/latest)

</div>

---

## What You Get

- Live TV with a guide. You browse the channels while one channel plays beside the list. You see
  what is on now and next, and you can search the guide.
- Films and TV shows, with Continue Watching and Up Next. Playback resumes where you stopped.
  Posters and details come from TMDB when you add your own free TMDB key.
- A TV app made for the remote and a phone app made for touch. Both come from the same project and
  work the same way.
- Profiles for the household. Each profile has its own favourites, history and filters, and an
  optional PIN.
- Sports. You follow teams and leagues and see their next games and results. The app finds the
  channels that show a game and reminds you before the game starts.
- Optional live sync. It keeps profiles, favourites and progress the same on all your devices. The
  data is end-to-end encrypted and goes through a sync server that you host yourself.
- Send to TV. You pick a film, an episode or a channel on your phone, and it plays on your TV.
- The app is in English, French and Malagasy. Each profile has its own colour theme and look.

## Screenshots

| TV | Phone |
|---|---|
| <img src="docs/user/screenshots/tv/02-live-tv.png" alt="Live TV on a TV: the channel plays beside the list, with the time left of each programme" width="480"> | <img src="docs/user/screenshots/phone/02-live-tv.png" alt="Live TV on a phone: the channel plays above the list" width="200"> |
| <img src="docs/user/screenshots/tv/05-tv-guide.png" alt="The TV Guide on a TV" width="480"> | <img src="docs/user/screenshots/phone/01-home.png" alt="Home on a phone: Continue Watching and Recent Channels" width="200"> |

More in [docs/user/screenshots](docs/user/screenshots/README.md). They show a made-up test source: the app
comes with no channels or films of its own.

## Before You Start: Bring Your Own Source

**Fijerena does not provide or host any content.** It comes with no channels, playlists, films or
subscriptions, and it does not recommend any. You need one of these:

- A Jellyfin server, for films and TV shows.
- An IPTV service that you have the right to use, with an Xtream Codes login or an M3U playlist
  link. An Xtream Codes login gives Live TV, films, TV shows and the guide.
- A network share (SMB), such as a home NAS, that holds your own video files. You need its host
  and share name, and a login if the share asks for one.
- On a phone: video folders, and an optional M3U file, on the phone itself (**Local media**). They
  stay on that phone.

You alone are responsible for the sources you add. See [Terms of Use](#terms-of-use).

## Get the App

There are two apps: the TV app for a TV or a TV box, and the phone app for a phone.

Obtainium installs each release as soon as it is on GitHub, and tells you when there is an update.
The badges add the app with an APK filter, so Obtainium picks the right APK and does not ask.

<table>
  <tr>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522org.njarasoa.fijerena.mobile%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fmpilasy%252Ffijerena%2522%252C%2522author%2522%253A%2522mpilasy%2522%252C%2522name%2522%253A%2522Fijerena%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522fijerena-phone%255C%2522%257D%2522%257D"><img src="code/core/ui/src/main/res/drawable-nodpi/badge_obtainium.png" alt="Get the phone app on Obtainium" height="80"></a><br><b>Phone App</b></td>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522org.njarasoa.fijerena%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fmpilasy%252Ffijerena%2522%252C%2522author%2522%253A%2522mpilasy%2522%252C%2522name%2522%253A%2522Fijerena%2520TV%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522fijerena-tv%255C%2522%257D%2522%257D"><img src="code/core/ui/src/main/res/drawable-nodpi/badge_obtainium.png" alt="Get the TV app on Obtainium" height="80"></a><br><b>TV App</b></td>
  </tr>
</table>

On a TV, install [Obtainium](https://github.com/ImranR98/Obtainium) and add the app by hand:
**Add App**, the address `https://github.com/mpilasy/fijerena`, and `fijerena-tv` in **APK
filter**.

To install from GitHub, download the APK from the latest release and open it. Android asks you to
allow your browser or file manager to install apps.

<a href="https://github.com/mpilasy/fijerena/releases/latest"><img src="code/core/ui/src/main/res/drawable-nodpi/badge_github.png" alt="Get it on GitHub" height="80"></a>

Each [GitHub release](https://github.com/mpilasy/fijerena/releases) has two APKs:

| App | APK file | App ID |
|---|---|---|
| Phone app, for touch | `fijerena-phone-<version>.apk` | `org.njarasoa.fijerena.mobile` |
| TV app, for the remote | `fijerena-tv-<version>.apk` | `org.njarasoa.fijerena` |

The two apps have different app IDs, so one device can have both. On a TV, a downloader app or a
file manager that opens the APK from a USB stick or a network folder is often the easiest way.

An F-Droid release is planned from version 1.0.

Settings → About → About Fijerena has the same badges, with QR codes, to pass the app to another
person.

## Getting Started

1. Open Fijerena. The first time, it opens **Add Source**.
2. Choose the type: **Xtream IPTV**, **Jellyfin**, **Remote M3U**, **Network share (SMB)** or, on a
   phone, **Local media**. Then enter the address and the login from your provider, or the host of
   your share, or pick the folders on the phone. The app checks the login before it saves the source.
3. Wait a moment while the app loads your channels, films and shows. A large guide can take a few
   minutes the first time.
4. Watch. On TV, use the arrow keys and OK. On the phone, tap.

The [User Guide](docs/user/USER_GUIDE.md) shows how to start. The
[feature reference](docs/user/FEATURES.md) shows the rest: profiles, the guide, sports, live sync,
Send to TV and backups.

## Will It Run on My Device?

| | Minimum | Recommended |
|---|---|---|
| **Android** | 9 (TV and phone) | |
| **Memory** | 1.5 GB | 2 GB. 3 GB or more for a large guide or catalogue |
| **Free storage** | 1.5 GB | 3 GB or more |
| **Network** | Wi-Fi 5 for HD | Ethernet or Wi-Fi 6 for 4K |

The app is tested on Android phones, NVIDIA Shield TV and Shield TV Pro, Chromecast with Google TV
HD, and Sony Bravia Android TVs.

The app installs on these devices, but nobody has tested it on them:

- Amazon Fire TV devices on Fire OS 7 (Android 9), such as the Fire TV Cube 2nd and 3rd gen, Fire
  TV Stick 3rd gen and Lite, and Fire TV Stick 4K Max 1st gen.
- TV boxes on Android 9 or 10.

The app does not install on these devices:

- TV boxes on Android 8 or older.
- Fire TV devices on Fire OS 6 or older.
- Fire TV devices on Vega OS. Vega OS is not Android.
- Phones and tablets whose last update is Android 8 or older, such as the Sony Xperia Z4 Tablet on
  its own Android.

With less than 2 GB of memory the app works, but a large guide loads more slowly, and Android
closes the app in the background sooner. A large guide or catalogue is smoother with 3 GB or more.

The app is about 25 MB to download. Your catalogue and guide need from a few hundred MB to more
than 1 GB.

## Privacy

The app has no analytics, no ads and no crash upload, and you need no account with us. Your logins
stay on your device, encrypted. The app connects only to the sources you add, and to TMDB, the
sports services, YouTube, Cloudflare (the speed test) or your DNS over HTTPS service when you use those features. Live sync is optional and uses a sync
server that you set up yourself. The Fijerena project runs no sync server and never gets your sync
data. That data is encrypted end to end. The details are in [PRIVACY.md](PRIVACY.md).

## Terms of Use

Fijerena provides no content and comes with no sources. You alone are responsible for the sources
you add and for making sure that your use of them is legal where you are. The full terms are in
[TERMS.md](docs/user/TERMS.md), and in the app: Settings → About → About Fijerena → Terms of Use.

## Help and More

- [User Guide](docs/user/USER_GUIDE.md): how to start, in plain words.
- [Release notes](RELEASE_NOTES.md): what changed in each version.
- [Feature reference](docs/user/FEATURES.md): every feature in full detail.
- [Comparison](docs/user/COMPARISON_PRODUCT_X.md): Fijerena beside another open-source IPTV app,
  with measured memory and CPU.
- [Fijerena in two minutes](docs/user/PITCH.md): a short description of the app, to explain it to
  another person.
- [Sync server](code/server/README.md): how to host your own live sync server.
- To report a problem or give an idea, [open an issue](https://github.com/mpilasy/fijerena/issues).
- To report a security problem, **do not open an issue**. Report it in private as
  [SECURITY.md](.github/SECURITY.md) says.

## For Developers

To build the apps, run the checks or contribute, see [docs/developer/DEVELOPING.md](docs/developer/DEVELOPING.md),
[CONTRIBUTING.md](CONTRIBUTING.md) and the [documentation index](docs/README.md). Everyone who takes
part follows the [Code of Conduct](.github/CODE_OF_CONDUCT.md).

## License

Copyright © 2026 Orinasa Njarasoa

The Android apps in `code/tv/`, `code/mobile/` and `code/core/` are free software. You can
redistribute and/or modify them under the terms of the GNU General Public License, version 3 or
(at your option) any later version ([GPL-3.0-or-later](LICENSE)). The sync server in `code/server/`
is licensed under the GNU Affero General Public License, version 3 or later
([AGPL-3.0-or-later](code/server/LICENSE)).

The APKs also contain Jellyfin's FFmpeg decoder, which is licensed under the GPL version 3 only.
Thus you can pass on an APK as a whole only under the GPL version 3. The project's own code stays
GPL-3.0-or-later. Settings → About → About Fijerena → Open-Source Licences lists every library in
the APK with its licence. Two of them are FFmpeg, which is inside the decoder and licensed under
LGPL-2.1-or-later, and the Public Suffix List, which OkHttp bundles under MPL-2.0.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without
even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the licences
for details.

### Artwork and Fonts

- The Earth in the app icon and logo is "The Blue Marble", photographed by the crew of Apollo 17
  on 7 December 1972 (NASA photo AS17-148-22727). It is in the public domain as a work of NASA.
  The red/cyan 3D glasses over it were drawn for this project on 2026-10-26 and are licensed with
  the app under GPL-3.0-or-later. The icon and logo files are
  `code/mobile/src/main/res/drawable-*/ic_launcher_foreground.png`, the `ic_launcher*.webp`
  mipmaps of both apps, and `code/core/ui/src/main/res/drawable-*/app_logo.png`.
- The store badges are in `code/core/ui/src/main/res/drawable-nodpi/`. The Obtainium badge,
  `badge_obtainium.png`, is by Imran Remtulla, from [Obtainium](https://github.com/ImranR98/Obtainium),
  licensed under the GPL version 3 only. The GitHub badge, `badge_github.png`, is by Kunzisoft, from
  [Github-badge](https://github.com/Kunzisoft/Github-badge), licensed under CC BY-SA 3.0.
- The Manrope font is `res/font/manrope_variable.ttf` in `code/tv/` and `code/mobile/`. It is
  Copyright 2018 The Manrope Project Authors, licensed under the SIL Open Font License 1.1. The
  licence text is in [licenses/fonts/manrope-OFL.txt](licenses/fonts/manrope-OFL.txt).
- The Look and Feel fonts in `code/core/ui/src/main/res/font/` are Antonio, Barlow, Barlow
  Condensed, IBM Plex Sans, Inter, Klee One, Lexend, Manrope, Nunito, Source Serif 4, Space
  Grotesk and Zen Maru Gothic. Each is licensed under the SIL Open Font License 1.1. The licence
  texts are in [licenses/fonts/](licenses/fonts).

## Acknowledgments

- Jetpack Compose, the declarative UI toolkit.
- Media3, the ExoPlayer playback engine, and Jellyfin's FFmpeg decoder build.
- Ktor, for networking.
- android-youtube-player by Pierfrancesco Soffritti, which plays trailers in the app.
- smbj by Hierynomus, the SMB client library.
- The open-source libraries listed in `code/gradle/libs.versions.toml`.
