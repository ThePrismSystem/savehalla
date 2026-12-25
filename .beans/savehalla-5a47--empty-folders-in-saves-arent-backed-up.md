---
# savehalla-5a47
title: Empty folders in saves aren't backed up
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

List empty folders and create them on restore.

PR 2: Use all of what sigil reports. Found by: Core code review (core:I8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I8: Empty folders in saves are never backed up

Confirmed from sigil's documentation and the code; the effect on a game is sigil's report.

- `backup/SaveSnapshot.kt:14-15` keeps only files, and that list is the `listing` sigil gets (`sync/EmulatorSync.kt:207,402`). Sigil 2.0.0 needs empty folders listed with a trailing `/`; "one it leaves out isn't collected". Neither helper access implements `SigilFolderFileAccess`, so a restore couldn't make them either.
- Scenario: Mario Kart 7 keeps `replay/` and `replay_/` empty and calls its save corrupted without them (sigil `docs/platforms/3ds.md`). Its backup restored on a new device is reported corrupted. Hashes don't cover the folders, so nothing notices.
- Fix: list empty folders for layouts with profiles, and implement `SigilFolderFileAccess`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The walk lists empty folders for saves that are folders, and the helper has a MakeFolder request (protocol 7), so sigil can collect and restore them. SigilRoundTripDeviceTest takes one through Eden's layout, and HelperDeviceTest checks its owner.
