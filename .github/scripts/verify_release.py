#!/usr/bin/env python3
"""Rebuilds a HaltNow release from its public source and checks it is the published APK.

    python3 .github/scripts/verify_release.py 0.2.15

It clones the release's tag, builds it without the signing key, puts the published APK's
signature on the result and compares the two files byte by byte. See REPRODUCIBLE_BUILDS.md.
Only the standard library, git, a JDK (17 or newer) and the Android SDK are needed.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
from pathlib import Path

REPO = "https://github.com/teoang/HaltNow"
PACKAGE = "io.github.teoang.haltnow"
# SHA-256 of the certificate every HaltNow release is signed with.
CERTIFICATE = "961fab1d62b276a758146041c89e5fbc5a11683ab3e1116e96978d180915c7a6"


def sections(apk):
    """Splits an APK: files, signing block (with its zero padding), central directory, end record.

    The end record holds the position of the central directory, which the signature moves: it is
    returned with that position zeroed.
    """
    end = apk.rfind(b"PK\x05\x06")
    if end < 0:
        sys.exit("Not an APK: no ZIP end record")
    directory = struct.unpack("<I", apk[end + 16:end + 20])[0]
    start = directory
    if apk[directory - 16:directory] == b"APK Sig Block 42":
        size = struct.unpack("<Q", apk[directory - 24:directory - 16])[0]
        start = directory - size - 8
    return apk[:start], apk[start:directory], apk[directory:end], apk[end:end + 16] + bytes(4) + apk[end + 20:]


def with_signature_of(published, rebuilt):
    """The rebuilt APK carrying the published one's signature."""
    files, _, directory, end = sections(rebuilt)
    published_files, block, _, _ = sections(published)
    # The signer may pad the files with zeros before its block.
    padding = published_files[len(files):]
    if any(padding):
        padding = b""
    position = struct.pack("<I", len(files) + len(padding) + len(block))
    return files + padding + block + directory + end[:16] + position + end[20:]


def differences(published, rebuilt):
    with zipfile.ZipFile(published) as a, zipfile.ZipFile(rebuilt) as b:
        crc_a = {i.filename: i.CRC for i in a.infolist()}
        crc_b = {i.filename: i.CRC for i in b.infolist()}
    lines = [f"only in the published APK: {n}" for n in sorted(crc_a.keys() - crc_b.keys())]
    lines += [f"only in the rebuilt APK: {n}" for n in sorted(crc_b.keys() - crc_a.keys())]
    lines += [f"different: {n}" for n in sorted(crc_a.keys() & crc_b.keys()) if crc_a[n] != crc_b[n]]
    return lines or ["same files, but packed differently (order, compression or alignment)"]


def find_sdk():
    for path in (os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
                 "~/Library/Android/sdk", "~/Android/Sdk"):
        if path and Path(path).expanduser().is_dir():
            return Path(path).expanduser()
    sys.exit("Android SDK not found: set ANDROID_HOME")


def build_tool(sdk, name):
    found = sorted(sdk.glob(f"build-tools/*/{name}"),
                   key=lambda p: [int(n) for n in re.findall(r"\d+", p.parent.name)])
    if not found:
        sys.exit(f"{name} not found: install the Android SDK build-tools")
    return str(found[-1])


def output(*command):
    return subprocess.run(command, check=True, stdout=subprocess.PIPE, text=True).stdout


def firebase_config(aapt2, apk):
    """google-services.json isn't in the repo, but its values are in every APK: read them back."""
    values = dict(re.findall(r'resource \S+ string/(\S+)\n\s+\(\) "([^"]*)"',
                             output(aapt2, "dump", "resources", str(apk))))
    return {
        "project_info": {
            "project_number": values["gcm_defaultSenderId"],
            "project_id": values["project_id"],
            "storage_bucket": values["google_storage_bucket"],
        },
        "client": [{
            "client_info": {
                "mobilesdk_app_id": values["google_app_id"],
                "android_client_info": {"package_name": PACKAGE},
            },
            "api_key": [{"current_key": values["google_api_key"]}],
        }],
        "configuration_version": "1",
    }


def main():
    parser = argparse.ArgumentParser(description="Check that a HaltNow release was built from its public source.")
    parser.add_argument("version", help="release to check, e.g. 0.2.15")
    parser.add_argument("--apk", type=Path, help="check this APK instead of downloading the release's")
    parser.add_argument("--commit", help="build this commit instead of the release's tag, before it is published")
    parser.add_argument("--keep", type=Path, help="copy the rebuilt, unsigned APK here")
    args = parser.parse_args()
    version = args.version.removeprefix("v")

    sdk = find_sdk()
    aapt2 = build_tool(sdk, "aapt2")
    with tempfile.TemporaryDirectory(prefix="haltnow-verify-") as tmp:
        tmp = Path(tmp)
        apk = args.apk
        if apk is None:
            apk = tmp / "HaltNow.apk"
            url = f"{REPO}/releases/download/v{version}/HaltNow.apk"
            print(f"Downloading {url}", flush=True)
            with urllib.request.urlopen(url) as response, open(apk, "wb") as out:
                shutil.copyfileobj(response, out)

        badging = output(aapt2, "dump", "badging", str(apk))
        name, build_number, apk_version = re.search(
            r"package: name='([^']*)' versionCode='(\d+)' versionName='([^']*)'", badging).groups()
        if (name, apk_version) != (PACKAGE, version):
            sys.exit(f"This APK is {name} {apk_version}, not {PACKAGE} {version}")
        certs = output(build_tool(sdk, "apksigner"), "verify", "--print-certs", str(apk))
        signers = re.findall(r"certificate SHA-256 digest: (\w+)", certs)
        if set(signers) != {CERTIFICATE}:
            sys.exit(f"Not signed with HaltNow's key: {signers}")

        source = tmp / "source"
        source.mkdir()
        wanted = args.commit or f"refs/tags/v{version}"
        for step in (["init", "--quiet"], ["fetch", "--quiet", "--depth", "1", REPO, wanted],
                     ["-c", "advice.detachedHead=false", "checkout", "--quiet", "FETCH_HEAD"]):
            subprocess.run(["git", "-C", str(source), *step], check=True)
        commit = output("git", "-C", str(source), "rev-parse", "HEAD").strip()
        print(f"Building {version} from commit {commit}", flush=True)
        project = source / "android"
        (project / "app/google-services.json").write_text(json.dumps(firebase_config(aapt2, apk)))
        env = {k: v for k, v in os.environ.items() if not k.startswith("HALTNOW_")}
        env.update(ANDROID_HOME=str(sdk), HALTNOW_BUILD_NUMBER=build_number)
        # Nothing from earlier builds is reused, and nothing is sent to Crashlytics.
        subprocess.run(["./gradlew", ":app:assembleRelease", "--no-build-cache", "--no-daemon",
                        "-x", "uploadCrashlyticsMappingFileRelease"], cwd=project, env=env, check=True)
        rebuilt = project / "app/build/outputs/apk/release/app-release-unsigned.apk"
        if args.keep:
            shutil.copyfile(rebuilt, args.keep)

        published_bytes = apk.read_bytes()
        result = with_signature_of(published_bytes, rebuilt.read_bytes())
        print(f"\nPublished: {hashlib.sha256(published_bytes).hexdigest()}")
        print(f"Rebuilt:   {hashlib.sha256(result).hexdigest()}  (with the published signature)")
        if result != published_bytes:
            print("\n".join(differences(apk, rebuilt)))
            sys.exit(f"NOT REPRODUCED: HaltNow {version} is not what commit {commit} builds here")
        print(f"REPRODUCED: HaltNow {version} is exactly what commit {commit} builds")


if __name__ == "__main__":
    main()
