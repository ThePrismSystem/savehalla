---
# savehalla-if7o
title: Test scripts use a predictable folder in /tmp
status: completed
type: bug
priority: low
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Check who owns it.

PR 7: Tests, scripts and CI. Found by: App code review (app:S17).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S17: device-test.sh sources a file at a predictable /tmp path

`scripts/device-test.sh:19,98-101`, `scripts/romm-test-server.sh:11,45`. `mkdir -p` accepts a folder another local user made, and `env` there is run as shell code. Local multi-user machines only. Confirmed. Fix: use `$XDG_RUNTIME_DIR`, or check the folder's owner and mode.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Both scripts take the state folder from scripts/lib/romm-state.sh, which prefers XDG_RUNTIME_DIR. The server script makes the folder itself and fails if it exists, and device-test.sh reads the env file only from a folder that is this user's and that nobody else can write to.
