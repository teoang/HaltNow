# Diagnostic log and `Diagnostic mode`

HaltNow has two diagnostic logs: a light log and full `Diagnostic mode` recordings. Both are off until turned on by the user and stay on the phone unless explicitly shared.

## Core rules

* **`Diagnostic mode` never changes what HaltNow does.** Turning it on or off must never weaken or delay a block. Only what is displayed changes (profile names, place names, map, and typed text are hidden), never what is decided or stored.
* **No conditional logic on diagnostic flags.** No code may read `DiagnosticLog.isOn`, `DiagnosticLog.isRecording`, or `Shown.isOn` to alter behavior. Always block first and log second. Slow diagnostic reads run on a background thread, and after a restart they wait for the guard's first check.
* **Log every new feature.** Use `DiagnosticLog.log` for occasional events, `DiagnosticLog.detail` for high-frequency events, and `DiagnosticLog.warn` for unexpected states, so problems can be diagnosed from the log alone.
* **Strict privacy.** Never write profile names, place names, websites, addresses, screen text, notifications, or coordinates into a log. Use `DiagnosticText` for logs and `Shown` for UI display. Annotate any new user-written field with `@UsersOwn` so accidental use outside allowed code fails to compile.
* **Keep the UI disclosure in sync.** When adding new kinds of log lines, document them in `What the log contains` (`DiagnosticsScreen`, `log_*` strings in `strings.xml`). Reuse the same string when light logs and recordings share an item.

## Where it lives in code

* [`DiagnosticLog`](../android/app/src/main/kotlin/io/github/teoang/haltnow/diagnostics/DiagnosticLog.kt): log writer, recording flags, and background file flushing.
* [`DiagnosticText`](../android/core/src/main/kotlin/io/github/teoang/haltnow/core/DiagnosticText.kt): privacy-safe formatting of profiles, places, websites, and changes for logs.
* [`UsersOwn`](../android/core/src/main/kotlin/io/github/teoang/haltnow/core/UsersOwn.kt): opt-in annotation that prevents user-written fields from being read in logs.
* [`Shown`](../android/app/src/main/kotlin/io/github/teoang/haltnow/diagnostics/Shown.kt): redacts user-written text and maps on screen while `Diagnostic mode` is on.
* [`DiagnosticsScreen`](../android/app/src/main/kotlin/io/github/teoang/haltnow/ui/settings/DiagnosticsScreen.kt): UI controls and `What the log contains` disclosures.

## Reading the latest debug recording

During development, keep `Diagnostic mode` on (`./scripts/dev.sh diag on`) and inspect its log before writing one-off scripts:

```bash
./scripts/dev.sh logs        # latest Diagnostic mode recording
./scripts/dev.sh logs light  # hourly light logs
```
