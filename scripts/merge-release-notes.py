#!/usr/bin/env python3
"""Titles the `## Unreleased` section of RELEASE_NOTES.md for a release, one section for each day.

    scripts/merge-release-notes.py <version>    e.g. 2026.12.19.03 or 2026.12.19.04-beta00
    scripts/merge-release-notes.py --self-test

The Unreleased section becomes `## Version: <version>`. When the section below it is of the same
day (a stable release or a beta), the two merge into one: the new notes first, then the older ones,
with a note that is already there left out once. So the notes of the last release of a day hold
everything of that day, and the Release workflow publishes them as they are. A section of another
day stays as it is.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HEADING = re.compile(r"^## Version: (\d{4}\.\d{2}\.\d{2})\.\d{2}(?:-beta\d{2})?$")
FOOTER = "Older versions ("


def blocks(body):
    """The notes of a section: a bullet and its continuation lines make one block."""
    out = []
    for line in body:
        if not line.strip():
            continue
        if line.startswith("- ") or not out:
            out.append(line)
        else:
            out[-1] += "\n" + line
    return out


def merge(text, version):
    day = version.rsplit(".", 1)[0]
    lines = text.split("\n")
    footer = []
    for i, line in enumerate(lines):
        if line.startswith(FOOTER):
            lines, footer = lines[:i], lines[i:]
            break
    starts = [i for i, line in enumerate(lines) if line.startswith("## ")]
    if "## Unreleased" not in lines:
        raise SystemExit("RELEASE_NOTES.md has no '## Unreleased' section.")
    sections = []
    for n, s in enumerate(starts):
        end = starts[n + 1] if n + 1 < len(starts) else len(lines)
        sections.append((lines[s], lines[s + 1:end]))
    head = lines[:starts[0]]
    u = [h for h, _ in sections].index("## Unreleased")
    notes = blocks(sections[u][1])
    j = u + 1
    while j < len(sections):
        m = HEADING.match(sections[j][0])
        if not m or m.group(1) != day:
            break
        notes += blocks(sections[j][1])
        j += 1
    notes = list(dict.fromkeys(notes))
    out = head + [s for h, b in sections[:u] for s in [h, *b]]
    out += [f"## Version: {version}", "", *notes, ""]
    out += [s for h, b in sections[j:] for s in [h, *b]]
    return "\n".join(out + footer)


def self_test():
    base = (
        "# Release Notes\n\n## Unreleased\n\n- (TV) **New:** a new note.\n- (Docs) **Same:** both have it.\n\n"
        "## Version: 2026.12.19.01\n\n- (Docs) **Same:** both have it.\n- (Phone) **Old:** an old note.\n\n"
        "## Version: 2026.12.18.02\n\n- (TV) **Yesterday:** stays alone.\n\n"
        "Older versions (before 2026-11-01) are in [A](a.md).\n"
    )
    got = merge(base, "2026.12.19.02")
    want = (
        "# Release Notes\n\n## Version: 2026.12.19.02\n\n- (TV) **New:** a new note.\n- (Docs) **Same:** both have it.\n"
        "- (Phone) **Old:** an old note.\n\n"
        "## Version: 2026.12.18.02\n\n- (TV) **Yesterday:** stays alone.\n\n"
        "Older versions (before 2026-11-01) are in [A](a.md).\n"
    )
    fail = 0
    if got != want:
        print("FAIL: same day merge\n--- got\n" + got + "\n--- wanted\n" + want)
        fail = 1
    got = merge(base, "2026.12.20.01")
    if "## Version: 2026.12.20.01\n\n- (TV) **New:**" not in got or "## Version: 2026.12.19.01\n" not in got:
        print("FAIL: new day must keep the older sections\n" + got)
        fail = 1
    beta = base.replace("## Version: 2026.12.19.01", "## Version: 2026.12.19.02-beta00")
    if "## Version: 2026.12.19.02-beta00" in merge(beta, "2026.12.19.02"):
        print("FAIL: a beta of the same day must merge")
        fail = 1
    multi = "# R\n\n## Unreleased\n\n- (TV) **A:** one\n  continued.\n\n## Version: 2026.12.19.01\n\n- (TV) **A:** one\n  continued.\n"
    if merge(multi, "2026.12.19.02").count("continued.") != 1:
        print("FAIL: a note of several lines must merge as one")
        fail = 1
    return fail


def main():
    if sys.argv[1:] == ["--self-test"]:
        sys.exit(self_test() or print("merge-release-notes: OK"))
    if len(sys.argv) != 2 or not re.fullmatch(r"\d{4}\.\d{2}\.\d{2}\.\d{2}(-beta\d{2})?", sys.argv[1]):
        sys.exit("usage: merge-release-notes.py <YYYY.MM.DD.NN[-betaMM]> | --self-test")
    path = ROOT / "RELEASE_NOTES.md"
    path.write_text(merge(path.read_text(encoding="utf-8"), sys.argv[1]), encoding="utf-8")


main()
