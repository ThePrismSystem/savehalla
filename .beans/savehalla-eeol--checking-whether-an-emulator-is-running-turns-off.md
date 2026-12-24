---
# savehalla-eeol
title: Checking whether an emulator is running turns off launch holds
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T14:59:20Z
parent: savehalla-xcni
---

sees() sends the helper a watch list of one emulator with no holds, and the helper keeps one list for every connection. After a two-way pull or a version restore, launch holds stop and other emulators drop off the watch list until settings change.

PR 1: Stop silent data problems. Found by: App code review, Simplification review (code-app I1, simplify B14).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I1: Any `sees()` call wipes the helper's hold list and counts as a watcher

- **Where:** `P/helper/HelperServer.kt:190-194` (`holding = request.hold.toSet()` is server-wide, set by whichever client last sent `Watch`). The trigger is `android/core/.../core/helper/RunningCheck.kt:9`, which sends `Watch(listOf(pkg), emptyList())`. It is called from `P/work/SyncEmulatorWorker.kt:163` (every two-way run that has something to pull) and `P/ui/versions/VersionsViewModel.kt:162` (every version restore).
- **What goes wrong:**
  1. A two-way worker finds a newer save in RomM and calls `sees(pkg)` before pulling. The helper's `holding` becomes empty. `SyncStatusService` re-sends `Watch` only when settings change (`P/service/SyncStatusService.kt:107`, `wanted != told`), so nothing puts the holds back. From then on, launches are never held and the launch prompt never appears, until the helper restarts or a setting changes. The player starts the game on the old local save, and the next close produces a conflict. This is the exact case two-way launch holds exist to prevent.
  2. While a worker or Versions session is connected, `wakeUnlessWatched` (`HelperServer.kt:157-164`) treats that session as the watcher. The same goes for `held()`'s `push(HELD)` (`HelperServer.kt:138`). Neither session handles events. In WHEN_NEEDED mode, an emulator closing or launching during that time wakes nobody: the close is missed until the 6-hour check, and the hold is dropped unanswered after 3 s.
- **Fix:** Give the running check a request with no watch side effects. For example, a `Running` variant that only seeds the follower (`follower.watch`) without changing `Client.watched` or `holding`. Also make `holding` the union of the hold lists sent by clients that asked to hold, kept after they leave, instead of last-writer-wins.

### Simplification review B14: The two-way `running` check has a different shape from every other consumer

- `core/sync/TwoWaySync.kt:19` declares `TwoWay.running: suspend () -> Set<String>`, and its only use is `pkg in running()` (`TwoWayPulls.kt:27`). `Versions` takes `suspend (String) -> Boolean`.
- The worker adapts `session.sees(pkg)` into a set (`app/work/SyncEmulatorWorker.kt:104,160-163`).
- **Change:** make it `suspend (String) -> Boolean`. The worker passes `session::sees` and the adapter function goes away. Tests to update: `EmulatorSyncFixture.kt:303`, `TwoWaySyncTest.kt:182`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

`Running` now carries the packages to look at (`look`), and the helper starts watching them without touching any client's watch or the launch holds. `sees(pkg)` sends only that request. The protocol is 5, so an alpha.1 helper is restarted. `TwoWay.running` takes the package and the worker passes `session::sees`. Tests: HelperSessionTest.seesSendsOnlyARunningRequest, HelperRequestHandlerTest.runningLooksAtTheNamedPackagesWithoutChangingTheWatch, HelperLauncherTest.olderProtocolHelperIsRestarted, device HelperHoldDeviceTest.holdsSurviveARunningCheck.
