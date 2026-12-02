#!/usr/bin/env python3
"""Compare two snapshots of the channel matching (MatchSnapshotTest) and show what changed.

A snapshot is a directory that MatchSnapshotTest wrote from real device data: the guide channel of
each live channel (channel_matches.tsv), the live channel of each guide channel
(guide_resolve.tsv), and the channels of the followed teams' games (game_channels.tsv). Take one
before a change to the matching rules and one after it, from the same data and the same games
file, then compare them with this script.

It shows:
- the live channels whose guide channel was lost, gained or changed;
- the guide channels whose live channel was lost, gained or changed;
- the games that lost channels (first), then the games that gained channels.

The exit code is 1 when a game lost a channel, 2 when the input is not usable, else 0.

Usage: python3 -I scripts/diff-match-snapshot.py <before_dir> <after_dir>

How to take a snapshot (no device is used; the data is a copy of the app's databases):
  MATCH_SNAPSHOT_DATA=<dir with epg_index.db, xtream_v2.db, providers.db> \\
  MATCH_SNAPSHOT_GAMES=<games dir or games.json> \\
  MATCH_SNAPSHOT_DIR=<output dir> \\
  code/gradlew -p code :core:network:testDebugUnitTest --tests '*MatchSnapshot*' --rerun
"""

import csv
import sys
from pathlib import Path

# The longest list to show for each kind of change; the counts are always complete.
MAX_LISTED = 200


def read_tsv(path):
    if not path.is_file():
        print(f"Missing {path}", file=sys.stderr)
        sys.exit(2)
    with path.open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def show(title, lines):
    print(f"{title}: {len(lines)}")
    for line in lines[:MAX_LISTED]:
        print(f"  {line}")
    if len(lines) > MAX_LISTED:
        print(f"  ... and {len(lines) - MAX_LISTED} more")


def compare_channel_matches(before_dir, after_dir):
    """Live channel -> guide channel."""

    def load(d):
        return {(r["provider_id"], r["stream_id"]): r for r in read_tsv(d / "channel_matches.tsv")}

    before, after = load(before_dir), load(after_dir)
    lost, gained, changed, level_only = [], [], [], []
    for key in sorted(before.keys() | after.keys(), key=lambda k: (int(k[0]), int(k[1]))):
        b, a = before.get(key), after.get(key)
        if b is None or a is None:
            # The channel list itself differs: the data is not the same.
            which = "after" if b is None else "before"
            row = a or b
            changed.append(f"{key[0]}/{key[1]} {row['name']!r}: only in {which}")
            continue
        old, new = b["guide_xmltv_id"], a["guide_xmltv_id"]
        what = f"{key[0]}/{key[1]} {b['name']!r} (epg id {b['epg_channel_id']!r})"
        if old and not new:
            lost.append(f"{what}: {old} (level {b['level']}) -> none")
        elif new and not old:
            gained.append(f"{what}: none -> {new} (level {a['level']})")
        elif old != new:
            changed.append(f"{what}: {old} (level {b['level']}) -> {new} (level {a['level']})")
        elif old and b["level"] != a["level"]:
            level_only.append(f"{what}: {old}, level {b['level']} -> {a['level']}")

    print("== Live channel -> guide channel (channel_matches.tsv) ==")
    show("Lost", lost)
    show("Gained", gained)
    show("Changed", changed)
    show("Same guide channel, other level", level_only)
    print()


def compare_guide_resolve(before_dir, after_dir):
    """Guide channel -> live channel (how a guide programme of a game finds its channel)."""

    def load(d):
        path = d / "guide_resolve.tsv"
        if not path.is_file():
            return None
        return {(r["guide_source_id"], r["xmltv_id"], r["provider_id"]): r for r in read_tsv(path)}

    before, after = load(before_dir), load(after_dir)
    if before is None or after is None:
        print("== Guide channel -> live channel: no guide_resolve.tsv in both, not compared ==\n")
        return
    lost, gained, changed = [], [], []
    for key in sorted(before.keys() | after.keys()):
        b, a = before.get(key), after.get(key)
        row = b or a
        what = f"guide {key[0]} {key[1]!r} ({row['display_name']!r}) on provider {key[2]}"
        old = b["stream_id"] if b else ""
        new = a["stream_id"] if a else ""
        old_name = b["channel_name"] if b else ""
        new_name = a["channel_name"] if a else ""
        if old and not new:
            lost.append(f"{what}: {old} {old_name!r} -> none")
        elif new and not old:
            gained.append(f"{what}: none -> {new} {new_name!r}")
        elif old != new:
            changed.append(f"{what}: {old} {old_name!r} -> {new} {new_name!r}")

    print("== Guide channel -> live channel (guide_resolve.tsv) ==")
    show("Lost", lost)
    show("Gained", gained)
    show("Changed", changed)
    print()


def compare_games(before_dir, after_dir):
    """Game -> channels. Returns the number of games that lost a channel."""

    def load(d):
        games = {}
        for r in read_tsv(d / "game_channels.tsv"):
            game = games.setdefault(
                r["game_id"],
                {"title": f"{r['home']} v {r['away']} ({r['league']}), {r['kickoff_utc']}", "channels": {}},
            )
            if r["reason"] != "none":
                key = (r["provider_id"], r["stream_id"])
                game["channels"][key] = f"{key[0]}/{key[1]} {r['channel_name']!r} [{r['reason']}]"
        return games

    before, after = load(before_dir), load(after_dir)
    lost_games, gained_games = [], []
    for game_id in sorted(before.keys() | after.keys(), key=lambda g: (before.get(g) or after[g])["title"].rsplit(", ", 1)[-1]):
        b, a = before.get(game_id), after.get(game_id)
        if b is None or a is None:
            # The games file differs: the two runs did not judge the same games.
            which = "after" if b is None else "before"
            lost_games.append((game_id, (a or b)["title"], [f"the game is only in {which}: use the same games file"]))
            continue
        lost = [b["channels"][k] for k in b["channels"] if k not in a["channels"]]
        gained = [a["channels"][k] for k in a["channels"] if k not in b["channels"]]
        if lost:
            lost_games.append((game_id, b["title"], lost))
        if gained:
            gained_games.append((game_id, a["title"], gained))

    print("== Games (game_channels.tsv) ==")
    print(f"Games that lost channels: {len(lost_games)}")
    for game_id, title, channels in lost_games:
        print(f"  {game_id} {title}: lost {len(channels)}")
        for c in channels[:MAX_LISTED]:
            print(f"    - {c}")
    print(f"Games that gained channels: {len(gained_games)}")
    for game_id, title, channels in gained_games:
        print(f"  {game_id} {title}: gained {len(channels)}")
        for c in channels[:MAX_LISTED]:
            print(f"    + {c}")
    print()
    return len(lost_games)


def main():
    if len(sys.argv) != 3:
        print(__doc__.strip(), file=sys.stderr)
        sys.exit(2)
    before_dir, after_dir = Path(sys.argv[1]), Path(sys.argv[2])
    compare_channel_matches(before_dir, after_dir)
    compare_guide_resolve(before_dir, after_dir)
    games_lost = compare_games(before_dir, after_dir)
    if games_lost:
        print(f"FAIL: {games_lost} games lost channels")
        sys.exit(1)
    print("OK: no game lost a channel")


if __name__ == "__main__":
    main()
