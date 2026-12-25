---
# savehalla-8ijs
title: PRODUCT.md is behind the code
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:13:09Z
parent: savehalla-o9ym
---

PR 7: Docs, comments and cleanup. Found by: Comments and docs review (comments 11, comments 12, comments S13, comments S14).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Comments and docs review 11: PRODUCT.md launch-check paragraph describes a design that wasn't built

- `PRODUCT.md:69-72`
- Says: "Android kills an app that does not finish starting within about 10 seconds, so a slow answer means the app closes and restarts the emulator. Still to be confirmed on a device."
- Code: the helper freezes the process with SIGSTOP (`Signals.stop`). It lets a hold the app hasn't acknowledged go after 3 s, and an acknowledged one after 60 s (`LaunchGate`). The popup gives up after 45 s (`LaunchPrompt.ANSWER_MS`). Nothing closes or restarts an emulator.
- Fix: "the helper pauses the emulator's process before it loads a save; without an answer in 45 seconds it runs on with the device's save and the choice waits on the Status screen."

### Comments and docs review 12: PRODUCT.md lists built features as "Proposed, not yet confirmed"

- `PRODUCT.md:83-86`
- Says: "Proposed, not yet confirmed: shared memory cards … are split per game for upload and written back into the card on pull; a replaced local save is kept in a local folder for 30 days; saves are stored in RomM the same way Argosy stores them".
- Code: all three are built and documented in how-it-works:
  - Sigil collects and restores single games on shared cards ("Shared memory cards").
  - `SafetyCopies` keeps copies for 30 days (`KEEP_MS`).
  - Uploads are sigil units in the `autosave` slot, which `Settings.SHARED_SLOT` calls "the slot Argosy and RomM's own device sync treat as a game's current save".
- Fix: move them into Capabilities as built.

### Comments and docs review S13: Comments and docs review

`PRODUCT.md:77`: "by hash first, then game ID plus region, then title". `Matcher.match` checks the player's answer first. The game-ID step compares only the title ID (`byTitleId`); region is checked only in name matching (`sameRegion`).

### Comments and docs review S14: Comments and docs review

`PRODUCT.md:94`: "No logo or other assets yet." The app ships a launcher icon (`res/drawable/ic_launcher_foreground.xml`, a two-slot memory card) and the Memory card palette (`ui/theme/Tokens.kt`).

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Fixed in Task 7.2 (PR 7). Already right by then: restore and launch check for RetroArch and WatermelonDS (PR 3), pcsx2 gamesettings (PR 5), the logo line (PR 10). Redact is left to savehalla-xxxz.
