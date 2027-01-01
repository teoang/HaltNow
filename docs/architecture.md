# Architecture

HaltNow follows the [Android architecture guide](https://developer.android.com/topic/architecture): the user's rules have a single source of truth, and data flows in one direction, from a change to the screen and to the blocks.

The Gradle project lives in `android/` only to keep it apart from `site/`, `docs/`, and `spec/`. It has two modules: `:core`, plain Kotlin with no Android code, and `:app`, the Android app.

## Layers

* **Domain layer (`:core`).** Every product rule: what is blocked now, what a change loosens, when a waiting change applies, how screen time and limits are counted, and where the phone is. Pure functions that take the time as input, so the rules in [rules.md](rules.md) are tested on the JVM without a phone.
* **Data layer (`:app`, `data/`).** `StateRepository` is the single source of truth: it stores the rules on the phone and is the only way to change them. `Blocking` turns rules, usage, and places into one answer: what is blocked right now.
* **UI layer (`:app`, `ui/`).** Compose screens read the state through `MainViewModel` and send every edit to `StateRepository`. They never decide what is blocked.
* **Enforcement (`:app`, `guard/`).** Not part of Google's guide: the Android services that act on what `Blocking` says. The accessibility service covers blocked apps, sites, and sections and protects `Strict mode`. Its events arrive on a thread of their own (`EarlyCover`), which can cover a protected page at once and hands every event to the main thread, where all decisions are made; other parts handle notifications, playback, Do Not Disturb, and alarms.
  `Guard` handles the events and covers the screen, in the order that matters. What has state or timers of its own lives in a class of its own that `Guard` only calls: blocked pages (`PageGuard`), counting for the limits (`UsageMeter`), the times shown on apps (`TimePills`), new apps (`NewAppsWatcher`), when to ask for `Check in` (`CheckInWatcher`), and the log (`GuardLog`). A new feature starts there too, not in `Guard`.

## Data flow

```mermaid
flowchart LR
  UI["UI layer"] -->|"edit"| Repo["StateRepository"]
  Repo -->|"Time Delay rules from :core"| Repo
  Repo -->|"state"| UI
  Repo -->|"rules and usage"| Blocking
  Places["PlaceTracker"] -->|"inside or outside"| Blocking
  Blocking -->|"what is blocked now"| Guard["guard/ services"]
```

## Example: turning off a profile

1. You turn off an enabled profile. The screen sends the change to `StateRepository`.
2. `StateRepository` asks `:core` whether the change loosens a rule. It does, so the change waits `D` and is saved with the time it applies.
3. `EdgeAlarm` wakes HaltNow at that time, even with the screen off, and `StateRepository` applies the change. If HaltNow was stopped, the change applies as soon as it starts again.
4. `Blocking` sees the new state, and the guard stops blocking that profile's apps.

A change that tightens a rule, like turning a profile on, skips the wait and applies at once.

## Startup

* The state lives in device-protected storage, so the guard starts before the first unlock after a reboot.
* `StateFiles` keeps a copy of the last state that could be read, for when `state.json` can't.
* What needs the unlocked phone (`Statistics` history and optional analytics) waits for the first unlock.
* A failure in background work is logged instead of crashing the app, which would also stop the accessibility service.

## Where it lives in code

* [`:core`](../android/core/src/main/kotlin/io/github/teoang/haltnow/core): domain layer.
* [`HaltNowApp`](../android/app/src/main/kotlin/io/github/teoang/haltnow/HaltNowApp.kt): wiring and startup.
* [`StateRepository`](../android/app/src/main/kotlin/io/github/teoang/haltnow/data/StateRepository.kt): single source of truth.
* [`Blocking`](../android/app/src/main/kotlin/io/github/teoang/haltnow/data/Blocking.kt): what is blocked right now.
* [`GuardService`](../android/app/src/main/kotlin/io/github/teoang/haltnow/guard/GuardService.kt): accessibility service and enforcement.
