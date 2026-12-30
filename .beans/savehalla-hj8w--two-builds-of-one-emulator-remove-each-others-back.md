---
# savehalla-hj8w
title: Two builds of one emulator remove each other's backups
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:20Z
parent: savehalla-p2wd
---

They share one backup slot. RomM keeps a fixed number of versions for each slot.

## Correction

Give each build its own slot when more than one is used. Continue to list the old slot.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

If the player watches two packages with the same layout, the name of the backup slot has the package name. The list of versions also shows the earlier slot.
