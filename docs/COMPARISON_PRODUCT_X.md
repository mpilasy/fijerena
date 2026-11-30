# Comparison: Fijerena and Product X

This document compares Fijerena with [Product X](https://github.com/ahXN00/Product X) (`ahXN00/Product X`), an open-source IPTV application for Android TV and Android mobile devices.

---

## 1. Overview (BLUF)

**Bottom Line Up Front:**
* **Product X** focuses on playback flexibility, hardware versatility, and offline use. Its primary features include dual playback engines (`libmpv` + `ExoPlayer`), 4-channel multiview, stream recording (PVR), offline downloads, Stalker/Ministra portal support, and 26+ interface languages.
* **Fijerena** ([README.md](../README.md)) focuses on household media integration, automated content tracking, and cross-device synchronization. Its primary features include native Jellyfin server integration, an ESPN sports tracking engine with multi-source channel matching, TMDB wishlist tracking with provider availability alerts, background new episode checks, a self-hosted end-to-end encrypted live sync server, phone-to-TV casting ("Send to TV"), remote playback stop, cross-device PIN entry ("Use my phone"), and role-based profiles (Admin, Child, Nerd).

---

## 2. Feature Matrix

| Feature Area | Product X (`ahXN00/Product X`) | Fijerena (`mpilasy/fijerena`) |
| :--- | :--- | :--- |
| **Media Player Core** | Dual-engine: `libmpv` (FFmpeg) + `ExoPlayer` (Media3) | Unified: AndroidX `Media3` (ExoPlayer) + Jellyfin FFmpeg decoder |
| **Multiview** | Yes (up to 4 channels simultaneously) | No (single-stream preview and full-screen) |
| **Offline Downloads** | Yes (movies and episodes to local storage) | No (streaming only) |
| **Stream Recording (PVR)** | Yes (records live streams to local storage) | No (catch-up replay only) |
| **Supported Sources** | Xtream Codes, M3U/M3U8 playlists, Stalker/Ministra portals | Xtream IPTV, Jellyfin, Remote M3U (SMB/Local in debug builds) |
| **Jellyfin Integration** | None (third-party forks only) | Native (movies, series, Quick Connect, server-side search, progress sync) |
| **Sports Tracking** | Standings tables, scores, match calendar, channel locator | ESPN API match tracking, live scores, calendar export, game reminders |
| **Sports League Tables** | Yes (Points, OTL, PCT, GB sport-specific tables) | No (fixtures and results only) |
| **Game Reminders & Alerts** | No | Yes (TV banner overlays, phone notifications, team-wide subscriptions) |
| **Content Discovery & Wishlist** | None | TMDB Wishlist with automated provider availability alerts |
| **New Episode Detection** | None | Yes (background checks on followed shows with Home row alerts) |
| **Multi-Device Synchronization** | Local Wi-Fi sync / file backup | Self-hosted E2E encrypted sync server (`server/`, Cloudflare or Docker) |
| **Cross-Device Interactivity** | None | Send to TV, Remote Stop, Now Playing status across devices |
| **Remote PIN Entry** | None | "Use my phone" sends PIN requests to phone to protect TV screen |
| **Profiles & Access Control** | Profiles with PIN lock and basic Kids mode | Role hierarchy (Admin, Child, Nerd) with 5-list Parental Controls engine |
| **Source Aggregation** | Independent source selection | Merged catalog browsing with cross-variant watch deduplication |
| **Multi-Account Load Balancing** | No | Yes (checks open streams per login on Xtream panels) |
| **Audio Processing** | 150% software volume boost | Night Audio DSP (compressor, limiter, 2 kHz speech presence lift) |
| **Remote Key Customization** | Custom remote key re-mapping | Fixed keys; temporary key-event diagnostic log overlay |
| **Theming & Design** | Accent colors, frosted glass styling | Look & Feel engine (`UiStyle`) + Theme palettes (`CinemaTheme`) |
| **Operating System Support** | Android TV, Google TV, Amazon Fire OS | Android 11+ (`minSdk 30`); no support for Fire OS 7 or older |
| **Interface Languages** | 26 languages + Right-to-Left (RTL) layout | English, French, Malagasy |

---

## 3. Sports Tracking Comparison

Both applications provide dedicated sports sections that connect external fixture schedules with IPTV channel broadcasts. Their architectures emphasize different user needs:

```
+-------------------------------------------------------------------------------+
| SPORTS TRACKING ARCHITECTURE                                                  |
+------------------------------------+------------------------------------------+
| Product X                              | Fijerena                                 |
+------------------------------------+------------------------------------------+
| - 3-Tab UI: Scores/Calendar/Leagues| - Dedicated TV Rail & Mobile Bottom Bar  |
| - League Standings (Points, OTL)   | - ESPN Public API Integration            |
| - Configurable Poll Rate (30-120s) | - Multi-Source Channel Heuristics        |
| - Manual Sport/League Reordering   | - E2E Encrypted Followed Teams Sync      |
| - Guide Channel Matching           | - TV Overlay Banners & Phone Reminders   |
|                                    | - System Calendar Export                 |
|                                    | - Role Protection (Hidden for Kids)      |
+------------------------------------+------------------------------------------+
```

### What Product X Sports Tracking Provides
* **League Standings Tables:** Product X provides a dedicated **Leagues** tab with standings tables tailored to each sport type:
  * Football/Soccer: Points, Goal Difference, Matches Played.
  * Ice Hockey: Overtime Losses (OTL), Points.
  * Basketball & Baseball: Win Percentage (PCT), Games Behind (GB).
* **Section Layout:** Features a three-tab structure: **Scores | Calendar | Leagues**, with double-row filters (`Sports` / `★ My teams` on top, league selections below).
* **Configurable Refresh Cycles:** Users configure live score refresh rates (30 to 120 seconds) and background data rebuild intervals (1, 2, 4, 8 hours, on startup, or manual).
* **Custom League Order:** Users reorder sports and leagues by holding the `OK` button on remote controls.

### What Fijerena Sports Tracking Provides
* **End-to-End Encrypted Synchronization:** Followed teams and leagues synchronize across all household devices in real time via Fijerena's sync server ([docs/FEATURES.md#sports](FEATURES.md#sports)).
* **Game Reminders & TV Alert Banners:** Users set alerts before game start times. Phones receive push notifications; active TVs display an interactive overlay banner with options to tune immediately or dismiss ([docs/FEATURES.md#reminders](FEATURES.md#reminders)).
* **Team-Wide Subscriptions:** A single toggle ("Remind me of every game") subscribes the device to all upcoming fixtures for a team.
* **System Calendar Export:** Users export upcoming games directly into device calendar applications via "Add to calendar".
* **Multi-Source Matcher Heuristics:** Fijerena scans all active Xtream sources using three matching strategies:
  1. *In the guide:* Matches program titles from the indexed XMLTV EPG.
  2. *Event channel:* Parses PPV channel strings, team names, and time-zone stamps (GMT, CET, ET).
  3. *On ESPN:* Matches known broadcaster names.
* **Role Restrictions:** Admins can disable the sports feature globally, and child profiles cannot view sports content.

---

## 4. Playback and Media Engine

### Product X
* **Dual Playback Engine:**
  * Uses **ExoPlayer (Media3)** for live TV channels to minimize tuning latency.
  * Uses **libmpv (FFmpeg)** for VOD films and television series to maximize audio/video codec and subtitle format compatibility.
  * Supports automatic fallback and per-channel engine overrides.
* **Multiview:** Renders up to 4 live streams concurrently in a grid layout. The user toggles active audio across the playing tiles.
* **Stream Recording (PVR):** Records live IPTV broadcasts directly to device storage.
* **Volume Amplification:** Includes a software volume boost up to 150%.
* **Archive Catch-Up Navigation:** Features "Go back to...", allowing users to seek backward on archive-enabled channels without an active EPG.

### Fijerena
* **Unified Media3 Engine:** Uses a single AndroidX Media3 player architecture supplemented by the Jellyfin FFmpeg software audio/video decoder extension ([CONTRIBUTING.md#tech-stack](../CONTRIBUTING.md#tech-stack)).
* **Night Audio DSP:** Integrates `NightAudioProcessor` directly into the Media3 pipeline:
  * Dynamic compressor and limiter set at −1 dBFS.
  * +3 dB speech presence boost centered around 2 kHz.
  * Center-channel level boost for 5.1/7.1 audio tracks ([docs/FEATURES.md#night-audio](FEATURES.md#night-audio)).
* **Multi-Login Xtream Load Balancing:** When an Xtream source contains multiple logins, Fijerena queries open connection counts concurrently and routes new streams to an idle account ([docs/FEATURES.md#shared-logins-xtream](FEATURES.md#shared-logins-xtream)).
* **Seamless State Transitions:** Shared background service architecture maintains active playback when transitioning between browsing list previews and full-screen playback.
* **Auto Frame Rate Matching:** Matches display refresh rates (23.976, 24, 50, 59.94, 60 Hz) on supported Android TV hardware ([docs/FEATURES.md#match-frame-rate-tv](FEATURES.md#match-frame-rate-tv)).
* **Deep Diagnostics (Stats for Nerds):** Displays connection keep-up warnings, network throughput, dropped frame rates, heap usage, and garbage collection metrics ([docs/FEATURES.md#stats-for-nerds](FEATURES.md#stats-for-nerds)).

---

## 5. Sources, Catalogs, and Metadata

### Product X
* **Supported Protocols:** Xtream Codes API, M3U/M3U8 playlists (remote URL and local storage files), and Stalker/Ministra portals (portal URL + MAC address).
* **Source Management:** Individual playlist switching; users switch between distinct provider libraries.
* **Local Phone Pairing:** Enables source configuration on TV via a direct local Wi-Fi QR code pairing flow.

### Fijerena
* **Supported Protocols:** Xtream Codes API, Remote M3U playlists, and native Jellyfin servers (with SMB and local file playback in debug builds) ([docs/FEATURES.md#sources](FEATURES.md#sources)).
* **Native Jellyfin Integration:** Full support for personal media libraries, server-side search, progress synchronization, and Quick Connect authentication.
* **Multi-Source Unified Catalog:** Merges categories and media entries from multiple Xtream sources into a unified browsing view with provider badges ([docs/FEATURES.md#browsing-across-sources](FEATURES.md#browsing-across-sources)).
* **Cross-Variant Deduplication:** Watching a movie or show on one provider marks duplicate copies on other providers as watched using shared TMDB IDs ([docs/FEATURES.md#watch-state](FEATURES.md#watch-state)).
* **TMDB Wishlist ("Wanted Titles"):** Tracks wanted titles that providers do not currently host. Automatically notifies the user when an Xtream source adds a wishlisted title ([docs/FEATURES.md#wishlist](FEATURES.md#wishlist)).
* **Automated New Episode Detection:** Background sync workers (`NewEpisodeCheck`) monitor followed series and surface newly available episodes on the Home screen ([docs/FEATURES.md#new-episodes](FEATURES.md#new-episodes)).
* **Cast & Person Filmographies:** Displays complete actor and director filmographies filtered to content available in the user's active providers, along with episode guest appearance sheets ([docs/FEATURES.md#cast-and-people](FEATURES.md#cast-and-people)).

---

## 6. Multi-Device Ecosystem and Synchronization

### Product X
* **Sync Topology:** Peer-to-peer over local Wi-Fi.
* **Data Migration:** Single-file backup and restore for profiles, playlists, and preferences.
* **Remote Control:** Source entry via local Wi-Fi pairing.

### Fijerena
* **Sync Server Infrastructure:** Includes a dedicated self-hosted sync server ([server/README.md](../server/README.md)) deployable on Cloudflare Workers or Docker.
* **Zero-Knowledge Encryption:** Encrypts all synced data (profiles, sources, watch history, favorites, content filters, and settings) on the client before network transmission.
* **Interactive Device Actions:**
  * **Send to TV:** Casts any live channel, film, or TV episode from mobile to a TV in the sync group ([docs/FEATURES.md#live-sync](FEATURES.md#live-sync)).
  * **Remote Stop:** Phone devices monitor and remotely terminate playback on active household TVs.
  * **Now Playing:** Displays current playback title, position, and active profile across all group devices.
  * **Cross-Device Phone PIN Entry:** Redirects TV PIN prompts to the user's phone, keeping the PIN hidden from observers in the room ([docs/FEATURES.md#profiles](FEATURES.md#profiles)).
  * **Synchronized Device Diagnostics:** Transmits crash summaries, ANR counts, and server error statistics across devices for Nerd profiles ([docs/FEATURES.md#live-sync](FEATURES.md#live-sync)).

---

## 7. Profiles and Access Control

### Product X
* Multi-profile management with independent favorites and watch history.
* Optional PIN protection on individual profiles.
* Basic Kids Mode and category hiding.

### Fijerena
* **Role Hierarchy:** Profiles possess distinct role capabilities:
  * **Admin:** Manages household configurations, sources, parental lists, and global device preferences ([docs/FEATURES.md#profiles](FEATURES.md#profiles)).
  * **Child:** Enforces a dedicated Kids' Home interface (scaled cards, locked exits, restricted search) governed by a 5-list keyword filtering engine:
    1. *Kids' Categories*
    2. *Kids' Film Categories*
    3. *Adult Categories*
    4. *Hidden Titles*
    5. *Exceptions* (e.g., family-friendly anime) ([docs/FEATURES.md#parental-controls](FEATURES.md#parental-controls)).
  * **Nerd ("Mahay"):** Unlocks stream telemetry, source badges, and raw error traces without granting administrative privileges.
* **Cross-Device PIN Authentication:** Solves on-screen PIN visibility issues by routing TV authentication requests to paired phones.

---

## 8. Platform Support and Hardware Targets

### Product X
* **Target Platforms:** Android TV, Google TV, and Amazon Fire OS devices (Fire TV sticks, cubes).
* **Architecture:** Split into modular repositories (`ahXN00/Product X`, `ahXN00/Product X_Core`, `ahXN00/Product X_Mobile`, `ahXN00/Product X_libmpv`).

### Fijerena
* **Target Platforms:** NVIDIA Shield, Chromecast with Google TV, Sony Bravia Android TVs, and Android mobile/tablet devices ([CONTRIBUTING.md#project-overview](../CONTRIBUTING.md#project-overview)).
* **Strict Requirements:** Requires Android 11 or later (`minSdk 30`, `targetSdk 35`, `compileSdk 37`). Does not support older Fire OS 7 devices or legacy Android 9/10 TV boxes.
* **Monorepo Architecture:** Single unified repository containing TV (`:tv`), mobile (`:mobile`), shared core libraries (`:core:player`, `:core:network`, `:core:ui`), and the sync server (`server/`).
