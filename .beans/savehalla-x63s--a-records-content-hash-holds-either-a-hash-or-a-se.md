---
# savehalla-x63s
title: A record's content hash holds either a hash or a sentinel token
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:36Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S2).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S2: `GameRecord.contentHash` holds either a hash or a sentinel token

- **Where:** `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/backup/SyncRecords.kt:32`
- An upload stores sigil's hash (`BackupRunner.kt:284`). A pull stores `TwoWayPlanner.remoteToken(remote)` (`PullRunner.kt:229`), which is `"\u0000RomM save <id>"` when RomM has no hash. The sentinels in `TwoWayPlanner.kt:155-163` are the same idea. Any future consumer that treats `contentHash` as a hash (sending it as `content_hash`, comparing it with `CollectResult.contentHash`) misbehaves.
- **Change:** `sealed SyncToken { Hash(String); RommSaveId(Int) }`, or a separate `pulledSaveId: Int?`. Inside the planner, use a private sealed token in place of NUL-prefixed strings.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

GameRecord.pulledSaveId holds RomM's save ID when it had no hash, so contentHash only holds hashes; the planner compares a private sealed Token (Hash, RommId, LocalChange, RemoteChange, Synced) and SyncDecision is generic. An alpha.1 record still holding the old ID text is pulled once more (the same save), then recorded the new way.
