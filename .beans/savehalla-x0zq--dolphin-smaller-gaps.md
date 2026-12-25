---
# savehalla-x0zq
title: 'Dolphin: smaller gaps'
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:37Z
parent: savehalla-wlxc
---

WiiWare and Virtual Console states, and INI case and quotes.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:D5, emu:Dolphin-low).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review D5

- **D5 LOW** WiiWare/VC states never match: the 16-digit title id becomes 8 characters (StateRule.kt:62-71), the file has 4.

### Emulator save location review Dolphin-low

- LOW: Dolphin's INI is case-insensitive and strips quotes, IniFile.kt does neither.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

WiiWare and Virtual Console states match by the second half of the title ID. INI sections and keys match in any case and values lose their quotes.
