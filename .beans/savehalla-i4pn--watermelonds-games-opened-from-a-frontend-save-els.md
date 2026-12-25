---
# savehalla-i4pn
title: 'WatermelonDS: games opened from a frontend save elsewhere'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Look in the app's own saves folder for games outside its library.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:W1, emu:WatermelonDS-low).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review W1

- **W1 MEDIUM** a ROM opened from a frontend and not in the library saves to `Android/data/<pkg>/files/saves` (SharedPreferencesSettingsRepository.kt:1620-1637, FileSystemRomsRepository.kt:355-357). MelonPlanner.kt:21-60 looks only beside the game and says nothing.

### Emulator save location review WatermelonDS-low

- LOW: suffix ids `.playstore` and `.nightly` aren't listed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A game outside the folders in rom_search_dirs is looked for in the app's own saves folder. The Play Store and nightly builds are listed.
