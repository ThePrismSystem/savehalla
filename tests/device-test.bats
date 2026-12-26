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
