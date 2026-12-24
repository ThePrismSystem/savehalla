---
# savehalla-l0tc
title: RetroArch and WatermelonDS states never match RomM's in two-way sync
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T18:51:30Z
parent: savehalla-03b8
---

Remote states are matched without the game's file name, so every unchanged state uploads again on each close and other devices' states never come down. One slot matcher replaces the two copies.

PR 3: Two-way sync and the launch check. Found by: Core code review, Simplification review, Test coverage review (code-core 2, simplify A1, tests I9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 2: RomM's states never match CONTENT_STEM rules: RetroArch and watermelonDS states re-upload on every run and never come down

`core/sync/TwoWayPlanner.kt:150` (called at `:115`)

`slotOf` calls `rule.matches(fileName, identity)` without the `stem`. `BackupPlanner.stateFilesOf` passes `stemOf(target.contentPath)` (`backup/BackupPlanner.kt:94`). For `IdForm.CONTENT_STEM`, which `retroarch.json` and `watermelonds.json` use, `expected` is null, so no remote state ever gets a slot. For every recorded, unchanged local slot this gives `decide(SYNCED, null, SYNCED)`, which is UPLOAD, and `TwoWaySync.stateTarget` rebuilds an upload from the record. As a result, every close in two-way mode uploads every RetroArch/melonDS state again (often several MB each), and states made on another device never come down. No test covers two-way with a CONTENT_STEM rule.
Fix: pass `stemOf(target.contentPath)` into `slotOf`/`matches` in `TwoWayPlanner.states`, and add a two-way test with a RetroArch-style rule.

### Simplification review A1: State slot matching is written twice, and the copies have already drifted

- `core/backup/BackupPlanner.kt:92-94` (`stateFilesOf`): folder equal to `rule.folder`, then `rule.matches(name, identity, stemOf(contentPath))`.
- `core/sync/TwoWayPlanner.kt:145-153` (`slotOf`): `rule.matches(fileName, identity)` with **no stem**, and its own path join (`if (rule.folder.isEmpty()) … else "${rule.folder}/$fileName"`).
- `core/definitions/StateRule.kt:74-78` (`holds`) gives a third answer for "is this path in the rule's folder" (`startsWith("$folder/")`, which also takes subfolders and never matches folder `""`).
- **Change:** one function next to `StateRule.matches`, for example `fun EmulatorDefinition.stateSlot(fileName: String, target: GameTarget): Pair<StateRule, Int>?`, which passes `stemOf(target.contentPath)`. Add `StateRule.pathOf(fileName)` and `StateRule.owns(path)`. Both planners and `holds` then share one folder rule.
- **Why:** the missing stem in `slotOf` is code-core #2 (CONTENT_STEM states re-upload on every run). With one function the stem can't be left out again.
- **Do together with:** code-core #2.

### Test coverage review I9: Two-way sync for per-core and beside-the-game emulators has no test.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/EmulatorSync.kt:386` runs `TwoWaySync` per RetroArch core group or melonDS group, with stem identities and `inFolder` sigil roots. `EmulatorSyncGroupsTest` has no two-way case.
- Related: `glance()` returns null for perCore and melonSaves (`EmulatorSync.kt:161`), so `Versions.restore` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/Versions.kt:46`) always fails for RetroArch and melonDS games with "The emulator doesn't list this game". No test pins down whether that is intended.
- The bug it lets through: a pull restores into the save root instead of the core's folder, or under the wrong identity. A Restore button is offered that can never work.
- Tests to add: an `EmulatorSyncGroupsTest` case with two-way on, where RomM is newer for a RetroArch game, asserting the restore request's `saveRoot` is the core folder and the safety copy is taken from there. Also `Versions` for a RetroArch game.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

One slot matcher, EmulatorDefinition.stateSlot(fileName, target, folder) beside stemOf, passes the game file's stem, and both BackupPlanner and TwoWayPlanner use it; StateRule.pathOf joins a rule's folder and a name. Tests: TwoWayPlannerTest.stateNamedAfterTheGameMatches, EmulatorSyncGroupsTest.twoWayPullRestoresIntoTheCoreFolder.
