# Changelog

Release notes for every HaltNow version, newest first. Each `## X.Y.Z` section is copied
to the notes of GitHub release `vX.Y.Z` by `.github/workflows/changelog.yml`. The app shows
them in `What's new`, and the website on its [What's new](https://teoang.github.io/HaltNow/news.html) page. Notes for a beta
that isn't out yet go first, under `## Next`: `release.yml` publishes them with it and writes its version here. Use `### New features`, `### Improvements` and `### Bug fixes`.

## 0.2.28 — 2027-01-01

### New features
- `Your reason`: write why you made a profile and read it when it blocks something
- `Open instead`: pick up to 3 apps to open when a profile blocks something
- `Check in`: after a while in an app, HaltNow asks if you still want to be there
- `Except during calls`: with `Grayscale` on, the colors come back in calls and video calls

### Improvements
- New full-screen map to choose a place
- Refreshed block screen
- Hold `Emergency mode` for 5 seconds to use it, so you can't start it by mistake
- Clearer options in app limits and `Do Not Disturb`
- `Unblock` is now called `Pause block`
- Shorter times, like `13h 24m` instead of `13 h 24 m`
- If your saved rules get damaged, HaltNow goes back to the last ones it could read

### Bug fixes

## 0.2.27 — 2026-12-31

### New features

### Improvements
- Limited apps can now be blocked too
- Easier profile creation
- Blocked pages and custom `App sections` are covered faster
- Stronger `Strict mode`

### Bug fixes
- Fixed `Do Not Disturb` sometimes not turning on with its profile

## 0.2.25 — 2026-12-30

### New features
- New `Time per use` limit: use an app for a set time or choose each time, then it's blocked for as long as you want
- New `Longer each open` option: `Pause before opening` gets longer every time you open the app
- New `Grayscale` option: the screen turns black and white while you use the app
- New `Count background playback` option: music and videos count even with the screen off
- `Time used pill`: see today's time in each app while you use it. Turn it on in `Settings`

### Improvements
- Limits now explain what each option does
- `Hide notifications from blocked apps` and `Pause playback from blocked apps` are now in `Apps`
- `Do Not Disturb` now has its own page in each profile
- `Blocked` and `Limited` in `Apps` can be closed
- In split screen and picture in picture, each app now has its own pill
- Pills now move with their app when you leave or resize it
- Less battery used by place checks while the phone is still
- Improved `Strict mode`

### Bug fixes
- Fixed blocked attempts being counted as opens

## 0.2.24 — 2026-12-29

### New features
- Add your own `App sections` (BETA)
- `Troubleshooting` in `Settings`
- New mascots: Pip, Volt and Nova replace Blob, Fuzzy and Mochi

### Improvements
- New `Danger zone` in `Settings`
- Refreshed look at the top of the app

### Bug fixes
- Fixed the block screen appearing twice
- Fixed some apps staying in Recents after being blocked
- Fixed time still being counted with HaltNow turned off in Accessibility

## 0.2.23 — 2026-12-28

### New features

### Improvements

### Bug fixes
- Fixed "Clear blocked apps from Recents" being jumpy and sometimes closing allowed apps
- Fixed apps staying in Recents when their block started while it was open

## 0.2.22 — 2026-12-28

### New features

### Improvements

### Bug fixes
- Fixed "Hidden by HaltNow" flickering in some apps

## 0.2.21 — 2026-12-28

### New features

### Improvements
- `App sections` covers now move and disappear together with the app

### Bug fixes

## 0.2.20 — 2026-12-28

### New features
- Completely new `App sections`
- `Clear blocked apps from Recents` in `Settings` > `General`

### Improvements
- `App sections` now hides feeds and tabs when it can, instead of closing them

### Bug fixes
- Blocking a category could leave some of its apps open

## 0.2.19 — 2026-12-27

### New features

### Improvements
- Set `Ask how long` breaks and daily `Screen time` limits in 5-minute steps
- New app limits start with nothing selected
- `Emergency mode` is on by default on new installs
- More consistent vibrations and clearer texts

### Bug fixes
- Stronger `Time Delay` for `Ask how long` breaks

## 0.2.18 — 2026-12-27

### New features
- `Time left pill`: a small countdown on screen during the last minute of a time limit or chosen stay, with an option in `Settings` > `General` to keep it visible the whole time
- `Excluded from screen time` in `Settings` > `General`: pick apps that don't count in `Statistics` or toward daily `Screen time` limits
- Your `Statistics` are now included when you export or restore a backup

### Improvements
- On the `Pause before opening` screen, `Not now` is now the main button at the top, and `Open` or `Ask how long` choices appear below only after the pause ends
- Screen time in `Statistics` matches Android's Digital Wellbeing even more closely, and `Most used apps` can now expand to show more apps
- Refreshed icons throughout the app, predictive back animations, and smoother transitions
- Cleaner profile editing: remove apps and categories with one tap, limits waiting on `Time Delay` stay locked in their sheet, and `Dumbphone mode`'s `Stop` button is now `Stop early`

### Bug fixes
- Fixed edge cases in category open limits, `Ask how long` breaks, and `Time Delay` changes

## 0.2.17 — 2026-12-26

### New features
- `Pause before opening`: breathe with your mascot for a few seconds before an app opens
- `Ask how long you want to stay`: choose a time each time you open an app, then it's blocked for a while
- Website blocking now works in Firefox Nightly, Cromite, Helium, Fennec, Iceraven, IronFox and Waterfox

### Improvements
- Each limit now has its own switch
- Hold `−` or `+` to change a value faster
- Daily limits also count picture-in-picture time
- Each waiting change now counts down on its own, without affecting the others
- More reliable website blocking
- Edge, Samsung Internet, DuckDuckGo and Kiwi Browser are no longer supported

### Bug fixes
- Some changes that make a profile stricter waited for the `Time Delay` instead of applying at once
- Opens could be counted wrong in split screen

## 0.2.16 — 2026-12-25

### New features
- `Unblock` a single app, website or app section for some time
- Customize `Dumbphone mode`

### Improvements
- `Prevent bypasses mode` is now called `Strict mode`
- `Waiting changes` are grouped by profile, `Dumbphone mode`, `Unblock` and `Settings`
- Cleaner `Home`, profile and `Settings` screens
- More reliable website blocking in Chrome and Firefox
- HaltNow restarts automatically after a crash so your blocks stay active

### Bug fixes

## 0.2.15 — 2026-12-23

### New features
- A whole new look, based on Google's Material 3 Expressive, with a new app icon
- Choose your `Mascot` in `Settings` > `General`: `Blob`, `Fuzzy`, `Hal` or `Mochi`
- While `Emergency mode` is on, a red line around the screen and a countdown show how many seconds are left, over any app
- `Copy profile`
- `Satellite view` and your live position when you choose a place
- `Cancel all` waiting changes at once
- Your profiles and settings are included in Android's backup
- HaltNow is now open source, under the GPL-3.0 license
- You can check that the app you install was built from the public code

### Improvements
- The whole app works better with the phone sideways and on large screens
- Places are much more reliable, use less battery and also work while `Location Accuracy` is off
- Changing a place's position or radius now updates it in every profile that uses it
- New map with a dark theme
- The block banner shows faster, and blocks start and end right on time
- More reliable blocking in split screen
- Screen time in `Statistics` is closer to Digital Wellbeing
- The ongoing notification also shows how much of your day the screen was on, and how many times you unlocked your phone
- Restored profiles start off, so you can review them first
- `Changelog` and `Privacy` now open on the website
- Stronger `Prevent bypasses mode`

### Bug fixes
- Fixed daily limits after a clock change
- Fixed blocks around daylight saving time changes
- Fixed some permission screens blocked by `Prevent bypasses mode`
- Fixed profile times that could be saved empty
- Fixed a crash when tapping `Uninstall HaltNow` if HaltNow was no longer a device admin app

## 0.2.14 — 2026-12-22

### New features

### Improvements
- The block banner shows faster
- Changing a place's position or radius now updates it in every profile that uses it
- The map opens in `Satellite view` when you choose a place
- The ongoing notification also shows how much of your day the screen was on, and how many times you unlocked your phone

### Bug fixes

## 0.2.13 — 2026-12-22

### New features
- A whole new look, based on Google's Material 3 Expressive
- Choose your `Mascot` in `Settings` > `General`: `Blob`, `Fuzzy`, `Hal` or `Mochi`
- New app icon

### Improvements
- Places are more reliable at home
- With the phone sideways, the navigation bar moves to the side

### Bug fixes
- Fixed a crash when tapping `Uninstall HaltNow` if HaltNow was no longer a device admin app

## 0.2.12 — 2026-12-22

### New features
- `Copy profile`
- `Satellite view` and your live position when you choose a place
- `Cancel all` waiting changes at once
- Your profiles and settings are included in Android's backup

### Improvements
- Places are much more reliable
- Place blocks use less battery
- Place blocks also apply while `Location Accuracy` is off
- Screen time in `Statistics` is closer to Digital Wellbeing
- New map with a dark theme
- More reliable blocking in split screen
- Blocks start and end right on time
- Restored profiles start off, so you can review them first
- Clearer `Privacy` text
- Stronger `Prevent bypasses mode`

### Bug fixes
- Fixed daily limits after a clock change
- Fixed some permission screens blocked by `Prevent bypasses mode`
- Fixed blocks around daylight saving time changes
- Fixed profile times that could be saved empty

## 0.2.11 — 2026-12-21

### New features
- New `Statistics` tab
- App categories: block or limit whole groups of apps, like `Social media`, `Video`, `Browsers` or `AI`, in one tap
- Set each app in a profile to `Blocked`, `Limited` (time or opens a day) or `Allowed`, while all other apps follow one setting
- `Screen time`: a daily limit for all apps together
- You can now `Pause` profiles!
- Add more than one time to a profile in `When`, like 08:00–09:00 and 09:30–10:00
- Choose an emoji for each profile
- A new full-screen picker to choose apps, with search and `Select all`
- The block screen now covers the whole screen and lists every profile blocking the app
- New options to block `YouTube Subscriptions`, `WhatsApp Updates` and `WhatsApp Communities`
- `Allow all notifications` in a profile's `Do Not Disturb` settings, so you can keep notifications on while still using display settings like `Grayscale` or `Dark theme`

### Improvements
- Places are detected more reliably (with a minimum size of 100 m), and profiles with `Where` block if location settings can't detect places
- More accurate screen time and daily limit counts
- The ongoing notification shows today's screen time
- Stronger `Prevent bypasses mode`
- `Settings` is organized into subpages, with `Emergency mode` in `Protection`
- Waiting changes are now a card at the top of `Home`, and grayed out until you tap `Cancel`
- Set `Time delay` down to the second with a new `+1 s` button
- Clearer onboarding flow
- The block screen shows when the app really unblocks, even when another profile takes over
- Profiles inside their schedule but away from their place now show `Outside area`
- The `Dumbphone mode` bar in notifications empties as time runs out
- Gentler vibrations, and `−` and `+` buttons on sliders
- `Place` is now called `Where`, and "Websites" is used everywhere instead of "sites"

### Bug fixes
- `Dumbphone mode` and Do Not Disturb keep working after a restart, even before the phone is unlocked for the first time
- Dragging a profile far enough to scroll the list no longer crashes HaltNow or turns off its accessibility permission
- Fixed a crash when `Accessibility` was turned off right after being turned on
- Changing a profile's times so that part of the day is no longer blocked now waits for the time delay
- The allow-list and `Dumbphone mode` no longer send you Home when a system screen opens over an allowed app
- Fixed Android's `Notification history` being blocked when `Prevent bypasses mode` is on

## 0.2.10 — 2026-12-20

### New features
- A new `Browsers` category

### Improvements
- Many more apps sorted into the category lists. Missing an app or found one in the wrong category? Write to us!

### Bug fixes
- Fixed apps put in the wrong category: HaltNow trusted the category each app declares for itself, and many apps declare the wrong one. Now it only trusts it for games

## 0.2.9 — 2026-12-19

### New features
- App categories: block or limit whole groups of apps, like `Social media`, `Video` or `AI`, in one tap
- A new full-screen picker to choose apps, with search and `Select all`

### Improvements
- Clearer `Apps` section in profiles: `Blocked`, `Limited` and `Screen time`

### Bug fixes
- Fixed a crash when `Accessibility` was turned off right after being turned on

## 0.2.8 — 2026-12-19

### New features

### Improvements
- Places are detected more reliably: HaltNow follows Android's location reports and asks for precise locations. Places now have a minimum size of 100 m
- If the phone's location settings can't detect places, profiles with `Where` block anyway, and the missing permissions card shows a `Fix`
- Daily limits count app time only from Android's usage data, so they're more accurate
- `Usage access` is asked during setup, and a missing one is shown with the usual card in the apps editor and in `Statistics`
- In the apps sheets, tap to choose and confirm with `Save`; closing the sheet discards the changes
- The apps editor no longer offers a choice that's the same as `All other apps`
- Changes waiting for the time delay are grayed out until you tap `Cancel`, in profiles, in Settings and on the `Dumbphone mode` `Stop` button
- The `Dumbphone mode` bar in notifications empties as time runs out
- Gentler vibration when turning on `Dumbphone mode` and `Emergency mode`
- "Websites" is used everywhere instead of "sites"

### Bug fixes
- Dragging a profile far enough to scroll the list no longer crashes HaltNow or turns off its accessibility permission
- `Dumbphone mode` and Do Not Disturb keep working after a restart, even before the phone is unlocked for the first time

## 0.2.6 — 2026-12-18

### New features
- Add more than one time to a profile in `When`, like 08:00–09:00 and 09:30–10:00
- Choose an emoji for each profile
- The block screen now covers the whole screen and lists every profile blocking the app

### Improvements
- The block screen shows when the app really unblocks, even when another profile takes over
- `Place` is now called `Where`
- Days in `When` fit on one row
- `Emergency mode` is now in the `Protection` section of Settings
- Shorter texts on the block screen and in the profile `Options`

### Bug fixes
- Changing a profile's times so that part of the day is no longer blocked now waits for the time delay

## 0.2.5 — 2026-12-18

### New features
- Set each app in a profile to `Blocked`, `Limited` (time or opens a day) or `Allowed`, while all other apps follow one setting
- `Screen time`: a daily limit for all apps together

### Improvements
- `Apps` and `Daily limits` are now one section
- Apps you install later are added to the list as `Blocked`
- Your existing rules are converted automatically, with the same blocking

### Bug fixes

## 0.2.4 — 2026-12-17

### New features

### Improvements
- `Settings` is organized into subpages
- `Short videos` and `Block new apps` are no longer in the profile `Options`
- The waiting changes card shows a hint instead of a countdown

### Bug fixes

## 0.2.3 — 2026-12-17

### New features
- A bottom navigation bar with `Home`, `Statistics` and `Settings`
- `Statistics`: screen time, unlocks and blocked attempts for today, this week and this month, plus your most used apps
- The ongoing notification shows today's screen time

### Improvements
- Waiting changes are now a card at the top of `Home`
- Profiles inside their schedule but away from their place now show `Outside area`

### Bug fixes
- The allow-list and `Dumbphone mode` no longer send you Home when a system screen opens over an allowed app

## 0.2.2 — 2026-12-16

### New features

### Improvements
- Location is tracked only while a place-based profile is on, has at least one rule, is inside its schedule, and `Vacation mode` is off
- Place-based profiles rely on geofences instead of re-checking the location on every unlock or app switch
- With `Privacy-preserving location`, the location is checked every 3 minutes instead of every minute, and not at all while the screen is off (unless Do Not Disturb, hidden notifications or `Pause playback` need it)

### Bug fixes
- No more duplicate location requests when geofencing is unavailable

## 0.2.1 — 2026-12-15

### New features

### Improvements
- `Restore a backup` is simpler and asks for confirmation in a bottom sheet
- A waiting restore shows its status under `Restore a backup` in Settings

### Bug fixes

## 0.2.0 — 2026-12-15

### New features

### Improvements
- `Strict Mode` is gone: the `Time delay` now does its job
- Cleaner Settings and permission screens
- Countdowns no longer show zero units

### Bug fixes

## 0.1.42 — 2026-12-15

### New features

### Improvements

### Bug fixes
- The in-app updater now compares the full version number, so it never misses an update

## 0.1.40 — 2026-12-15

### New features

### Improvements
- Vibration feedback when confirming `Reset HaltNow` or `Uninstall`, consistent with the rest of the app

### Bug fixes

## 0.1.39 — 2026-12-15

### New features

### Improvements
- `Prevent bypasses mode` handles system security alerts better

### Bug fixes
- Switches that wait for the `Time delay` now behave the same everywhere in the app

## 0.1.38 — 2026-12-14

### New features

### Improvements
- Better daily limits and default profile names
- Easier fixing of missing permissions
- `Prevent bypasses mode` protects more system settings, and no longer triggers by accident while scrolling Developer options

### Bug fixes
- `Get notified about updates` no longer stays on when the Updates notification channel is muted
- No more false Accessibility warning after a restart, and clearer guidance when Android stops the service (#63)
- The Setup summary no longer lets you continue while required permissions are missing
- Device Admin no longer stays active when `Prevent bypasses mode` turns off in the background
- Restoring a backup in `Setup mode` respects the `Time delay` when it turns off `Prevent bypasses mode`
- Place-based profiles no longer get stuck blocking when geofencing is unavailable, and show the right status on `Home`
- "Opens of one app" daily limits no longer block on the very first open
- No more crashes when opening external links or unavailable system Settings pages

## 0.1.37 — 2026-12-14

### New features

### Improvements
- Notification settings open only when Android doesn't show the permission prompt

### Bug fixes

## 0.1.36 — 2026-12-14

### New features

### Improvements
- Smoother permission flows, one style for missing-permission banners, and a fallback to Location settings
- Stronger vibration for bypass warnings

### Bug fixes
- The `Time delay` countdown no longer starts 1 second above the chosen delay

## 0.1.35 — 2026-12-14

### New features
- Backups now include every setting and `Vacation mode`, and are restored in `Setup mode`

### Improvements
- Simpler profile editing, `Strict Mode` activation, `Uninstall` and `Reset HaltNow`
- `What's new` is split into three sections

### Bug fixes

## 0.1.34 — 2026-12-13

### New features
- Onboarding, `Emergency mode`, the `Dumbphone mode` countdown, `Reset HaltNow` and places shared between profiles (#65–#80)
- Set up each profile's Do Not Disturb mode from HaltNow: people, apps, alarms and other interruptions, display settings and filtered notifications, laid out like Android's mode settings (#64)
- `Block Instagram Reels`, in the app and on instagram.com; profile options are grouped under General, YouTube and Instagram

### Improvements
- Stronger `Prevent bypasses mode`, and the Modes list and other apps' modes stay usable (#64)
- `Pause playback` now comes before `Hide notifications from blocked apps`
- A site blocked by a link shows that link on the block screen (wikipedia.org/wiki/cat is blocked), not just the domain (#62)
- Nested sub-options and a cleaner Update card and `What's new` dialog

### Bug fixes
- The onboarding restricted settings flow works again
- Profiles can no longer have an empty name

## 0.1.33 — 2026-12-13

### New features
- Onboarding, `Emergency mode`, the `Dumbphone mode` countdown, `Reset HaltNow` and places shared between profiles (#65–#80)

### Improvements
- Stronger `Prevent bypasses mode`

### Bug fixes

## 0.1.32 — 2026-12-12

### New features

### Improvements
- The Modes list and other apps' modes stay usable with `Prevent bypasses mode` on (#64)
- `Pause playback` now comes before `Hide notifications from blocked apps`

### Bug fixes

## 0.1.31 — 2026-12-12

### New features
- Set up each profile's Do Not Disturb mode from HaltNow: people, apps, alarms and other interruptions, display settings and filtered notifications, laid out like Android's mode settings (#64)

### Improvements

### Bug fixes

## 0.1.30 — 2026-12-12

### New features
- `Block Instagram Reels`, in the app and on instagram.com; profile options are grouped under General, YouTube and Instagram

### Improvements

### Bug fixes

## 0.1.29 — 2026-12-12

### New features

### Improvements
- A site blocked by a link shows that link on the block screen (wikipedia.org/wiki/cat is blocked), not just the domain (#62)

### Bug fixes

## 0.1.28 — 2026-12-12

### New features
- Block websites by link as well as by domain: an entry like reddit.com/r/popular blocks only that part of the site and the pages under it (#62)
- `Block YouTube Shorts`, in the YouTube app and on youtube.com/shorts
- Places have their own section in a profile: several places per profile, reuse places saved in other profiles, remove them one by one (#24)
- Reorder profiles by long-pressing and dragging them (#61)

### Improvements
- Places are tracked with geofences instead of asking for the location every minute (#56)
- Daily limits are counted from Android's usage statistics, only while the profile is active (#59)
- A blocked website is replaced with the browser's new tab page, so the browser stays usable
- Each profile turns on Do Not Disturb through its own Android rule, named after it (#52)
- `Locked for` countdowns show seconds (#60)
- App icon shortcuts are named after `Dumbphone mode` (`Dumbphone 15 min`…)
- Faster and smoother app

### Bug fixes
- A profile starting while the phone is locked no longer covers the lock screen, and lock screen apps no longer loop (#57)
- Do Not Disturb turns back on if you turn it off by hand while a profile with that option is blocking (#52)
- A finished wizard opens again from its first step (#55)

## 0.1.27 — 2026-12-12

### New features
- Places have their own section in a profile: several places per profile, reuse places saved in other profiles, remove them one by one (#24)

### Improvements
- Places are tracked with geofences instead of asking for the location every minute (#56)
- App icon shortcuts are named after `Dumbphone mode` (`Dumbphone 15 min`…)

### Bug fixes

## 0.1.26 — 2026-12-11

### New features
- Block websites by link as well as by domain (#62)
- Reorder profiles by long-pressing and dragging them (#61)

### Improvements
- Daily limits are counted from Android's usage statistics, only while the profile is active (#59)
- A blocked website is replaced with the browser's new tab page, so the browser stays usable
- Each profile turns on Do Not Disturb through its own Android rule, named after it (#52)
- `Locked for` countdowns show seconds (#60)
- Faster and smoother app

### Bug fixes
- A profile starting while the phone is locked no longer covers the lock screen, and lock screen apps no longer loop (#57)
- Do Not Disturb turns back on if you turn it off by hand while a profile with that option is blocking (#52)
- A finished wizard opens again from its first step (#55)

## 0.1.25 — 2026-12-11

### New features
- `Block YouTube Shorts`, in the YouTube app and on youtube.com/shorts

### Improvements

### Bug fixes

## 0.1.24 — 2026-12-11

### New features
- `Updates wait for the time delay`, then install by themselves (in `Advanced mode`)
- App icon shortcuts to start `Dumbphone mode` for 15 min, 30 min, 1 h or 3 h

### Improvements
- HaltNow keeps running in the background on phones that used to stop it
- HaltNow warns when its notifications are off and asks to be excluded from battery optimization
- Each screen keeps its scroll position when you come back to it
- The update notification opens `Home`, not Settings
- Clearer `Prevent bypasses mode` description

### Bug fixes

## 0.1.23 — 2026-12-11

### New features

### Improvements
- HaltNow keeps running in the background on phones that used to stop it

### Bug fixes

## 0.1.22 — 2026-12-11

### New features

### Improvements
- HaltNow warns when its notifications are off and asks to be excluded from battery optimization

### Bug fixes

## 0.1.21 — 2026-12-11

### New features
- `Updates wait for the time delay`, then install by themselves (in `Advanced mode`)

### Improvements

### Bug fixes

## 0.1.20 — 2026-12-11

### New features
- App icon shortcuts to start `Dumbphone mode` for 15 min, 30 min, 1 h or 3 h

### Improvements

### Bug fixes

## 0.1.19 — 2026-12-11

### New features

### Improvements
- Each screen keeps its scroll position when you come back to it
- Clearer `Prevent bypasses mode` description

### Bug fixes

## 0.1.17 — 2026-12-11

### New features
- `Dumbphone mode` as a Live Update: time left in the status bar, a progress bar and +15 min, also on the lock screen

### Improvements
- A waiting profile deletion shows on its `Home` card

### Bug fixes

## 0.1.16 — 2026-12-11

### New features
- Search for a place or an address in the place picker
- Vibration on blocks and key actions, including turning on `Prevent bypasses mode` or `Vacation mode`

### Improvements
- Schedules, waiting changes and timers apply at their exact time, even with the screen off
- On, off and paused profiles are easier to tell apart on `Home`
- The profile wizard shows either `Skip` or `Next`, never both
- A `Done` button on the profile screen
- Only the `Vacation mode` switch is tappable, like the other rows

### Bug fixes
- Changing the theme no longer closes the open screen

## 0.1.15 — 2026-12-11

### New features

### Improvements
- Schedules, waiting changes and timers apply at their exact time, even with the screen off

### Bug fixes

## 0.1.14 — 2026-12-11

### New features
- Search for a place or an address in the place picker
- Vibration on blocks and key actions

### Improvements
- On, off and paused profiles are easier to tell apart on `Home`
- The profile wizard shows either `Skip` or `Next`, never both
- A `Done` button on the profile screen
- Only the `Vacation mode` switch is tappable, like the other rows

### Bug fixes
- Changing the theme no longer closes the open screen

## 0.1.13 — 2026-12-11

### New features
- An `Update` button on the `Home` update card
- A `What's new` banner after updates

### Improvements
- Profile edits are saved automatically, and delayed changes show right away
- `Dumbphone mode` is above `Profiles`
- `Restore a backup` is a single change that waits for the `Time delay`
- Unblocked new apps stay visible with their status while the change waits
- The location cards close with their X, without asking for confirmation
- Stronger `Prevent bypasses mode`
- Settings and onboarding fixes

### Bug fixes
- No more crash when tapping `Update`
- The notification access confirmation is no longer closed while access is missing

## 0.1.12 — 2026-12-11

### New features

### Improvements
- Unblocked new apps stay visible with their status while the change waits

### Bug fixes
- The notification access confirmation is no longer closed while access is missing

## 0.1.11 — 2026-12-10

### New features
- A `What's new` banner after updates

### Improvements
- Profile edits are saved automatically, and delayed changes show right away
- `Dumbphone mode` is above `Profiles`
- `Restore a backup` is a single change that waits for the `Time delay`
- The location cards close with their X, without asking for confirmation

### Bug fixes

## 0.1.10 — 2026-12-10

### New features

### Improvements
- Stronger `Prevent bypasses mode`
- Settings and onboarding fixes

### Bug fixes

## 0.1.9 — 2026-12-10

### New features

### Improvements
- Stronger `Prevent bypasses mode`

### Bug fixes

## 0.1.8 — 2026-12-10

### New features
- Missing permissions show on `Home`

### Improvements
- `Strict Mode` is an On/Off switch, independent from `Prevent bypasses mode`
- `Vacation mode` is an On/Off switch
- Simpler labels for `Vacation mode`, `Advanced mode` and `Restore a backup`
- `Block everything now` is below the profiles, with its durations on one row
- The `Time delay` can be at most 7 days
- All apps are listed even before the first unlock after a restart
- Anonymous usage and crash reports start only after the first unlock
- Stronger `Prevent bypasses mode`

### Bug fixes
- The block screen can be closed once a pinned app is unpinned

## 0.1.7 — 2026-12-10

### New features

### Improvements
- `Vacation mode` is an On/Off switch

### Bug fixes

## 0.1.6 — 2026-12-10

### New features

### Improvements
- Simpler labels for `Vacation mode`, `Advanced mode` and `Restore a backup`
- `Block everything now` is below the profiles, with its durations on one row
- The `Time delay` can be at most 7 days
- All apps are listed even before the first unlock after a restart
- Anonymous usage and crash reports start only after the first unlock

### Bug fixes

## 0.1.5 — 2026-12-10

### New features

### Improvements
- Stronger `Prevent bypasses mode`

### Bug fixes

## 0.1.4 — 2026-12-10

### New features

### Improvements

### Bug fixes
- The block screen can be closed once a pinned app is unpinned

## 0.1.3 — 2026-12-10

### New features
- `Beta versions` channel and a switch for update notifications

### Improvements

### Bug fixes

## 0.1.2 — 2026-12-10

### New features
- Block apps and websites, and protect HaltNow from being switched off
- Block by place

### Improvements
- Blocked screens are covered from their very first frame
- Blocked apps stay covered even when they can't be sent Home

### Bug fixes

## 0.1.1 — 2026-12-09

### New features
- First release of the HaltNow Android app

### Improvements

### Bug fixes
