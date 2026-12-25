---
# savehalla-9gui
title: 'Dolphin: slot B cards and per-game Wii folders are missed'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Read a game's own NAND folder, and say when a slot B card isn't backed up.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:D2, emu:D4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review D2

- **D2 MEDIUM** per-game Wii NAND root ignored.

### Emulator save location review D4

- **D4 MEDIUM** Slot B cards are never backed up and the player isn't told.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A game's own NANDRootPath redirects that game's title folder. When Dolphin has saves on a slot B card, the Status screen says they aren't backed up; sigil has no slot B layout.
