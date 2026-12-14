#!/usr/bin/env python3
"""Each bullet under `## Unreleased` in RELEASE_NOTES.md follows the rule in CONTRIBUTING.md.

The rule: one line and one sentence for each change, starting with the parts it changes in
brackets and a bold label: `- (TV, Phone) **Label:** what changed.` Released sections are not
checked: they were written before the rule. Nothing is checked when there is no Unreleased section.
"""
import pathlib
import re
import sys

TAGS = {"TV", "Phone", "TV, Phone", "Sync server", "Docs", "Developers"}
BULLET = re.compile(r"^- \(([^)]+)\) \*\*([^*]+):\*\* (.+)$")

ROOT = pathlib.Path(__file__).resolve().parent.parent


def unreleased(text):
    lines = text.splitlines()
    if "## Unreleased" not in lines:
        return []
    start = lines.index("## Unreleased") + 1
    section = []
    for line in lines[start:]:
        if line.startswith("## "):
            break
        section.append(line)
    return section


def problems(section):
    found = []
    for line in section:
        if not line.strip():
            continue
        match = BULLET.match(line)
        if not match:
            found.append((line, "is not `- (TV, Phone) **Label:** sentence.` on one line"))
            continue
        tag, _label, sentence = match.groups()
        if tag not in TAGS:
            found.append((line, f"has the tag ({tag}); use one of: " + ", ".join(f"({t})" for t in sorted(TAGS))))
        if not sentence.endswith("."):
            found.append((line, "does not end with a full stop"))
        # Quoted names and brackets may hold a full stop of their own.
        bare = re.sub(r'"[^"]*"|“[^”]*”|\([^)]*\)|`[^`]*`', "", sentence)
        if re.search(r"[.!?]\s+\S", bare):
            found.append((line, "has more than one sentence"))
    return found


def main():
    text = (ROOT / "RELEASE_NOTES.md").read_text(encoding="utf-8")
    found = problems(unreleased(text))
    for line, why in found:
        print(f"RELEASE_NOTES.md: {why}:\n  {line}")
    if found:
        print("See CONTRIBUTING.md, Documentation Updates.")
        return 1
    print("release notes: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
