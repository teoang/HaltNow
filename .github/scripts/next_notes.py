#!/usr/bin/env python3
"""Handles the `## Next` section of CHANGELOG.md: the notes of the beta that isn't out yet.

    next_notes.py show CHANGELOG.md                         prints them, or nothing
    next_notes.py name CHANGELOG.md 0.2.40 2027-01-05 FILE  turns `Next` into that version

FILE holds the notes the beta came out with. If `Next` has changed since, nothing is renamed:
the new lines belong to a later beta.
"""
import re
import sys
from pathlib import Path

NEXT = re.compile(r"^## Next[ \t]*\n(.*?)(?=^## |\Z)", re.DOTALL | re.MULTILINE)


def notes(text):
    found = NEXT.findall(text)
    if len(found) > 1:
        sys.exit("CHANGELOG.md has two Next sections")
    # Headings with nothing under them aren't notes.
    return found[0].strip() if found and re.search(r"^- ", found[0], re.MULTILINE) else ""


def main():
    command, path = sys.argv[1], Path(sys.argv[2])
    text = path.read_text(encoding="utf-8")
    if command == "show":
        print(notes(text))
        return
    version, date, published = sys.argv[3], sys.argv[4], Path(sys.argv[5]).read_text(encoding="utf-8").strip()
    if not published:
        print("This beta came out without notes")
        return
    if notes(text) != published:
        sys.exit(f"Next has changed since {version} was built: add the {version} section by hand")
    path.write_text(re.sub(r"^## Next[ \t]*$", f"## {version} — {date}", text, flags=re.MULTILINE), encoding="utf-8")


if __name__ == "__main__":
    main()
