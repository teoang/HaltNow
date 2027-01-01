# HaltNow product rules

The rules HaltNow must not break under any circumstance. Each rule lists the `:core:test` file(s) that check it. If a change alters a rule, update this file and its tests in the same commit.

HaltNow does not use passwords or PINs. Tightening a rule is immediate; loosening a rule waits for the Time Delay (`D`), then applies on its own.

## Time Delay (`D`)

1. **Tightening is immediate; loosening waits `D`.** Once `D` passes, the change applies on its own.

   * `TimeDelayTest`

2. **Range and default.** `D` defaults to 30 seconds and goes from 0 to 7 days. Raising `D` is immediate; lowering `D` waits for the current `D` once onboarding is done.

   * `TimeDelayTest`

3. **Zero delay makes everything immediate.** Setting `D` to 0 lets you set up and test rules without waiting.

   * `TimeDelayTest`

4. **Waiting changes keep their original `D`.** Changing `D` later does not move changes that are already waiting.

   * `TimeDelayTest`

5. **Changes are tracked per item.** Every rule and setting waits on its own. A new edit on the same item replaces its waiting change; cancelling a waiting change is immediate.

   * `TimeDelayTest`
   * `EditsTest`

6. **Enabled profiles always follow `D`, even outside their hours.** Disabled profiles can be edited freely. Turning an enabled profile off or deleting it waits `D`.

   * `TimeDelayTest`

7. **Waiting changes and timers survive reboots and app kills.** They use the phone clock, so time while the phone is off counts too.

   * `TimeDelayTest`
   * `EmergencyModeTest`

## Blocking

8. **Conflicts between profiles.** If any active profile blocks an item, it is blocked even if other profiles allow it.

   * `BlockEngineTest`
   * `BlockingNowTest`

9. **New profiles start off.** A new or duplicated profile starts disabled so it can be set up before it blocks anything.

   * `TimeDelayTest`
   * `EditsTest`

10. **App and category rules.** An app's own rule overrides its category's rule, and a category rule overrides `Other apps`. System helpers (phone, launcher, keyboard, HaltNow) are always allowed. Allowing `Other apps`, giving an app a looser rule, or taking an app out of a blocked or limited category waits `D`.

    * `BlockEngineTest`
    * `CategoriesTest`
    * `TimeDelayTest`

11. **Schedules.** Schedules use local time, including daylight saving changes. A window that crosses midnight belongs to the day it starts on. Removing or moving windows waits `D` only when a previously blocked minute is no longer covered (overlapping windows count as one).

    * `BlockEngineTest`
    * `TimeEdgesTest`
    * `TimeDelayTest`

12. **Daily limits and `Screen time`.** Time and opens limits (per app, per category, or total `Screen time`) count only while the profile is active, reset at the start of the day (04:00 by default), and block right away when used up, even while using the app. A stopped HaltNow loses no usage. Opening an app and finding it blocked is not an open, but its seconds in front still count as time. If an app has its own limit inside a limited category, both limits apply. In split screen, both visible apps count on their own, while categories and totals count overlapping time once. Apps excluded from `Screen time` are left out of `Statistics` and daily `Screen time` limits. Raising or removing a limit, changing the start of the day in either direction, excluding an app from `Screen time`, or turning off a persistent countdown pill or `Time used pill` waits `D`. `Time used pill` shows the same time as `Statistics`, whatever the profiles do, and never while a time left is shown. Each app on screen has its own pill, also in split screen and in picture in picture.

    * `BlockEngineTest`
    * `CategoriesTest`
    * `UsageFromEventsTest`
    * `UsageTrackerTest`
    * `GuardTest`
    * `AppsInUseTest`
    * `TimeDelayTest`

13. **Openings (`Pause before opening` and `Ask how long`).** Both work with or without a daily limit. Chosen stay time counts only while the app is in use; when it runs out, the app is blocked for the configured break (surviving restarts). Apps in a category share the chosen time and break. Shortening or removing `Pause before opening`, turning off `Ask how long`, shortening its break, or raising its longest stay option waits `D`.

    * `OpeningsTest`
    * `TimeDelayTest`

14. **Websites.** Blocking a domain blocks all its subdomains; blocking a link blocks that path and everything below it. Only the site that is open counts, however its address is written: OkHttp reads it, never code of our own. While a website rule is active, unsupported browsers are blocked completely. Blocked pages are replaced by the browser's new tab, which is never blocked. Narrowing a blocked domain to a link or allowing a blocked site waits `D`.

    * `BrowsersTest`
    * `BlockEngineTest`
    * `TimeDelayTest`

15. **App sections and custom sections.** App sections block matching parts of an app and their matching website URLs, leaving enabled exceptions open. Custom sections (beta) hide matched UI elements on screen. Turning off a blocked section, enabling an exception inside it, or editing or removing a saved custom section waits `D` (custom sections being tested can be edited or removed right away).

    * `AppSectionsTest`
    * `CustomSectionsTest`

16. **Profile options and new apps.** With `Block new apps` on, newly installed apps are blocked right away, including apps installed while HaltNow was not running. Profile options apply only while the profile blocks, and `Do Not Disturb` turned off manually or disabled in Android's `Settings` while blocking is turned back on. With `Except during calls`, the colors come back for a whole call or video call, whatever app is open, and the rest of the mode stays on; an app with its own `Grayscale` stays black and white. Unblocking a new app, turning off any profile option, or weakening a Do Not Disturb setting waits `D`.

    * `NewAppsTest`
    * `DndTest`
    * `DndRulesTest`
    * `OptionBlocksTest`
    * `TimeDelayTest`

17. **`Dumbphone mode`.** Blocks everything except its allowed apps until its end time. Editing `Dumbphone mode` while inactive is immediate. While active, stopping early, allowing an app, or weakening its options or Do Not Disturb settings waits `D`; tightening applies right away.

    * `DumbphoneSettingsTest`
    * `TimeDelayTest`

18. **Lock screen.** On the lock screen, only an app opened on top of it is checked, not the app used before locking. A banner doesn't stay over it: when the screen goes off it closes, as soon as what it covers is gone.

    * `LockScreenTest`
    * `GuardTest`

## Places

19. **Unknown location counts as blocking.** If location or Google `Location Accuracy` is off, permission is revoked, or position is not known yet, place rules act as if the phone is in a blocking area. Turning location off is never a way around a block.

    * `GeoTest`
    * `PlaceStatesTest`
    * `PlaceWatchTest`

20. **Inside and outside stay true until proven otherwise.** Being outside requires a reading past the edge by more than 6 times its estimated error. Rough readings never mark the phone as outside. If the phone moved, may be near, and GPS cannot confirm outside, state becomes unknown (blocking). Mock locations are ignored. The same rules apply with Google location services and `Privacy-preserving location`; turning `Privacy-preserving location` on waits `D`.

    * `PlaceCheckTest`
    * `PlaceWatchTest`
    * `TimeDelayTest`

21. **Shared places, tracking, and place limit.** Location is tracked only when an enabled profile needs it now (in schedule, with rules, not paused or on vacation). Up to 100 distinct shared places are allowed across all profiles. Adding a place in `Everywhere except here`, removing a place in `Only here`, or moving or resizing a shared place waits `D` if it loosens any enabled profile (or waiting place edit) using it.

    * `PlaceStatesTest`
    * `SharedPlacesTest`
    * `TimeDelayTest`

## Pauses and Emergency mode

22. **Absolute windows for `Pause`, `Pause block`, and `Vacation mode`.** Their picker always sets an absolute `From`/`Until` window (`From` defaults to `Now`). `Time Delay` only delays when the change applies; it never shifts or limits the chosen start or end times. Starting or extending any of them waits `D`; shortening or cancelling is immediate.

    * `PauseTest`
    * `TimeDelayTest`

23. **Profile `Pause` and `Vacation mode` pause profiles, never protection.** `Strict mode` and `Dumbphone mode` stay active, and profile switches stay as they were. Turning a profile off clears its pause.

    * `PauseTest`
    * `BlockEngineTest`
    * `TimeDelayTest`

24. **`Pause block`.** Pausing the block on an app, site, link, or app section lifts its block across all profiles for the chosen window.

    * `PauseTest`
    * `BlockEngineTest`
    * `AppSectionsTest`

25. **`Emergency mode`.** Enabled by default on new installs (30 seconds duration, 12 hours cooldown; configurable from 1 to 60 seconds and 1 to 24 hours). Its button on the block screen must be held for 5 seconds, so it can't be activated by a tap; meanwhile the banner doesn't close by itself. Activating it suspends all profile blocks and `Dumbphone mode`, while `Strict mode` stays on. Its cooldown starts at activation and survives reboots. Enabling `Emergency mode`, making it longer, or shortening its cooldown waits `D`.

    * `EmergencyModeTest`
    * `BlockScreenTest`

## Protection and data

26. **`Strict mode` and `Clear from Recents`.** Turning either on is immediate; turning either off waits `D`. Uninstalling or resetting HaltNow goes through `Strict mode`.

    * `TimeDelayTest`
    * `ResetAppTest`
    * `EditsTest`
    * `TamperTest`
    * `ThreatWatchTest`

27. **HaltNow permission pages.** HaltNow's own permission pages are allowed only while that permission is missing, and never unlock anything else.

    * `PermissionsTest`

28. **Backup restore.** Restoring a backup is one change that waits for the current `D`. When it applies, profiles and settings from the backup replace the current state, waiting changes are dropped, all profiles start disabled (with pauses cleared), `Time Delay` resets to 0, and `Strict mode` turns off.

    * `EditsTest`

29. **Delayed updates.** Turning `Updates wait for the time delay` off waits `D`. When it is on, approving an update waits `D` before installing.

    * `UpdateWaitTest`

30. **Data, logs, and analytics.** All user data stays on the phone. Diagnostic logs never include profile names, sites, places, or personal text. Analytics are off by default, never include personal content or user rules, and switching them is immediate.

    * `EditsTest`
    * `DiagnosticTextTest`

31. **Damaged or older saved rules.** A waiting change that can't be read is dropped alone, so the rules stay stricter. When the rest can't be read, the last copy that could be is used, and Home says so. A kind of change can be removed only together with a decision about the ones already waiting.

    * `SavedStateTest`
    * `StateRepositoryTest`

## Nudges

32. **`Open instead`.** A block offers the apps chosen in the profiles that cause it, in order, without repeats, 3 at most. An app that is blocked at that moment (by a profile, a used-up limit, or as an unsupported browser) or can't be opened is never offered. A tap says `Good choice` for a moment, then opens the app. Nothing is offered during `Dumbphone mode`, on `Strict mode` banners, or while the app is pinned. Editing the list never waits.

    * `OpenInsteadTest`
    * `BlockScreenTest`

33. **`Your reason`.** A block shows the words written in the first profile that causes it and has some, 60 characters at most. They are left out when `Open instead` offers nothing: during `Dumbphone mode`, on `Strict mode` banners, or while the app is pinned. Writing the first ones is immediate; changing or removing them waits `D`. They are personal text: `Diagnostic mode` hides them and logs only say whether there are some.

    * `YourReasonTest`
    * `DiagnosticTextTest`

34. **`Check in`.** After the chosen time in an app without a stop (5 to 60 minutes), it asks whether to go on; with several profiles, after the shortest. Up to 30 seconds away is the same use, and only time on screen counts. `Keep going` is held for 5 seconds, and asks again after 20 minutes, or the chosen time if longer. `I'm done` goes Home, or closes only the small window; without an answer it is chosen after 5 seconds, which stop while `Keep going` is held. Only for apps with a daily limit or a pause: never with a time per use, when the limit ends within 2 minutes, in `Emergency mode`, or while unblocked. It waits for a call to end, the keyboard to close and the app to be unpinned. A block takes its place. Turning it on or shortening it is immediate; turning it off or lengthening it waits `D`.

    * `CheckInTest`
    * `CoverTest`
    * `GuardTest`
    * `ShownTest`

## Simulations

Randomized state simulations check combinations of these rules together:

* `ComplexProfileSimulationTest`
* `DeepStateMachineSimulationTest`
