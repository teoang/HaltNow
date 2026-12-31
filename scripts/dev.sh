#!/usr/bin/env bash
# Device/emulator helper for HaltNow Dev (io.github.teoang.haltnow.dev).
# Never touches the release build (io.github.teoang.haltnow).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_DIR="$ROOT_DIR/android"
SCENARIOS_DIR="$ROOT_DIR/scripts/scenarios"
PKG="io.github.teoang.haltnow.dev"
MAIN_ACTIVITY="$PKG/io.github.teoang.haltnow.MainActivity"
GUARD_SERVICE="$PKG/io.github.teoang.haltnow.guard.GuardService"
NOTIF_SERVICE="$PKG/io.github.teoang.haltnow.guard.NotificationGuard"
FILES_DIR="/data/user_de/0/$PKG/files"
PREFS_DIR="/data/user_de/0/$PKG/shared_prefs"
STATE_FILE="$FILES_DIR/state.json"
DIAG_DIR="$FILES_DIR/diagnostics"
DIAG_PREFS="$PREFS_DIR/diagnostics.xml"

usage() {
  cat <<'EOF'
Usage: ./scripts/dev.sh <command> [args...]

Operates exclusively on HaltNow Dev (io.github.teoang.haltnow.dev).

Commands:
  up                       Build, install, grant permissions/services, and launch HaltNow Dev
  install                  Build and install HaltNow Dev (:app:installDebug)
  grant [perm...]          Grant all permissions/services (or only the listed ones)
  revoke <perm...>         Revoke one or more permissions/services (or 'all')
  status                   Show installed version, permissions, and service status on the device
  scenarios                List built-in state scenarios in scripts/scenarios/
  state                    Print the current state.json from HaltNow Dev (formatted JSON)
  load <preset|file.json>  Inject a scenario, state.json, or backup JSON and restart HaltNow Dev
  diag <on|off>            Turn Diagnostic mode on or off and restart HaltNow Dev
  logs [light]             Print the latest Diagnostic mode recording (or 'light' for the light log)
  reset                    Clear all data for HaltNow Dev (pm clear)

Permission names for 'grant' and 'revoke':
  all                      Everything below
  accessibility            GuardService accessibility service
  notifications            POST_NOTIFICATIONS
  location                 Coarse, fine, and background location
  background-location      ACCESS_BACKGROUND_LOCATION only
  usage                    Usage access (GET_USAGE_STATS)
  battery                  Unrestricted battery (deviceidle whitelist)
  dnd                      NotificationGuard listener and Do Not Disturb access
  install                  Install unknown apps (REQUEST_INSTALL_PACKAGES)

Options for 'load':
  --keep-usage             Keep existing usage.json instead of clearing it

Placeholders supported in scenario JSON files:
  "__NOW_MS__"             Current device epoch milliseconds
  "__NOW_PLUS_<N><S|M|H>__" / "__NOW_MINUS_<N><S|M|H>__"

Environment:
  ANDROID_SERIAL           Target device serial when multiple devices/emulators are connected
EOF
}

find_adb() {
  if command -v adb >/dev/null 2>&1; then
    command -v adb
    return 0
  fi
  local candidate
  for candidate in \
    "${ANDROID_HOME:-}/platform-tools/adb" \
    "${ANDROID_SDK_ROOT:-}/platform-tools/adb" \
    "$HOME/Library/Android/sdk/platform-tools/adb" \
    "$HOME/Android/Sdk/platform-tools/adb"; do
    if [ -x "$candidate" ]; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  echo "Error: adb not found. Add Android platform-tools to PATH or set ANDROID_HOME." >&2
  return 1
}

ADB=""
SERIAL=""

init_device() {
  ADB="$(find_adb)"
  local -a devices=()
  local line serial state
  while IFS= read -r line; do
    serial="$(printf '%s' "$line" | awk '{print $1}')"
    state="$(printf '%s' "$line" | awk '{print $2}')"
    if [ -n "$serial" ] && [ "$state" = "device" ]; then
      devices+=("$serial")
    fi
  done < <("$ADB" devices | tail -n +2)

  if [ "${#devices[@]}" -eq 0 ]; then
    echo "Error: no ready Android device or emulator found (adb devices)." >&2
    "$ADB" devices >&2
    exit 1
  fi

  if [ -n "${ANDROID_SERIAL:-}" ]; then
    SERIAL="$ANDROID_SERIAL"
  elif [ "${#devices[@]}" -eq 1 ]; then
    SERIAL="${devices[0]}"
    export ANDROID_SERIAL="$SERIAL"
  else
    echo "Error: multiple devices connected. Set ANDROID_SERIAL to choose one:" >&2
    printf '  %s\n' "${devices[@]}" >&2
    exit 1
  fi
}

adb_dev() {
  "$ADB" -s "$SERIAL" "$@"
}

require_installed() {
  if ! adb_dev shell pm path "$PKG" >/dev/null 2>&1; then
    echo "Error: $PKG is not installed on $SERIAL. Run './scripts/dev.sh install' first." >&2
    exit 1
  fi
}

is_guard_enabled() {
  local current a11y_enabled
  a11y_enabled="$(adb_dev shell settings get secure accessibility_enabled 2>/dev/null | tr -d '\r')"
  current="$(adb_dev shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r')"
  [ "$a11y_enabled" = "1" ] && printf ':%s:\n' "$current" | grep -Fq ":$GUARD_SERVICE:"
}

resolve_scenario_json() {
  local src_file="$1"
  local now_ms="$2"
  local state_out="$3"
  local stats_out="$4"
  python3 - "$src_file" "$now_ms" "$state_out" "$stats_out" <<'PY'
import json
import re
import sys

src_file, now_ms_str, state_out, stats_out = sys.argv[1:5]
now_ms = int(now_ms_str)

with open(src_file, "r", encoding="utf-8") as f:
    raw = f.read()

pattern = re.compile(r'"__NOW_(?:MS|(PLUS|MINUS)_(\d+)([SMH]))__"')
units = {"S": 1000, "M": 60_000, "H": 3_600_000}

def repl(m):
    sign = m.group(1)
    if not sign:
        return str(now_ms)
    amount = int(m.group(2))
    delta = amount * units[m.group(3)]
    return str(now_ms + delta if sign == "PLUS" else now_ms - delta)

resolved = pattern.sub(repl, raw)
parsed = json.loads(resolved)

# Support both raw AppState (state.json) and HaltNow Backup files (version + flat settings + profiles).
if isinstance(parsed, dict) and "version" in parsed and "settings" not in parsed and "profiles" in parsed:
    setting_keys = (
        "delaySeconds",
        "preventBypasses",
        "theme",
        "mascot",
        "dayStartMinute",
        "excludedFromScreenTime",
        "persistentPill",
        "lessPreciseLocation",
        "vacation",
        "analytics",
        "updatesWaitForDelay",
        "skipDumbphoneCountdown",
        "dumbphone",
        "emergencyModeEnabled",
        "emergencyDurationSeconds",
        "emergencyCooldownHours",
        "clearFromRecents",
    )
    settings = {"onboardingDone": True}
    for k in setting_keys:
        if k in parsed:
            settings[k] = parsed[k]
    state = {
        "settings": settings,
        "profiles": parsed["profiles"],
    }
    stats = parsed.get("stats")
    if isinstance(stats, dict):
        with open(stats_out, "w", encoding="utf-8") as sf:
            json.dump(stats, sf, separators=(",", ":"))
    kind = "backup"
else:
    state = parsed
    kind = "state"

with open(state_out, "w", encoding="utf-8") as out:
    json.dump(state, out, separators=(",", ":"))

print(kind)
PY
}

cmd_install() {
  init_device
  echo "==> Building and installing $PKG on $SERIAL"
  (cd "$ANDROID_DIR" && ./gradlew --console=plain :app:installDebug)
}

set_accessibility() {
  local enable="$1"
  local current updated
  current="$(adb_dev shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r')"
  if [ "$enable" = "1" ]; then
    if [ "$current" = "null" ] || [ -z "$current" ]; then
      updated="$GUARD_SERVICE"
    elif printf ':%s:\n' "$current" | grep -Fq ":$GUARD_SERVICE:"; then
      updated="$current"
    else
      updated="${current}:${GUARD_SERVICE}"
    fi
    adb_dev shell settings put secure enabled_accessibility_services "$updated"
    adb_dev shell settings put secure accessibility_enabled 1
  else
    if [ "$current" = "null" ] || [ -z "$current" ]; then
      return 0
    fi
    updated="$(python3 - "$current" "$GUARD_SERVICE" <<'PY'
import sys
items = [x for x in sys.argv[1].split(":") if x and x != sys.argv[2]]
print(":".join(items))
PY
)"
    # 'settings put' refuses an empty value.
    if [ -n "$updated" ]; then
      adb_dev shell settings put secure enabled_accessibility_services "$updated"
    else
      adb_dev shell settings delete secure enabled_accessibility_services >/dev/null
    fi
  fi
}

apply_permission() {
  local mode="$1" # grant | revoke
  local item="$2"
  case "$item" in
    all)
      local sub
      for sub in notifications location usage install battery dnd accessibility; do
        apply_permission "$mode" "$sub"
      done
      ;;
    accessibility|guard)
      if [ "$mode" = "grant" ]; then
        set_accessibility 1
      else
        set_accessibility 0
      fi
      ;;
    notifications)
      adb_dev shell pm "$mode" "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || echo "  warn: could not $mode POST_NOTIFICATIONS"
      ;;
    location)
      if [ "$mode" = "grant" ]; then
        adb_dev shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION 2>/dev/null || echo "  warn: could not grant ACCESS_COARSE_LOCATION"
        adb_dev shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION 2>/dev/null || echo "  warn: could not grant ACCESS_FINE_LOCATION"
        adb_dev shell pm grant "$PKG" android.permission.ACCESS_BACKGROUND_LOCATION 2>/dev/null || echo "  warn: could not grant ACCESS_BACKGROUND_LOCATION"
      else
        adb_dev shell pm revoke "$PKG" android.permission.ACCESS_BACKGROUND_LOCATION 2>/dev/null || echo "  warn: could not revoke ACCESS_BACKGROUND_LOCATION"
        adb_dev shell pm revoke "$PKG" android.permission.ACCESS_FINE_LOCATION 2>/dev/null || echo "  warn: could not revoke ACCESS_FINE_LOCATION"
        adb_dev shell pm revoke "$PKG" android.permission.ACCESS_COARSE_LOCATION 2>/dev/null || echo "  warn: could not revoke ACCESS_COARSE_LOCATION"
      fi
      ;;
    background-location)
      adb_dev shell pm "$mode" "$PKG" android.permission.ACCESS_BACKGROUND_LOCATION 2>/dev/null || echo "  warn: could not $mode ACCESS_BACKGROUND_LOCATION"
      ;;
    usage)
      local op_mode="allow"
      [ "$mode" = "revoke" ] && op_mode="ignore"
      adb_dev shell appops set "$PKG" GET_USAGE_STATS "$op_mode" 2>/dev/null || echo "  warn: could not set GET_USAGE_STATS=$op_mode"
      ;;
    install)
      local op_mode="allow"
      [ "$mode" = "revoke" ] && op_mode="ignore"
      adb_dev shell appops set "$PKG" REQUEST_INSTALL_PACKAGES "$op_mode" 2>/dev/null || echo "  warn: could not set REQUEST_INSTALL_PACKAGES=$op_mode"
      ;;
    battery)
      local sign="+"
      [ "$mode" = "revoke" ] && sign="-"
      adb_dev shell dumpsys deviceidle whitelist "${sign}${PKG}" >/dev/null 2>&1 || echo "  warn: could not $mode battery whitelist"
      ;;
    dnd|notif-access)
      if [ "$mode" = "grant" ]; then
        adb_dev shell cmd notification allow_listener "$NOTIF_SERVICE" 2>/dev/null || echo "  warn: could not allow NotificationGuard"
        adb_dev shell cmd notification allow_dnd "$PKG" 2>/dev/null || echo "  warn: could not allow DND policy"
      else
        adb_dev shell cmd notification disallow_listener "$NOTIF_SERVICE" 2>/dev/null || echo "  warn: could not disallow NotificationGuard"
        adb_dev shell cmd notification disallow_dnd "$PKG" 2>/dev/null || echo "  warn: could not disallow DND policy"
      fi
      ;;
    *)
      echo "Error: unknown permission '$item'." >&2
      echo "Valid names: all, accessibility, notifications, location, background-location, usage, battery, dnd, install" >&2
      exit 2
      ;;
  esac
}

cmd_grant() {
  local -a items=("$@")
  if [ "${#items[@]}" -eq 0 ]; then
    items=(all)
  fi
  init_device
  require_installed
  echo "==> Granting (${items[*]}) for $PKG on $SERIAL"
  local item
  for item in "${items[@]}"; do
    apply_permission grant "$item"
  done
  cmd_status
}

cmd_revoke() {
  if [ "$#" -eq 0 ]; then
    echo "Error: specify at least one permission to revoke (e.g. 'location', 'accessibility', or 'all')." >&2
    exit 2
  fi
  init_device
  require_installed

  local revoking_a11y=0
  local had_guard=0
  local item
  for item in "$@"; do
    case "$item" in
      all|accessibility|guard) revoking_a11y=1 ;;
    esac
  done
  if [ "$revoking_a11y" -eq 0 ] && is_guard_enabled; then
    had_guard=1
  fi

  echo "==> Revoking ($*) for $PKG on $SERIAL"
  for item in "$@"; do
    apply_permission revoke "$item"
  done

  # Android kills the app process when revoking certain permissions (e.g. install/location),
  # which can clear enabled_accessibility_services even though accessibility was not revoked.
  if [ "$had_guard" -eq 1 ] && ! is_guard_enabled; then
    set_accessibility 1
  fi
  cmd_status
}

cmd_up() {
  cmd_install
  cmd_grant
  echo "==> Launching $MAIN_ACTIVITY"
  adb_dev shell am start -n "$MAIN_ACTIVITY" >/dev/null
}

cmd_scenarios() {
  if [ ! -d "$SCENARIOS_DIR" ]; then
    echo "No scenarios directory found ($SCENARIOS_DIR)."
    return 0
  fi
  local f name
  for f in "$SCENARIOS_DIR"/*.json; do
    [ -e "$f" ] || continue
    name="$(basename "$f" .json)"
    printf '  %-20s %s\n' "$name" "$f"
  done
}

cmd_state() {
  init_device
  require_installed
  local raw
  if ! raw="$(adb_dev shell "run-as $PKG sh -c 'cat \"$STATE_FILE\"'" 2>/dev/null)" || [ -z "$raw" ]; then
    echo "No state.json found yet on $SERIAL (HaltNow Dev has not saved state)." >&2
    exit 1
  fi
  printf '%s' "$raw" | python3 -m json.tool
}

cmd_load() {
  local target=""
  local keep_usage=0
  while [ "$#" -gt 0 ]; do
    case "$1" in
      --keep-usage)
        keep_usage=1
        shift
        ;;
      -*)
        echo "Unknown option for load: $1" >&2
        exit 2
        ;;
      *)
        if [ -z "$target" ]; then
          target="$1"
        else
          echo "Unexpected argument: $1" >&2
          exit 2
        fi
        shift
        ;;
    esac
  done

  if [ -z "$target" ]; then
    echo "Error: specify a scenario name or path to a JSON file." >&2
    echo "Available scenarios:" >&2
    cmd_scenarios >&2
    exit 2
  fi

  local src_file=""
  if [ -f "$target" ]; then
    src_file="$target"
  elif [ -f "$SCENARIOS_DIR/${target}.json" ]; then
    src_file="$SCENARIOS_DIR/${target}.json"
  elif [ -f "$SCENARIOS_DIR/$target" ]; then
    src_file="$SCENARIOS_DIR/$target"
  else
    echo "Error: scenario or file not found: $target" >&2
    echo "Available scenarios:" >&2
    cmd_scenarios >&2
    exit 1
  fi

  init_device
  require_installed

  local device_sec now_ms
  device_sec="$(adb_dev shell date +%s 2>/dev/null | tr -d '\r' || date +%s)"
  now_ms=$((device_sec * 1000))

  local tmp_state tmp_stats kind
  tmp_state="$(mktemp -t haltnow-state.XXXXXX)"
  tmp_stats="$(mktemp -t haltnow-stats.XXXXXX)"
  rm -f "$tmp_stats"
  kind="$(resolve_scenario_json "$src_file" "$now_ms" "$tmp_state" "$tmp_stats")"

  local had_guard=0
  if is_guard_enabled; then
    had_guard=1
  fi

  echo "==> Loading $kind $(basename "$src_file") into $PKG on $SERIAL"
  adb_dev shell am force-stop "$PKG"

  local clean_usage=""
  if [ "$keep_usage" -eq 0 ]; then
    clean_usage="rm -f \"$FILES_DIR/usage.json\" \"$FILES_DIR/usage.json.bak\""
  fi

  adb_dev shell "run-as $PKG sh -c '
    mkdir -p \"$FILES_DIR\"
    rm -f \"$STATE_FILE.bak\"
    $clean_usage
    cat > \"$STATE_FILE\"
  '" < "$tmp_state"

  if [ -s "$tmp_stats" ]; then
    adb_dev shell "run-as $PKG sh -c '
      rm -f \"$FILES_DIR/stats.json.bak\"
      cat > \"$FILES_DIR/stats.json\"
    '" < "$tmp_stats"
  fi
  rm -f "$tmp_state" "$tmp_stats"

  if [ "$had_guard" -eq 1 ]; then
    # force-stop clears or unbinds the accessibility service; re-enable it cleanly.
    set_accessibility 0
    sleep 0.2
    set_accessibility 1
  fi
  adb_dev shell am start -n "$MAIN_ACTIVITY" >/dev/null
  echo "Loaded ($kind): $src_file"
}

cmd_status() {
  init_device
  echo "Device: $SERIAL"
  echo "Package: $PKG"
  if ! adb_dev shell pm path "$PKG" >/dev/null 2>&1; then
    echo "Installed: no"
    return 0
  fi

  local pkg_dump version_name version_code pid
  pkg_dump="$(adb_dev shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r')"
  version_name="$(printf '%s\n' "$pkg_dump" | sed -n 's/^[[:space:]]*versionName=//p' | head -n 1)"
  version_code="$(printf '%s\n' "$pkg_dump" | sed -n 's/^[[:space:]]*versionCode=\([0-9]*\).*/\1/p' | head -n 1)"
  pid="$(adb_dev shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)"

  echo "Installed: yes (versionName=${version_name:-?}, versionCode=${version_code:-?})"
  echo "Running PID: ${pid:-not running}"

  local a11y_enabled a11y_services guard_on
  a11y_enabled="$(adb_dev shell settings get secure accessibility_enabled 2>/dev/null | tr -d '\r')"
  a11y_services="$(adb_dev shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r')"
  guard_on="no"
  if [ "$a11y_enabled" = "1" ] && printf ':%s:\n' "$a11y_services" | grep -Fq ":$GUARD_SERVICE:"; then
    guard_on="yes"
  fi
  echo "Accessibility (GuardService): $guard_on"

  local notif_listeners notif_on
  notif_listeners="$(adb_dev shell settings get secure enabled_notification_listeners 2>/dev/null | tr -d '\r')"
  notif_on="no"
  if printf ':%s:\n' "$notif_listeners" | grep -Fq ":$NOTIF_SERVICE:"; then
    notif_on="yes"
  fi
  echo "Notification listener (NotificationGuard): $notif_on"

  local usage_op install_op
  usage_op="$(adb_dev shell appops get "$PKG" GET_USAGE_STATS 2>/dev/null | tr -d '\r' | head -n 1)"
  echo "Usage stats: ${usage_op:-unknown}"

  install_op="$(adb_dev shell appops get "$PKG" REQUEST_INSTALL_PACKAGES 2>/dev/null | tr -d '\r' | head -n 1)"
  echo "Install unknown apps: ${install_op:-unknown}"

  local battery_on="no"
  if adb_dev shell dumpsys deviceidle whitelist 2>/dev/null | tr -d '\r' | grep -Fq ",$PKG,"; then
    battery_on="yes"
  fi
  echo "Battery unrestricted: $battery_on"

  local perm granted
  for perm in \
    android.permission.POST_NOTIFICATIONS \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_BACKGROUND_LOCATION; do
    granted="no"
    if printf '%s\n' "$pkg_dump" | grep -Fq "${perm}: granted=true"; then
      granted="yes"
    fi
    echo "Permission ${perm#android.permission.}: $granted"
  done

  local diag_state="off"
  local diag_xml
  diag_xml="$(adb_dev shell "run-as $PKG sh -c 'cat \"$DIAG_PREFS\" 2>/dev/null'" 2>/dev/null | tr -d '\r' || true)"
  if [ -n "$diag_xml" ]; then
    diag_state="$(python3 - "$diag_xml" <<'PY'
import sys
import xml.etree.ElementTree as ET
try:
    root = ET.fromstring(sys.argv[1])
except ET.ParseError:
    print("unknown")
    sys.exit(0)
vals = {el.attrib.get("name"): el.attrib.get("value") for el in root}
rec = int(vals.get("recording") or "0")
res = int(vals.get("resumed") or "0")
if rec > 0:
    print("on" if res > 0 else "paused")
else:
    print("off")
PY
)"
  fi
  echo "Diagnostic mode: $diag_state"

  local rec_count
  rec_count="$(adb_dev shell "run-as $PKG sh -c 'ls \"$DIAG_DIR/recordings\" 2>/dev/null | wc -l'" 2>/dev/null | tr -d ' \r' || echo "0")"
  echo "Diagnostic recordings: ${rec_count:-0}"
}

cmd_diag() {
  local mode="${1:-}"
  if [ "$mode" != "on" ] && [ "$mode" != "off" ]; then
    echo "Usage: ./scripts/dev.sh diag <on|off>" >&2
    exit 2
  fi
  init_device
  require_installed

  local had_guard=0
  if is_guard_enabled; then
    had_guard=1
  fi

  local device_sec now_ms
  device_sec="$(adb_dev shell date +%s 2>/dev/null | tr -d '\r' || date +%s)"
  now_ms=$((device_sec * 1000))

  local existing_xml new_xml
  existing_xml="$(adb_dev shell "run-as $PKG sh -c 'cat \"$DIAG_PREFS\" 2>/dev/null'" 2>/dev/null | tr -d '\r' || true)"
  new_xml="$(python3 - "$mode" "$now_ms" "$existing_xml" <<'PY'
import sys
import xml.etree.ElementTree as ET

mode = sys.argv[1]
now_ms = sys.argv[2]
existing = sys.argv[3].strip()

light_on = False
if existing:
    try:
        root = ET.fromstring(existing)
        for el in root:
            if el.tag == "boolean" and el.attrib.get("name") == "light":
                light_on = el.attrib.get("value") == "true"
    except ET.ParseError:
        pass

lines = [
    "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>",
    "<map>",
    f'    <boolean name="light" value="{"true" if light_on else "false"}" />',
]
if mode == "on":
    lines.extend([
        f'    <long name="recording" value="{now_ms}" />',
        f'    <long name="resumed" value="{now_ms}" />',
        '    <long name="written" value="0" />',
        '    <boolean name="details" value="true" />',
    ])
lines.append("</map>")
print("\n".join(lines))
PY
)"

  echo "==> Turning Diagnostic mode $mode for $PKG on $SERIAL"
  adb_dev shell am force-stop "$PKG"

  printf '%s\n' "$new_xml" | adb_dev shell "run-as $PKG sh -c '
    mkdir -p \"$PREFS_DIR\"
    rm -f \"$DIAG_PREFS.bak\"
    cat > \"$DIAG_PREFS\"
  '"

  if [ "$had_guard" -eq 1 ]; then
    set_accessibility 0
    sleep 0.2
    set_accessibility 1
  fi
  adb_dev shell am start -n "$MAIN_ACTIVITY" >/dev/null
  echo "Diagnostic mode: $mode"
}

cmd_logs() {
  init_device
  require_installed
  local mode="${1:-recording}"
  case "$mode" in
    recording)
      adb_dev shell "run-as $PKG sh -c '
        D=\"$DIAG_DIR/recordings\"
        if [ ! -d \"\$D\" ]; then
          echo \"No Diagnostic mode recordings found.\" >&2
          exit 1
        fi
        LATEST=\$(ls \"\$D\" | sort | tail -n 1)
        if [ -z \"\$LATEST\" ]; then
          echo \"No Diagnostic mode recordings found.\" >&2
          exit 1
        fi
        cd \"\$D/\$LATEST\"
        for f in \$(ls | grep -E \"txt(.gz)?\$\" | sort -V); do
          case \"\$f\" in
            *.gz) zcat \"\$f\" ;;
            *) cat \"\$f\" ;;
          esac
        done
      '"
      ;;
    light)
      adb_dev shell "run-as $PKG sh -c '
        D=\"$DIAG_DIR/light\"
        if [ ! -d \"\$D\" ] || [ -z \"\$(ls \"\$D\" 2>/dev/null)\" ]; then
          echo \"No light diagnostic logs found.\" >&2
          exit 1
        fi
        cd \"\$D\"
        for f in \$(ls | sort); do
          echo \"==== \$f ====\"
          cat \"\$f\"
        done
      '"
      ;;
    *)
      echo "Unknown logs mode: $mode (expected 'recording' or 'light')" >&2
      exit 2
      ;;
  esac
}

cmd_reset() {
  init_device
  require_installed
  echo "==> Clearing data for $PKG on $SERIAL"
  adb_dev shell pm clear "$PKG"
}

if [ "$#" -lt 1 ]; then
  usage >&2
  exit 2
fi

case "$1" in
  -h|--help)
    usage
    ;;
  up)
    cmd_up
    ;;
  install)
    cmd_install
    ;;
  grant)
    shift
    cmd_grant "$@"
    ;;
  revoke)
    shift
    cmd_revoke "$@"
    ;;
  status)
    cmd_status
    ;;
  scenarios)
    cmd_scenarios
    ;;
  state)
    cmd_state
    ;;
  load)
    shift
    cmd_load "$@"
    ;;
  diag)
    cmd_diag "${2:-}"
    ;;
  logs)
    cmd_logs "${2:-recording}"
    ;;
  reset)
    cmd_reset
    ;;
  *)
    echo "Unknown command: $1" >&2
    usage >&2
    exit 2
    ;;
esac
