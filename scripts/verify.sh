#!/usr/bin/env bash
# Unified verification entry-point for HaltNow (local development, AI agents, and CI).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_DIR="$ROOT_DIR/android"
VERBOSE=0

usage() {
  cat <<'EOF'
Usage: ./scripts/verify.sh [-v|--verbose] <target> [filter]

Targets:
  core [filter]       Pure JVM logic and performance budget tests (:core:test)
  app [filter]        All Android JVM tests, including Robolectric and Compose UI (:app:testDebugUnitTest)
  ui [filter]         Compose UI tests only (io.github.teoang.haltnow.ui.*)
  guard [filter]      Guard, blocking, and anti-tampering tests (io.github.teoang.haltnow.guard.*)
  spec [name]         Formal TLA+ model checks (./spec/check.sh)
  lint                Android Lint (:app:lintDebug)
  connected [filter]  Instrumented tests on a connected device/emulator (:app:connectedDebugAndroidTest)
  full                Pre-commit verification without a device (spec + core + app)

Examples:
  ./scripts/verify.sh core
  ./scripts/verify.sh core TimeDelayTest
  ./scripts/verify.sh ui AppsEditorTest
  ./scripts/verify.sh connected AntiTamperSettingsTest
  ./scripts/verify.sh full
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
  return 1
}

format_jvm_filter() {
  local base_pkg="$1"
  local raw="$2"
  if [ -z "$raw" ]; then
    if [ -n "$base_pkg" ]; then
      printf '%s.*\n' "$base_pkg"
    fi
    return 0
  fi
  case "$raw" in
    *"*"*|io.github.teoang.haltnow.*)
      printf '%s\n' "$raw"
      ;;
    *)
      if [ -n "$base_pkg" ]; then
        printf '%s.*%s*\n' "$base_pkg" "$raw"
      else
        printf '*%s*\n' "$raw"
      fi
      ;;
  esac
}

resolve_android_test_class() {
  local raw="$1"
  if [ -z "$raw" ]; then
    return 0
  fi
  case "$raw" in
    *.*)
      printf '%s\n' "$raw"
      return 0
      ;;
  esac
  local class_part="$raw"
  local method_part=""
  case "$raw" in
    *#*)
      class_part="${raw%%#*}"
      method_part="#${raw#*#}"
      ;;
  esac
  local match
  match="$(find "$ANDROID_DIR/app/src/androidTest" -type f -name "${class_part}.kt" 2>/dev/null | head -n 1 || true)"
  if [ -n "$match" ]; then
    local pkg
    pkg="$(sed -n 's/^package[[:space:]]\+//p' "$match" | head -n 1 | tr -d '\r')"
    if [ -n "$pkg" ]; then
      printf '%s.%s%s\n' "$pkg" "$class_part" "$method_part"
      return 0
    fi
  fi
  printf '%s\n' "$raw"
}

summarize_junit_xml() {
  local start_epoch="$1"
  local failed_run="$2"
  shift 2
  python3 - "$start_epoch" "$failed_run" "$@" <<'PY'
import glob
import os
import sys
import xml.etree.ElementTree as ET

start_epoch = float(sys.argv[1])
failed_run = sys.argv[2] == "1"
result_dirs = sys.argv[3:]

target_files = []
any_fresh = False
any_cached = False
for d in result_dirs:
    if not os.path.isdir(d):
        continue
    files = sorted(glob.glob(os.path.join(d, "TEST-*.xml")))
    fresh = [f for f in files if os.path.getmtime(f) >= start_epoch - 2.0]
    if fresh:
        any_fresh = True
        target_files.extend(fresh)
    elif not failed_run and files:
        any_cached = True
        target_files.extend(files)

total = 0
failures = 0
errors = 0
skipped = 0
elapsed = 0.0
failed_cases = []

for path in target_files:
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
    for suite in suites:
        total += int(suite.attrib.get("tests", 0))
        failures += int(suite.attrib.get("failures", 0))
        errors += int(suite.attrib.get("errors", 0))
        skipped += int(suite.attrib.get("skipped", 0))
        elapsed += float(suite.attrib.get("time", 0.0))
        for case in suite.findall("testcase"):
            for tag in ("failure", "error"):
                node = case.find(tag)
                if node is not None:
                    cname = case.attrib.get("classname", "?")
                    short_cls = cname.rsplit(".", 1)[-1]
                    mname = case.attrib.get("name", "?")
                    msg = (node.attrib.get("message") or "").strip()
                    body = (node.text or "").strip().splitlines()
                    # Keep only the most informative lines of the stack trace.
                    snippet = []
                    for line in body:
                        if len(snippet) < 12 or "io.github.teoang.haltnow" in line:
                            snippet.append(line)
                        if len(snippet) >= 18:
                            break
                    failed_cases.append((f"{short_cls}.{mname}", msg, snippet))

if failed_cases:
    print(f"\nFAILED: {len(failed_cases)} failing / {total} total ({elapsed:.2f}s)")
    for title, msg, snippet in failed_cases:
        print(f"\n--- {title} ---")
        if msg:
            print(msg)
        if snippet:
            print("\n".join(snippet))
    sys.exit(2)

if total > 0:
    unit = "test" if total == 1 else "tests"
    extra = f", {skipped} skipped" if skipped else ""
    if not any_fresh:
        cached = " (cached/up-to-date)"
    elif any_cached:
        cached = " (some modules up-to-date)"
    else:
        cached = ""
    print(f"PASSED: {total} {unit}{extra} ({elapsed:.2f}s){cached}")
    sys.exit(0)

sys.exit(3)
PY
}

run_gradle_tests() {
  local label="$1"
  local xml_dirs_csv="$2"
  shift 2
  local -a gradle_args=("$@")

  local start_epoch
  start_epoch="$(date +%s)"
  local wall_start="$start_epoch"

  echo "==> $label"

  if [ "$VERBOSE" -eq 1 ]; then
    (cd "$ANDROID_DIR" && ./gradlew --console=plain "${gradle_args[@]}")
    return $?
  fi

  local log_file
  log_file="$(mktemp -t haltnow-verify.XXXXXX)"

  local status=0
  (cd "$ANDROID_DIR" && ./gradlew --console=plain "${gradle_args[@]}") >"$log_file" 2>&1 || status=$?

  local -a xml_dirs=()
  local IFS=','
  read -r -a xml_dirs <<< "$xml_dirs_csv"
  unset IFS

  local wall_end
  wall_end="$(date +%s)"
  local wall_secs=$((wall_end - wall_start))

  if [ "$status" -eq 0 ]; then
    rm -f "$log_file"
    local sum_status=0
    summarize_junit_xml "$start_epoch" 0 "${xml_dirs[@]}" || sum_status=$?
    if [ "$sum_status" -eq 3 ]; then
      echo "PASSED (${wall_secs}s)"
    fi
    return 0
  fi

  local sum_status=0
  summarize_junit_xml "$start_epoch" 1 "${xml_dirs[@]}" || sum_status=$?
  if [ "$sum_status" -ne 2 ]; then
    # Compilation or configuration failure: show the Gradle output directly.
    echo ""
    echo "Gradle failed (exit $status):"
    tail -n 120 "$log_file"
  else
    echo ""
    echo "Run with -v for full Gradle output."
  fi
  rm -f "$log_file"
  return "$status"
}

check_device_ready() {
  local adb_bin
  if ! adb_bin="$(find_adb)"; then
    echo "Error: adb not found. Add Android platform-tools to PATH or set ANDROID_HOME." >&2
    return 1
  fi

  local -a devices=()
  local line serial state
  while IFS= read -r line; do
    serial="$(printf '%s' "$line" | awk '{print $1}')"
    state="$(printf '%s' "$line" | awk '{print $2}')"
    if [ -n "$serial" ] && [ "$state" = "device" ]; then
      devices+=("$serial")
    fi
  done < <("$adb_bin" devices | tail -n +2)

  if [ "${#devices[@]}" -eq 0 ]; then
    echo "Error: no ready Android device or emulator found (adb devices)." >&2
    "$adb_bin" devices >&2
    return 1
  fi

  local target_serial=""
  if [ -n "${ANDROID_SERIAL:-}" ]; then
    target_serial="$ANDROID_SERIAL"
  elif [ "${#devices[@]}" -eq 1 ]; then
    target_serial="${devices[0]}"
    export ANDROID_SERIAL="$target_serial"
  else
    echo "Error: multiple devices connected. Set ANDROID_SERIAL to choose one:" >&2
    printf '  %s\n' "${devices[@]}" >&2
    return 1
  fi

  local boot
  boot="$("$adb_bin" -s "$target_serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  if [ "$boot" != "1" ]; then
    echo "Error: device $target_serial has not finished booting yet." >&2
    return 1
  fi

  echo "Using device: $target_serial"
}

run_spec() {
  local name="${1:-}"
  echo "==> Formal specs (TLA+)"
  if [ "$VERBOSE" -eq 1 ]; then
    if [ -n "$name" ]; then
      "$ROOT_DIR/spec/check.sh" "$name"
    else
      "$ROOT_DIR/spec/check.sh"
    fi
    return $?
  fi
  local log_file
  log_file="$(mktemp -t haltnow-spec.XXXXXX)"
  local status=0
  if [ -n "$name" ]; then
    "$ROOT_DIR/spec/check.sh" "$name" >"$log_file" 2>&1 || status=$?
  else
    "$ROOT_DIR/spec/check.sh" >"$log_file" 2>&1 || status=$?
  fi
  if [ "$status" -eq 0 ]; then
    grep -E '^(==> Checking|Model checking completed|[0-9]+ states generated)' "$log_file" || echo "PASSED"
    rm -f "$log_file"
    return 0
  fi
  cat "$log_file"
  rm -f "$log_file"
  return "$status"
}

run_lint() {
  echo "==> Android Lint (:app:lintDebug)"
  if [ "$VERBOSE" -eq 1 ]; then
    (cd "$ANDROID_DIR" && ./gradlew --console=plain :app:lintDebug)
    return $?
  fi
  local log_file
  log_file="$(mktemp -t haltnow-lint.XXXXXX)"
  local status=0
  (cd "$ANDROID_DIR" && ./gradlew --console=plain :app:lintDebug) >"$log_file" 2>&1 || status=$?
  if [ "$status" -eq 0 ]; then
    rm -f "$log_file"
    echo "PASSED: Android Lint"
    local report="$ANDROID_DIR/app/build/reports/lint-results-debug.html"
    [ -f "$report" ] && echo "Report: $report"
    return 0
  fi
  tail -n 100 "$log_file"
  rm -f "$log_file"
  return "$status"
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    -v|--verbose)
      VERBOSE=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    --)
      shift
      break
      ;;
    -*)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 2
      ;;
    *)
      break
      ;;
  esac
done

if [ "$#" -lt 1 ]; then
  usage >&2
  exit 2
fi

TARGET="$1"
FILTER="${2:-}"

CORE_XML="$ANDROID_DIR/core/build/test-results/test"
APP_XML="$ANDROID_DIR/app/build/test-results/testDebugUnitTest"
CONNECTED_XML="$ANDROID_DIR/app/build/outputs/androidTest-results/connected/debug"

case "$TARGET" in
  core)
    args=(:core:test)
    if [ -n "$FILTER" ]; then
      args+=(--tests "$(format_jvm_filter "" "$FILTER")")
    fi
    run_gradle_tests "Core unit & perf tests (:core:test)" "$CORE_XML" "${args[@]}"
    ;;
  app)
    args=(:app:testDebugUnitTest)
    if [ -n "$FILTER" ]; then
      args+=(--tests "$(format_jvm_filter "" "$FILTER")")
    fi
    run_gradle_tests "App JVM & Robolectric tests (:app:testDebugUnitTest)" "$APP_XML" "${args[@]}"
    ;;
  ui)
    pattern="$(format_jvm_filter "io.github.teoang.haltnow.ui" "$FILTER")"
    run_gradle_tests "UI tests ($pattern)" "$APP_XML" :app:testDebugUnitTest --tests "$pattern"
    ;;
  guard)
    pattern="$(format_jvm_filter "io.github.teoang.haltnow.guard" "$FILTER")"
    run_gradle_tests "Guard & anti-tamper tests ($pattern)" "$APP_XML" :app:testDebugUnitTest --tests "$pattern"
    ;;
  spec)
    run_spec "$FILTER"
    ;;
  lint)
    run_lint
    ;;
  connected)
    check_device_ready
    args=(:app:connectedDebugAndroidTest)
    if [ -n "$FILTER" ]; then
      resolved="$(resolve_android_test_class "$FILTER")"
      args+=("-Pandroid.testInstrumentationRunnerArguments.class=$resolved")
    fi
    run_gradle_tests "Connected instrumented tests (:app:connectedDebugAndroidTest)" "$CONNECTED_XML" "${args[@]}"
    ;;
  full)
    run_spec
    run_gradle_tests "Core & App JVM tests (:core:test :app:testDebugUnitTest)" "$CORE_XML,$APP_XML" :core:test :app:testDebugUnitTest
    ;;
  *)
    echo "Unknown target: $TARGET" >&2
    usage >&2
    exit 2
    ;;
esac
