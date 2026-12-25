---
# savehalla-ii0j
title: A save can be written under a running emulator, or by two restores at once
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Check that the emulator is closed after each download, right before writing, and let one sync, launch pull or restore run per emulator at a time.

PR 1: Answers, restores and writes under a running game. Found by: App code review, Core code review, Test coverage review (app:I1, core:I12, tests:T6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I1: A save can be written under a running emulator, and nothing stops two restores of the same emulator at once

- Where: `P/ui/versions/VersionsViewModel.kt` `restoreWithHelper`; `core/sync/Versions.kt` `restore`; `P/work/SyncEmulatorWorker.kt:134-139`; `core/sync/EmulatorSync.kt:413`; `core/sync/TwoWayPulls.kt:97-100`; `P/work/SyncGraph.kt:136`.
- Path: `Versions.restore` asks `running(pkg)` once, then walks the save root, downloads and writes. `TwoWayPulls.pullGame` also asks just before each pull, and the download comes after. `PullRunner.downloadAndRestore` has a last-moment check, `pass.proceed()`, but only `LaunchGuard` supplies one; the worker and Versions use the default `{ true }`.
- There is no lock per emulator (the only mutexes in app and core are in GameUploader and HelperSession). The worker, `LaunchGuard` and Versions can restore the same save together. Worker and guard also share the temp file `cache/pull/<pkg>/pull-<saveId>.unit`; each truncates it on open and deletes it in `finally`.
- Failure: in Back up only mode, where nothing is held at launch, the player taps Restore on a large save over slow Wi-Fi, then opens the game. The game loads the old save, the restore replaces the files under it, and the game's next save overwrites or mixes with the restored one. In two-way sync the same happens when a game is reopened while the close sync is downloading.
- Known in part: beans d3yu and n76n narrowed this to "one download" and are closed. docs/how-it-works.md says a copy under way finishes first. The final check before the write is still missing.
- Confidence: confirmed for the write-under-emulator window and the missing lock. Corruption through the shared temp file is plausible (needs both pulls of one save to overlap).
- Fix: make `proceed` suspend and pass `!session.sees(pkg)` from the worker and Versions. Take one process-wide mutex per package around sync, launch pull and restore. Give temp files unique names. Holding the emulator for the short write would close the window fully.

### Core code review I12: A pending put-back is written without checking that the emulator is closed

Confirmed that the check is missing; harm is plausible.

- `sync/EmulatorSync.kt:336` calls `putBacks.pending` before anything asks `twoWay.running`. A close is also reported after 30 seconds in the background, with the process alive. The game can later write its memory over the put-back, or read a mix.
- Fix: skip it while `running(pkg)`.

### Test coverage review T6: An emulator started during a download is written under (bug + gap)

`core/sync/TwoWayPulls.kt:98`, `core/sync/EmulatorSync.kt:413`, `core/sync/Versions.kt` `restore`
"Is it running" is asked before each pull, and a pull includes the download. `PullRunner.kt:123` has a second check between download and write, but `EmulatorSync` builds its `PullPass` with the default that always says go, and so does a version restore. On a slow connection the player can start the game in between, and the restore then writes under it.
`TwoWaySyncTest.emulatorStartedDuringPullsDefersTheRest` flips "running" only after a restore.
Add: flip it inside the fake's `downloadSave`; expect no restore, and the game deferred.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Every write asks right before it whether the emulator is still closed or held, and put-backs wait while it runs. `EmulatorLocks` lets one sync, launch check or restore of an emulator run at a time.
