<div align="center">

<img src=".github/assets/icon.svg" width="96" height="96" alt="HaltNow icon">

# HaltNow

**An Android blocker you can't just turn off in a weak moment.**<br>
No passwords. No workarounds. Just time.

<br>

<a href="https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk"><img src=".github/assets/download.svg" width="260" height="60" alt="Download APK"></a>

<sub>Android 17+ &nbsp;·&nbsp; Free &amp; ad-free &nbsp;·&nbsp; No account &nbsp;·&nbsp; Source-available</sub>

<br><br>

<p align="center">
  <img src=".github/assets/screen-home.png" width="28%" alt="HaltNow Home screen with Dumbphone mode and Profiles">&nbsp;&nbsp;&nbsp;
  <img src=".github/assets/screen-lockscreen.png" width="28%" alt="Dumbphone mode live countdown on the Android lock screen">&nbsp;&nbsp;&nbsp;
  <img src=".github/assets/screen-protection.png" width="28%" alt="Settings: Time Delay, Strict Mode, Prevent bypasses mode, Vacation Mode, and Theme">
</p>

</div>

---

## How it works

Most blockers fail the same way: when an urge hits, you open the app and switch them off. HaltNow removes that shortcut.

Pick a **Time Delay** once (from 1 minute to several hours), set up your profiles freely, and turn on **Strict Mode** when you're ready:

| You want to…                                                              | What happens                                           |
| ------------------------------------------------------------------------- | ------------------------------------------------------ |
| **Make rules stricter** — block an app, extend hours, lower a limit       | Applies **instantly**                                  |
| **Make rules looser** — unblock an app, shorten hours, turn a profile off | Waits for your **Time Delay**, then applies on its own |

Every waiting change shows a live countdown and can be cancelled in one tap. If the urge passes before the timer runs out, you never needed it.

---

## Features

- **Apps & allowlists** — block specific apps, or block everything except a few essentials.
- **Websites, Shorts & Reels** — block full domains, specific paths, YouTube Shorts, or Instagram Reels.
- **Schedules & places** — activate profiles by day, time window, or location (e.g. *Only at Home*).
- **Daily limits** — cap minutes per app, daily opens, or total screen time.
- **Dumbphone mode** — lock your phone down for 15 min to 3 h in one tap, keeping calls, messages, and maps.
- **Block new apps** — newly installed apps stay blocked automatically until you allow them.

---

## Built to resist bypasses

<p align="center">
  <img src=".github/assets/screen-advanced.png" width="28%" alt="Settings: Advanced Mode and Emergency mode options">&nbsp;&nbsp;&nbsp;&nbsp;
  <img src=".github/assets/screen-about.png" width="28%" alt="About HaltNow screen with GitHub link, What's new, license, and privacy">
</p>

- **Prevent bypasses mode** guards Android settings that could stop, reset, or uninstall HaltNow — including Accessibility, Device Admin, and Date & Time.
- **Vacation Mode** pauses every profile between two dates without lowering your anti-bypass guard.
- **Emergency mode** *(optional, in Advanced)* lets you briefly pause all blocks from the block banner, protected by a long cooldown.
- **1:1 JSON backups** save all your profiles and settings; restoring puts you back in Setup Mode while keeping *Prevent bypasses mode* intact if it was on.

---

## Install

1. **Download & open** [`HaltNow.apk`](https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk) *(allow your browser to install apps if Android asks)*.
2. **Allow restricted settings** — HaltNow opens **App info** for you: tap **⋮ → Allow restricted settings**.
3. **Turn on Accessibility** when prompted and pick your **Time Delay**.
4. **Create your profiles**, test them freely, then enable **Strict Mode**.

In-app updates are available under **Settings → Check for updates**.

---

## Privacy

- **100% on-device** — no account, no sign-in, no servers of ours.
- **Opt-in analytics (off by default)** — if you enable **Settings → Help improve HaltNow**, only crash reports and feature usage are sent via Firebase. Never your app names, websites, places, or rules.
- **Location only for Places** — requested only if you add a place rule; you can switch from Google Play services to Android's built-in location in **Advanced Mode**.

---

## FAQ

<details>
<summary><b>Why does HaltNow need Accessibility and "Allow restricted settings"?</b></summary>
<br>
Accessibility is the only way on Android to detect which app or website is open and block it. HaltNow never reads your messages or keystrokes, and nothing leaves your device. Since Android 13, apps installed outside the Play Store require tapping <b>Allow restricted settings</b> once in App info before Android lets you enable Accessibility.
</details>

<details>
<summary><b>Why isn't HaltNow on the Play Store?</b></summary>
<br>
Google Play restricts how apps use Accessibility and Device Admin — the exact APIs that make HaltNow hard to bypass. Publishing directly on GitHub keeps every protection working.
</details>

<details>
<summary><b>How do I uninstall or reset HaltNow?</b></summary>
<br>
Go to <b>Settings → Protection</b> and turn off <b>Prevent bypasses mode</b> . Once it's off, tap <b>Uninstall HaltNow</b> or <b>Reset HaltNow</b> in Settings to proceed right away.
</details>

<details>
<summary><b>What if I reboot, change the clock, or turn off Location?</b></summary>
<br>
Blocks and countdowns survive reboots and force-stops. With <b>Prevent bypasses mode</b> on, Date &amp; Time settings are guarded too. If you disable Location, place-based blocks turn on automatically.
</details>

<details>
<summary><b>Which phones are supported?</b></summary>
<br>
Android 17 or newer. Built and tested on Pixel phones with stock Android; other manufacturers modify system Settings screens, so some anti-bypass checks may behave differently.
</details>

---

## License

HaltNow is **source-available** under the [PolyForm Strict License 1.0.0](LICENSE.md): free to use and inspect, no redistribution or modified releases. Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

<div align="center"><sub>Early development · Feedback and bug reports welcome in <a href="https://github.com/teoang/HaltNow/issues">Issues</a>.</sub></div>
