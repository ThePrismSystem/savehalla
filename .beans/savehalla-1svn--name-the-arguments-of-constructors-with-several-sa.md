---
# savehalla-1svn
title: Name the arguments of constructors with several same-typed parameters
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S1).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S1: Positional constructors with several same-typed parameters (swap risk; all current sites are correct)

- `SaveUpload` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/romm/RommModels.kt:65-77`) has five Strings in a row (`emulator, emulatorVersion, slot, deviceId, contentHash`) and is built positionally at `BackupRunner.kt:263-274`. Swapping `slot`/`deviceId` compiles and uploads to a per-device slot instead of `autosave`, which silently breaks two-way sync. `StateUpload` at `BackupRunner.kt:327` has the same problem. Use named arguments at those call sites.
- `CollectRequest` (9 params, 3 adjacent Strings) is built positionally twice, in `BackupRunner.kt:228-238` and `PullRunner.kt:210-221`. A new defaulted field (as `redirects` once was) can be forgotten at one site without a compile error. Add one factory, `EmulatorRun.collectRequest(identity, contentPath, profile, state)`.
- `StatusRow(path, title, emulator, kind, atMs, retryAtMs, …)` is built positionally at `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/status/StatusRows.kt:66-122`: title/emulator and atMs/retryAtMs are swappable. It also carries fields that only some kinds use (`candidates` only for WHICH_GAME, `slot` only for CONFLICT, `retryAtMs` only for WAITING/FAILED).
- `SyncDecision.decide(local, remote, synced)` takes three `String?` (`TwoWayPlanner.kt:86,139`).
- `Conflict(path, romId, pkg, slot, remoteId…)` (`TwoWayStep.kt:22`): `slot` and `remoteId` are adjacent `Int?`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Named arguments for SaveUpload, StateUpload, StatusRow, SyncDecision.decide and TwoWayStep's Conflict; CollectRequest got its one factory (EmulatorRun.collectRequest) in u46a.
