---
# savehalla-u46a
title: Share the sigil state key, profile choice and state hash update between backup and pull
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify A5, simplify A6).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review A5: Sigil-state key, base64 and profile choice are copied between backup and pull

- `core/backup/BackupRunner.kt:201`, `:224-238`, `:278-290`
- `core/sync/PullRunner.kt:209-221`, `:234`
- Both build the key `"${identity.platform}/$layout"`, decode it with their own `BASE64_IN`, pick `settings.profiles[pkg] ?: run.profile`, build a 9-field `CollectRequest` positionally, and encode the new state with their own `BASE64_OUT`.
- **Change:**
  - In `SyncRecords.kt`, add `fun SyncRecords.sigilStateFor(identity, layout): ByteArray?` and `fun SyncRecords.withSigilState(identity, layout, state: ByteArray)`. The KDoc on `SyncRecords` already documents the key format.
  - Add one `EmulatorRun.collectRequest(identity, contentPath, profile, state)` factory.
  - Drop the two pairs of `Base64` constants.
- **Why:** if one side changes the key format, a pull's state no longer matches a later backup's. Sigil would then see every pulled game as changed, or would lose its conflict base.
- **Overlap:** types S1 proposed the `collectRequest` factory. This adds the key and codec, which are the part that can actually break.

### Simplification review A6: The `stateRemoteHashes` update is the same expression in backup and pull

- `core/backup/BackupRunner.kt:334-336` and `core/sync/PullRunner.kt:279-281` both read `hash?.let { stateRemoteHashes + (slot to it) } ?: (stateRemoteHashes - slot)`.
- **Change:** add `fun GameRecord.withState(slot, sha, remoteHash: String?)` in `SyncRecords.kt`. It also sets `stateHashes`, which both sites set next to it.
- **Why:** `TwoWayPlanner.states` compares against exactly this pair, so the two writers must agree.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

core/backup/RecordUpdates.kt holds sigilStateFor, withSigilState and GameRecord.withState; EmulatorRun.collectRequest builds every CollectRequest.
