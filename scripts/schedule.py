#!/usr/bin/env python3
"""Chooses when GitHub publishes the next beta, or turns a beta into the stable release.

Usage (the time is the one of this computer):
  scripts/schedule.py beta                    the next 20:00, today or tomorrow
  scripts/schedule.py beta 2027-01-05 18:00
  scripts/schedule.py stable 0.2.40           the next 20:00, today or tomorrow
  scripts/schedule.py stable 0.2.40 2027-01-12 18:00
  scripts/schedule.py beta off
  scripts/schedule.py stable off
  scripts/schedule.py            shows what is scheduled

It only edits the workflow files: the date counts once they are pushed to main.
"""
import re
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

WORKFLOWS = Path(__file__).resolve().parent.parent / ".github" / "workflows"
FILES = {"beta": ("release.yml", "BETA_AT"), "stable": ("promote.yml", "STABLE_AT")}
BLOCK = re.compile(r"(  # schedule\.py: start\n).*?(  # schedule\.py: end\n)", re.DOTALL)


def replace(pattern, new, text):
    text, count = re.subn(pattern, new, text, flags=re.MULTILINE)
    if count != 1:
        sys.exit(f"Expected one match for {pattern}, found {count}")
    return text


def write(kind, when, version=""):
    name, key = FILES[kind]
    path = WORKFLOWS / name
    text = path.read_text()
    cron = f"  schedule:\n    - cron: '{when:%-M %-H %-d %-m} *'\n" if when else ""
    if len(BLOCK.findall(text)) != 1:
        sys.exit(f"{name} has lost its schedule.py lines")
    text = BLOCK.sub(lambda m: m.group(1) + cron + m.group(2), text)
    text = replace(rf"^  {key}: .*$", f"  {key}: '{when:%Y-%m-%dT%H:%MZ}'" if when else f"  {key}: ''", text)
    if kind == "stable":
        text = replace(r"^  STABLE_VERSION: .*$", f"  STABLE_VERSION: '{version}'", text)
    path.write_text(text)


def show():
    for kind, (name, key) in FILES.items():
        text = (WORKFLOWS / name).read_text()
        at = re.search(rf"^  {key}: '(.*)'$", text, re.MULTILINE).group(1)
        if not at:
            print(f"{kind}: nothing scheduled")
            continue
        when = datetime.strptime(at, "%Y-%m-%dT%H:%MZ").replace(tzinfo=timezone.utc)
        version = re.search(r"^  STABLE_VERSION: '(.*)'$", text, re.MULTILINE)
        past = " (past)" if when <= datetime.now(timezone.utc) else ""
        print(f"{kind}: {version.group(1) + ', ' if version else ''}"
              f"{when.astimezone():%A %-d %B %Y, %H:%M}{past}")


def main(args):
    if not args:
        return show()
    kind, *rest = args
    if kind not in FILES:
        sys.exit(__doc__)
    if rest == ["off"]:
        write(kind, None)
        if kind == "beta":
            print("Pushing this to main publishes a beta right away.")
        return show()
    version = ""
    if kind == "stable":
        version = rest.pop(0) if rest else ""
        if not re.fullmatch(r"\d+\.\d+\.\d+", version):
            sys.exit("Write the version to promote first, e.g. 0.2.40")
    if not rest:
        now = datetime.now()
        day = now if now.hour < 20 else now + timedelta(days=1)
        rest = [f"{day:%Y-%m-%d}", "20:00"]
    try:
        when = datetime.strptime(" ".join(rest), "%Y-%m-%d %H:%M").astimezone(timezone.utc)
    except ValueError:
        sys.exit("Write the date as YEAR-MONTH-DAY HOUR:MINUTE, e.g. 2027-01-05 18:00")
    if when <= datetime.now(timezone.utc):
        sys.exit("That time has already passed")
    write(kind, when, version)
    show()


main(sys.argv[1:])
