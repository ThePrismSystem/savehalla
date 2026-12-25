---
# savehalla-q035
title: Identical saves on both sides become a conflict on the first sync
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Compare content before asking when there is no record of an earlier sync.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:S2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S2

- S2. `sync/TwoWayPlanner.kt:79-87`: with no record (reinstall, server change, switch to two-way), identical saves on both sides still become conflicts, because `LocalChange` never equals a hash. Collect and compare before asking. Confirmed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A conflict without an earlier record is collected and compared first; equal saves are recorded as synced.
