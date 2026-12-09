# Buffering and start-up

**Status:** In progress. The start gate, the wait after a stall and the low-memory guard are done
(2026-12-04). The device check ran 2026-12-09 (results below). BUF-8, a longer wait after each
repeated film stall, is built and checked on the XZ2 Compact (2026-12-09); it waits for a release.

## Goal

A film or a channel starts as fast as in Product X, resumes as fast after a stall, and never runs the
app out of memory while it buffers. Nothing here changes how much is buffered ahead on a normal
device.

## Why

On 2026-12-04 the mobile data stall was solved (see the mobile data playback plan, Resolution).
A film then started 1 to 2 seconds later than in Product X. Our start gate was 2.5 s of video. Product X's
mpv has none for films (`cache-pause-initial=no`) and 1 s for live.

## Product X against Fijerena (read from their code and ours, 2026-12-04)

| | Fijerena (before) | Product X |
|---|---|---|
| Film start gate | 2.5 s, Wi-Fi and mobile | none (mpv) |
| Wait after a film stall | 3 s Wi-Fi, 5 s mobile | 1 s |
| Live start gate | 0.5 s Wi-Fi, 2.5 s mobile | 1 s |
| Wait after a live stall | 1 s Wi-Fi, 5 s mobile | 2 s |
| Live buffer | 15–30 s Wi-Fi, 50 s mobile | 8–10 s |
| Film buffer ahead | 30–60 s Wi-Fi, 40–100 s mobile | read-ahead 60 s, cache 120 s on 6 GB+ (30/60 on 3–6 GB, 10/30 below) |
| Memory cap | a quarter of the Java heap, 64–160 MB | 256 / 128 / 48 MiB by device RAM, native memory |
| Sizing | fixed seconds by network type | seconds first; bytes = bitrate × seconds × 1.25 between the tier and a ceiling (96 / 256 / 512 MiB); re-sized after 20 s from the measured bitrate |
| Low memory | none | cache drops to 24 MiB until the next load |

Their tiers use total device RAM (`ActivityManager.MemoryInfo.totalMem`, or a low-RAM flag). Ours
uses the app's Java heap limit. ExoPlayer buffers on the Java heap, so for it the heap is the right
measure.

## Decisions

| Id | Decision | Why |
|---|---|---|
| BUF-1 | Start gate 1 s for films (Wi-Fi and mobile) and for mobile live. Wi-Fi live stays at 0.5 s. | Matches Product X's start; 2.5 s cost 1 to 2 s. |
| BUF-2 | The wait after a stall is halved on all four profiles: film 1.5 s Wi-Fi / 2.5 s mobile, live 0.5 s Wi-Fi / 2.5 s mobile. | Closer to Product X's 1 s and 2 s. |
| BUF-3 | Low-memory guard: after `onTrimMemory` (RUNNING_LOW or worse) the load control reads no further than its minimum buffer until the next load. | ExoPlayer cannot free its buffer; this stops it growing into an out-of-memory kill. Product X does the same for mpv. |
| BUF-4 | Keep the heap-based byte cap. No device-RAM tiers. | The heap is what limits ExoPlayer. |
| BUF-5 | No user "Film buffer" setting. | It adds a knob and no gain now that the stall is fixed. |
| BUF-6 | No bitrate-aware sizing. | Our cap is already a ceiling at heap/4, and the heap blocks raising it. |
| BUF-8 | After each film stall that playback comes back from, the next wait doubles, up to 6 s; a new load, or a stall 2 minutes or more after the last one, starts at the base again. Live is not changed. (User, 2026-12-09.) | The device check: on a slow line a 1.5 s wait gave a stop every few seconds. |
| BUF-7 | The 4K buffer-depth gap stays: a 100 Mbps film buffers 5 to 10 s in ours, about 120 s in mpv's native cache. | Closing it needs a second engine (the mpv engine plan, dropped and archived 2026-12-04). Not worth it for this alone. |

## Progress

| Item | Status |
|---|---|
| BUF-1, BUF-2 | Done 2026-12-04. Not released. |
| BUF-3 | Done 2026-12-04 (`AdaptiveLoadControl.onLowMemory`, called from `FijerenaApplication.onTrimMemory`; tests in `AdaptiveLoadControlTest`). |
| Check BUF-1 and BUF-2 on a phone and a TV | Done 2026-12-09, see Device Check. The start gate is kept. |
| BUF-8 | Built 2026-12-09 (`AdaptiveLoadControl.escalatedRebufferMs`; tests in `AdaptiveLoadControlTest`). Checked on the XZ2 Compact 2026-12-09 (see Device Check). Open: release. |
| A start-up timing line in Stats for Nerds (request sent, first byte, start gate met, first frame) | Offered, not decided. It would show which step costs time. |
| BUF-4 to BUF-7 | Decided: not doing. |

## Device Check (2026-12-09)

Release 2026.12.08.02, darcy (debug, wired) and the Xperia XZ2 Compact (localRelease, Wi-Fi). Times
are from `StartupTiming` in logcat; each run played 60 to 75 s.

| Device | Stream | Picture after | Stops |
|---|---|---|---|
| darcy | Jellyfin film, resumed | 2.1 s | none |
| darcy | bears live channel | 1.9 s | none |
| darcy | bears film | 3.4 s | none |
| darcy | bears film "Madden", not 4K | 1.8 s | none |
| XZ2 | bears film, 4K Dolby Vision | 3.4 s | 5, the first at +2 s |
| XZ2 | bears film "Madden", not 4K | 4.0 s | 3, the first at +7 s |
| XZ2 | Jellyfin MP4 film, resumed | 8.9 s | none |

- The same film played without a stop on darcy, so the start gate is not the cause. The XZ2's Wi-Fi
  reported a 468 Mbps link but downloaded 17 Mbps from the host on the home network and 20 Mbps
  from Cloudflare (the host: 293 Mbps). The phone's Wi-Fi is slower than some bears films.
- On such a line the 1.5 s wait after a stall gave a stop every few seconds. BUF-8 answers that.
- The 8.9 s Jellyfin start: the first byte came after 0.09 s, then about 6.5 s went to the MP4
  index before the decoder started. Not caused by this plan; see DEVELOPING.md → Known Issues.

### BUF-8 on the XZ2 Compact (debug build, profile `test`, 2026-12-09)

"Madden" (bears, 1080p H.264) has 22 E-AC-3 5.1 audio tracks. A progressive MKV must be read whole,
so the phone downloads every track: about 20 Mbps, more than its Wi-Fi gives. ExoPlayer's
`loading` stayed true for the whole run, so the app never paused the download.

| Stop | Wait needed | Stop lasted | Played before the next stop |
|---|---|---|---|
| 1 | 1.5 s | 5.5 s | 1.4 s |
| 2 | 3 s | 41.8 s | 12.8 s |
| 3 | 6 s | 20.3 s | 42.3 s |
| 4 | 6 s | 8.3 s | to the end of the run (6 s+) |

The wait grows as designed and the time played between stops grows with it. The phone cannot
play this file without stops on this Wi-Fi; that is the file and the line, not the app.
