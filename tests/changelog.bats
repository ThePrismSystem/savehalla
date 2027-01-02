#!/usr/bin/env bats

setup() {
  script="$BATS_TEST_DIRNAME/../scripts/changelog.sh"
  cd "$BATS_TEST_TMPDIR" || exit 1
}

# Writes a changelog with an Unreleased section and two releases.
write_changelog() {
  cat >CHANGELOG.md <<'MD'
# Changelog

All notable changes to SaveHalla are documented here.

## [Unreleased]

### Fixed

- A thing that was broken.

## [0.2.0] - 2027-01-10

### Added

- Second feature.

## [0.1.0-alpha.1] - 2026-12-24

### Added

- First feature.
- Another first feature.

[Unreleased]: https://github.com/o/r/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/o/r/compare/v0.1.0-alpha.1...v0.2.0
[0.1.0-alpha.1]: https://github.com/o/r/releases/tag/v0.1.0-alpha.1
MD
}

# A git repository whose base commit has the changelog and an app file.
make_repo() {
  git init -q .
  git config user.email t@example.invalid
  git config user.name t
  write_changelog
  mkdir -p android/app/src/main android/core/src/main android/core/src/test docs
  echo one >android/app/src/main/App.kt
  echo one >android/core/src/main/Core.kt
  git add -A
  git commit -qm base
  BASE_SHA="$(git rev-parse HEAD)"
  export BASE_SHA
}

commit_head() {
  git add -A
  git commit -qm head
  HEAD_SHA="$(git rev-parse HEAD)"
  export HEAD_SHA
}

@test "notes prints a release's section without its heading or blank edges" {
  write_changelog
  run "$script" notes 0.1.0-alpha.1
  [ "$status" -eq 0 ]
  [ "${lines[0]}" = "### Added" ]
  [ "${lines[1]}" = "- First feature." ]
  [ "${lines[2]}" = "- Another first feature." ]
  [ "${#lines[@]}" -eq 3 ]
}

@test "notes stops at the next release" {
  write_changelog
  run "$script" notes 0.2.0
  [ "$status" -eq 0 ]
  [ "$output" = "$(printf '### Added\n\n- Second feature.')" ]
}

@test "notes refuses a version the changelog doesn't have" {
  write_changelog
  run "$script" notes 9.9.9
  [ "$status" -eq 1 ]
  [ "$output" = "CHANGELOG.md has no section for 9.9.9." ]
}

@test "notes refuses an empty section" {
  write_changelog
  sed 's/^- Second feature.$//' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  sed '/^### Added$/{N;/\n$/d;}' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  run "$script" notes 0.2.0
  [ "$status" -eq 1 ]
  [ "$output" = "CHANGELOG.md's section for 0.2.0 is empty." ]
}

@test "lint passes a well-formed changelog" {
  write_changelog
  run "$script" lint
  [ "$status" -eq 0 ]
}

@test "lint wants Unreleased as the first section" {
  write_changelog
  sed 's/^## \[Unreleased\]$/## [Next]/' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  run "$script" lint
  [ "$status" -eq 1 ]
  [[ "$output" == *"The first section must be ## [Unreleased]."* ]]
}

@test "lint wants a release heading to carry its date" {
  write_changelog
  sed 's/^## \[0.2.0\] - 2027-01-10$/## [0.2.0]/' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  run "$script" lint
  [ "$status" -eq 1 ]
  [[ "$output" == *"## [0.2.0] must look like ## [1.2.3] - YYYY-MM-DD."* ]]
}

@test "lint wants a link for every section" {
  write_changelog
  sed '/^\[0.2.0\]: /d' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  run "$script" lint
  [ "$status" -eq 1 ]
  [[ "$output" == *"[0.2.0] has no link at the end of CHANGELOG.md."* ]]
}

@test "lint only allows Keep a Changelog's kinds of change" {
  write_changelog
  sed 's/^### Fixed$/### Bugs/' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  run "$script" lint
  [ "$status" -eq 1 ]
  [[ "$output" == *"### Bugs isn't one of Added, Changed, Deprecated, Removed, Fixed or Security."* ]]
}

@test "entry refuses an app change without a changelog line" {
  make_repo
  echo two >android/core/src/main/Core.kt
  commit_head
  run "$script" entry
  [ "$status" -eq 1 ]
  [[ "$output" == *"add a line to CHANGELOG.md under [Unreleased]"* ]]
}

@test "entry accepts an app change with a changelog line" {
  make_repo
  echo two >android/app/src/main/App.kt
  sed 's/^- A thing that was broken.$/&\n- Another thing./' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  commit_head
  run "$script" entry
  [ "$status" -eq 0 ]
}

@test "entry wants the line under Unreleased, not in a release that is out" {
  make_repo
  echo two >android/app/src/main/App.kt
  sed 's/^- Second feature.$/&\n- Another thing./' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  commit_head
  run "$script" entry
  [ "$status" -eq 1 ]
  [[ "$output" == *"add a line to CHANGELOG.md under [Unreleased]"* ]]
}

@test "entry doesn't count a line that is only taken away" {
  make_repo
  echo two >android/app/src/main/App.kt
  sed '/^- A thing that was broken.$/d' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  commit_head
  run "$script" entry
  [ "$status" -eq 1 ]
}

@test "entry doesn't count a line that main got since" {
  make_repo
  git checkout -qb pull-request
  echo two >android/app/src/main/App.kt
  commit_head
  git checkout -q -
  sed 's/^- A thing that was broken.$/- Another thing./' CHANGELOG.md >tmp && mv tmp CHANGELOG.md
  git commit -qam main
  BASE_SHA="$(git rev-parse HEAD)" run "$script" entry
  [ "$status" -eq 1 ]
}

@test "entry accepts an app change labelled skip-changelog" {
  make_repo
  echo two >android/app/src/main/App.kt
  commit_head
  LABELS="dependencies,skip-changelog" run "$script" entry
  [ "$status" -eq 0 ]
}

@test "entry doesn't count a label that only contains skip-changelog" {
  make_repo
  echo two >android/app/src/main/App.kt
  commit_head
  LABELS="no-skip-changelog-please" run "$script" entry
  [ "$status" -eq 1 ]
}

@test "entry leaves tests and docs alone" {
  make_repo
  echo two >android/core/src/test/CoreTest.kt
  echo two >docs/notes.md
  commit_head
  run "$script" entry
  [ "$status" -eq 0 ]
}
