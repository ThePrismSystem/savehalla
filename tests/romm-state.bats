#!/usr/bin/env bats

setup() {
  # shellcheck source=scripts/lib/romm-state.sh
  source "$BATS_TEST_DIRNAME/../scripts/lib/romm-state.sh"
  FOLDER="$BATS_TEST_TMPDIR/state"
  mkdir -m 755 "$FOLDER"
}

@test "own_folder takes a folder only its owner writes to" {
  run own_folder "$FOLDER"
  [ "$status" -eq 0 ]
}

@test "own_folder refuses a folder others can write to" {
  chmod 777 "$FOLDER"
  run own_folder "$FOLDER"
  [ "$status" -ne 0 ]
  chmod 775 "$FOLDER"
  run own_folder "$FOLDER"
  [ "$status" -ne 0 ]
}

@test "own_folder refuses a link, a missing folder and another user's folder" {
  ln -s "$FOLDER" "$BATS_TEST_TMPDIR/link"
  run own_folder "$BATS_TEST_TMPDIR/link"
  [ "$status" -ne 0 ]
  run own_folder "$BATS_TEST_TMPDIR/missing"
  [ "$status" -ne 0 ]
  [ "$(id -u)" -ne 0 ] || skip "root owns /usr"
  run own_folder /usr
  [ "$status" -ne 0 ]
}
