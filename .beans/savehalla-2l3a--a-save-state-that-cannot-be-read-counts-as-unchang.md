---
# savehalla-2l3a
title: A save state that cannot be read counts as unchanged
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:01Z
parent: savehalla-pwiz
---

If the state changed in RomM too, the next step can replace the file on the device without a question.

## Correction

Leave states that cannot be read out of the sync.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The planner makes no decision for a save state that SaveHalla cannot read.
