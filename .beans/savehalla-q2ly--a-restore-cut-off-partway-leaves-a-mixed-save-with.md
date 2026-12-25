---
# savehalla-q2ly
title: A restore cut off partway leaves a mixed save with nothing pointing to its copy
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Note the pending put-back before the restore starts and clear it with the update that records success. Keep it across a server switch, never prune its folder, survive a damaged note, and remove files the restore added.

PR 1: Answers, restores and writes under a running game. Found by: App code review, Core code review, Silent failure review, Test coverage review, Type design review (core:I2, core:I5, app:I2, tests:T1, tests:T3, tests:T4, types:T4, silent:M2, tests:T8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I2: A process death during a restore leaves a mixed save with nothing recorded

Confirmed from the code; not simulated.

- `sync/PullRunner.kt:208-256`: the safety copy's path is written to the record (`pendingPutBack`) only after a restore *fails* and the put-back fails too. If the app is killed, updated or loses power between two files, the safety copy exists but nothing points to it.
- The window is real for multi-file saves (Switch, PSP, 3DS, Vita, PS3, GCI folders, Xbox). Sigil stages all files and renames them together only when the file access implements `SigilRenameFileAccess`. `app/files/RootFileAccess.kt:31` and `app/files/RedirectedFileAccess.kt:11` don't, so files go in place one by one.
- Afterwards: in two-way sync it shows as a conflict whose device side is the broken save. After a version restore, RomM still equals the last sync, so the broken save uploads as the newest and reaches other devices.
- Related: sigil returns a state marking the restore unfinished in `SigilException.state`; `app/sigil/SigilSaveRestorer.kt:44-49` drops it.
- Fix: record `pendingPutBack` before the restore and clear it in the update that records success. Implement `SigilRenameFileAccess` on both accesses.

### Core code review I5: A pending put-back is lost or blocks a game for good

Confirmed from the code. Three separate ways:

- a) `sync/SafetyCopies.kt:61-72` prunes by age and doesn't skip folders a record's `pendingPutBack` names (`app/work/SyncEmulatorWorker.kt:133` prunes before every sync). After 30 days without a successful put-back (SD card out, emulator unwatched) the only whole copy is deleted. `sync/PutBacks.kt:22-31` then fails on the missing manifest every run, and `sync/EmulatorSync.kt:494` leaves the game out of every plan from then on.
- b) `sync/PutBacks.kt:37-47,70-76`: if `left.json` can't be fully written, as on the full disk that made the restore fail, an empty or cut file stays. The next run's `decodeFromString` throws `SerializationException`, which nothing on the way catches, so `withRoot` fails and *every* game of that emulator stops syncing until app data is cleared.
- c) `sync/ServerSwitch.kt:17` resets `games` on a change of server, `pendingPutBack` included. The half-written save is then uploaded to the new server as the player's.
- Fix: skip referenced folders in `prune`; write `left.json` through a temporary file and treat an unreadable one as absent; put back or carry over pending entries in `forgetServer`; when the copy is gone, clear the pending mark and say so.

### App code review I2: If the process dies mid-restore, the half-written save is never put back

- Where: `core/sync/PullRunner.kt:213-256` (core, but it is the process-death case).
- Path: the safety copy is made, then `restorer.restore` writes file by file. `pendingPutBack` is recorded only in the `Refused(IO)` branch, after a put-back also failed. A killed process records nothing. The same gap exists if the job is cancelled while the put-back is running, because `PutBacks.write` catches only IOException.
- Failure: Obtainium updates SaveHalla, the battery dies, or Android kills the app between two files of a multi-file save (Switch, PS3, Vita, Wii). The device keeps a mix of old and new files. The next sync sees "changed here": a conflict in two-way sync, or an upload of the mixed save. The good copy sits in private storage and nothing points to it.
- Confidence: confirmed.
- Fix: record `pendingPutBack = kept.path` before `restorer.restore` and clear it on success. `PutBacks.pending` already puts back when there is no `left.json`.

### Test coverage review T1: A restore cut off by process death or an Error is never undone (bug + gap)

`core/sync/PullRunner.kt:222-226` and `:249-252`
`pendingPutBack` is written only after a restore *returns* a failure. If the app is killed, the battery dies, or an `Error` is thrown (line 224 rethrows it; whole save files are held in memory, so OutOfMemoryError is possible), nothing records that a restore was under way. A multi-file save (PSP, Switch, Xbox, Xbox 360) can be left half old, half new. The safety copy exists but nothing points to it. The next sync sees a local change: after "restore older version" it uploads the mix as RomM's newest; after a pull it shows a conflict, and "keep this device's" uploads the mix.
Why tests miss it: `FakeRestorer.throws` is an `Exception?`, and every failed-put-back test goes through the return path. Kover shows line 224 partly covered.
Tests to add:
- `PullRunnerTest`: the restorer writes one of two files, then throws an `Error`. Build a new PullRunner on the same stores, call `putBacks.pending`, expect both old files.
- `EmulatorSyncTest`: the same, then a sync, expecting no upload of the mix.
Both fail today. The fix needs the pending copy noted before the restore starts.

### Test coverage review T3: Put-back leaves files the restore added (bug + gap)

`core/sync/SafetyCopies.kt:52-58`, `core/sync/PullRunner.kt:249`
`putBack` rewrites the files in the manifest and removes nothing. If RomM's save has a file the device's lacks and the restore then fails, the added file stays beside the old ones. With no local save at all, `kept` is null, so partial files stay and nothing is marked pending.
`PutBacksTest` covers a rewritten and a removed file, not an added one.
Add: `fileTheRestoreAddedIsRemoved`, and `failedRestoreOntoNoSaveLeavesNothing`.

### Test coverage review T4: A pending put-back whose copy is gone or damaged blocks the game for good (bug; one test asserts part of it)

`core/sync/PutBacks.kt:50-68`, `core/sync/EmulatorSync.kt:494`, `app/work/SyncEmulatorWorker.kt:133` (prune before the sync)
- `prune()` deletes copies 30 days old without checking whether one is still pending. A device left off for a month loses the only good copy just before the retry.
- After that, `write` fails on every run, the game is never planned again, and Versions says the emulator doesn't list it.
- A damaged `manifest.json` or `left.json` throws `SerializationException`, which neither catch handles, so the emulator's whole sync stops every time.
`EmulatorSyncTest.gameWaitingForItsPutBackIsNotUploaded` uses a missing folder and asserts only that nothing uploads, so it passes on the stuck state.
Add: prune keeps a pending copy; a missing copy ends in a recoverable state the player is told about; a damaged manifest doesn't stop other games.

### Type design review T4: `pendingPutBack` lives in a server-bound record and points at a folder that gets pruned

- `C/backup/SyncRecords.kt:71`; `C/sync/ServerSwitch.kt:17`; `C/sync/SafetyCopies.kt:61-72`; `C/sync/PutBacks.kt:59-61`; prune call at `A/work/SyncEmulatorWorker.kt:133`
- GameRecord mixes facts about RomM (romId, hashes) with a fact about the device: "this save is half restored, the good copy is at this path".
- Server switch: `forgetServer` rebuilds SyncRecords without `games`, so the marker is lost. The next run no longer skips the game (`C/sync/EmulatorSync.kt:494`) and uploads the half-restored save to the new server as good.
- Pruning: `prune()` deletes copies after 30 days without checking for pending references. Then `putBack` can't read the manifest, `write` returns false on every run, the marker never clears, and the game is never synced again.
- Fix: move it to its own `pendingPutBacks: Map<recordKey, path>` in SyncRecords, kept by forgetServer. Have prune skip referenced folders, and clear a marker whose folder is gone, with an error on the game.

### Silent failure review M2

- **M2. A pending put-back can be lost.** Confirmed in code, but each needs a restore and its put-back to fail first.
  - `core/sync/SafetyCopies.kt:61-72` prunes by age alone and runs before `pending` (`app/work/SyncEmulatorWorker.kt:133`). After 30 days the only good copy is deleted, `write` returns false for good, and the game is never planned again while saying the save "goes back in place on the next sync".
  - `core/sync/ServerSwitch.kt:17` drops all game records, `pendingPutBack` included, so the half-written save goes to the new server as good.
  - `core/sync/PutBacks.kt:43-46,75`: a write cut short leaves a partial `left.json`; decoding it throws SerializationException, which isn't caught there, so every run of that emulator stops with an error.
  - Fix: exempt pending copies from pruning, carry `pendingPutBack` across a server switch, and treat an unparseable note as absent.

### Test coverage review T8: Only the return code decides the put-back, and nothing checks sigil keeps to it (gap)

`core/sync/SaveRestorer.kt:32`, `core/sync/PullRunner.kt:249`
The code trusts that only `IO` can leave files half written. `refusedRestoreIsRecorded` uses a restorer that writes nothing, and no device test makes a real sigil restore fail partway.
Add: a device test with a `SigilFileAccess` that fails on its second write, expecting `IO`; and a unit test for `Refused("OOM")` after a partial write.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

`GuardedReplace` notes the safety copy as a pending put-back before anything is written and clears it in the update that records success. Files a restore adds are noted before they're written and removed with a put-back. Pending put-backs survive a change of server, aren't pruned, and a damaged note counts as none. Sigil's rename access isn't offered through the helper; the noted put-back covers a restore cut off there.
