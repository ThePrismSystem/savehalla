---
# savehalla-jiqs
title: A PCSX2 folder card can fail each restore
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:38:33Z
parent: savehalla-o3hw
---

The helper refuses to remove a save folder that RomM's copy does not have.

## Correction

Let the helper remove an empty folder.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The helper removes an empty folder when the path ends in /. It refuses a folder that is not empty.
