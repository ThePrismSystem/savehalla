#!/usr/bin/env bats

setup() {
  # shellcheck source=scripts/commit-checks.sh
  source "$BATS_TEST_DIRNAME/../scripts/commit-checks.sh"
}

# Every required check with the conclusion success, but for $1, which gets $2.
runs() {
  local name
  for name in "${REQUIRED[@]}"; do
    if [[ "$name" == "$1" ]]; then
      printf '%s\t%s\n' "$name" "$2"
    else
      printf '%s\tsuccess\n' "$name"
    fi
  done
}

@test "a commit whose checks all passed can be released" {
  run unmet "$(runs none "")"
  [ "$status" -eq 0 ]
}

@test "a failed, running or missing check stops the release and is named" {
  run unmet "$(runs android-test failure)"
  [ "$status" -ne 0 ]
  [[ "$output" == "android-test hasn't passed on this commit" ]]
  run unmet "$(runs android-device "")"
  [ "$status" -ne 0 ]
  run unmet ""
  [ "$status" -ne 0 ]
}
