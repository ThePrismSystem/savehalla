---
# savehalla-c2sm
title: States of two RetroArch cores replace each other at each sync
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:02Z
parent: savehalla-pwiz
---

RomM finds a state by game and file name. Two devices with different cores each upload their own state again at each sync.

## Correction

Do not upload an unchanged state again if RomM has that name from another core.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

An unchanged state does not go up again when RomM has a state with that name from another core.
