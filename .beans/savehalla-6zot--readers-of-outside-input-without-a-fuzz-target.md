---
# savehalla-6zot
title: Readers of outside input without a fuzz target
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Fuzz RetroArch, WatermelonDS, Dolphin card and Xbox unit readers.

PR 7: Tests, scripts and CI. Found by: Test coverage review (tests:S6).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S6

- **S6. Fuzzing.** `SettingsFuzzer` leaves out RetroArch config, history and playlists, `MelonPlanner`, `DolphinCards`, per-game INI moves and ARMSX2's JSON options. `XboxSaveUnit.read`, which parses a file from the server, isn't fuzzed. `fuzz.yml` has no schedule; it runs on pull requests.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LibraryFuzzer covers RetroArch's settings, history and playlists, WatermelonDS's preferences and Dolphin's per-game settings. XboxUnitFuzzer covers an Xbox save from RomM. FuzzTargetsTest runs both on known inputs and noise, and fuzz.yml fuzzes every target once a week.
