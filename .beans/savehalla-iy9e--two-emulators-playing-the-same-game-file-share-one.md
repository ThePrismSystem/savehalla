---
# savehalla-iy9e
title: Two emulators playing the same game file share one sync record
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T14:54:53Z
parent: savehalla-xcni
---

Records are keyed by the game file alone, so Azahar and Azahar RF, or Eden and Eden Duo, overwrite each other's record when both play one file. In two-way sync that pulls the other emulator's save, asks at every launch and raises false conflicts. Key records by package and game path, and move existing records to the new key.

PR 1: Stop silent data problems. Found by: Test coverage review (tests C1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review C1: A game synced by two watched emulator packages shares one record. No test covers this.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/backup/SyncRecords.kt:49` (`withGame` keys by game path), `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/TwoWayPlanner.kt:66,85` (record by path; base hash is whatever emulator wrote last), `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/Conflicts.kt:33` (conflict key is path plus slot only), `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/backup/BackupRunner.kt:201` (sigil state per platform/layout, not per package).
- This setup is common. One definition often lists several packages: pcsx2 has 3, eden 3, azahar 3, retroarch 3, dolphin 2, ppsspp 2. Definitions also overlap on platforms: psx (DuckStation, ARMSX1, RetroArch), psp, nds, switch and ps3.
- The bug it lets through: in two-way mode, emulator A uploads H_A and B uploads H_B for the same game. On A's next run, local = synced = H_B (the record) and remote = H_A (filtered to A's layout), so the planner chooses DOWNLOAD. A then pulls its own old save, B does the same on its next run, and the two keep pulling back and forth. Each pull makes a safety copy, the launch popup offers "newer in RomM" at every start, and a real local change turns into a false conflict, where KEEP_ROMM loses progress. State slots collide the same way through `stateHashes[slot]`.
- Test to add: an `EmulatorSyncTest` or `TwoWaySyncTest` case with two packages of one definition, or Dolphin plus a second GameCube package, syncing the same game in turn. A second run of each with nothing changed must decide NOTHING, pull nothing and note no conflict. Also a `LaunchCheckTest` case asserting Resume for that setup.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Records, conflicts and answers are keyed by package and game path (recordKey, `<package>:<path>`). withGame and Conflicts.key take the package; the planners read one package's records through forPackage. The records store runs keyedByPackage on every read, moving alpha.1's path keys to their package and dropping entries whose package can't be told. Status rows carry their conflict's key. Tests: TwoWaySyncTest.twoPackagesOfOneGameKeepTheirOwnRecords, LaunchCheckTest.secondPackageOfTheSameGameResumes, SyncRecordsTest (three), JsonFileStoreTest.readAppliesTheUpgrade.
