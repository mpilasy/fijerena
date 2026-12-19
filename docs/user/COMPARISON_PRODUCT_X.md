# Fijerena and Product X

Product X is an open-source IPTV app for Android TV, Google TV, Fire OS and phones. It is stronger
on playback options: it has two player engines, multiview, recording and downloads. It also runs
on Android 8 and has 26 languages, so it reaches more devices and people. Fijerena is stronger on
household features: live sync, Jellyfin, sports reminders, a wishlist, new episodes and roles. In
a measured test on 2026-11-30, Fijerena used less memory than Product X and about the same CPU.

Product X is a name for this document only.

## Feature Matrix

| Area | Product X | Fijerena |
|---|---|---|
| Player | Two engines: libmpv (FFmpeg) for films and shows, Media3 (ExoPlayer) for live. A choice for each channel | Media3 (ExoPlayer) with the Jellyfin FFmpeg decoder |
| Multiview | Up to 4 live channels in a grid | No |
| Downloads | Films and episodes to device storage | No: streaming only |
| Recording (PVR) | Live channels to device storage | No: catch-up from the source's archive only |
| Sources | Xtream, M3U/M3U8 (URL or file), Stalker/Ministra portals | Xtream, Jellyfin, Remote M3U, SMB shares, Local media (phone) |
| Jellyfin | No | Yes: films, shows, Quick Connect, local catalogue search, watch progress |
| Sports | Scores, calendar, league tables, channel finder | Team schedules, live scores, reminders, calendar export, channel matching across sources |
| League tables | Yes, by sport (points, OTL, PCT, GB) | No: fixtures and results only |
| Game reminders | No | Yes: TV banner and phone notification. One switch turns on every game of a team |
| Wishlist | No | Yes: tells you when a source adds a title you want |
| New episodes | No | Yes: Home shows new episodes of the shows you follow |
| Sync between devices | Local Wi-Fi sync and a backup file | Self-hosted sync server, end-to-end encrypted (`code/server/`) |
| Between devices | Phone pairs over local Wi-Fi to enter a source | Send to TV, stop a TV from the phone, Now Playing, PIN entry on the phone ("Use my phone") |
| Profiles | Profiles with PIN, a simple kids mode, hidden categories | Roles (Admin, Child, Nerd) and Parental Controls with 5 word lists |
| More than one source | Pick one source at a time | One catalogue across sources. A title watched on one Xtream source shows as watched on the other Xtream sources |
| Logins on one panel | No | Picks a free login when a source has more than one |
| Audio | Volume boost to 150% | Night Audio: compressor, limiter, speech lift at 2 kHz |
| Remote keys | Keys can be changed | Fixed keys |
| Look | Accent colours, frosted glass | Themes, Look and Feel, accent colours, frosted glass |
| Android | Android 8 and later, and Fire OS 7 | Android 9 and later. Fire OS 7 installs but is not tested |
| Languages | 26, with right-to-left layout | English, French, Malagasy |
| Code | Engine, TV app, phone app and libmpv in separate repositories | One repository (`code/`): `tv`, `mobile`, `core:*`, `server/` |

## Resource Use (Measured 2026-11-30)

| Measure | Fijerena (`localRelease`) | Product X |
|---|---|---|
| Memory idle on Home (PSS) | **114 MB** (Java heap 9, native 74) | 151 MB (Java heap 77, native 44) |
| Memory playing live (PSS) | **94 MB** | 101 MB |
| CPU playing live (of 400%) | average 8%, peak 16% | average 7%, peak 12% |
| Guide load (447,894 programmes) | About 7 s. Starts by itself | About 8 s after you confirm "Sync now". Peak 335 MB resident |
| Storage after the sync | 130 MB data, less than 1 MB cache | 226 MB data, of which 105 MB cache |
| APK size (x86_64) | About 29 MB | 42 MB |
| Slow frames, 40 rows scrolled | 2.8% of 686 frames | 38.6% of 114 frames |

Setup:

- Both apps on the same x86_64 Android TV emulator (2 GB of RAM, 4 cores), one at a time.
- The same source for both: `tools/fake-xtream/server.py --scale 3000 --live-file <clip.ts>`. It
  has 3,006 channels, 3,008 films and 447,894 programmes.
- CPU and resident memory: `top` every 3 s during 60 s.
- PSS: one `dumpsys meminfo` at the end. This command forces a garbage collection. **Never poll it
  on a device in use.**
- Slow frames: `dumpsys gfxinfo` while 40 rows scroll.

How to read it:

- Both apps play live channels with Media3, so the playback rows compare like for like.
- The scroll row is a rough sign only. Fijerena's list had the live preview playing beside it.
  Product X's list was plain.
- The peak memory of the guide load was measured for Product X only.
- The numbers come from a fast PC. On a TV stick every row is slower, but the comparison holds.
- A device with too little memory for Fijerena would also be too small for Product X.
