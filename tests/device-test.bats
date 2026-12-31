#!/usr/bin/env bats

setup() {
  # shellcheck source=scripts/device-test.sh
  source "$BATS_TEST_DIRNAME/../scripts/device-test.sh"
}

# The end of an `am instrument -r` run, with the status lines for one test that ended with the given
# status code. The codes are 0 for passed, -2 for failed and -4 for skipped by an assumption.
raw_run() {
  local code=$1 summary=$2
  printf '%s\n' \
    'INSTRUMENTATION_STATUS: class=io.github.theprismsystem.savehalla.e2e.EndToEndDeviceTest' \
    'INSTRUMENTATION_STATUS: test=closedEmulatorsSavesReachRomm' \
    'INSTRUMENTATION_STATUS_CODE: 1' \
    'INSTRUMENTATION_STATUS: class=io.github.theprismsystem.savehalla.e2e.EndToEndDeviceTest' \
    'INSTRUMENTATION_STATUS: test=closedEmulatorsSavesReachRomm' \
    "INSTRUMENTATION_STATUS_CODE: $code" \
    'INSTRUMENTATION_RESULT: stream=' \
    '' \
    'Time: 12.5' \
    '' \
    "$summary" \
    '' \
    'INSTRUMENTATION_CODE: -1'
}

@test "instrument_passed passes a run where every test passed" {
  run instrument_passed "$(raw_run 0 'OK (1 test)')"
  [ "$status" -eq 0 ]
}

@test "instrument_passed fails an OK run with a skipped test and names it" {
  run instrument_passed "$(raw_run -4 'OK (1 test)')"
  [ "$status" -ne 0 ]
  [[ "$output" == *"EndToEndDeviceTest#closedEmulatorsSavesReachRomm"* ]]
}

@test "instrument_passed fails a run with a failed test" {
  run instrument_passed "$(raw_run -2 'FAILURES!!!')"
  [ "$status" -ne 0 ]
}

@test "helper_has_client tells a connected helper from one that only listens" {
  local listening="0000: 00000002 00000000 00010000 0001 01 123 @org.example.helper"
  local connected="0000: 00000003 00000000 00000000 0001 03 124 @org.example.helper"
  run helper_has_client "$listening" org.example
  [ "$status" -ne 0 ]
  run helper_has_client "$listening"$'\n'"$connected" org.example
  [ "$status" -eq 0 ]
  run helper_has_client "$connected" org.example.debug
  [ "$status" -ne 0 ]
}

@test "wifi_is_default tells Wi-Fi from mobile data that Android prefers" {
  local mobile="  NetworkAgentInfo{network{100}  ni{MOBILE[HSPA] CONNECTED extra: x}"
  local wifi="  NetworkAgentInfo{network{101}  ni{WIFI CONNECTED extra: }"
  run wifi_is_default "Active default network: 100"$'\n'"$mobile"$'\n'"$wifi"
  [ "$status" -ne 0 ]
  run wifi_is_default "Active default network: 101"$'\n'"$mobile"$'\n'"$wifi"
  [ "$status" -eq 0 ]
  run wifi_is_default "Active default network: none"$'\n'"$mobile"
  [ "$status" -ne 0 ]
}

@test "become_root tries again while adb has no connection yet" {
  local calls="$BATS_TEST_TMPDIR/calls"
  # shellcheck disable=SC2329 # wait_until calls it
  sleep() { :; }
  fake_adb() {
    if [ "$1" = root ]; then
      echo x >>"$calls"
      [ "$(wc -l <"$calls")" -ge 3 ]
    elif [ "$1" = shell ]; then
      echo 0
    fi
  }
  ADB=fake_adb run become_root
  [ "$status" -eq 0 ]
  [ "$(wc -l <"$calls")" -eq 3 ]
}

@test "become_root fails when adb never gets root" {
  # shellcheck disable=SC2329 # wait_until calls it
  sleep() { :; }
  never_root() { [ "$1" != root ]; }
  ADB=never_root run become_root
  [ "$status" -ne 0 ]
}
