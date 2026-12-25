#!/usr/bin/env bash
# Runs the root helper's instrumented tests on an emulator with a google_apis image, where
# adb root works. Starts the helper as root, runs the tests, checks that another user is
# refused, and stops the helper. Set ANDROID_SERIAL when more than one device is attached.
# With the RomM test server up (scripts/romm-test-server.sh up), the end-to-end test runs too,
# reaching the server at 10.0.2.2, the emulator's address for this computer.
# SELinux stays enforcing, so the app connecting to the helper, the fake emulator knocking on
# it, and emulators opening the files it writes meet the same checks as on a phone. The helper
# itself runs in adb root's su domain here, where a phone's root manager has its own.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$ROOT/android"
PKG="io.github.theprismsystem.savehalla.debug"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
HELPER="io.github.theprismsystem.savehalla.helper.HelperMain"
PROBE="io.github.theprismsystem.savehalla.helper.HelperProbe"
ADB="${ADB:-adb}"
ROMM_ENV="${TMPDIR:-/tmp}/savehalla-romm-itest/env"

gradle() {
  "$ANDROID_DIR/gradlew" -p "$ANDROID_DIR" "$@"
}

stop_helper() {
  "$ADB" shell "pid=\$(pidof savehalla-helper); [ -z \"\$pid\" ] || kill \$pid" || true
}

# Whether an `am instrument -r` run passed with no test skipped. The device tests skip, through
# an assumption (status code -4), when this script didn't set them up, so a skip here means
# something went wrong. Names each skipped test.
instrument_passed() {
  local output=$1
  local skipped
  skipped="$(awk -F'=' '
    /^INSTRUMENTATION_STATUS: class=/ { cls = $2 }
    /^INSTRUMENTATION_STATUS: test=/ { name = $2 }
    /^INSTRUMENTATION_STATUS_CODE: -4$/ { print cls "#" name }
  ' <<<"$output")"
  if [[ -n "$skipped" ]]; then
    echo "these tests skipped themselves:" >&2
    echo "$skipped" >&2
    return 1
  fi
  grep -q '^OK (' <<<"$output"
}

# Runs one `am instrument` pass and fails the script unless every test in it passed.
instrument() {
  local results
  results="$("$ADB" shell am instrument -w -r "$@" "$RUNNER" | tr -d '\r')"
  echo "$results"
  if ! instrument_passed "$results"; then
    echo "instrumented tests failed" >&2
    exit 1
  fi
}

wait_for_helper() {
  local tries
  for tries in $(seq 1 20); do
    if "$ADB" shell grep -q "@$PKG.helper" /proc/net/unix; then
      return 0
    fi
    sleep 1
  done
  echo "the helper didn't start listening after $tries seconds" >&2
  return 1
}

main() {
  "$ADB" wait-for-device
  "$ADB" root >/dev/null
  "$ADB" wait-for-device
  # A run stopped halfway, or an earlier version of this script, may have left it permissive.
  "$ADB" shell setenforce 1
  gradle installDebug installDebugAndroidTest :fake-emulator:installDebug

  local apk
  apk="$("$ADB" shell pm path "$PKG" | head -n 1 | tr -d '\r')"
  apk="${apk#package:}"

  stop_helper
  trap stop_helper EXIT
  "$ADB" shell "CLASSPATH=$apk setsid app_process /system/bin --nice-name=savehalla-helper $HELPER --starter external --version 1 </dev/null >/dev/null 2>&1 &"
  wait_for_helper

  # The helper's wake-up broadcast, sent as root the way the helper sends it, for a package
  # named for this run so WakeDeviceTest finds exactly one upload queued for it.
  local wake_pkg
  wake_pkg="io.github.theprismsystem.savehalla.wake.t$(date +%s)"
  "$ADB" shell su 0 am broadcast --user 0 --include-stopped-packages \
    -n "$PKG/io.github.theprismsystem.savehalla.work.WakeReceiver" \
    -a io.github.theprismsystem.savehalla.EMULATOR_CLOSED --es package "$wake_pkg" >/dev/null

  # The RomM test server, if it is up, for the end-to-end test.
  local server=()
  if [[ -z "${ROMM_TEST_URL:-}" && -f "$ROMM_ENV" ]]; then
    # shellcheck disable=SC1090
    source "$ROMM_ENV"
  fi
  if [[ -n "${ROMM_TEST_URL:-}" ]]; then
    server=(-e rommUrl "${ROMM_TEST_URL/127.0.0.1/10.0.2.2}" -e rommUser "$ROMM_TEST_USER" -e rommPassword "$ROMM_TEST_PASSWORD")
  fi

  # am instrument, not connectedDebugAndroidTest: that task reinstalls the app and removes it
  # afterwards, which takes the APK away from the running helper. The helper start tests
  # replace the helper the other tests share with ones they start themselves, so they run
  # last, in a pass of their own.
  local start_tests="io.github.theprismsystem.savehalla.start.ScriptStarterDeviceTest"
  start_tests+=",io.github.theprismsystem.savehalla.start.HelperStartDeviceTest"
  instrument -e notClass "$start_tests" -e wakePackage "$wake_pkg" "${server[@]}"
  instrument -e class "$start_tests"

  local code=0
  "$ADB" shell "su 2000 sh -c 'CLASSPATH=$apk app_process /system/bin $PROBE'" || code=$?
  if [[ "$code" -ne 3 ]]; then
    echo "the probe run as the shell user exited $code, expected 3 (refused)" >&2
    exit 1
  fi
}

# Sourced by tests/device-test.bats, which must never reach a device.
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  main "$@"
fi
