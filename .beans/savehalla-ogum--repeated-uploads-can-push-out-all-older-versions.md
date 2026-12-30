---
# savehalla-ogum
title: Repeated uploads can push out all older versions
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:20Z
parent: savehalla-p2wd
---

A proxy can stop the answer after RomM stored the save. SaveHalla then uploads the same save again.

## Correction

Before each repeated upload, check if RomM's newest save is the same.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla stores the hash of an upload that failed. Before the next try, it asks RomM for the newest save in the slot, and does not upload the same save again.
