---
# savehalla-c3ga
title: Status says every save is in RomM while an upload waits for a network
status: completed
type: bug
priority: critical
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Count every queued sync as waiting.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:C1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C1: A save waiting for its first upload shows as "Every save is in RomM" and "The copies match"

- `app/work/SyncGraph.kt:196`, `app/ui/status/StatusViewModel.kt:102`, `app/work/SyncEmulatorWorker.kt:223`, `app/ui/status/FocusPanel.kt:104`
- Path: the sync job has a `NetworkType.CONNECTED` constraint. Close a game offline and the job sits `ENQUEUED` with `runAttemptCount == 0`. `waiting` counts only `runAttemptCount > 0`, so it is 0 and `summary()` returns `AllInRomm`. The game's row comes from its last record, so it stays UPLOADED and the panel says "The copies match."
- A handheld played away from Wi-Fi is the ordinary case, and it lasts until the network returns. "Upload now" offline also gives no feedback. Jobs `BLOCKED` behind another in the same chain aren't counted either.
- Confirmed in code. That WorkManager leaves the attempt count at 0 while a constraint is unmet is from my knowledge of WorkManager; I did not run it.
- Fix: count every sync job that is ENQUEUED (at any attempt count) or BLOCKED as waiting, with words that fit "waiting for a connection". Mark that emulator's rows as waiting and don't say "The copies match" for them. Add a test for attempt 0.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Every sync job that is enqueued or blocked counts as waiting, at any attempt (QueuedSyncs). The emulator's rows say they wait to sync, and the panel no longer says the copies match.
