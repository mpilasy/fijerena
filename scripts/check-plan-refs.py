#!/usr/bin/env python3
"""Comments do not name plans: the count of plan references in comments may only go down.

A plan is archived (privately) when it is finished, so a comment that names a plan, a phase or a
plan item ID ("the watch state plan, Phase 5", "R-05", "CT-D7") stops making sense. A comment says
why the code is so, in words that stay true. Comment lines with such a reference are counted in the
Kotlin code, the scripts and the workflows; the check fails when the count is above BASELINE.
When you remove references, lower BASELINE to the count this script prints.
"""
import pathlib
import re
import sys

BASELINE = 1675

ROOT = pathlib.Path(__file__).resolve().parent.parent
FILES = ["code/**/*.kt", "code/**/*.kts", "scripts/**/*.sh", "scripts/**/*.py", ".github/workflows/*.yml"]
SKIP = {"scripts/check-plan-refs.py"}
COMMENT = re.compile(r"^\s*(//|\*|/\*\*?|#)")
PLAN = re.compile(r"\bplans?\b|\bPhases? [0-9]|docs/plans/", re.I)
# SQLite's EXPLAIN QUERY PLAN is not a plan document.
QUERY_PLAN = re.compile(r"query plan", re.I)
ITEM_ID = re.compile(r"\b(?:[A-Z]{1,4}-)?[A-Z]{1,4}-[0-9]{1,3}[a-z]?\b")
# Names that look like a plan item ID but are not one.
NOT_IDS = {"UTF-8", "UTF-16", "PG-13", "NC-17", "TV-14", "TV-MA", "TV-PG", "TV-Y7", "SHA-1", "SHA-256", "E-AC-3", "AC-3", "AES-128", "MPEG-2", "MPEG-4", "H-264", "HE-AAC", "ISO-8859", "ISO-639", "GPL-3", "AES-256", "P-256", "U-19", "U-21"}


def references(path):
    found = []
    for number, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        if not COMMENT.match(line) or "build/" in str(path):
            continue
        if PLAN.search(QUERY_PLAN.sub("", line)) or any(i not in NOT_IDS for i in ITEM_ID.findall(line)):
            found.append((number, line.strip()))
    return found


def main():
    total = 0
    paths = sorted({p for pattern in FILES for p in ROOT.glob(pattern) if "/build/" not in str(p)})
    for path in paths:
        rel = str(path.relative_to(ROOT))
        if rel in SKIP:
            continue
        hits = references(path)
        total += len(hits)
        if "-v" in sys.argv:
            for number, text in hits:
                print(f"{rel}:{number}: {text[:140]}")
    if total > BASELINE:
        print(f"check-plan-refs: {total} comment lines name a plan, a phase or a plan item ID; at most {BASELINE} are allowed.", file=sys.stderr)
        print("Say why the code is so, in words, without the plan. Run with -v to list them.", file=sys.stderr)
        return 1
    if total < BASELINE:
        print(f"check-plan-refs: {total} (was {BASELINE}): lower BASELINE in scripts/check-plan-refs.py to {total}.")
    else:
        print(f"check-plan-refs: {total}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
