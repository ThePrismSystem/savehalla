---
# savehalla-ns87
title: A stored answer is used after the save it was given for has changed
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Tie each answer to the device's save files and RomM's save at the time, use it only while both still match, and drop it with the upload or pull that used it.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:C2, core:I1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review C2: A stored "use RomM's" answer overwrites progress made after the player gave it

Confirmed from the code.

- `sync/TwoWayStep.kt:59-69`: a stored `KEEP_ROMM` turns any decision into DOWNLOAD, and `sync/TwoWayPulls.kt:82` then passes `overwriteLocal = true`, which switches off sigil's local-change guard. The answer isn't tied to the local save it was given about.
- Answers outlive the moment: `sync/TwoWaySync.kt:264-280` keeps them when the emulator is running (`deferred`) or a pull fails, and the sync job waits for a network. `TwoWaySyncTest.runningEmulatorKeepsItsAnswer` pins that.
- `launch/LaunchAnswer.kt:33-39`: a launch pull that succeeds doesn't remove an older answer for the same save.
- Scenario 1: the emulator is in the background with a conflict listed. The player picks RomM's on the Status screen. The run defers because the process is alive. The player goes back, plays an hour, saves and closes. The next run downloads RomM's save over that hour.
- Scenario 2: the player picks RomM's while offline. At the next launch the popup asks again and they press A; the pull works. They play and close. The old `KEEP_ROMM` is still stored, so RomM's save comes down over the new session.
- The lost session was never uploaded. It survives only as a safety copy in the app's private folder for 30 days, and I found no screen that restores one.
- The comment at `TwoWaySync.kt:269-270` names this hazard for a pull that came down in the same run; these two paths aren't covered.
- Fix: store with the answer the save files' entries (size, time) and RomM's save ID it was given for. Apply it only while both still match, otherwise raise the conflict again. Remove the key's answer in `LaunchAnswer` when a pull succeeds.

### Core code review I1: A "keep this device's" answer is reused after its upload succeeded

Confirmed from the code.

- `sync/TwoWaySync.kt:264-280` drops only answers whose pull came down when the run stops (`pulls.stop != null`), and none for a path in `deferred`. An upload that used `KEEP_DEVICE` isn't counted.
- Scenario: game 1's `KEEP_DEVICE` upload succeeds, then game 2 hits a 5xx, or the emulator asks for a profile (which can stand for days). Another device then syncs game 1, plays on and uploads. The next run here still has `KEEP_DEVICE`, so it uploads the old save with `overwrite = true` over the newer one. The other device, unchanged since its upload, pulls the old save. RomM's older versions and that device's safety copy still hold the progress.
- Fix: remove a `KEEP_DEVICE` answer in the same `records.update` that records its upload.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

An answer now records RomM's save and the device's files it was given about, and counts only while they hold. A finished pull or upload uses it up. Bare answers from alpha.2 are dropped and asked again.
