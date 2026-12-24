---
# savehalla-ar58
title: Restore versions and check at launch for RetroArch and WatermelonDS
status: completed
type: feature
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:42:01Z
updated_at: 2026-12-24T19:28:26Z
parent: savehalla-03b8
---

RetroArch and WatermelonDS games can't restore an older version from Versions and don't get the launch check: `glance()` is null for per-core and melonDS-layout emulators, and EmulatorSync skips both (around lines 161 and 386). The user decided on 2026-12-24 to build both in this milestone instead of only fixing the message.

PR 3: Two-way sync and the launch check. Found by: Silent failure review (M10), Comments and docs review (9), Test coverage review (I9).

## Checklist

- [x] Record the design as a ruling: how each layout finds the game's save target, and where the launch check gets the local state
- [x] Write tests that fail: a RetroArch restore into the core folder, a WatermelonDS restore beside the game or in the picked folder, a newer RomM save offered at launch for each
- [x] Build it and see the tests pass
- [x] Update docs/how-it-works.md and docs/emulators.md
- [x] Add a line to CHANGELOG.md under Unreleased

## Summary of Changes

EmulatorSync.glance returns one LaunchGlance per save folder; RetroArch and WatermelonDS get one per core group from RetroArchPlanner/MelonPlanner (shared corePlan), built like backUp builds the group (Place.runOf: inFolder for groups). LaunchCheck lists RomM once and decides each glance with its own layout; Versions and LaunchGuard pick the glance holding the game (List<LaunchGlance>.holding). Tests in EmulatorSyncGroupsTest: retroArchVersionRestoresIntoTheCoreFolder, watermelonDsVersionRestoresBesideTheGame, watermelonDsVersionRestoresIntoThePickedFolder, retroArchNewerRommSaveIsOffered, watermelonDsNewerRommSaveIsOffered, retroArchSyncingWithThisRommHasNoLaunchCheck. docs/how-it-works.md updated (also the popup timing and no-overlay behaviour from Task 3.5).
