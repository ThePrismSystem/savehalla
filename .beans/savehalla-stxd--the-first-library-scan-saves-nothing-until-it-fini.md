---
# savehalla-stxd
title: The first library scan saves nothing until it finishes
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Save the index as it goes.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S11).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S11: The first library scan saves nothing until it finishes

`core/sync/EmulatorSync.kt` `refresh`, `core/library/LibraryScanner.kt` `scan`. Every file up to 256 MB is hashed inside the first sync job. If the process dies before the end, the next run starts over. A large SD card library can take longer than a job may run. Plausible. Fix: save the index every so many files.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LibraryScanner gives what it knows after every 20 games it read, and the sync stores it.
