<div align="center">

<img src=".github/assets/icon.svg" width="112" height="112" alt="HaltNow icon">

# HaltNow

**Using your phone too much? Every blocker you've tried is easy to get around?<br>HaltNow is built for you.**

No passwords, no emergency codes. Just time.

<br>

<a href="https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk"><img src=".github/assets/download.svg" width="280" height="64" alt="Download APK"></a>

<sub>Android 17 or newer · Free · Source-available · Early development</sub>

<br><br>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/screens-dark.png">
  <img src=".github/assets/screens-light.png" alt="HaltNow screens: welcome, home with profiles, a profile with a waiting change, a blocked app" width="100%">
</picture>

</div>

## How it works

Most blockers fail the same way: in a weak moment you open the app and turn it off. HaltNow removes that moment.

You pick a **Time Delay** once (1 minute by default).

<p align="center">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/delay-dark.png">
  <img src=".github/assets/delay-light.png" alt="Time Delay picker: 1 min, with +1 d, +1 h, +10 m, +1 m and Reset buttons" width="362">
</picture>
</p>

From then on:

| You want to… | What happens |
| --- | --- |
| **Block more**: add an app, extend hours, lower a limit | Applies **right away** |
| **Block less**: remove an app, shorten hours, turn a profile off | Waits for your **Time Delay**, then applies on its own |

Every waiting change shows a countdown and can be cancelled in one tap. If the urge is gone by the time it expires, you never needed it.

<p align="center">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/status-dark.png">
  <img src=".github/assets/status-light.png" alt="A waiting change: YouTube changing to not blocked, locked for 0:42 with a Cancel button. After 42 seconds it shows Unlocked with a Relock button." width="384">
</picture>
</p>

While you set things up, nothing waits. When your profiles look right, turn on **Strict Mode** and the delay starts protecting you.

## What it can block

- **Apps**: pick the ones to block, or block everything except a few.
- **Websites**: in supported browsers, subdomains included.
- **Your whole phone**: with an allowlist for calls, messages and maps.
- **On a schedule**: days and hours, one profile per routine (Work, Night…).
- **In a place**: block at the office, or everywhere except home.
- **With daily limits**: minutes per app, number of opens, or total screen time.
- **Right now**: block everything for 15 min, 30 min, 1 h or 3 h in one tap.
- **New apps**: anything you install stays blocked until you unblock it.

**Prevent bypasses mode** guards the system settings that could switch HaltNow off. **Vacation Mode** pauses all profiles between two dates without lowering that guard.

## Install

1. **Download** `HaltNow.apk` with the button above and open it. If Android asks, allow your browser to install apps.
2. **Allow restricted settings.** Android hides Accessibility for apps installed outside the Play Store. HaltNow opens **App info** for you: tap **⋮** in the top right, then **Allow restricted settings**.
3. **Turn on Accessibility** for HaltNow when it asks.
4. **Pick your Time Delay** and decide whether to turn on Prevent bypasses mode.
5. **Create your profiles.** They start off, so adjust them freely, then switch them on.
6. When everything feels right, **activate Strict Mode**.

Updates are offered inside the app (**Settings → Update HaltNow**) with a notification when a new version is out.

## Privacy

- **Everything stays on your phone.** No account, no sign-in, no server of ours.
- **Analytics are opt-in and off by default.** If you turn on **Settings → Help improve HaltNow**, crash reports and which features get used are sent through Firebase. **Never** the names of your apps, websites, places or rules.
- **Location** is used only for place-based blocks, and only asked for when you create one. It comes from Google Play services, or from Android's own location if you choose the less precise option in Advanced settings.

## FAQ

<details>
<summary><b>Why does HaltNow need Accessibility?</b></summary>
<br>
Accessibility is the only way an Android app can see which app or website is on screen and step in when it's blocked. HaltNow uses it for that and nothing else: it doesn't read your messages or what you type, and nothing it sees leaves your phone. Without it, nothing can be blocked, so it's the one permission asked at first launch.
</details>

<details>
<summary><b>Why do I have to "Allow restricted settings"?</b></summary>
<br>
Since Android 13, apps installed from outside the Play Store can't turn on Accessibility until you allow it once in **App info**. It's a safety check from Android, not something HaltNow adds.
</details>

<details>
<summary><b>Why isn't HaltNow on the Play Store?</b></summary>
<br>
The Play Store limits how apps may use Accessibility and device admin, which are exactly what make HaltNow hard to bypass. Publishing on GitHub keeps it fully functional.
</details>

<details>
<summary><b>Is there a password or an emergency unlock?</b></summary>
<br>
No, on purpose. Passwords get shared, written down or guessed in a weak moment. Time is the only key: wait out your Time Delay and the change applies by itself.
</details>

<details>
<summary><b>Can I uninstall it?</b></summary>
<br>
Yes. Go to **Settings → Uninstall HaltNow**. After your Time Delay, admin rights and Prevent bypasses mode turn off and stay off, and you can uninstall it like any other app.
</details>

<details>
<summary><b>What if I restart my phone or change the clock?</b></summary>
<br>
Blocks and countdowns survive restarts and force stops, and protection is back before you even unlock the phone. With Prevent bypasses mode on, the date and time settings are guarded too.
</details>

<details>
<summary><b>What if I turn location off?</b></summary>
<br>
Place-based blocks switch on wherever you are. Turning location off never unlocks anything.
</details>

<details>
<summary><b>Can I avoid using Google services?</b></summary>
<br>
Mostly, yes. HaltNow needs no Google account and doesn't come from the Play Store. Google is involved in only two places, and you can turn both off:

- **Location**: place-based blocks use Google Play services by default because it's the most precise. Turning on **Settings → Advanced → Use a less precise location function** switches to Android's own location, without Google. Since it can make place blocks less accurate, turning it on waits for your Time Delay.
- **Analytics**: sent through Google's Firebase only if you turn on **Settings → Help improve HaltNow**. It's off by default.

Phones without Google Play services at all haven't been tested yet.
</details>

<details>
<summary><b>Which phones does it support?</b></summary>
<br>
Android 17 or newer. HaltNow is built and tested on Pixel phones with stock Android; other brands change their settings screens, so some protections may behave differently there.
</details>

<details>
<summary><b>Is it free?</b></summary>
<br>
Yes, with no ads and no in-app purchases.
</details>

<br>

## License

HaltNow is **source-available** under the [PolyForm Strict License 1.0.0](LICENSE.md): you can read the code and use the app for free, but you can't redistribute it or publish modified versions. Contributions are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md).

<div align="center"><sub>HaltNow is in early development. Feedback and bug reports are welcome in <a href="https://github.com/teoang/HaltNow/issues">Issues</a>.</sub></div>
