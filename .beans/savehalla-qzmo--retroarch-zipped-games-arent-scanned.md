---
# savehalla-qzmo
title: 'RetroArch: zipped games aren''t scanned'
status: completed
type: feature
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Scan the zips RetroArch plays.

PR 6: Emulator save locations. Found by: Comment and docs review, Emulator save location review (emu:RA5, comments:S21).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review RA5

- **RA5 MEDIUM** zipped ROMs aren't scanned (retroarch.json extensions, LibraryScanner.kt:18-27), though RetroArch plays them. The docs list the extensions but don't mention it.

### Comment and docs review S21

- S21. `docs/emulators.md:327-344`: zipped ROMs, common with RetroArch, aren't scanned. No definition lists `zip` or `7z`, and `core/library/LibraryScanner.kt:83` skips unknown extensions. Say so.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A zip with one cartridge game in it is scanned, identified and hashed by the game inside. Saves are named after what RetroArch opened. 7z files and zipped discs aren't scanned, and the docs say so.
