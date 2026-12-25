---
# savehalla-b9sh
title: 'Dolphin: a second raw card stops all syncing'
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Read the settings Dolphin ships per game for the card size.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:D1, emu:D3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review D1

- **D1 HIGH** Slot A as a raw card plus a game whose shipped Sys/GameSettings sets MemoryCardSize (GDQ, GWT, GWL, GST, GDX, GDK, GQ4, GPXJ01) leaves `MemoryCardA.<REG>.251.raw` beside `.raw`. Sigil answers AMBIGUOUS and BackupRunner.kt:348 turns that into NeedsProfile with nothing to pick, which stops the whole Dolphin run. Fix: read Sys/GameSettings as the lower layer, default MemoryCardSize to -1, and make AMBIGUOUS without profiles a per-game error.

### Emulator save location review D3

- **D3 LOW** DolphinCards.kt:25 redirects only the unsuffixed card name.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The settings Dolphin ships for games are read below the player's, and MemoryCardSize defaults to -1, so sigil knows which card a game uses. AMBIGUOUS without profiles was already made a per-game error in the PR before. A custom card name is redirected for every card size.
