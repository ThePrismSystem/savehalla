---
# savehalla-oe5u
title: A memory card read error counts as not a card
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:28:25Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures I2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I2: `cardIds` treats an IO error like "not a card"

- `app/sigil/SigilSaveCollector.kt:84-87`
- Scenario: a memory card (PS1, PS2, GC) can't be listed for a moment (IO), or is DAMAGED. No game owns it, so its games show no local save. In two-way they become DOWNLOAD with no safety copy of the card. Through KEEP_ROMM, the launch popup's A on a conflict, or a version restore (`overwriteLocal=true`), sigil overwrites the card's entry with no safety copy at all. In backup-only mode those games' saves stop uploading without any error.
- Fix: return `emptyList()` only for `UNSUPPORTED_FORMAT`/`NOT_FOUND`. Rethrow IO and record DAMAGED as the game's error. Also copy the whole card file when a game's card can't be attributed.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SigilSaveCollector.cardIds returns no IDs only for UNSUPPORTED_FORMAT and NOT_FOUND; any other sigil error throws IOException, so the run stops (and retries) before planning a pull. Tests: SharedCardDeviceTest.cardThatCantBeReadIsAnError; EmulatorSyncTest.unreadableCardStopsTheRunBeforeAnyPull.
