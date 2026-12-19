# Jellyfin Bitrate Limit

**Status:** Built 2026-12-09 (JB-1 to JB-4), checked on the XZ2 Compact and darcy, and released in
2026.12.09.02. Open: JB-Q5 (the server's slow transcode start).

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
   when it takes less than a second, a second read of 3 MB. Each read stops after 2 s, and the bytes
   read until then are the sample, so a slow line is measured, not failed. The server rounds the size
   up to a power of two (500 KB → 512 KiB, 3 MB → 4 MiB). Keep the result for 10 minutes for that
   source and network type (Wi-Fi, mobile data), so a second film or a resume does not test again.
   The test runs while the item details load.
   - **A third read on a fast line** (added at the device check): a short read ends before the
     connection reaches full speed. On darcy (wired) the 4 MiB read measured 95 Mbps, the limit was
     66 Mbps, and the 83 Mbps 4K HDR Godfather was transcoded to H.264. From the host: 4 MiB → 78 Mbps,
     16 MiB → 198 Mbps, 32 MiB → 227 Mbps. So when the second read also takes less than a second,
     and not on mobile data, a third read of 10 MB (16 MiB sent), cut at 1 s, sets the limit.
2. **Send the limit.** `MaxStreamingBitrate` (request and device profile) = 70% of the measured
   speed, at most 140 Mbps (as now), at least 1.5 Mbps. `MaxStaticBitrate` gets the same value.
   On a fast line nothing changes: Jellyfin direct-plays every file under the limit.
3. **When the test fails** (time-out, error): send the old 140 Mbps, so the film plays as today.
4. **Stats for Nerds:** the Method line shows the limit sent, before the reasons, so the TV's
   three-line cut keeps it: "Transcode, limit 16 Mbps (VideoCodecNotSupported, …)" or "Direct play,
   limit 140 Mbps". A transcode whose only reason is `ContainerBitrateExceedsLimit` is a transcode,
   not a direct stream (Jellyfin encodes the video again).
5. **No new setting** (JB-Q4): automatic only, as the small-features rule asks.

## Phases

| Phase | Work | Status |
|---|---|---|
| JB-1 | `JellyfinApiService.bitrateTest()`, `JellyfinBitrateEstimator` with its 10-minute cache per source and network type; unit tests (fast, slow, failed test, third read, mobile data) and a local-socket test of the calls | Done 2026-12-09 |
| JB-2 | PlaybackInfo and the device profile send the limit; tests that the request and the profile carry it and that the provider sends the measured limit. The server's answer was checked by hand: with 14 Mbps the 83 Mbps Godfather gets an H.264 transcode at 11.7 + 2.3 Mbps, the 5 Mbps copy a direct play | Done 2026-12-09 |
| JB-3 | The Nerd line; device check (below) | Done 2026-12-09 |
| JB-4 | Release note (TV, Phone). USER_GUIDE.md does not describe the Method line | Done 2026-12-09 |

## Device Check (2026-12-09)

Debug build, profile `test`.

| Device | Line measured | Limit | Film | Method | Picture after | Stops |
|---|---|---|---|---|---|---|
| XZ2 Compact (Wi-Fi) | 18 to 23 Mbps | 12 to 16 Mbps | The Godfather 4K (83 Mbps), resume at 2:02 | Transcode, VAAPI, H.264 9 to 13 Mbps | 11.3 to 12.3 s | none in 40 s (before: 2 in 8 s) |
| XZ2 Compact | same | same | Inception MP4 (4.8 Mbps) | Direct play | 9.4 s (the large `moov`, see Not Here) | none |
| darcy (wired) | 237 Mbps | 140 Mbps | Inception MP4 | Direct play | 1.9 s | none |

With the limit cached, the tap to the first request takes 0.9 s on the XZ2. The rest of the 11 s is
the server: the transcode runs at 90 to 138 fps (VAAPI), but ffmpeg starts with `-analyzeduration
200M -probesize 1G` on a 94 GB remux with 36 streams and reads much of it before the first frame
(JB-Q5).

## Decisions

- **JB-Q1: margin.** 70% of the measured speed (user, 2026-12-09).
- **JB-Q2: both apps.** TV and phone (user, 2026-12-09).
- **JB-Q3: tone mapping on the server.** Not turned on. The homelab services reference says a
  test on 2026-12-06 hung a GPU compute queue ("device wedged"): on AMD Jellyfin tone maps with
  Vulkan. So a transcoded HDR film looks pale (seen on the XZ2). It happens only on a line too slow
  for the file.
- **JB-Q4: a manual setting.** No setting (user, 2026-12-09).

## Open Questions

- **JB-Q5: the server's slow transcode start.** About 10 s before the first transcoded frame of a
  large remux. A lead, not checked: lower ffmpeg's probe size and analyse duration on the server
  (Jellyfin's `FFmpeg:probesize` and `FFmpeg:analyzeduration`, which the Docker image may set as
  `JELLYFIN_FFmpeg__probesize=1G` and `JELLYFIN_FFmpeg__analyzeduration=200M`). A homelab change,
  for the user to decide.

## Risks

- **Seeks in a transcode are slower:** Jellyfin starts a new transcode at the new position, about 2
  to 4 s. Accepted: it happens only on a line that could not play the file anyway.
- **One rendition:** a Jellyfin transcode is one HLS stream at one bitrate, not adaptive. If the
  line gets slower during the film, it can still stop. Out of scope; the stall wait of the buffering
  plan (BUF-8) covers it.
- **Data use:** on mobile data the test reads up to 4.5 MB per source every 10 minutes at most; on
  a fast Wi-Fi or wired line up to 21 MB (the third read).
- **Server load:** one hardware transcode per slow device. The server has VAAPI.

## Not Here

- Large MP4 indexes (Inception: a 17.6 MB `moov` with 3 audio tracks; a sample of 10 other long MP4
  files had 3 to 7 MB). Not an app change: such a file can be remuxed to MKV in the library.
