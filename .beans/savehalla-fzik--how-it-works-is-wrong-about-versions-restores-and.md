---
# savehalla-fzik
title: how-it-works is wrong about Versions, restores and the order of a two-way run
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:13:09Z
parent: savehalla-o9ym
blocked_by:
    - savehalla-sj5b
---

PR 7: Docs, comments and cleanup. Found by: Comments and docs review (comments 8, comments 9, comments S1).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Comments and docs review 8: Versions listed from "this device's slot"

- `docs/how-it-works.md:79-80`
- Says: "to see the versions in this device's slot".
- Code: `VersionsViewModel.load` lists `settings.uploadSlot(deviceId)`. In two-way sync that is the shared `autosave` slot, which every device writes to. Only Back up only uses a slot named after the device. The Versions screen does show other devices' saves, which is why each row names its device.
- Fix: "the versions in the slot this device uploads to (its own slot in Back up only, `autosave` in two-way sync)". `app/ui/status/StatusViewModel.kt:160` has the same wording (see suggestion 2).

### Comments and docs review 9: RetroArch is not the only emulator without restore or launch check

- `docs/how-it-works.md:86-87` (restore) and `:39-42` / `:50` (launch check)
- Says: "Versions of RetroArch games can be listed but not restored yet". The launch section reads as if every two-way emulator is checked at start.
- Code: `EmulatorSync.glance` returns null for any definition with `perCore` or `melonSaves`, so for RetroArch and for WatermelonDS:
  - `Versions.restore` fails with "The emulator doesn't list this game."
  - `LaunchCheck` resolves to `Resume`. Both emulators are still held (they are in `Settings.holds`) and then released without asking RomM.
- Fix: "Versions of RetroArch and WatermelonDS games can be listed but not restored yet". In "When you start a game", add that RetroArch and WatermelonDS start without the check, and their newer saves come after the game closes.

### Comments and docs review S1: Comments and docs review

`docs/how-it-works.md:31-33`: "SaveHalla uploads what changed, then looks in RomM". `TwoWaySync.run` lists RomM first, decides, and then uploads. A save that changed on both sides is not uploaded; it becomes a conflict. Suggest: "SaveHalla looks in RomM for that emulator's saves and states, uploads what changed only on the device, and brings down what changed only in RomM."

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Fixed in Task 7.2 (PR 7). Already right by then: restore and launch check for RetroArch and WatermelonDS (PR 3), pcsx2 gamesettings (PR 5), the logo line (PR 10). Redact is left to savehalla-xxxz.
