# Screen time calculation

How HaltNow computes screen time in Statistics and how it compares to Android's Digital Wellbeing.

> Verified empirically on Android 17 (API 37 emulator, Pixel image with Digital Wellbeing installed), December 2026.

## Rules

| Aspect | HaltNow Statistics | Digital Wellbeing (Android 17) |
|---|---|---|
| Activity span | `ACTIVITY_RESUMED` → `ACTIVITY_STOPPED` (visible time) | `ACTIVITY_RESUMED` → `ACTIVITY_STOPPED` (visible time) |
| Screen off / locked | Not counted (`SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN`) | Not counted |
| Sudden `DEVICE_SHUTDOWN` | Unclosed sessions dropped (clean shutdowns pause/turn screen off first) | Unclosed sessions dropped |
| Included apps | Launchable apps (`MAIN` + `CATEGORY_LAUNCHER`), including `Settings` | Launchable apps (`MAIN` + `CATEGORY_LAUNCHER`), including `Settings` |
| Excluded system components | Default launcher, `com.android.systemui`, non-launchable system helpers (`InstalledApps.systemHelpers()`: photo picker, share sheet, permission dialogs, Play Services, etc.) | Default launcher, `com.android.systemui`, non-launchable system components, Digital Wellbeing itself |
| Minute formatting | Floor (`ms / 60_000`); `< 1 min` for `1..59_999 ms`; `0 min` for `0` | Floor (`ms / 60_000`); `Less than 1 minute` for `1..59_999 ms` |
| Daily reset | Configurable `dayStartMinute` in Settings (default 04:00) | Fixed 00:00 |

## Known differences vs Digital Wellbeing

Even with `dayStartMinute = 00:00`, a small difference (typically 1–2 minutes over a full day) is expected and not a bug:

1. **Cross-app task attribution (`@SystemApi taskRootPackage`).** Digital Wellbeing is a privileged system app and reads `UsageEvents.Event.getTaskRootPackageName()`, which is `@SystemApi` and unavailable in the public Android SDK. When app A launches a full-screen activity from app B inside its own task (for example, `HaltNow` opening `Settings`, `Calendar` opening Google Play Services sign-in, or a chat app opening the system photo picker), Digital Wellbeing credits that time to app A. HaltNow only sees `event.packageName`, so:
   - If app B is launchable (e.g. `Settings`), total screen time matches, while per-app time splits between A and B.
   - If app B is a non-launchable system helper (e.g. `com.google.android.gms` sign-in), HaltNow skips it while Digital Wellbeing attributes it to app A.
   - Transparent system dialogs (e.g. permission prompts, share sheets) only pause app A without stopping it, so HaltNow keeps counting app A just like Digital Wellbeing.
2. **Overlap deduplication in the total.** During app switches, the outgoing app stays `PAUSED` for ~1 s before `ACTIVITY_STOPPED` while the incoming app is already `RESUMED`. Digital Wellbeing's total sums per-app durations (double-counting those ~1 s transition overlaps), whereas HaltNow computes the union of visible intervals (`UsageFromEvents.covered()`), so 1 minute of wall-clock screen time (including split screen and transitions) never counts as 2 minutes.
3. **Digital Wellbeing itself.** On devices where Digital Wellbeing's launcher icon is disabled (default on Pixel), it is automatically excluded via `systemHelpers()`. On devices where its launcher icon is enabled, HaltNow counts time spent in Digital Wellbeing as a normal launchable app, while Digital Wellbeing always excludes itself.

## Where it lives in code

- [`UsageFromEvents.visible()`](../android/core/src/main/kotlin/io/github/teoang/haltnow/core/Usage.kt) — converts `UsageEvents` into per-app visible sessions, handles multi-instance late stops (`lateStops`) and drops unclosed spans on sudden `DEVICE_SHUTDOWN`.
- [`Stats.usage()`](../android/core/src/main/kotlin/io/github/teoang/haltnow/core/Stats.kt) — aggregates per-app totals and deduplicated hourly/daily totals (`covered()`).
- [`StatsRepository.excluded()`](../android/app/src/main/kotlin/io/github/teoang/haltnow/stats/StatsRepository.kt) — builds the system exclusion set (`defaultLauncher()`, `com.android.systemui`, `installed.systemHelpers()`).
- [`Format.hoursMinutes()`](../android/app/src/main/kotlin/io/github/teoang/haltnow/ui/components/Format.kt) — floors milliseconds to whole minutes (`< 1 min` below 60 s).
- [`UsageFromEventsTest`](../android/core/src/test/kotlin/io/github/teoang/haltnow/core/UsageFromEventsTest.kt) — regression tests for visible time, late stops, dialogs, crashes, screen-off, and sudden shutdowns.

## Note on Daily limits vs Statistics

Daily limits (`UsageFromEvents.sessions()` + `behind()`) intentionally keep counting up to `DEVICE_SHUTDOWN` and use `alwaysAllowed()` (not Statistics exclusions), because limits are an enforcement boundary and must not be weakened by a hard reboot.

## Re-verifying on future Android versions

If a future Android release diverges significantly from Digital Wellbeing:

1. Compare `adb shell dumpsys usagestats` (`Last 24 hour events` and `In-memory daily stats`), Digital Wellbeing (`am start -a com.google.android.apps.wellbeing.action.APP_USAGE_DASHBOARD`), and HaltNow's `stats.json` (`run-as io.github.teoang.haltnow.dev cat /data/user_de/0/io.github.teoang.haltnow.dev/files/stats.json`).
2. Test in isolation for >65 s each: a launchable system app (`com.android.settings`), a non-launchable system helper (`android.provider.action.PICK_IMAGES`), rapid open/close bursts (to separate `PAUSED` from `STOPPED`), and a 65 s `KEYCODE_SLEEP` screen-off cycle.
