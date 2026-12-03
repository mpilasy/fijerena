# mpv engine

**Status:** Planned and saved 2026-12-02. Do not start (user, 2026-12-02). Open decisions MPV-D1 to MPV-D7.

## Goal

A second player engine, mpv (libmpv), that we build ourselves from source, next to Media3
ExoPlayer. When ExoPlayer cannot play a film, an episode or a channel well enough, the app plays
it with mpv, as Product X does. Everything else in the app (Continue Watching, resume points, track
memory, live sync, PiP, the TV and phone player screens) keeps working with either engine.

## Why

- **Mobile data (2026-12-02):** on an IPv6-only mobile carrier, a film or episode from a provider came in at a flat
  1.1 to 1.4 Mbps in our app, under its bitrate. On the same phone, network and file, Product X's
  ExoPlayer engine also stalled and Product X fell back to its mpv engine, which buffered 120 s.
  Jellyfin, Wi-Fi and Ethernet were fast in our app.
- **What we tried first:** the film request now equals Product X's header for header (released
  2026-12-03), and a bare IPv4 address now goes through the carrier's NAT64 (released
  2026-12-03; live channels next). If these fix mobile data, this plan is still useful (formats
  and streams ExoPlayer cannot play) but no longer urgent.
- **An engine is a known fix:** Product X's fallback works on the user's phone today.

## What we build on

- **mpv-android** (MIT licence): its `buildscripts` build FFmpeg, mbedTLS, dav1d, libass,
  FreeType, FriBidi, HarfBuzz, libplacebo and mpv for Android, and its `MPVLib` JNI binding is the
  usual way an Android app drives libmpv.
- **Product X** (GPLv3, as Fijerena): a working ExoPlayer-plus-mpv app. Its player core
  (`player-core`: `Product XPlayer`, `MpvLoadOptions`, the fallback rules) shows the options, the
  fallback triggers and the problems already solved. We may reuse its code with its notices; we
  build libmpv ourselves and do not take its binaries.
- **Media3 `SimpleBasePlayer`:** a base class that makes any engine look like a Media3 `Player`.
  The media session, PiP, the notification and most of our player code then work with mpv
  unchanged.

## Licence

mpv is GPLv2 or later (LGPL when built with `-Dgpl=false`); FFmpeg built with `--enable-gpl
--enable-version3` is GPLv3. Fijerena is GPLv3, so a GPL build is allowed. The app keeps the
notices of each library (Settings → About → Licences) and the build scripts are public in this
repository, so anyone can build the same libraries.

## Phases

| Phase | What | Size | Risk |
|---|---|---|---|
| 1 | **Build libmpv ourselves.** Build scripts in `tools/libmpv/` (based on mpv-android's), every library version pinned. A GitHub Actions workflow builds the libraries for each CPU type (MPV-D3) and publishes them as an AAR with a fixed version (MPV-D4). A local build gives the same files. Licence notices added. | 1 day | Medium: native build tool chains |
| 2 | **Engine core.** A new module `:core:mpv`: the JNI binding (from `MPVLib`), the engine's start and end, the video surface, commands (load, play, pause, seek, stop), the properties it reports (position, duration, paused for cache, cache duration, track list, video size, errors), and the stream options (network timeout, reconnect, cache size, User-Agent and other headers). Unit tests for the option and state mapping. | 1–2 days | Medium |
| 3 | **Media3 adapter.** `MpvPlayer : SimpleBasePlayer`: Media3 states and events from mpv's, tracks as Media3 `Tracks`, track choice through `TrackSelectionParameters`. The media session, PiP and the notification take it as they take ExoPlayer. | 2 days | Medium: state edge cases (buffering, end, errors) |
| 4 | **Service integration and fallback.** `StreamingPlaybackService` holds one engine at a time and swaps engines at a position. The fallback rules (MPV-D1): ExoPlayer fails to open, stalls for N seconds with data too slow for the stream, or reports a format it cannot play → the same stream on mpv at the same position. The engine in use shows in Stats for Nerds. | 1–2 days | High: the service is about 2,800 lines built around ExoPlayer |
| 5 | **Feature parity.** Resume points, Continue Watching, track memory (Xtream and Jellyfin, synced), subtitles (text through mpv; image subtitles), Stats for Nerds lines from mpv's properties, the slow-connection notice, TV preview rules, PiP. Known gaps listed in Settings help: night audio (MPV-D6), automatic frame rate on TV. | 1–2 days | Medium |
| 6 | **Live channels** (MPV-D2): live TS and HLS on mpv, reconnect and the live edge. | 1 day | Medium |
| 7 | **Checks and release.** TV and phone emulators (x86 and x86_64 libraries), the real TVs, the Xperia and the user's phone on mobile data; APK size check; release notes. | 1 day | Low |

About 8 to 11 days in all, phases 1 to 7.

## Sizes

- **Today:** release APKs are 25.9 MB (phone) and 23.4 MB (TV), each with arm64-v8a and
  armeabi-v7a.
- **libmpv and its FFmpeg:** about 22 MB per CPU type before compression (Product X's arm64-v8a
  build), about 9 to 10 MB compressed in an APK. With two CPU types in one APK: about +20 MB, so
  about 45 MB. With one APK per CPU type (MPV-D5): about +10 MB each.
- The app already holds a small FFmpeg for audio decoding (Jellyfin's `media3-ffmpeg-decoder`).
  Sharing one FFmpeg is possible later; not in this plan.

## Decisions

| Id | Question | Options | Recommendation |
|---|---|---|---|
| MPV-D1 | When does mpv play? | (a) fallback only, automatic, as Product X; (b) a setting per device: Auto / ExoPlayer / mpv; (c) mpv first on mobile data | **(a) and (b):** Auto by default; the setting for a Nerd, so a stream can be compared on both engines |
| MPV-D2 | Which streams? | (a) films and episodes first, live later; (b) all from the start | **(a):** films and episodes are where the problem is clear; live in Phase 6 |
| MPV-D3 | Which CPU types? | arm64-v8a, armeabi-v7a (old TVs), x86_64 and x86 (emulators only, debug builds) | **All four**, the emulator ones in debug builds only |
| MPV-D4 | Where are the built libraries kept? | (a) an AAR in this repository's GitHub releases or Packages; (b) built in every app build (slow: about 30 to 60 min) | **(a):** built once per version by a manual workflow, the app pins the version |
| MPV-D5 | One APK or one per CPU type? | (a) one APK for both arm types (about 45 MB); (b) one per CPU type (about 35 MB each); Obtainium picks by CPU type | **(b)** if Obtainium on every device picks the right one; else (a) |
| MPV-D6 | Night audio on mpv | (a) not on mpv at first (a note shows); (b) mpv's own audio filters (`acompressor`, `dynaudnorm`) | **(a)** first, (b) as a follow-up |
| MPV-D7 | What decides "too slow" for the fallback | (a) the slow-connection rule we have (data below the stream's bitrate for N s while buffering); (b) a fixed wait (for example 10 s of buffering) | **(a)**, with (b) as the limit when the bitrate is unknown |

## Not in this plan

- Replacing ExoPlayer. ExoPlayer stays the first engine: the TV preview, night audio, automatic
  frame rate and image subtitles are built on it.
- Multiview and other features that Product X builds on its engines.
- One shared FFmpeg for both engines.

## Progress

| Phase | Status |
|---|---|
| Proof of concept | In progress 2026-12-03 (user go-ahead for a test only): prebuilt libmpv 1.1.0 (`dev.jdtech.mpv`), phone debug and beta, "mpv test" icon that plays the last film. Answers one question: is mpv fast on mobile data? Not the Phase 1 build from source. |
| 1–7 | Not started |
