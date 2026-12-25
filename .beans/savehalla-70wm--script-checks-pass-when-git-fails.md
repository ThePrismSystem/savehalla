---
# savehalla-70wm
title: Script checks pass when git fails
status: completed
type: bug
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Read git's output before looping over it.

PR 7: Tests, scripts and CI. Found by: Silent failure review (silent:M9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M9

- **M9. Two script checks pass when git fails.** `step_commits` in `scripts/check-base.sh` and `shell_files`/`step_lint` in `scripts/check-shell.sh`: `set -e` and `pipefail` don't see a failure inside `< <(...)`. I ran the `check-base.sh` construct with a bad revision range: git printed "fatal" and the function returned 0. The CI commits job uses `fetch-depth: 0`, so a missing base is unlikely there. Confirmed. Fix: capture the output in a variable first.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Both scripts read git's output into a variable first and fail when git does. tests/checks.bats covers a bad revision range and a folder without a repository.
