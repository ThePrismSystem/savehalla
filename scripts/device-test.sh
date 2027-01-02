#!/usr/bin/env bash
# Runs the root helper's instrumented tests on an emulator with a google_apis image, where adb root
# works. Starts the helper as root, runs the tests, checks that another user is refused, and stops
# the helper. Set ANDROID_SERIAL when more than one device is attached.
#
# With the RomM test server up (scripts/romm-test-server.sh up), the end-to-end test runs too. It
# reaches the server at 10.0.2.2, the emulator's address for this computer.
#
# SELinux stays enforcing, so the checks are the same as on a phone. They apply when the app connects
# to the helper, when the fake emulator knocks on it, and when emulators open the files it writes.
# The helper itself runs in adb root's su domain here, where a phone's root manager has its own.
#
# Last, the release build runs against a helper of its own, since only it is minified.
#
# With the argument "weekly", it runs only what .github/workflows/device-weekly.yml is for: the tests
# of a paused emulator, which has less time on Android 15 and later, and a sync of the release build.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$ROOT/android"
PKG="io.github.theprismsystem.savehalla.debug"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
HELPER="io.github.theprismsystem.savehalla.helper.HelperMain"
PROBE="io.github.theprismsystem.savehalla.helper.HelperProbe"
ADB="${ADB:-adb}"
RELEASE_PKG="io.github.theprismsystem.savehalla"
SMOKE_SETTINGS='{"deviceName":"Smoke test","serverUrl":"http://127.0.0.1:9","deviceId":"smoke","backupStarted":true}'
# The release build doesn't know the stand-in, so there the stand-in takes the package of an emulator it knows.
KNOWN_EMULATOR="org.dolphinemu.dolphinemu"
KNOWN_SAVE="/storage/emulated/0/Android/data/$KNOWN_EMULATOR/files/GC/USA/Card A/01-GSHE-SaveHalla.gci"
SYNC_DISC="SaveHalla Disc (USA).iso"
SYNC_GAMES="/storage/emulated/0/SaveHallaReleaseSync"
# What SignInScopes asks RomM for without game uploads.
SYNC_SCOPES='["me.read","roms.read","platforms.read","assets.read","assets.write","devices.read","devices.write"]'
# shellcheck source=scripts/lib/romm-state.sh
source "$ROOT/scripts/lib/romm-state.sh"
ROMM_ENV="$ROMM_STATE_DIR/env"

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

# What had the focus and which apps crashed or hung, to tell a fault of the emulator from one of the app.
show_device_state() {
  "$ADB" shell dumpsys window | grep mCurrentFocus || true
  "$ADB" logcat -d -b events -s am_anr am_crash || true
}

# Runs one `am instrument` pass and fails the script unless every test in it passed.
instrument() {
  local results
  results="$("$ADB" shell am instrument -w -r "$@" "$RUNNER" | tr -d '\r')"
  echo "$results"
  if ! instrument_passed "$results"; then
    echo "instrumented tests failed" >&2
    show_device_state >&2
    exit 1
  fi
}

# Retries a command once a second for 20 seconds, then fails naming what it waited for.
wait_until() {
  local what=$1 tries
  shift
  for tries in $(seq 1 20); do
    if "$@"; then
      return 0
    fi
    sleep 1
  done
  echo "$what: not after $tries seconds" >&2
  return 1
}

# Starts the helper from the app in the APK at $1 and waits until it listens for package $2.
start_helper() {
  local apk=$1 pkg=$2
  "$ADB" shell "CLASSPATH=$apk setsid app_process /system/bin --nice-name=savehalla-helper $HELPER --starter external --version 1 </dev/null >/dev/null 2>&1 &"
  wait_until "the helper listens for $pkg" "$ADB" shell grep -q "@$pkg.helper" /proc/net/unix
}

apk_of() {
  local path
  path="$("$ADB" shell pm path "$1" | head -n 1 | tr -d '\r')"
  echo "${path#package:}"
}

# Whether /proc/net/unix, given as $1, has a connection to package $2's helper. The sixth column is
# the socket's state: 01 for the one that listens, 03 for one with an app at its other end.
helper_has_client() {
  awk -v name="@$2.helper" '$NF == name && $6 == "03" { found = 1 } END { exit !found }' <<<"$1"
}

release_connected() {
  helper_has_client "$("$ADB" shell cat /proc/net/unix | tr -d '\r')" "$RELEASE_PKG"
}

# Whether Wi-Fi is the default network in $1, what `dumpsys connectivity` prints.
wifi_is_default() {
  awk '
    /^Active default network: / { id = $4 }
    /NetworkAgentInfo\{network\{/ && id != "" && index($0, "network{" id "}") && /ni\{WIFI / { found = 1 }
    END { exit !found }
  ' <<<"$1"
}

on_wifi() {
  wifi_is_default "$("$ADB" shell dumpsys connectivity | tr -d '\r')"
}

# Makes Wi-Fi the emulator's default network. Android can fail to validate it there. It then prefers
# mobile data, which is metered, and the game uploads wait for good.
use_wifi() {
  "$ADB" shell settings put global captive_portal_mode 0
  "$ADB" shell svc wifi disable
  "$ADB" shell svc wifi enable
  wait_until "Wi-Fi is the default network" on_wifi
}

# A dialog about another app that crashed or hangs, such as System UI on a slow emulator, would keep the focus
# from every test after it.
hide_error_dialogs() {
  "$ADB" shell settings put global hide_error_dialogs 1
}

# Writes $1 as the release build's settings.
write_settings() {
  local files="/data/data/$RELEASE_PKG/files" owner
  owner="$("$ADB" shell stat -c %u "/data/data/$RELEASE_PKG" | tr -d '\r')"
  "$ADB" shell "mkdir -p $files && echo '$1' >$files/settings.json && chown -R $owner:$owner $files && restorecon -R $files"
}

open_release() {
  "$ADB" shell am start -W -n "$RELEASE_PKG/$RELEASE_PKG.MainActivity"
}

# Runs the minified release build: its helper has to start, and the app has to read its settings and
# stay connected to the helper. R8 breaking a serializer or an entry point shows up nowhere else
# before a release.
smoke_release() {
  gradle assembleRelease
  local tools signed key
  tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)"
  signed="$ANDROID_DIR/app/build/outputs/apk/release/app-release-smoke.apk"
  "$tools/zipalign" -f -P 16 4 "$ANDROID_DIR/app/build/outputs/apk/release/app-release-unsigned.apk" "$signed"
  # A key made for this run and thrown away with the build folder.
  key="$ANDROID_DIR/app/build/smoke.keystore"
  rm -f "$key"
  keytool -genkeypair -keystore "$key" -storepass android -alias smoke -dname CN=smoke -keyalg RSA -validity 2
  "$tools/apksigner" sign --ks "$key" --ks-pass pass:android "$signed"
  # Over a real release this fails, as its key is another, so what's removed afterwards is only this.
  "$ADB" install -r "$signed"
  trap 'stop_helper; "$ADB" uninstall "$RELEASE_PKG" >/dev/null' EXIT
  stop_helper
  start_helper "$(apk_of "$RELEASE_PKG")" "$RELEASE_PKG"

  # Set up as far as the status service needs to start. The server is never reached.
  write_settings "$SMOKE_SETTINGS"
  "$ADB" shell pm grant "$RELEASE_PKG" android.permission.POST_NOTIFICATIONS
  open_release
  if ! wait_until "the release build connects to its helper" release_connected; then
    "$ADB" logcat -d -s AndroidRuntime:E SaveHalla:V >&2
    exit 1
  fi
}

screen() {
  "$ADB" exec-out uiautomator dump /dev/tty | tr -d '\r'
}

# Prints the middle of the first element with exactly the text $2, as "x y". $1 is what uiautomator
# wrote about the screen.
centre_of() {
  local node bounds
  node="$(grep -oE '<node [^>]*>' <<<"$1" | grep -F " text=\"$2\"" | head -n 1)"
  bounds="$(grep -oE 'bounds="[^"]*"' <<<"$node" | grep -oE '[0-9]+' | tr '\n' ' ')"
  [[ -n "$bounds" ]] || return 1
  awk '{ print int(($1 + $3) / 2), int(($2 + $4) / 2) }' <<<"$bounds"
}

tap_text() {
  local at
  at="$(centre_of "$(screen)" "$1")" || return 1
  # shellcheck disable=SC2086 # Two numbers, as two arguments.
  "$ADB" shell input tap $at
}

# Prints the code in the approval link on the screen $1.
approval_code() {
  grep -oE 'user_code=[A-Za-z0-9-]+' <<<"$1" | head -n 1 | grep -oE '[^=]+$'
}

approve_sign_in() {
  local code
  code="$(approval_code "$(screen)")" || return 1
  jq -n --arg code "$code" --argjson scopes "$SYNC_SCOPES" '{user_code: $code, approved_scopes: $scopes}' |
    curl -fsS -u "$ROMM_TEST_USER:$ROMM_TEST_PASSWORD" -H "Content-Type: application/json" \
      --data-binary @- "$ROMM_TEST_URL/api/auth/device/approve" >/dev/null
}

# Whether two memory card files hold the same save. Sigil writes the 64-byte directory entry itself.
same_save() {
  cmp -s <(tail -c +65 "$1") <(tail -c +65 "$2")
}

pull_known_save() {
  "$ADB" pull "$KNOWN_SAVE" "$1" >/dev/null 2>&1
}

# Whether RomM has the save in the file $1. Uses the folder of that file for the downloads.
romm_has_save() {
  local id ids
  ids="$(curl -fsS -u "$ROMM_TEST_USER:$ROMM_TEST_PASSWORD" "$ROMM_TEST_URL/api/saves" | jq -r '.[].id')" || return 1
  for id in $ids; do
    curl -fsS -u "$ROMM_TEST_USER:$ROMM_TEST_PASSWORD" -o "$1.romm" "$ROMM_TEST_URL/api/saves/$id/content" || return 1
    if same_save "$1" "$1.romm"; then
      return 0
    fi
  done
  return 1
}

# Signs the release build that smoke_release started in to the RomM test server, and waits until it has
# backed up a save. It reads the folders, the card file and the disc, and uploads, all after R8.
sync_release() {
  local tries settings
  if [[ -n "$(apk_of "$KNOWN_EMULATOR")" ]]; then
    echo "$KNOWN_EMULATOR is installed on this device, so the release build's sync can't use its name" >&2
    exit 1
  fi
  # Not local: the trap needs it after this function has ended.
  work="$(mktemp -d)"
  trap 'stop_helper; rm -rf "$work"; "$ADB" uninstall "$RELEASE_PKG" >/dev/null' EXIT
  "$ROOT/scripts/test-disc.sh" "$work/$SYNC_DISC"
  gradle :fake-emulator:installDebug "-Psavehalla.standIn=$KNOWN_EMULATOR"
  # Only now, so that what it uninstalls is always the stand-in.
  trap 'stop_helper; rm -rf "$work"; "$ADB" shell rm -rf "$SYNC_GAMES"; "$ADB" uninstall "$KNOWN_EMULATOR" >/dev/null; "$ADB" uninstall "$RELEASE_PKG" >/dev/null' EXIT
  "$ADB" shell mkdir -p "$SYNC_GAMES"
  "$ADB" push "$work/$SYNC_DISC" "$SYNC_GAMES/" >/dev/null

  # Before the sign-in, which queues a sync of every emulator that is on.
  "$ADB" shell am start -W -n "$KNOWN_EMULATOR/io.github.theprismsystem.savehalla.fakeemulator.WriteSavesActivity"
  wait_until "the stand-in writes its save" pull_known_save "$work/save.gci"
  "$ADB" shell am force-stop "$KNOWN_EMULATOR"
  pull_known_save "$work/save.gci"

  "$ADB" shell am force-stop "$RELEASE_PKG"
  "$ADB" shell appops set "$RELEASE_PKG" MANAGE_EXTERNAL_STORAGE allow
  settings="$(jq -nc --arg server "${ROMM_TEST_URL/127.0.0.1/10.0.2.2}" --arg games "$SYNC_GAMES" --arg pkg "$KNOWN_EMULATOR" \
    '{serverUrl: $server, gameFolders: [$games], watched: [$pkg], backupStarted: true}')"
  write_settings "$settings"
  open_release
  wait_until "the sign-in offers the server" tap_text Continue
  wait_until "RomM takes the approval" approve_sign_in
  for tries in 1 2 3 4 5 6; do
    if wait_until "the release build's save is in RomM (try $tries)" romm_has_save "$work/save.gci"; then
      return 0
    fi
  done
  "$ADB" logcat -d -s AndroidRuntime:E SaveHalla:V sync:V SaveHallaHelper:V >&2
  exit 1
}

# Right after the boot, adb can lose its connection between two commands.
is_root() {
  "$ADB" root >/dev/null && "$ADB" wait-for-device && [ "$("$ADB" shell id -u | tr -d '\r')" = 0 ]
}

become_root() {
  wait_until "adb runs as root" is_root
}

# The RomM test server, if it is up: ROMM_TEST_URL and its login, and SERVER_ARGS for the end-to-end tests.
SERVER_ARGS=()
read_server() {
  if [[ -z "${ROMM_TEST_URL:-}" && -f "$ROMM_ENV" ]]; then
    if ! own_folder "$ROMM_STATE_DIR"; then
      echo "$ROMM_STATE_DIR isn't a folder only you can write to, so its env file isn't read" >&2
      exit 1
    fi
    # shellcheck disable=SC1090
    source "$ROMM_ENV"
  fi
  if [[ -n "${ROMM_TEST_URL:-}" ]]; then
    SERVER_ARGS=(-e rommUrl "${ROMM_TEST_URL/127.0.0.1/10.0.2.2}" -e rommUser "$ROMM_TEST_USER" -e rommPassword "$ROMM_TEST_PASSWORD")
  fi
}

weekly() {
  if [[ ${#SERVER_ARGS[@]} -eq 0 ]]; then
    echo "the weekly run needs the RomM test server: scripts/romm-test-server.sh up" >&2
    exit 1
  fi
  local tests="io.github.theprismsystem.savehalla.helper.HelperHoldDeviceTest"
  tests+=",io.github.theprismsystem.savehalla.launch.LaunchPopupDeviceTest"
  tests+=",io.github.theprismsystem.savehalla.e2e.TwoWayEndToEndDeviceTest"
  instrument -e class "$tests" "${SERVER_ARGS[@]}"
  smoke_release
  sync_release
}

main() {
  local what="${1:-all}"
  if [[ "$what" != all && "$what" != weekly ]]; then
    echo "Usage: $0 [weekly]" >&2
    exit 2
  fi
  "$ADB" wait-for-device
  become_root
  # A run stopped halfway, or an earlier version of this script, may have left it permissive.
  "$ADB" shell setenforce 1
  use_wifi
  hide_error_dialogs
  gradle installDebug installDebugAndroidTest :fake-emulator:installDebug

  local apk
  apk="$(apk_of "$PKG")"

  stop_helper
  trap stop_helper EXIT
  start_helper "$apk" "$PKG"

  read_server
  if [[ "$what" == weekly ]]; then
    weekly
    return
  fi

  # The helper's wake-up broadcast, sent as root the way the helper sends it. The package is named
  # for this run, so WakeDeviceTest finds exactly one upload queued for it.
  local wake_pkg
  wake_pkg="io.github.theprismsystem.savehalla.wake.t$(date +%s)"
  "$ADB" shell su 0 am broadcast --user 0 --include-stopped-packages \
    -n "$PKG/io.github.theprismsystem.savehalla.work.WakeReceiver" \
    -a io.github.theprismsystem.savehalla.EMULATOR_CLOSED --es package "$wake_pkg" >/dev/null

  # am instrument, not connectedDebugAndroidTest: that task reinstalls the app and removes it
  # afterwards, which takes the APK away from the running helper. The helper start tests replace the
  # helper the other tests share with ones they start themselves. So they run last, in a pass of
  # their own.
  local start_tests="io.github.theprismsystem.savehalla.start.ScriptStarterDeviceTest"
  start_tests+=",io.github.theprismsystem.savehalla.start.HelperStartDeviceTest"
  start_tests+=",io.github.theprismsystem.savehalla.start.HelperLossDeviceTest"
  instrument -e notClass "$start_tests" -e wakePackage "$wake_pkg" "${SERVER_ARGS[@]}"
  instrument -e class "$start_tests"

  local code=0
  "$ADB" shell "su 2000 sh -c 'CLASSPATH=$apk app_process /system/bin $PROBE'" || code=$?
  if [[ "$code" -ne 3 ]]; then
    echo "the probe run as the shell user exited $code, expected 3 (refused)" >&2
    exit 1
  fi

  smoke_release
}

# Sourced by tests/device-test.bats, which must never reach a device.
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  main "$@"
fi
