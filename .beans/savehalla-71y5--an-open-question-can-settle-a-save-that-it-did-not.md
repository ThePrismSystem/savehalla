---
# savehalla-71y5
title: An open question can settle a save that it did not show
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:00Z
parent: savehalla-pwiz
---

A sync can replace the question while its screen is open. The answer then applies to the new save, which the player did not see. RomM keeps no older copy of a save state.

## Correction

Accept an answer only for the saves on the screen. If they changed, show the new question.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

An answer applies only to the question on the screen. The screen reads the question again each second, and an answer to an older question is not stored.
