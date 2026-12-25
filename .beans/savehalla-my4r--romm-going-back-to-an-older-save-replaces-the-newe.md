---
# savehalla-my4r
title: RomM going back to an older save replaces the newer one on the device
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

When RomM's newest save is older than the one last synced, ask instead of pulling it.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:I4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I4: An older save in RomM replaces a newer one on the device when RomM's newest goes away

Confirmed from the code.

- `sync/SyncDecision.kt:16-23` and `sync/TwoWayPlanner.kt:85-87` compare hashes for equality only. A device save unchanged since its sync always takes whatever RomM lists, even one older than what was synced.
- Scenario: RomM's server is restored from last night's backup, or someone deletes the newest version in RomM. Every device in two-way sync then replaces today's save with yesterday's on its next sync, without asking. Only the safety copy has today's save.
- Fix: record the synced save's RomM ID and `updated_at`. When RomM's newest is older than that, treat it as a conflict, or upload the device's copy.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The record keeps RomM's time for the synced save. An older newest save in RomM is a conflict.
