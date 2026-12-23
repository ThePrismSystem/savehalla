#!/usr/bin/env bats

setup() {
  script="$BATS_TEST_DIRNAME/../scripts/release-version.sh"
}

@test "a release tag gives its name and a stage-9 code" {
  run "$script" v1.2.3
  [ "$status" -eq 0 ]
  [ "${lines[0]}" = "name=1.2.3" ]
  [ "${lines[1]}" = "code=10203900" ]
}

@test "an alpha sorts before the release" {
  run "$script" v0.1.0-alpha.1
  [ "$status" -eq 0 ]
  [ "${lines[0]}" = "name=0.1.0-alpha.1" ]
  [ "${lines[1]}" = "code=100001" ]
}

@test "a release candidate sorts after a beta" {
  run "$script" v0.1.0-beta.9
  beta="${lines[1]#code=}"
  run "$script" v0.1.0-rc.1
  rc="${lines[1]#code=}"
  [ "$rc" -gt "$beta" ]
}

@test "a tag without the v is refused" {
  run "$script" 1.2.3
  [ "$status" -eq 1 ]
  [ "$output" = "not a release tag: 1.2.3" ]
}

@test "numbers over 99 are refused" {
  run "$script" v1.100.0
  [ "$status" -eq 1 ]
}

@test "v0.0.0-alpha.0 is refused, since Android needs a code of at least 1" {
  run "$script" v0.0.0-alpha.0
  [ "$status" -eq 1 ]
}
