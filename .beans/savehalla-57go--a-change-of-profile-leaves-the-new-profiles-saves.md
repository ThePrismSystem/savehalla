---
# savehalla-57go
title: A change of profile leaves the new profile's saves out
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:20Z
parent: savehalla-p2wd
---

The records do not have the profile, so its saves look unchanged.

## Correction

Record the profile, and collect the saves again if it is different.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Each record has the profile of the save. If the profile changes, SaveHalla collects the saves again. In two-way sync, a save from a different profile has no common base, so the player gets the question.
