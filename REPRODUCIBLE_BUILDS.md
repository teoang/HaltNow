# Reproducible builds

The code of HaltNow is public, and you can check that the APK you install was built from it. From version 0.2.15, building the same source again gives the same APK, byte by byte.

## Who checks it

- **GitHub, on every beta.** Before publishing it, the [`Release`](https://github.com/teoang/HaltNow/actions/workflows/release.yml) workflow rebuilds it on three clean machines that have no signing key and no secrets. If one of them gets a different file, the beta isn't published. A stable release is the same file as the beta it comes from.
- **You.** The same script runs on your computer.

## Quick check: where the APK was built

GitHub signs a statement for every APK it builds, saying which commit it came from. With the [GitHub CLI](https://cli.github.com) installed and signed in, check the `HaltNow.apk` you downloaded:

```bash
gh attestation verify HaltNow.apk --repo teoang/HaltNow --signer-workflow teoang/HaltNow/.github/workflows/release.yml
```

It takes seconds and builds nothing, but you are trusting GitHub. To trust nobody, rebuild the APK as explained below. The statements are also listed on the [Attestations](https://github.com/teoang/HaltNow/attestations) page.

## Full check: rebuild the APK

You need macOS or Linux with Git, Python 3.9 or newer, a JDK (17 or newer) and the [Android SDK](https://developer.android.com/studio) with its build-tools, its licenses accepted and `ANDROID_HOME` set. Gradle downloads the rest.

```bash
curl -O https://raw.githubusercontent.com/teoang/HaltNow/main/.github/scripts/verify_release.py
```

```bash
python3 verify_release.py 0.2.15
```

It ends with `REPRODUCED` or with `NOT REPRODUCED` and the files that differ. To check the APK you actually have, for example one copied from your phone, add `--apk path/to/HaltNow.apk`.

## What the script does

1. Downloads the release's `HaltNow.apk` and checks it is signed with HaltNow's key. The certificate's SHA-256 is `961fab1d62b276a758146041c89e5fbc5a11683ab3e1116e96978d180915c7a6`.
2. Clones the release's tag and builds it, unsigned, with no build cache.
3. Copies the signature of the published APK onto the rebuilt one, since only the maintainer has the key, and compares the two whole files.

## What isn't in the source

- **The Firebase settings** (`google-services.json`: project ID, app ID, API key). They aren't secret, because every APK contains them, but they aren't in the repo. The script reads them from the published APK, so it can't tell you whether they are the right ones.
- **Libraries.** They come already compiled from Google's Maven repository and Maven Central, in the versions listed in [`libs.versions.toml`](android/gradle/libs.versions.toml). A reproducible build proves which ones are used, not what is inside them.
