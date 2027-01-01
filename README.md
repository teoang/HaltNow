<div align="center">

<a href="https://teoang.github.io/HaltNow/"><img src=".github/assets/cover.webp" width="100%" alt="HaltNow: the blocker you can't just turn off. No passwords. No workarounds. Just time."></a>

<br><br>

<a href="https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk"><img src=".github/assets/download-apk.svg" width="260" height="60" alt="Download APK"></a>

**[Play with it on the website](https://teoang.github.io/HaltNow/)**

<sub>Android 17 or newer. Free, no ads, no account.</sub>

</div>

## Why HaltNow

App blockers on the Play Store can only go so far.

Android doesn't really give normal apps a way to block other apps, let alone hide Reels or Shorts. The only thing that works well is the accessibility API, which was made for people with disabilities. Google does let blockers use it, but [there's a catch](https://support.google.com/googleplay/android-developer/answer/16558241): they can't use it to stop you from turning them off or uninstalling them, unless it's for parental control or a work phone.

That's a problem, because a blocker you can delete in five seconds is easy to get around.

That's why HaltNow is on GitHub and not on the Play Store.

- **Your data stays with you.** There's no account and no HaltNow server. It only goes online for updates and for the map when you choose a place. Crash reports are off unless you turn them on.
- **Open source.** Anyone can read the code. You can even [build the app yourself](REPRODUCIBLE_BUILDS.md) and check it's the same one you downloaded.

## Main feature

<img align="right" src=".github/assets/block.webp" width="160" alt="Opening YouTube: HaltNow covers it with a page that says YouTube is blocked">

Most blockers have an off button, and in a weak moment you press it. HaltNow puts time between you and that button.

That time is the `Time delay`: how long you have to wait before a change that loosens your rules takes effect. You choose it, from a few seconds to 7 days.

Say your delay is 1 hour and you want to unblock YouTube. You make the change in HaltNow, but YouTube stays blocked for another hour, then unblocks by itself. If you change your mind while you wait, you can cancel it.

Making a rule stricter never has to wait. Shortening the delay does, so you can't use that to skip it.

<br clear="right">

## Features

<img src=".github/assets/screens.webp" width="100%" alt="Five screens: your profiles, days and hours, a change that waits, Dumbphone mode, and the page shown when you try to uninstall">

You put your rules in profiles, like "Work" or "Sleep". Each one has its own apps, times and places.

**What to block**

- **`Apps`:** block an app, limit it or always allow it. You also choose what happens to all the others.
- **`Categories`:** block a whole group at once, including the apps you install later.
  - `Social media`
  - `Video`
  - `Music & audio`
  - `Productivity`
  - `Messaging`
  - `Forums`
  - `Browsers`
  - `News`
  - `Games`
  - `Shopping`
  - `Dating`
  - `Betting`
  - `AI`
  - `Payments`
- **`Daily limits`:** give an app some minutes a day, or a number of opens. When you've used them up, it's blocked until the next day. You can also give one limit to a whole category, shared by its apps.
- **`Screen time`:** one limit for the whole phone, all apps together.
- **`Websites`:** block a site, just one part of it, or everything except the sites you pick.
- **YouTube:** block `YouTube Shorts`, `YouTube Subscriptions` or both. It works in the app and on the website. The rest of YouTube still works.
- **Instagram:** block `Instagram Reels`. It works in the app and on the website. The rest of Instagram still works.
- **WhatsApp:** block `WhatsApp Updates`, `WhatsApp Communities` or both. The rest of WhatsApp still works.
- **`Apps installed later`:** you can include or exclude the other apps you'll install later. If you include them, they start out blocked.

**When and where**

- **`When`:** pick the days and as many time slots as you need, or keep a profile on all the time.
- **`Where`:** block only in the places you choose, like the office or the gym, or everywhere except those places.

**Fewer distractions**

- **`Dumbphone mode`:** block everything except calls, messages and maps. You choose for how long, from 15 minutes to 3 hours. You can also start it by holding the app icon.
- **`Hide notifications from blocked apps`:** they disappear, and come back when the block ends.
- **`Pause playback`:** a blocked app can't keep playing audio or video in the background.
- **`Do Not Disturb`:** turn it on while a profile is blocking, with the options you want.
  - `Allow all notifications`
  - `Grayscale`, also `Except during calls`
  - `Keep the screen dark`
  - `Dim the wallpaper`
  - `Enable dark theme`
- **`Your reason`:** write why you made a profile in its `Nudges`. You read it when the profile blocks something.
- **`Open instead`:** pick up to 3 apps in a profile's `Nudges`. When it blocks something, you can open one of them instead.
- **`Check in`:** after a while in an app with a daily limit or a pause, HaltNow asks if you still want to be there. Set the time in a profile's `Nudges`.

**Taking a break**

- **`Pause`:** stops one profile for a while, then it starts again by itself. Pausing has to wait for your delay.
- **`Vacation mode`:** stops every profile between two dates, but HaltNow stays protected. Turning it on has to wait for your delay.
- **`Emergency mode`:** opens everything for up to a minute, then you can't use it again for hours. You hold its button for 5 seconds. On at first (30 seconds, 12-hour cooldown); you can change it or turn it off in `Settings`.
- **Calls:** your phone app is never blocked.

**Everything else**

- **`Statistics`:** see your screen time, how often you unlock the phone, what you tried to open and the apps you use most.
- **`Copy profile`:** start from one you already have instead of doing it all again.
- **`Backup and restore`:** save your profiles, settings and statistics to a file, and load them on another phone.
- **`Theme`:** light, dark or the same as your phone.
- **`Mascot`:** choose who keeps you company on `Home` and when something is blocked.
- **Emoji:** give each profile its own.
- **Updates:** new versions arrive inside the app.

[Every feature, with things to try](https://teoang.github.io/HaltNow/features.html)

## HaltNow is hard to get around

- **`Time delay`:** loosening a rule always has to wait.
- **`Strict mode`:** guards the Android settings that could stop, reset or uninstall HaltNow. Turning it off has to wait for your delay.
- **Restarts:** blocks and countdowns are still there after you restart the phone.

## Install

You need Android 17 or newer, with the phone in English.

1. Download [`HaltNow.apk`](https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk) on your phone and open it.
2. If Android asks, allow your browser to install apps.
3. Follow the setup. Updates then arrive inside the app: see [what's new](https://teoang.github.io/HaltNow/news.html).

## FAQ

### Using it

<details>
<summary><b>How does the delay work?</b></summary>
<br>

The `Time delay` is how long you have to wait before a change that loosens your rules takes effect. You choose it, from a few seconds to 7 days.

Say your delay is 1 hour and you want to unblock YouTube. You make the change in HaltNow, but YouTube stays blocked for another hour, then unblocks by itself. If you change your mind while you wait, you can cancel it.

Making a rule stricter never has to wait. Shortening the delay does, so you can't use that to skip it.

</details>

<details>
<summary><b>What if I want to turn off a profile?</b></summary>
<br>

Tap its switch. It turns off when your delay is over, and until then you can change your mind in one tap. If you only need a break, `Pause` works the same way, and the profile starts again by itself.

</details>

<details>
<summary><b>What if I really need a blocked app?</b></summary>
<br>

Hold `Emergency mode` on the block page for 5 seconds: it opens everything for up to a minute, then you can't use it again for 1 to 24 hours. You can change both or turn it off in `Settings`.

</details>

<details>
<summary><b>What if there's an emergency?</b></summary>
<br>

You can always make a call: HaltNow never blocks your phone app. Android's Safety app and Settings always open too, except for the few settings that `Strict mode` protects.

</details>

<details>
<summary><b>Yes, but what if I manage to do XYZ and bypass HaltNow?</b></summary>
<br>

Turn on `Strict mode`. Try it, you won't be able to.

</details>

<details>
<summary><b>Can I get out of a block by restarting the phone?</b></summary>
<br>

No. When the phone comes back on, your blocks and countdowns are still there.

</details>

<details>
<summary><b>Which browsers does it work with?</b></summary>
<br>

Website, link, `YouTube Shorts`, `YouTube Subscriptions` and `Instagram Reels` blocking works in these browsers:

<table>
<tr>
<td><img src="site/img/browsers/chrome.svg" width="22" height="22" align="absmiddle" alt=""> <b>Chrome</b><br><sub>also Beta, Dev, Canary</sub></td>
<td><img src="site/img/browsers/firefox.svg" width="22" height="22" align="absmiddle" alt=""> <b>Firefox</b><br><sub>also Beta, Nightly</sub></td>
<td><img src="site/img/browsers/firefox-focus.svg" width="22" height="22" align="absmiddle" alt=""> <b>Firefox Focus</b></td>
</tr>
<tr>
<td><img src="site/img/browsers/brave.svg" width="22" height="22" align="absmiddle" alt=""> <b>Brave</b><br><sub>also Beta</sub></td>
<td><img src="site/img/browsers/opera.svg" width="22" height="22" align="absmiddle" alt=""> <b>Opera</b></td>
<td><img src="site/img/browsers/vivaldi.svg" width="22" height="22" align="absmiddle" alt=""> <b>Vivaldi</b></td>
</tr>
<tr>
<td><img src="site/img/browsers/cromite.webp" width="22" height="22" align="absmiddle" alt=""> <b>Cromite</b></td>
<td><img src="site/img/browsers/helium.webp" width="22" height="22" align="absmiddle" alt=""> <b>Helium</b></td>
<td><img src="site/img/browsers/fennec.webp" width="22" height="22" align="absmiddle" alt=""> <b>Fennec F-Droid</b></td>
</tr>
<tr>
<td><img src="site/img/browsers/iceraven.webp" width="22" height="22" align="absmiddle" alt=""> <b>Iceraven</b></td>
<td><img src="site/img/browsers/ironfox.svg" width="22" height="22" align="absmiddle" alt=""> <b>IronFox</b></td>
<td><img src="site/img/browsers/waterfox.svg" width="22" height="22" align="absmiddle" alt=""> <b>Waterfox</b></td>
</tr>
</table>

Tested versions: Chrome 145, Firefox 162, Firefox Focus 162, Brave 1.101, Opera 105, Vivaldi 8.3, Cromite 153, Helium 159, Fennec F-Droid 162, Iceraven 2.55, IronFox 162 and Waterfox 1.2. As long as a browser doesn't change in a major way, newer versions should keep working.

After testing, HaltNow cannot support:

<table>
<tr>
<td><img src="site/img/browsers/samsung-internet.svg" width="22" height="22" align="absmiddle" alt=""> <b>Samsung Internet</b></td>
<td><img src="site/img/browsers/edge.svg" width="22" height="22" align="absmiddle" alt=""> <b>Microsoft Edge</b></td>
</tr>
<tr>
<td><img src="site/img/browsers/duckduckgo.webp" width="22" height="22" align="absmiddle" alt=""> <b>DuckDuckGo</b></td>
<td><img src="site/img/browsers/kiwi.webp" width="22" height="22" align="absmiddle" alt=""> <b>Kiwi Browser</b></td>
</tr>
</table>

While you're blocking a website, HaltNow blocks all other browsers, so you can't use them to get around it.

</details>

<details>
<summary><b>Does it work without internet?</b></summary>
<br>

Yes. HaltNow only goes online to check for updates, and to load the map or look up an address when you choose a place.

</details>

<details>
<summary><b>Can I use it to control someone else's phone?</b></summary>
<br>

It's not made for that. There's no password: whoever has the phone can change the rules, they just have to wait for the delay.

</details>

<details>
<summary><b>I set the delay too long. Now what?</b></summary>
<br>

You can choose a shorter one, but you have to wait for the current delay first. If your delay is 3 days and you change it to 1 hour, it becomes 1 hour after 3 days.

</details>

<details>
<summary><b>How do I uninstall it?</b></summary>
<br>

In `Settings`, tap `Uninstall HaltNow`. If `Strict mode` is on, turn it off first and wait for your delay.

</details>

### Rules, with examples

<details>
<summary><b>If I take an app out of a category's limit, do the others get its minutes back?</b></summary>
<br>

Yes, but only after your delay.

Say your delay is 1 hour. Your profile blocks every app, except `Social media`, which gets 60 minutes a day. You've used Instagram for 40 minutes and TikTok for 20, so both are blocked until tomorrow.

At 15:00 you take Instagram out of the limit:

- Instagram is now blocked like every other app. That's stricter, so it happens right away.
- TikTok gets Instagram's 40 minutes back. That's looser, so it stays blocked until 16:00.

</details>

### Phones and installing

<details>
<summary><b>Which phones does it work on?</b></summary>
<br>

Android 17 or newer, with the phone in English. It's built and tested on Pixel phones.

</details>

<details>
<summary><b>Is there an iPhone version?</b></summary>
<br>

No, only Android.

</details>

<details>
<summary><b>Why does my phone have to be in English?</b></summary>
<br>

For now HaltNow only works in English. More languages are on the way.

</details>

<details>
<summary><b>How do I install it?</b></summary>
<br>

Download `HaltNow.apk` on your phone and open it. If Android asks, allow your browser to install apps. The setup takes you through the rest.

</details>

<details>
<summary><b>Can I install it with Advanced Protection on?</b></summary>
<br>

No. Android's Advanced Protection blocks apps that don't come from the Play Store, and HaltNow is one of them.

</details>

<details>
<summary><b>Can I move everything to a new phone?</b></summary>
<br>

Yes, in two ways:

1. With Android's backup: if it's on, your profiles, settings and statistics come back when you install HaltNow on the new phone.
2. With a file: in `Settings`, open `Backup and restore`, save it and load it on the new phone.

Either way, your profiles start off, so you can check them before turning them on.

</details>

<details>
<summary><b>My blocks stop working after a while. Why?</b></summary>
<br>

Some phones close apps in the background to save battery, and HaltNow with them. First, check that HaltNow is excluded from battery optimization.

If it still happens, look for your phone on [Don't kill my app](https://dontkillmyapp.com), a site by Urbandroid Team. It explains which settings to change for each brand.

</details>

<details>
<summary><b>Why isn't it on the Play Store?</b></summary>
<br>

Because of [Google's rules](https://support.google.com/googleplay/android-developer/answer/16558241). A blocker on the Play Store can't use accessibility to stop you from turning it off or uninstalling it. HaltNow does that when `Strict mode` is on, so it's on GitHub instead.

</details>

<details>
<summary><b>What are beta versions?</b></summary>
<br>

New versions, earlier, with a few more bugs. Turn them on in `Settings`, under `Updates`.

</details>

### Privacy

<details>
<summary><b>How can I trust the app?</b></summary>
<br>

You don't have to. Get your favorite coding agent, install its GitHub plugin, sign in to it, and send your agent this:

> Use the GitHub plugin. Clone this repo only to answer the question below, then delete it: https://github.com/teoang/HaltNow
>
> I'd like to use this app, but it asks for many permissions that, according to the developer, are necessary. Can you please explain to me whether that's right?

</details>

<details>
<summary><b>What leaves my phone?</b></summary>
<br>

Nothing about how you use it, unless you choose otherwise below. There's no account, no ads and no server of ours. HaltNow goes online to check GitHub for updates, and to load the map or look up an address when you choose a place.

</details>

<details>
<summary><b>What happens to my location?</b></summary>
<br>

HaltNow never sends it to us. To find where you are, it uses Google Play services and Google's Location Accuracy, which follow Google's own privacy policy.

If you turn on `Privacy-preserving location`, HaltNow asks Android instead. On many phones, though, Google still provides it.

When you choose a place, the map comes from OpenFreeMap or Esri. What you type in the search, and the point you choose, go to your phone's search service, usually Google, to find the address. This also happens with `Privacy-preserving location` on.

</details>

<details>
<summary><b>Is it free?</b></summary>
<br>

Yes, all of it. There are no ads and nothing to pay for.

</details>

<details>
<summary><b>How do you make money?</b></summary>
<br>

This is just a fun side project, and I don't plan to make a living from it.

</details>

<details>
<summary><b>Can I read the code?</b></summary>
<br>

Yes, [all of it](https://github.com/teoang/HaltNow). HaltNow is open source under the GPL-3.0 license: you can change it and share your own version, as long as you share its code too.

</details>

<details>
<summary><b>How do I know the APK comes from that code?</b></summary>
<br>

From version 0.2.15, you can check it in two ways:

1. Quick: GitHub signs a statement of which code each APK was built from. One command verifies it.
2. Thorough: rebuild the APK yourself and get the same file, byte by byte. GitHub does this too, before publishing each new version.

[How to do both](REPRODUCIBLE_BUILDS.md)

Every APK is signed with the same key. Its certificate's SHA-256 is `961fab1d62b276a758146041c89e5fbc5a11683ab3e1116e96978d180915c7a6`.

</details>

<details>
<summary><b>And the crash reports?</b></summary>
<br>

Off by default. If you turn on `Help improve HaltNow`, Google Firebase gets crash reports, the features you use and a few numbers, like the length of your delay. Never the names of your apps, websites, places or rules.

</details>

<details>
<summary><b>What about Android backups?</b></summary>
<br>

If backup is on in Android, your profiles, settings and statistics are saved to your own Google account, like those of other apps. You can turn it off in Android's settings.

</details>

### Permissions

HaltNow only asks for a permission when it needs it, and tells you why.

<details>
<summary><b>Accessibility</b></summary>
<br>

HaltNow uses it to see which app or website is open and block it. With `Strict mode` on, it also stops anyone from switching off the protection. HaltNow doesn't read your messages or what you type.

HaltNow asks you during setup.

Without it, HaltNow can't block anything.

</details>

<details>
<summary><b>Allow restricted settings</b></summary>
<br>

Android asks for it before you can turn on Accessibility, because HaltNow doesn't come from the Play Store. You do it once, in `App info`.

HaltNow asks you during setup, if Android blocks Accessibility.

Without it, you can't turn on Accessibility.

</details>

<details>
<summary><b>Usage access</b></summary>
<br>

HaltNow uses it to see how long you spend in each app.

HaltNow asks you during setup.

Without it, daily limits and statistics don't work.

</details>

<details>
<summary><b>Battery optimization</b></summary>
<br>

HaltNow uses it to keep running in the background. Android can stop apps to save battery, and this tells it to leave HaltNow alone.

HaltNow asks you during setup.

Without it, Android may stop HaltNow now and then, and your blocks with it.

</details>

<details>
<summary><b>Notifications</b></summary>
<br>

HaltNow uses it to show you countdowns, today's screen time and new updates.

HaltNow asks you during setup.

Without it, your blocks still work, but you don't see any of that.

</details>

<details>
<summary><b>Notification access</b></summary>
<br>

HaltNow uses it to hide notifications from blocked apps, pause what's playing and turn on Do Not Disturb. All of it happens on your phone.

HaltNow asks you when you turn on one of those options.

Without it, those three options don't work.

</details>

<details>
<summary><b>Location, all the time</b></summary>
<br>

HaltNow uses it to know when you get to one of your places, even with the screen off. Your location is never sent to us.

HaltNow asks you when you add a place.

Without it, places don't work, but everything else does.

</details>

<details>
<summary><b>Device admin</b></summary>
<br>

HaltNow uses it to stop Android from uninstalling it. That's all: it can't lock or erase your phone.

HaltNow asks you when you turn on `Strict mode`.

Without it, HaltNow is easier to uninstall, but everything else works.

</details>

<details>
<summary><b>Install unknown apps</b></summary>
<br>

HaltNow uses it to install its own updates, which it downloads from GitHub.

HaltNow asks you when you install the first update.

Without it, you have to update by hand.

</details>

## Thanks

[Curbox](https://github.com/curbox-app/curbox-android) by Nethical, an open source app blocker (GPL-3.0-or-later). HaltNow's `App sections` build on its work.

## License

HaltNow is open source under the [GNU GPL 3.0](LICENSE.md), with a few [additional terms](LICENSE-EXCEPTIONS.md): you can use, change and share it. If you share your own version, share its code under the same license and give it another name and icon. Fonts and emoji are listed in the [third-party notices](THIRD_PARTY_NOTICES.md).

Found a bug? [Open an issue](https://github.com/teoang/HaltNow/issues). Want to help? Read [CONTRIBUTING.md](CONTRIBUTING.md).
