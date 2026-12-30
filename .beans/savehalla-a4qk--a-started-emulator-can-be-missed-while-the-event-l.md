---
# savehalla-a4qk
title: A started emulator can be missed while the event log restarts
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:32Z
parent: savehalla-o3hw
---

The helper does not read the process list during the restart, so a sync can write while the emulator runs.

## Correction

Read the process list for each check.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Each question if an emulator runs reads /proc.
