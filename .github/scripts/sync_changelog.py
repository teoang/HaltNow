#!/usr/bin/env python3
"""Copies the sections of CHANGELOG.md to the notes of the matching GitHub releases.

CHANGELOG.md is the source of truth: each `## X.Y.Z` section becomes the notes of release
`vX.Y.Z`. Only releases whose notes differ are edited. Sections for releases that don't exist
yet are skipped: push them again once the beta has been created.

Usage: sync_changelog.py [--dry-run] [path/to/CHANGELOG.md]
Needs the GitHub CLI (`gh`) authenticated for the repository.
"""
import json
import re
import subprocess
import sys
import tempfile

SECTION = re.compile(r"^## +v?(\d+\.\d+\.\d+)\b.*$", re.MULTILINE)


def normalize(text):
    lines = [line.rstrip() for line in text.replace("\r\n", "\n").split("\n")]
    return "\n".join(lines).strip()


def parse(changelog):
    matches = list(SECTION.finditer(changelog))
    sections = {}
    for i, match in enumerate(matches):
        end = matches[i + 1].start() if i + 1 < len(matches) else len(changelog)
        version = match.group(1)
        if version in sections:
            sys.exit(f"CHANGELOG.md has two sections for {version}")
        sections[version] = normalize(changelog[match.end():end])
    return sections


def releases():
    out = subprocess.run(
        ["gh", "api", "--paginate", "repos/{owner}/{repo}/releases?per_page=100",
         "-q", ".[] | {tag: .tag_name, body: (.body // \"\")}"],
        check=True, capture_output=True, text=True,
    ).stdout
    return {r["tag"]: normalize(r["body"]) for r in map(json.loads, out.splitlines())}


def main():
    args = sys.argv[1:]
    dry_run = "--dry-run" in args
    paths = [a for a in args if a != "--dry-run"]
    with open(paths[0] if paths else "CHANGELOG.md", encoding="utf-8") as f:
        sections = parse(f.read())

    published = releases()
    for version, notes in sections.items():
        tag = f"v{version}"
        if tag not in published:
            print(f"skip {tag}: no such release yet")
            continue
        if published[tag] == notes:
            continue
        print(f"{'would update' if dry_run else 'update'} {tag}")
        if dry_run:
            continue
        with tempfile.NamedTemporaryFile("w", suffix=".md", encoding="utf-8") as tmp:
            tmp.write(notes + "\n")
            tmp.flush()
            subprocess.run(["gh", "release", "edit", tag, "--notes-file", tmp.name], check=True)

    missing = sorted(set(published) - {f"v{v}" for v in sections})
    if missing:
        print("releases without a CHANGELOG.md section: " + ", ".join(missing))


if __name__ == "__main__":
    main()
