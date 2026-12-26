---
# savehalla-wyn7
title: 'NetherSX2: per-game settings are named by CRC alone'
status: completed
type: bug
priority: normal
tags:
    - pr-9
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-26T07:25:36Z
parent: savehalla-cpsr
---

Thor check 4 first.

PR 9: After the Thor checks. Found by: Emulator save location review (emu:N2, emu:N3).

## Checklist

- [x] Check it on the Thor
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review N2

- **N2 MEDIUM** per-game settings are `gamesettings/<CRC>.ini` (NativeLibrary.smali:727-761); SaveHalla expects `<serial>_<CRC>.ini` (EmulatorDefinition.kt:204-207).

### Emulator save location review N3

- N3 LOW: custom builds keep data in /storage/emulated/0/NetherSX2; not handled.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Checked on the Thor (v2.2n-4248): a card picked for one game went to gamesettings/43598BF3.ini. NetherSx2Games reads cache/gamelist.cache for the serial of each CRC, so the file counts for its game.

N3, custom builds that keep their data in /storage/emulated/0/NetherSX2, is left as it was: the device has no such build to check.
