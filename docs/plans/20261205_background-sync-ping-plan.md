# Background Sync Ping Plan

**Status:** Planned 2026-12-05. BP-D4 (push only) is decided by the user, 2026-12-05; BP-D1 to BP-D3,
BP-D5 (3 hours, BP-Q2) and the "Last synced" line on every row (BP-Q3) are decided too; BP-D1 to BP-D3
and BP-D6 are proposed and wait for the user. All phases are built (2026-12-06); the device walk and the release follow.

## Why

Live Sync is foreground-only: "No background work: a closed app catches up when opened"
(`SyncManager`). So a device that only wakes for its catalogue or EPG job (an `XtreamSyncWorker` run
every 4 h, an `EpgSyncWorker` run every N h) never reaches the server between two openings:

- After an update the Live Sync list keeps the old version. `FijerenaApplication.onCreate` starts
  `SyncManager`, which records the new build with `reportBuild()`, but a push goes out only in the
  foreground.
- The device's other records wait too, but they matter less: they are small and a device that nobody
  uses has few changes.

The user's idea: when a catalogue or EPG job runs, make one cheap sync call. This reverses the
foreground-only rule for this one call. The user asked for it on 2026-12-05.

## The problem inside the idea: "last seen"

The server sets `devices.last_seen` on every authenticated request (`account.ts`, the token lookup),
and the client shows it as "Last seen 3 minutes ago". A background ping would move it every few
hours, so the row would show a machine in a cupboard as seen a minute ago. The user wants "last
seen" to stay the last **human** activity, and wants a second time for the sync.

`lastSeen` also has other readers, which need the **sync** meaning and must not change:

| Reader | Uses `lastSeen` for |
|---|---|
| `SendToTvViewModel` (`OPEN_WITHIN_MS`) | whether a TV is awake enough to take a film |
| `NowPlaying.isCurrent` (`NowPlayingStore`) | whether a "now playing" record is still true |
| `ServerClock` | the server's time of this device's own last call |
| Live Sync list (phone, TV) | the "Last seen" line |

## Decisions

- **BP-D1: two times, two meanings.**
  - **Last active** (shown as "Last seen"): the last time a person used the app on that device.
  - **Last synced** (new line): the server's `lastSeen`, unchanged: the last time that device talked
    to the server for any reason, a ping included.
  - The existing readers in the table keep reading the server's `lastSeen`; only the Live Sync list
    changes its labels.
- **BP-D2: last active travels as an encrypted shared record, not as a server column.**
  A setting record `device_activity:<deviceId>` with `{ lastActiveAt }`, the same way as
  `device_build:<deviceId>`. No server change, so it works on the Cloudflare server and on every
  self-hosted one, and the server never sees it. A build from before this plan reports nothing: its
  row falls back to the server's `lastSeen` for "Last seen" and shows no second line.
  - *Rejected:* a second server column, or a "background" header that the server does not count.
    Both need a server change and a protocol bump, and an old self-hosted server would show the
    wrong time.
- **BP-D3: what counts as human activity.** The app in the foreground: a record is written when
  the app leaves the foreground (its last foreground time) and at the start of a foreground. A
  playing session adds a write at most once every 5 minutes, so a long film keeps the time moving
  and a push of a record is not one per 10 s. A job that wakes the process counts as nothing.
- **BP-D4: the ping pushes, it does not pull (decided by the user, 2026-12-05).** At the end of a catalogue or EPG run, one call sends
  the pending local records, the build and the activity record included. It applies no change from
  other devices while the app is closed, so a background run never writes the settings database
  beside the catalogue sync. A device catches up fully when it is opened, as now.
- **BP-D5: at most one ping every 3 hours (decided by the user, 2026-12-05).** Both jobs can run close together; the second finds a
  ping from the last 3 h and does nothing. Not on a failed or cancelled run. Not while the app is in
  the foreground (its own pass does the work). Not when the device is not linked. An error in the
  ping is logged and never fails the catalogue or EPG job.
- **BP-D6: the ping runs inline in `doWork()`,** inside the foreground service that both workers
  already use, never in `scope.launch`: Doze kills work that is not inside the job (the
  "EPG WorkManager wake-lock fix"). It has a short time limit (10 s) so a dead network cannot hold
  a worker.

## Design

### Client

1. `DeviceActivity` (new, `core/network/sync`, beside `DeviceBuild`): the record
   `device_activity:<deviceId>` as JSON, `lastActiveAt` and nothing else, every field with a
   default.
2. `AppSettings.reportDeviceActivity` / reader, as `reportDeviceBuild`: records locally, returns
   whether it changed.
3. `SyncManager`: write the activity record at the start of a foreground, at the end of a
   foreground, and at most every 5 minutes while playing. These writes change `sync_version`, so the
   existing local-change observer pushes them; nothing else is needed for the foreground case.
4. `SyncManager.pingOnce()` (new, suspend): when linked, not in the foreground, and the last ping
   is older than 3 h: open no socket, run the push half of a pass only (the engine already separates
   push from pull; if it does not, add a push-only entry point and test it), store the ping time.
   Returns quietly on any failure.
5. `XtreamSyncWorker.doWork()` and `EpgSyncWorker.doWork()`: call `pingOnce()` after the main
   work succeeded, wrapped so it cannot change the job's result.

### UI (phone and TV)

6. The Live Sync device row: "Last seen" now reads `lastActiveAt` (fallback: the server's
   `lastSeen`), and a new line "Last synced" reads the server's `lastSeen`. The playing line and
   "This device" stay as they are: this device shows "This device" and no times.
   - Every other row shows both lines, even when the times are equal (decided by the user,
     2026-12-05). A row of a build from before this plan has no activity record: it shows one line,
     "Last seen" from the server, and no "Last synced".
   - Strings in `values`, `values-fr`, `values-mg` (Malagasy: check the glossary).
7. Docs: `USER_GUIDE.md` (Live Sync), `FEATURES.md`, release notes with the tag (TV, Phone). The
   class comment of `SyncManager` and the sync server README state the new rule: foreground-only
   except one push-only ping from the catalogue and EPG jobs.

### Server

None. `last_seen` keeps its meaning (the last call of any kind).

## Phases

| Phase | Work | Status |
|---|---|---|
| BP-1 | `DeviceActivity` record, `AppSettings` reader and writer, unit tests (round trip, old build reads empty) | Done 2026-12-06 |
| BP-2 | Foreground writes in `SyncManager`, 5-minute playing throttle, tests on a fake clock | Done 2026-12-06 |
| BP-3 | `pingOnce()` push-only, the 3-hour guard, the foreground and unlinked guards, tests with the fake sync server | Done 2026-12-06 |
| BP-4 | Worker hooks in both workers, `GuideWorkerRetryTest`-style tests that a ping error never fails a job | Done 2026-12-06 |
| BP-5 | Live Sync rows (phone, TV): Last seen from activity, Last synced from the server; strings; focus tests untouched | Done 2026-12-06 |
| BP-6 | Docs, release notes, a check on a TV that is asleep (Doze test of the EPG debug receiver: `reference_epg_debug_test`) | Done 2026-12-06 |

## Tests

- Record round trip; an old build's missing record reads as empty and the row falls back.
- `pingOnce()`: pushes the pending build and activity records and nothing else; does nothing in the
  foreground, unlinked, or within 3 h; swallows a refused connection; a revoked token stops it like
  a foreground pass.
- A worker with a failing ping still returns the result of its own work.
- Row text: every other row shows both lines, equal times included; an old build shows one line
  from `lastSeen`; this device shows neither.
- Device check: a TV in standby after an update. After the next EPG or catalogue run, its version
  and "Last synced" move in the list; "Last seen" stays at the last time someone used it.

## Risks

- **A background push at a bad time:** Doze and standby can block it. The foreground service the
  workers already hold covers DNS and the network; the 10 s limit covers the rest.
- **Records written only by newer builds:** until every device runs this build, some rows fall back
  to the old meaning. That is shown as one line, not wrong.
- **The push-only path may not exist** in the engine as a separate step. The user decided push only
  and no full pass, so BP-3 adds a push-only entry point if there is none, and tests it.
- **A second device's change is not applied in the background** (BP-D4): a user who expects a
  closed TV to be current after a phone change still has to open the TV. That is the existing
  rule, kept on purpose.

## Open Questions

None. BP-Q1 (push only), BP-Q2 (3 hours) and BP-Q3 (a "Last synced" line on every row) are decided.

## Change 2026-12-06: Labels and One Line

After the first walk the user changed the labels (decided by the user): **Last active** is a person's
use (the `device_activity` record) and **Last seen** is the server's contact, any kind. A use that
came last shows alone; a contact later than the use (more than 1 minute, the push delay) adds
"Last seen". No use on record shows "Last seen" alone. This replaces BP-Q3 (a line on every row) and
the "Last synced" line on other devices' rows.

A use in the last 5 minutes reads "Active now" alone, with no time (decided by the user). The end of
playback records the use at that moment, so a stopped film does not leave a later "Last seen" behind.
