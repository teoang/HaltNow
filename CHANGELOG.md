# Changelog

Release notes for every HaltNow version, newest first. Each `## X.Y.Z` section is copied
to the notes of GitHub release `vX.Y.Z` by `.github/workflows/changelog.yml`, and the app
shows them in `What's new`. Use `### New features`, `### Improvements` and `### Bug fixes`.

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
- Set each app in a profile to Blocked, Limited (time or opens a day) or Allowed, while all other apps follow one setting
- Screen time: a daily limit for all apps together

### Improvements
- Apps and Daily limits are now one section
- Apps you install later are added to the list as Blocked
- Your existing rules are converted automatically, with the same blocking

## 0.2.4 — 2026-12-17

### Improvements

* Reorganize Settings into subpages
* Move Short videos and Block new apps out of profile Options
* Show a hint instead of a countdown on the waiting changes card

## 0.2.3 — 2026-12-17

### New
- Bottom navigation bar with Home, Statistics and Settings
- Statistics: screen time, unlocks and blocked attempts for today, this week and this month, plus your most used apps
- The ongoing notification shows today's screen time

### Improvements
- Waiting changes are now a card at the top of Home
- Profiles inside their schedule but away from their place now show "Outside area"

### Bug fixes
- Fix allow-list and Dumbphone mode sending you Home when a system screen opened over an allowed app

## 0.2.2 — 2026-12-16

### Improvements
- Only track location while a place-based profile is on, has at least one rule, is inside its schedule, and Vacation Mode is off
- Rely on geofences for place-based profiles instead of re-checking location on screen unlock or app switches
- Check location every 3 minutes (instead of every minute) in Privacy-preserving location mode, and pause checks while the screen is off unless Do Not Disturb, hidden notifications, or pause playback are active

### Bug fixes
- Fix duplicate location requests when geofencing is unavailable and the system fallback is already running

## 0.2.1 — 2026-12-15

- Unify backup restore confirmation as bottom sheet, simplify backup restore, and polish wording
- Show waiting status bar under Restore a backup in Settings

## 0.2.0 — 2026-12-15

- Release 0.2.0: remove Strict Mode in favor of Time delay, polish Settings and permissions UI, omit zero countdown units

## 0.1.42 — 2026-12-15

- Fix in-app updater to compare full semantic versions (major.minor.patch)

## 0.1.40 — 2026-12-15

- Add haptic feedback for Reset/Uninstall and align in-app confirmation haptics

## 0.1.39 — 2026-12-15

- Improve Prevent bypasses mode handling of system security alerts
- Fix switches waiting for the Time Delay behaving inconsistently across the app

## 0.1.38 — 2026-12-14

- Improve daily limits and profile renaming defaults
- Fix "Get notified about updates" staying on when the Updates channel is muted and improve permission fixing flows
- Fix false Accessibility warning after restart and show clearer guidance if Android stopped the service (#63)
- Fix onboarding Setup summary allowing you to continue while required permissions are missing
- Fix Device Admin staying active when Prevent bypasses mode turns off in the background
- Improve Prevent bypasses mode protection across additional system settings and avoid accidental triggers while scrolling Developer options
- Fix backup restore in Setup mode respecting the Time Delay when turning off Prevent bypasses mode
- Fix place-based profiles getting stuck blocking when geofencing is unavailable and showing wrong status on Home
- Fix "Opens of one app" daily limits blocking on the very first open
- Prevent crashes when opening external links or unavailable system Settings pages

## 0.1.37 — 2026-12-14

- Open notification settings only when Android suppresses the permission prompt

## 0.1.36 — 2026-12-14

- Improve permission flows, unify missing-permission banners, and add Location settings fallback
- Fix Time Delay countdown starting 1 second above the configured delay
- Make bypass warning vibration stronger
- Simplify Install section in README
- Simplify uninstall and reset FAQ in README
- Trim backup description in README
- Trim Prevent bypasses description in README
- Show Protection and Advanced screenshots under Built to resist bypasses
- Refresh README with real screenshots and ignore docs in release workflow [skip ci]

## 0.1.35 — 2026-12-14

- Simplify profile editing, Strict Mode activation, Uninstall and Reset HaltNow flows, and show three sections in What's New
- Back up all settings and Vacation Mode 1:1, restoring in Setup Mode

## 0.1.34 — 2026-12-13

- Fix onboarding restricted settings flow, prevent empty profile names, nest sub-options, and polish Update card and What's New dialog
- Implement issues #65–#80: onboarding, emergency mode, dumbphone countdown, reset app, shared places, anti-tampering and UI improvements
- Keep the Modes list and other apps' modes usable: the trigger of HaltNow's modes no longer counts as a page about HaltNow, only a HaltNow mode's own page is closed (CP26, #64)
- Show Pause playback above Hide notifications in a profile's options, and name the latter Hide notifications from blocked apps
- Set up each profile's Do Not Disturb mode from HaltNow: people, apps, alarms and other interruptions, display settings and filtered notifications, laid out like Android's mode settings, with Android's defaults (#64)
- Block Instagram Reels, in the app and on instagram.com, as a separate profile option; profile options are grouped under General, YouTube and Instagram
- Name a site blocked by a link entry with that link in the block screen (wikipedia.org/wiki/cat is blocked), not just the domain (#62)

## 0.1.33 — 2026-12-13

- Implement issues #65–#80: onboarding, emergency mode, dumbphone countdown, reset app, shared places, anti-tampering and UI improvements

## 0.1.32 — 2026-12-12

- Keep the Modes list and other apps' modes usable: the trigger of HaltNow's modes no longer counts as a page about HaltNow, only a HaltNow mode's own page is closed (CP26, #64)
- Show Pause playback above Hide notifications in a profile's options, and name the latter Hide notifications from blocked apps

## 0.1.31 — 2026-12-12

- Set up each profile's Do Not Disturb mode from HaltNow: people, apps, alarms and other interruptions, display settings and filtered notifications, laid out like Android's mode settings, with Android's defaults (#64)

## 0.1.30 — 2026-12-12

- Block Instagram Reels, in the app and on instagram.com, as a separate profile option; profile options are grouped under General, YouTube and Instagram

## 0.1.29 — 2026-12-12

- Name a site blocked by a link entry with that link in the block screen (wikipedia.org/wiki/cat is blocked), not just the domain (#62)

## 0.1.28 — 2026-12-12

- Block websites by link as well as by domain: an entry like reddit.com/r/popular blocks only that part of the site and the pages under it (#62)
- Track places with geofences instead of asking for the location every minute, plus a fresh location when the phone is unlocked or an app opens (#56)
- Give places their own section in a profile, with several places per profile, reusing places saved in other profiles and removing them one by one (#24)
- Name the app icon shortcuts after Dumbphone mode (Dumbphone 15 min…), not just the duration
- On the lock screen, check only an app shown on top of it and close it with Back, so a profile starting while locked doesn't cover the lock screen and lock screen apps don't loop (#57)
- Turn Do Not Disturb back on when it is turned off by hand while a profile with the option blocks (#52)
- Turn on Do Not Disturb through one Android rule per profile, named after it and opening it from Do Not Disturb settings (#52)
- Test that a finished wizard opens again from its first step, moving the screen stack's saved state into ScreenStack (#55)
- Count daily limits from Android's usage statistics, only while the profile is active, and protect HaltNow's Usage access page (#59)
- Reorder profiles by long-pressing and dragging them, applied right away (#61)
- Show seconds in the Locked for countdowns (#60)
- Update Gradle to 9.9.4, Firebase BOM to 35.3.0 and OkHttp to 5.5.1; add the performance and instrumented test tools (profileinstaller, tracing, LeakCanary in debug, Macrobenchmark, UI Automator)
- Replace a blocked website with the browser's new tab page, so the browser stays usable
- Update GitHub Actions to their Node 24 versions (checkout v7, setup-java v6, setup-gradle v6)
- Profile option to block YouTube Shorts, in the YouTube app and on youtube.com/shorts

## 0.1.27 — 2026-12-12

- Track places with geofences instead of asking for the location every minute, plus a fresh location when the phone is unlocked or an app opens (#56)
- Give places their own section in a profile, with several places per profile, reusing places saved in other profiles and removing them one by one (#24)
- Name the app icon shortcuts after Dumbphone mode (Dumbphone 15 min…), not just the duration

## 0.1.26 — 2026-12-11

- On the lock screen, check only an app shown on top of it and close it with Back, so a profile starting while locked doesn't cover the lock screen and lock screen apps don't loop (#57)
- Turn Do Not Disturb back on when it is turned off by hand while a profile with the option blocks (#52)
- Turn on Do Not Disturb through one Android rule per profile, named after it and opening it from Do Not Disturb settings (#52)
- Test that a finished wizard opens again from its first step, moving the screen stack's saved state into ScreenStack (#55)
- Count daily limits from Android's usage statistics, only while the profile is active, and protect HaltNow's Usage access page (#59)
- Reorder profiles by long-pressing and dragging them, applied right away (#61)
- Show seconds in the Locked for countdowns (#60)
- Update Gradle to 9.9.4, Firebase BOM to 35.3.0 and OkHttp to 5.5.1; add the performance and instrumented test tools (profileinstaller, tracing, LeakCanary in debug, Macrobenchmark, UI Automator)
- Replace a blocked website with the browser's new tab page, so the browser stays usable
- Update GitHub Actions to their Node 24 versions (checkout v7, setup-java v6, setup-gradle v6)

## 0.1.25 — 2026-12-11

- Profile option to block YouTube Shorts, in the YouTube app and on youtube.com/shorts

## 0.1.24 — 2026-12-11

- Open Home, not Settings, from the update notification
- Run a foreground service while the accessibility service is on, so other phones don't stop HaltNow in the background
- Protect HaltNow's notification settings, warn when its notifications are off, and ask to be excluded from battery optimization
- Advanced option: updates wait for the Time Delay, then install by themselves
- Add app shortcuts to start Dumbphone mode for 15 min, 30 min, 1 h or 3 h
- Keep each screen's scroll position when coming back to it
- Reword the Prevent bypasses mode description: "When on"

## 0.1.23 — 2026-12-11

- Run a foreground service while the accessibility service is on, so other phones don't stop HaltNow in the background

## 0.1.22 — 2026-12-11

- Protect HaltNow's notification settings, warn when its notifications are off, and ask to be excluded from battery optimization

## 0.1.21 — 2026-12-11

- Advanced option: updates wait for the Time Delay, then install by themselves

## 0.1.20 — 2026-12-11

- Add app shortcuts to start Dumbphone mode for 15 min, 30 min, 1 h or 3 h

## 0.1.19 — 2026-12-11

- Keep each screen's scroll position when coming back to it
- Reword the Prevent bypasses mode description: "When on"

## 0.1.17 — 2026-12-11

- Dumbphone mode Live Update: time left in the status bar, progress bar, +15 min, visible on the lock screen
- Show a waiting profile deletion on its Home card

## 0.1.16 — 2026-12-11

- Vibrate when Prevent bypasses mode or Vacation Mode is turned on
- Apply schedules, waiting changes and timers at their exact time, even with the screen off
- Keep the open screen on theme changes, vibrate on blocks and key actions, show Dumbphone mode as a Live Update
- Search for a place or address in the place picker
- Make on, off and paused profiles easier to tell apart on Home
- Show either Skip or Next in the profile wizard, never both
- Add a Done button to the profile screen
- Make only the Vacation Mode switch tappable, like the other rows

## 0.1.15 — 2026-12-11

- Apply schedules, waiting changes and timers at their exact time, even with the screen off

## 0.1.14 — 2026-12-11

- Keep the open screen on theme changes, vibrate on blocks and key actions, show Dumbphone mode as a Live Update
- Search for a place or address in the place picker
- Make on, off and paused profiles easier to tell apart on Home
- Show either Skip or Next in the profile wizard, never both
- Add a Done button to the profile screen
- Make only the Vacation Mode switch tappable, like the other rows

## 0.1.13 — 2026-12-11

- Add an Update button to the Home update card
- Fix crash when tapping Update: read the download progress from a snapshot
- Keep unblocked new apps visible with their status while the change waits
- Let the notification access confirmation through while access is missing
- Tap only the location card's X: it asks for no confirmation
- Auto-save profile edits and show delayed changes immediately
- Move Dumbphone mode above Profiles and show a What's new banner after updates
- Dismiss the background location card with its X instead of leaving Security and privacy
- Restore a backup as a single change that waits for the Time Delay
- Settings and onboarding fixes
- Close HaltNow's notification page as soon as it opens
- Protect HaltNow's switch in the App notifications list (CP16)

## 0.1.12 — 2026-12-11

- Keep unblocked new apps visible with their status while the change waits
- Let the notification access confirmation through while access is missing

## 0.1.11 — 2026-12-10

- Tap only the location card's X: it asks for no confirmation
- Auto-save profile edits and show delayed changes immediately
- Move Dumbphone mode above Profiles and show a What's new banner after updates
- Dismiss the background location card with its X instead of leaving Security and privacy
- Restore a backup as a single change that waits for the Time Delay

## 0.1.10 — 2026-12-10

- Settings and onboarding fixes
- Close HaltNow's notification page as soon as it opens

## 0.1.9 — 2026-12-10

- Protect HaltNow's switch in the App notifications list (CP16)

## 0.1.8 — 2026-12-10

- Show missing permissions on Home and free only their own pages
- Make Strict Mode an On/Off switch, independent from Prevent bypasses
- Test that the quick block durations stay on one row
- Turn Vacation Mode into an On/Off switch
- Move to Java 21 and run Compose UI tests with Robolectric
- Simplify the Vacation Mode, Advanced Mode and Restore a backup labels
- Move Block everything now below the profiles, durations on one row
- Cap the Time Delay at 7 days
- List all launchable apps even before the first unlock
- Start telemetry only after the first unlock
- Protect the privacy dialog that can close HaltNow
- Let the blocked-app banner be closed once a pinned app is unpinned

## 0.1.7 — 2026-12-10

- Test that the quick block durations stay on one row
- Turn Vacation Mode into an On/Off switch
- Move to Java 21 and run Compose UI tests with Robolectric

## 0.1.6 — 2026-12-10

- Simplify the Vacation Mode, Advanced Mode and Restore a backup labels
- Move Block everything now below the profiles, durations on one row
- Cap the Time Delay at 7 days
- List all launchable apps even before the first unlock
- Start telemetry only after the first unlock

## 0.1.5 — 2026-12-10

- Protect the privacy dialog that can close HaltNow

## 0.1.4 — 2026-12-10

- Let the blocked-app banner be closed once a pinned app is unpinned

## 0.1.3 — 2026-12-10

- Add a beta channel and a switch for update notifications

## 0.1.2 — 2026-12-10

- Keep blocked apps covered when they can't be sent home
- Block by place, and cover blocked screens on their first frame
- Block apps and websites, and protect HaltNow from being switched off

## 0.1.1 — 2026-12-09

- Add the HaltNow Android app
- Simplify the location-off FAQ
- Format settings paths consistently in the README
- Shorten the location FAQ
- Add a FAQ about avoiding Google services
- Make the waiting-change example concrete
- Show Hal on the welcome screen in the README
- Show a waiting change in How it works
- Simplify the Time Delay sentence
- Drop the caption from the Time Delay picker
- Shorten the Prevent bypasses line
- Show the Time Delay picker in How it works
- Trim the README intro
- Licenza PolyForm Strict e regole per i contributi
- README, icona e screenshot
