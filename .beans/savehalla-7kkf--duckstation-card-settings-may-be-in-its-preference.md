---
# savehalla-7kkf
title: 'DuckStation: card settings may be in its preferences'
status: completed
type: bug
priority: high
tags:
    - pr-9
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-26T07:25:36Z
parent: savehalla-cpsr
---

Thor checks 1 and 2 first.

PR 9: After the Thor checks. Found by: Emulator save location review (emu:DS1).

## Checklist

- [x] Check it on the Thor
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review DS1

- **DS1 unverified, high if confirmed, needs the Thor** settings were in `shared_prefs/com.github.stenzek.duckstation_preferences.xml` as `MemoryCards/Card1Type` (android_settings_interface.cpp:11-46). duckstation.json reads `files/settings.ini`, so the default PerGameTitle would always apply and shared cards would be missed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Checked on the Thor (0.1-8969): DuckStation has no settings.ini. MemoryCards/Card1Type and Card1Path are in its shared preferences, while a game's own settings are in gamesettings/<serial>.ini as SaveHalla expected. The definition reads the preferences, with a new `prefs` option format and `prefs-set` game folders.
