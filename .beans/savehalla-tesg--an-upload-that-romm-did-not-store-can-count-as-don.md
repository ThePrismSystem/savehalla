---
# savehalla-tesg
title: An upload that RomM did not store can count as done
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:00Z
parent: savehalla-pwiz
---

After a timeout, SaveHalla looks for a save with the same contents in RomM. It accepts an older one, although a newer save is in the slot. The next sync then replaces the save that the player chose.

## Correction

Accept only the newest save in the slot.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

After a failed answer, only the newest save in the slot can be the upload.
