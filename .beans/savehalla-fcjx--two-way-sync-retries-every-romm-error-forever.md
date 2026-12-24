---
# savehalla-fcjx
title: Two-way sync retries every RomM error forever
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T18:57:53Z
parent: savehalla-03b8
---

Any 4xx or parse error becomes a retry, uploads stop, and Status says RomM can't be reached when RomM answered. The retry rule is copied three times; one shared rule fixes it.

PR 3: Two-way sync and the launch check. Found by: Silent failure review, Simplification review (silent-failures I3, simplify A7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I3: Two-way listing turns every RomM error into a retry, and backups never run

- `core/sync/TwoWaySync.kt:62-72`
- Scenario: `saves`/`states` listing returns a 4xx (an API change, 422 on `rom_ids`) or a body that won't parse (`RommHttp.decode`, an Http(200)). The result is `Retry`, and `runner.run` is never called, so no upload happens for that emulator in two-way mode, forever, with exponential backoff. The Status screen says "RomM can't be reached. N uploads are waiting." although RomM answers. `BackupRunner` already treats a 4xx as a recorded error, not a retry.
- Fix: keep Retry for `Unreachable` and 5xx. For other errors, record an emulator-level error and fall back to a backup-only pass (upload to the shared slot with `overwrite=false`).

### Simplification review A7: RomM error classification is copied, with a third variant

- `core/backup/BackupRunner.kt:110-121` and `core/sync/PullRunner.kt:180-194` each have `SERVER_ERROR = 500` (`:369`, `:316`). Both map Unauthorized to signed out, and Unreachable or 5xx to retry.
- `core/sync/TwoWaySync.kt:67-71` treats every other `RommException` as retry.
- **Change:** add one classifier on `RommException` (`core/romm/RommException.kt`), for example `val retryable: Boolean get() = this is Unreachable || (this is Http && code >= 500)`. Use it in all three places.
- **Do together with:** silent-failures I3, which asks `TwoWaySync.listed` to stop retrying 4xx forever. That becomes a one-line use of the same rule.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RommException.retryable (Unreachable, or HTTP 500 and up) is the one retry rule; BackupRunner, PullRunner and runFailureOf use it. When listing fails with anything else, TwoWaySync runs a backup-only pass (shared slot, no overwrite) and says why in TwoWayResult.fallback, which SyncResult.Ran carries; the worker notes it as the emulator's problem (and notifies when new) instead of clearing it. Tests: RommClientTest.onlyUnreachableAnd5xxRetry, TwoWaySyncTest.rommRefusalFallsBackToBackupOnly.
