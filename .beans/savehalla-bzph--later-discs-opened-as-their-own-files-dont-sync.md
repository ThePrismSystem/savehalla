---
# savehalla-bzph
title: Later discs opened as their own files don't sync
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

Group a RomM game's discs into one target with all of their IDs.

PR 2: Use all of what sigil reports. Found by: Core code review (core:I9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I9: Later discs of a set opened as separate files don't sync, and ask at every launch

Confirmed from the code and sigil's source; not reproduced.

- All discs match one RomM game, but each target carries only its own serial. `gameIds` is always empty (`app/sigil/SigilSaveCollector.kt:47`, `SigilSaveRestorer.kt:32`), although sigil needs every disc's ID because games save under disc 1's code.
- DuckStation: disc 2 finds no save, so with one in RomM the decision is DOWNLOAD. Sigil refuses with NOT_FOUND (`sync_units.c:674`). It repeats at each launch popup and sync, and leaves a conflict behind.
- RetroArch without a playlist: `Game (Disc 2).srm` holds saves under disc 1's code, so collect returns `NoSaves` and `backup/BackupRunner.kt:270` moves on silently. That file is never backed up.
- Fix: group a RomM game's discs into one target with all their IDs, and note a located save that collects as `NoSaves`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

DiscSets joins the discs of one RomM game into one target with every disc's ID, and what each disc had recorded for itself is dropped. A located card that only holds other games' saves is noted on the game.
