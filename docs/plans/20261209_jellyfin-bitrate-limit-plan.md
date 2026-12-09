# Jellyfin Bitrate Limit

**Status:** Planned 2026-12-09. Open questions JB-Q1 to JB-Q4 wait for the user. Not started.

## Goal

A Jellyfin film starts in a few seconds and plays without stops on a line that is slower than the
file, as on a streaming service: Jellyfin sends a lighter stream when the line needs it, and the
original file when the line is fast enough.

## Why

The app always tells Jellyfin that 140 Mbps is fine (`MaxStreamingBitrate` and `MaxStaticBitrate`
in `JellyfinModels.JellyfinPlaybackInfoRequest` and the device profile in `JellyfinApiService`). So
Jellyfin never transcodes for a slow line and sends every file as it is.

The buffering device check (the buffering plan, 2026-12-09) on the Xperia XZ2 Compact (Wi-Fi, about
22 Mbps):

| Film | File | Picture after | Stops |
|---|---|---|---|
| The Godfather | 4K, 75 Mbps | 15.2 s | 2 in 8 s |
| Inception | MP4, 4.8 Mbps | 8.9 s | none |
| The Princess Bride | 4K MKV | 6.0 s | none |

36 of the library's 596 film files are over 20 Mbps (Dune 99, The Godfather 83, Jurassic Park
63 Mbps). The official Jellyfin apps measure the line before playback and send a limit that fits
it; Jellyfin then transcodes.

## What Is Already There

- The app plays a Jellyfin transcode: `JellyfinMediaProvider` uses `transcodingUrl` (HLS) when
  PlaybackInfo gives one, and records the play method ("DirectPlay", "Transcode", "DirectStream").
- The server (mizara, Jellyfin 12.4.0) has VAAPI: hardware decoding of H.264, HEVC, VP9 and AV1,
  hardware encoding on. Tone mapping is off.

## Design

1. **Measure the line before a Jellyfin film starts.** Jellyfin's own test endpoint,
   `GET /Playback/BitrateTest?Size=<bytes>`, as the official clients do: a first read of 500 KB;
   when it takes less than a second, a second read of 3 MB. About 1 s on a normal line. Keep the
   result for 10 minutes for that source and network type (Wi-Fi, mobile data), so a second film or
   a resume does not test again.
2. **Send the limit.** `MaxStreamingBitrate` (request and device profile) = 70% of the measured
   speed, at most 140 Mbps (as now), at least 1.5 Mbps. `MaxStaticBitrate` gets the same value.
   On a fast line nothing changes: Jellyfin direct-plays every file under the limit.
3. **When the test fails** (time-out, error): send the old 140 Mbps, so the film plays as today.
4. **Stats for Nerds:** the play method line shows the limit sent, for example
   "Transcode (limit 15 Mbps)" or "Direct play (limit 140 Mbps)".
5. **No new setting** (proposed, JB-Q4): "Auto" only, as the small-features rule asks.

## Phases

| Phase | Work | Status |
|---|---|---|
| JB-1 | `JellyfinApiService.bitrateTest()`, the estimator with its 10-minute cache per source and network type; unit tests with a fake server (fast, slow, failed test) | Not started |
| JB-2 | PlaybackInfo and the device profile send the limit; tests that a 75 Mbps source on a 20 Mbps line gets a transcode URL and a 5 Mbps source a direct play | Not started |
| JB-3 | The Nerd line; device check on the XZ2 Compact (profile `test`): The Godfather 4K and Inception, start time and stops; darcy (wired) still direct-plays | Not started |
| JB-4 | Release note (TV, Phone), USER_GUIDE.md if the Nerd line is described there | Not started |

## Open Questions

- **JB-Q1: margin.** 70% of the measured speed (proposed; the official clients use about 70 to
  80%), or another value?
- **JB-Q2: both apps.** TV and phone (proposed, the both-apps rule). A wired TV measures a fast line
  and keeps direct play, so it changes little there.
- **JB-Q3: tone mapping on the server.** With tone mapping off, an HDR film that is transcoded
  looks pale. Turning it on is a homelab change on mizara (Jellyfin → Playback → Tone mapping,
  VAAPI). Proposed: turn it on before JB-3.
- **JB-Q4: a manual setting.** No setting (proposed). The other choice: a "Maximum streaming
  quality" row in Settings → This Device, Auto by default.

## Risks

- **Seeks in a transcode are slower:** Jellyfin starts a new transcode at the new position, about 2
  to 4 s. Accepted: it happens only on a line that could not play the file anyway.
- **One rendition:** a Jellyfin transcode is one HLS stream at one bitrate, not adaptive. If the
  line gets slower during the film, it can still stop. Out of scope; the stall wait of the buffering
  plan (BUF-8) covers it.
- **Data use on mobile data:** the test reads up to 3.5 MB per source and network type every 10
  minutes at most.
- **Server load:** one hardware transcode per slow device. The server has VAAPI.

## Not Here

- Large MP4 indexes (Inception: a 17.6 MB `moov` with 3 audio tracks; a sample of 10 other long MP4
  files had 3 to 7 MB). Not an app change: such a file can be remuxed to MKV in the library.
