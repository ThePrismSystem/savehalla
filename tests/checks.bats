#!/usr/bin/env bats
# The checks fail when git does, instead of passing with nothing to look at.

SCRIPTS="$BATS_TEST_DIRNAME/../scripts"

setup() {
  export GIT_CONFIG_GLOBAL=/dev/null
  REPO="$BATS_TEST_TMPDIR/repo"
  git init -q "$REPO"
  cd "$REPO" || return 1
  git config user.name test
  git config user.email test@example.invalid
}

commit() {
  git commit -q --allow-empty -m "$1"
}

@test "commits passes when every subject is conventional" {
  commit "feat: one"
  commit "fix(core): two"
  PR_TITLE="feat: one" BASE_SHA="$(git rev-parse HEAD~1)" HEAD_SHA="$(git rev-parse HEAD)" \
    run "$SCRIPTS/check-base.sh" commits
  [ "$status" -eq 0 ]
}

@test "commits passes when there are none to check" {
  commit "feat: one"
  PR_TITLE="feat: one" BASE_SHA="$(git rev-parse HEAD)" HEAD_SHA="$(git rev-parse HEAD)" \
    run "$SCRIPTS/check-base.sh" commits
  [ "$status" -eq 0 ]
}

@test "commits fails on a subject that isn't conventional" {
  commit "feat: one"
  commit "Two"
  PR_TITLE="feat: one" BASE_SHA="$(git rev-parse HEAD~1)" HEAD_SHA="$(git rev-parse HEAD)" \
    run "$SCRIPTS/check-base.sh" commits
  [ "$status" -ne 0 ]
}

@test "commits fails when git can't list them" {
  commit "feat: one"
  PR_TITLE="feat: one" BASE_SHA=0123456789012345678901234567890123456789 HEAD_SHA="$(git rev-parse HEAD)" \
    run "$SCRIPTS/check-base.sh" commits
  [ "$status" -ne 0 ]
}

@test "the shell lint fails outside a git repository" {
  mkdir "$BATS_TEST_TMPDIR/plain"
  cd "$BATS_TEST_TMPDIR/plain" || return 1
  GIT_CEILING_DIRECTORIES="$BATS_TEST_TMPDIR" run "$SCRIPTS/check-shell.sh" lint
  [ "$status" -ne 0 ]
}

@test "the shell lint passes a repository without scripts" {
  run "$SCRIPTS/check-shell.sh" lint
  [ "$status" -eq 0 ]
  [[ "$output" == *"No *.sh or *.bats files to check."* ]]
}
