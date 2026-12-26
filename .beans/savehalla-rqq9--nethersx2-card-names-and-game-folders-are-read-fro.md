---
# savehalla-rqq9
title: 'NetherSX2: card names and game folders are read from the wrong file'
status: completed
type: bug
priority: high
tags:
    - pr-9
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-26T07:25:36Z
parent: savehalla-cpsr
---

Thor check 3 first.

PR 9: After the Thor checks. Found by: Emulator save location review (emu:N1).

## Checklist

- [x] Check it on the Thor
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review N1

- **N1 HIGH** global settings are in `shared_prefs/xyz.aethersx2.android_preferences.xml` as `MemoryCards/Slot1_Filename` (MemoryCardNamePreference.smali:66), not `inis/PCSX2.ini`. A card other than Mcd001/Mcd002 is missed and pulls go to Mcd001. Game folders (`GameList/RecursivePaths`) aren't found.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Checked on the Thor (v2.2n-4248): there is no inis/PCSX2.ini, and the card names and game folders are in the shared preferences. The definition reads them there.
