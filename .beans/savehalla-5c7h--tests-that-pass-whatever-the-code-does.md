---
# savehalla-5c7h
title: Tests that pass whatever the code does
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Make the fakes behave like the real thing and kill the helper partway through a restore.

PR 7: Tests, scripts and CI. Found by: Test coverage review (tests:S1, tests:S2, tests:S3, tests:S8).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S1

- **S1. Helper loss partway through a many-file restore.** `XboxFoldersTest.writeErrorRefusesWithIo` fails on the first write, so nothing is ever half done. No device test kills the helper during a sync. Fail on the second write, and add a kill-and-recover device test.

### Test coverage review S2

- **S2. Vacuous test.** `coreTest/sync/VersionsTest.kt` `failedRestorePutsTheSafetyCopyBack`: the fake writes nothing when it refuses, so the test passes without any put-back. `PullRunnerTest` does cover this properly. Make the fake write half a save first.

### Test coverage review S3

- **S3. Fakes kinder than the real thing.** `EmulatorSyncFixture`'s restorer always writes Dolphin's GCI whatever the request's root, layout or redirects, so the RetroArch and WatermelonDS restore tests check only the request. Its collector always answers "changed". The uploader fakes answer 409 only when told to. The JVM `PathFolders` holds paths, not descriptors, which its comment says; `ProcFoldersDeviceTest` covers the real one.

### Test coverage review S8

- **S8. Quiet wait gives up.** `QuietWaiterTest.givesUpAfterMaxWait` fixes the behaviour that a save still changing after 60 s is synced anyway. No sync-level test covers pulling in that state.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

XboxFoldersTest fails on the second write, and the fake in VersionsTest leaves half a save on a write error. HelperLossDeviceTest kills the real helper between two files of a restore and checks that the save from before is back after the next start. The sync fixture's restorer writes the file the request's layout, root and redirects name, and the RetroArch and WatermelonDS tests read it. A sync test covers a save that never stops changing: it isn't replaced, and the player is asked. RomM's own 409 is covered by the integration tests against a real server, so the uploader fake still answers it on request.
