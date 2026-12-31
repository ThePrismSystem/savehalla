#!/usr/bin/env bats

# Docker is a stand-in here: it notes each compose command, and the first $FAILED_PULLS pulls fail.
setup() {
  SERVER="$BATS_TEST_DIRNAME/../scripts/romm-test-server.sh"
  export XDG_RUNTIME_DIR="$BATS_TEST_TMPDIR"
  export CALLS="$BATS_TEST_TMPDIR/calls"
  : >"$CALLS"
  local bin="$BATS_TEST_TMPDIR/bin"
  mkdir "$bin"
  cat >"$bin/docker" <<'STUB'
#!/usr/bin/env bash
command="$4"
echo "$command" >>"$CALLS"
case "$command" in
  pull) (($(grep -c '^pull$' "$CALLS") > FAILED_PULLS)) ;;
  up) exit 7 ;;
esac
STUB
  printf '#!/usr/bin/env bash\n' >"$bin/sleep"
  chmod +x "$bin/docker" "$bin/sleep"
  export PATH="$bin:$PATH"
}

@test "up downloads the images again when a download fails" {
  FAILED_PULLS=2 run "$SERVER" up
  [ "$status" -eq 7 ]
  [ "$(grep -c '^pull$' "$CALLS")" -eq 3 ]
  [ "$(tail -n 1 "$CALLS")" = up ]
}

@test "up fails when the images can't be downloaded" {
  FAILED_PULLS=9 run "$SERVER" up
  [ "$status" -ne 0 ]
  [[ "$output" == *"couldn't download the images"* ]]
  [ "$(grep -c '^pull$' "$CALLS")" -eq 3 ]
  run grep -x up "$CALLS"
  [ "$status" -ne 0 ]
}
