---
# savehalla-r4py
title: Back up only does not notice a save that RomM lost
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:19Z
parent: savehalla-p2wd
---

After RomM is restored from a backup, Status still shows that each save is in RomM.

## Correction

Compare RomM's list with the records at the 6-hour check, and upload what is missing.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

In Back up only, each sync lists the slot of the games that did not change. SaveHalla uploads a save again if RomM does not have its hash.
