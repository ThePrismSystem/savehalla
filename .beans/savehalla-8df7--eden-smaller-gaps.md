---
# savehalla-8df7
title: 'Eden: smaller gaps'
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Missing folders, the newer save layout and unlisted builds.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:E2, emu:E3, emu:E4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review E2

- E2 LOW: a configured folder that doesn't exist makes Eden fall back to the default (path_util.cpp:303-310); SaveHalla reports or reads the missing one.

### Emulator save location review E3

- E3 LOW: the newer `user/save/account/<uuid>/<tid>/0` layout, used if present (savedata_factory.cpp:26-55, 113-121), isn't read.

### Emulator save location review E4

- E4 LOW: ids `dev.eden.eden_emulator.nightly` and `com.miHoYo.Yuanshen` aren't listed (build.gradle.kts:137, 202).

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A picked folder that isn't there leaves Eden's default in use, while one on a missing SD card still stops the run. The newer account and device folders replace the older ones when they exist. The nightly and optimized builds are listed.
