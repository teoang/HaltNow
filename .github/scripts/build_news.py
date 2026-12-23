#!/usr/bin/env python3
"""Fills the website's What's new page with the notes in CHANGELOG.md.

    python3 .github/scripts/build_news.py CHANGELOG.md _site/news.html

The page has a `<!-- releases -->` mark where the versions go. Whether a version is a beta or the
latest stable comes from its GitHub release; versions without a release yet are left out.
"""
import html
import json
import re
import subprocess
import sys
from pathlib import Path

REPO = "teoang/HaltNow"
MARK = "<!-- releases -->"
SHOWN = 8


def releases():
    result = subprocess.run(
        ["gh", "release", "list", "-R", REPO, "--limit", "1000", "--json", "tagName,isPrerelease,isLatest"],
        check=True, stdout=subprocess.PIPE, text=True)
    return {r["tagName"].removeprefix("v"): r for r in json.loads(result.stdout)}


def label(release):
    if release["isPrerelease"]:
        return '<span class="tag beta">Beta</span>'
    return '<span class="tag">Latest stable</span>' if release["isLatest"] else ""


def article(version, date, body, release):
    groups = ""
    for title, lines in re.findall(r"^### (.+?)\n(.*?)(?=^### |\Z)", body, re.S | re.M):
        notes = re.findall(r"^- (.+)", lines, re.M)
        if notes:
            items = "".join("<li>" + re.sub(r"`([^`]+)`", r"<code>\1</code>", html.escape(n, quote=False)) + "</li>"
                            for n in notes)
            groups += f"<h3>{html.escape(title)}</h3><ul>{items}</ul>"
    if not groups:
        return ""
    return f'<article><h2>{version}{label(release)}</h2><time datetime="{date}">{date}</time>{groups}</article>'


def main():
    changelog, page = Path(sys.argv[1]), Path(sys.argv[2])
    text = page.read_text(encoding="utf-8")
    if text.count(MARK) != 1:
        sys.exit(f"{page} needs exactly one {MARK}")
    known = releases()
    sections = re.findall(r"^## (\d+\.\d+\.\d+) — (\d{4}-\d{2}-\d{2})\n(.*?)(?=^## |\Z)",
                          changelog.read_text(encoding="utf-8"), re.S | re.M)
    articles = [a for v, d, b in sections if v in known and (a := article(v, d, b, known[v]))]
    if not articles:
        sys.exit("No release notes found")
    page.write_text(text.replace(MARK, "\n".join(articles[:SHOWN])), encoding="utf-8")
    print(f"{page}: {min(len(articles), SHOWN)} versions")


if __name__ == "__main__":
    main()
