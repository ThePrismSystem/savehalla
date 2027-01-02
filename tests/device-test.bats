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

@test "instrument shows what had the focus after a failed test" {
  local stub="$BATS_TEST_TMPDIR/adb"
  cat >"$stub" <<'EOF'
#!/usr/bin/env bash
case "$*" in
*"am instrument"*) echo 'FAILURES!!!' ;;
*"dumpsys window"*) echo '  mCurrentFocus=Window{1 u0 Application Not Responding: com.android.systemui}' ;;
*"logcat"*) echo 'I am_anr  : [0,881,com.android.systemui]' ;;
esac
EOF
  chmod +x "$stub"
  ADB="$stub"
  run instrument -e class Some
  [ "$status" -ne 0 ]
  [[ "$output" == *"Application Not Responding: com.android.systemui"* ]]
  [[ "$output" == *"am_anr"* ]]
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

# One line of what uiautomator writes: a button with [text] at [bounds].
screen_with() {
  echo "<?xml version='1.0'?><hierarchy><node index=\"0\" text=\"\" bounds=\"[0,0][1080,1920]\"><node text=\"$1\" class=\"a\" bounds=\"$2\" /></node></hierarchy>"
}

@test "centre_of gives the middle of the text on the screen" {
  run centre_of "$(screen_with Continue '[100,200][300,260]')" Continue
  [ "$status" -eq 0 ]
  [ "$output" = "200 230" ]
}

@test "centre_of fails for a text that isn't on the screen" {
  run centre_of "$(screen_with 'Continue later' '[100,200][300,260]')" Continue
  [ "$status" -ne 0 ]
  [ -z "$output" ]
}

@test "approval_code reads the code from the link on the screen" {
  run approval_code "$(screen_with 'Open http://10.0.2.2:18090/device?user_code=ABCD-1234 and approve' '[0,0][9,9]')"
  [ "$status" -eq 0 ]
  [ "$output" = "ABCD-1234" ]
  run approval_code "$(screen_with Continue '[0,0][9,9]')"
  [ "$status" -ne 0 ]
}

@test "same_save compares the saves without the directory entry that sigil writes" {
  cd "$BATS_TEST_TMPDIR" || exit 1
  printf '%064d%s' 1 data >here
  printf '%064d%s' 2 data >there
  printf '%064d%s' 2 other >another
  run same_save here there
  [ "$status" -eq 0 ]
  run same_save here another
  [ "$status" -ne 0 ]
}

@test "sync_release leaves a device alone that has the real emulator" {
  local calls="$BATS_TEST_TMPDIR/calls"
  with_emulator() {
    echo "$*" >>"$calls"
    [ "$2" != pm ] || echo "package:/data/app/base.apk"
  }
  ADB=with_emulator run sync_release
  [ "$status" -eq 1 ]
  [[ "$output" == *"is installed on this device"* ]]
  [ "$(cat "$calls")" = "shell pm path org.dolphinemu.dolphinemu" ]
}

@test "main refuses an argument it doesn't know" {
  ADB=false run main everything
  [ "$status" -eq 2 ]
  [[ "$output" == *"Usage:"* ]]
}
