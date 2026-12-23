# HaltNow

> An Android blocker you can’t just turn off in a weak moment. No passwords. No workarounds. Just time.

Most blockers have an off button, and in a weak moment you press it. HaltNow puts time between you and that button.

- Platform: Android 17 or newer, with the phone in English. Built and tested on Pixel phones.
- Price: free, with no ads and no account.
- Where to get it: an APK on GitHub. It is not on the Play Store.
- License: open source, GPL-3.0. You can use, change and share it; if you share your own version, share its code too, with another name and icon.
- Privacy: no server of its own. Crash reports and usage numbers are off by default.

## How it works

You choose a `Time delay`, from seconds to 7 days. Then there are three rules:

| Rule | When you… | HaltNow… |
|---|---|---|
| R1 | make a rule stricter | applies it at once |
| R2 | make a rule looser | applies it after your delay |
| R3 | change your mind while waiting | cancels it in one tap |

Turning a profile off, unblocking an app, and uninstalling with `Prevent bypasses mode` on are all R2.

## Features

### What you block

- **Apps**: Block, limit or allow each app, and choose what happens to all the others.
- **Categories**: Social media, Video, Games, AI and ten more. One tap covers the whole group, and the apps you install later.
- **Daily limits**: Minutes or opens a day, for one app or for a category that shares them.
- **Screen time**: One daily limit for all apps together. When it runs out, every app is blocked for the rest of the day.
- **Websites**: A whole site, only part of it, or every site except the ones you pick.
- **Block YouTube Shorts**: In the app and on the website. YouTube Subscriptions can go too.
- **Block Instagram Reels**: In the app and on the website. The rest of Instagram stays.
- **Block WhatsApp Updates**: Status and channels. Communities has a switch of its own. Your chats stay.
- **Block new apps**: What you install later starts out blocked, until you allow it.

### When and where

- **Days and times**: Pick the days, and as many times a day as you need.
- **Always while on**: No schedule: it blocks for as long as the profile is on.
- **Where**: Block only at a place, or everywhere except there. Profiles can share places.

### Peace and quiet

- **Dumbphone mode**: Only calls, messages and maps, from 15 minutes to 3 hours. You can start it from the app icon.
- **Hide notifications**: Those of blocked apps disappear, and come back when the profile stops blocking.
- **Pause playback**: Stops audio and video that blocked apps play in the background.
- **Do Not Disturb**: Each profile has its own: who can reach you, and display settings like grayscale.

### What makes it hold

- **Time delay**: From seconds to 7 days. Stricter applies at once, looser waits.
- **Waiting changes**: See everything that’s about to get looser, and cancel it in one tap.
- **Prevent bypasses mode**: Guards the Android settings that could stop, reset or uninstall HaltNow. It is optional, and turning it off waits for your delay.
- **Restarts**: Blocks and countdowns are still there when the phone comes back on.

### Ways out

- **Pause**: Stops one profile for a while, after your delay. It starts again by itself.
- **Vacation mode**: Rests every profile between two dates. The protection stays on.
- **Emergency mode**: Opens everything for up to a minute, then makes you wait hours. Off until you turn it on.
- **Calls**: Your phone app is never blocked.

### Yours to keep

- **Statistics**: Screen time, unlocks, blocked attempts and your most used apps. They never leave your phone.
- **Copy profile**: Start from one you already have. Each can have its own emoji.
- **Mascot**: Blob, Fuzzy, Hal or Mochi. They’re on Home, and there when something is blocked.
- **Theme**: Light, dark, or the same as your phone.
- **Backup and restore**: Save your profiles and settings to a file, and load them on another phone.
- **Updates**: They arrive inside the app. They can wait for your delay too.

## Questions

### Using it

#### How does the delay work?

You choose how long it is, from seconds to 7 days. Making a rule stricter works at once. Making it looser waits for your delay and then happens on its own, and while you wait you can cancel it in one tap.

#### What if I want to turn off a profile?

Tap its switch. It turns off when your delay is over, and until then you can change your mind in one tap. If you only need a break, **Pause** works the same way, and the profile starts again by itself.

#### What if I really need a blocked app?

Turn on **Emergency mode** before you need it: it adds a button to the block page that pauses every block for a few seconds, then makes you wait hours before the next time.

#### What if there’s an emergency?

Your phone app is never blocked, so you can always call. Android’s emergency app and Settings stay available too.

#### Yes, but what if I manage to do XYZ and bypass HaltNow?

Turn on **Prevent bypasses mode**. Try it, you won’t be able to.

#### Can I get out of a block by restarting the phone?

No. When the phone comes back on, your blocks and countdowns are still there.

#### I set the delay too long. Now what?

Shortening it waits for the current delay, and then applies on its own. That’s the whole idea, so start short: thirty seconds is enough to try it.

#### How do I uninstall it?

In **Settings**, tap **Uninstall HaltNow**. If **Prevent bypasses mode** is on, turn it off first and wait for your delay.

### Phones and installing

#### Which phones does it work on?

Android 17 or newer, with the phone in English. It’s built and tested on Pixel phones.

#### How do I install it?

Download **HaltNow.apk** on your phone and open it. If Android asks, allow your browser to install apps. The setup takes you through the rest.

#### Why isn’t it on the Play Store?

Google Play restricts the same Android features that make HaltNow hard to bypass. Publishing on GitHub keeps every protection working.

#### What are beta versions?

New versions, earlier, with a few more bugs. Turn them on in **Settings**, under **Updates**.

### Privacy

#### How can I trust the app?

You don’t have to. Get your favorite coding agent, install its GitHub plugin, sign in to it, and send your agent this:

Use the GitHub plugin. Clone this repo only to answer the question below, then delete it: https://github.com/teoang/HaltNow

I’d like to use this app, but it asks for many permissions that, according to the developer, are necessary. Can you please explain to me whether that’s right?

#### What leaves my phone?

Nothing about how you use it, unless you choose otherwise below. There’s no account, no ads and no server of ours. HaltNow goes online to check GitHub for updates, and to load the map or look up an address when you choose a place.

#### How do you make money?

This is just a fun side project, and I don’t plan to make a living from it.

#### Can I read the code?

Yes, [all of it](https://github.com/teoang/HaltNow). HaltNow is open source under the GPL-3.0 license: you can change it and share your own version, as long as you share its code too.

#### How do I know the APK comes from that code?

From version 0.2.15, you can check it in two ways:

1) Quick: GitHub signs a statement of which code each APK was built from. One command verifies it.

2) Thorough: rebuild the APK yourself and get the same file, byte by byte. GitHub does this too, after publishing each new version.

[How to do both](https://github.com/teoang/HaltNow/blob/main/REPRODUCIBLE_BUILDS.md)

#### And the crash reports?

Off by default. If you turn on **Help improve HaltNow**, Google Firebase gets crash reports, the features you use and a few numbers, like the length of your delay. Never the names of your apps, websites, places or rules.

#### What about Android backups?

If backup is on in Android, your profiles and settings are saved to your own Google account, like those of other apps. Statistics aren’t included. You can turn it off in Android’s settings.

### Permissions

HaltNow asks for each one on a page of its own, and only when it needs it.

#### Accessibility

When: always.

Lets HaltNow see which app or website is open, so it can block it, and stop its own protection from being switched off. It doesn’t read your messages or what you type.

Without it, nothing can be blocked.

#### Allow restricted settings

When: during setup.

Not something HaltNow uses. Android locks Accessibility for apps that don’t come from the Play Store, and this is how you tell it that you trust the app. You do it once, in **App info**.

Without it, Android won’t let you turn on Accessibility.

#### Usage access

When: for limits and statistics.

Lets HaltNow read Android’s own count of the time you spend in each app.

Without it, daily limits and statistics can’t count.

#### Battery optimization

When: during setup.

Android may stop apps in the background to save power. The exception keeps blocks and countdowns running.

Without it, Android may stop HaltNow now and then.

#### Notifications

When: during setup.

Shows the countdowns, today’s screen time, and a note when an update is ready.

Without it, blocks still work, you just don’t see those.

#### Notification access

When: only for some options.

Lets a profile hide the notifications of blocked apps, pause what is playing and turn on Do Not Disturb. All of it happens on your phone.

Without it, those three options don’t work.

#### Location, all the time

When: only for places.

Tells HaltNow when you get to a place you added to a profile, even with the screen off. HaltNow never sends your location to us.

Without it, you can use everything except places.

#### Device admin

When: only with Prevent bypasses mode.

Has one job: Android won’t uninstall HaltNow while it’s on. HaltNow asks for no other admin power, so it can’t lock or erase your phone.

Without it, everything else works the same.

#### Install unknown apps

When: for updates.

Lets HaltNow install its own new versions, which it downloads from GitHub.

Without it, you update by hand.

## Links

- [Website](https://teoang.github.io/HaltNow/): the pages for people, with things to try
- [Features](https://teoang.github.io/HaltNow/features.html): every feature, each group followed by its demos
- [Privacy and permissions](https://teoang.github.io/HaltNow/privacy.html)
- [Questions](https://teoang.github.io/HaltNow/faq.html): using it, phones and installing
- [Contact](https://teoang.github.io/HaltNow/contact.html)
- [Full text of the website](https://teoang.github.io/HaltNow/index.md): everything in one file, in Markdown
- [Source code](https://github.com/teoang/HaltNow): the whole Android app, in Kotlin
- [README](https://github.com/teoang/HaltNow/blob/main/README.md)
- [What’s new](https://teoang.github.io/HaltNow/news.html): the latest versions, betas included
- [Full release notes](https://github.com/teoang/HaltNow/blob/main/CHANGELOG.md): every version
- [Download the latest APK](https://github.com/teoang/HaltNow/releases/latest/download/HaltNow.apk)
- [License](https://github.com/teoang/HaltNow/blob/main/LICENSE.md): GPL-3.0
- [Report a problem](https://github.com/teoang/HaltNow/issues)
