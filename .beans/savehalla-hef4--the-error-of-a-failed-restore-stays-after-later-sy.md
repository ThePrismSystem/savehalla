---
# savehalla-hef4
title: The error of a failed restore stays after later syncs
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-30T08:11:27Z
updated_at: 2026-12-30T09:59:52Z
parent: savehalla-lupp
---

In Back up only, the error goes away only after the next upload.

## Correction

Clear it after the next sync without errors.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A restore from the Versions screen that fails leaves the errors of the game as they were. The screen shows the failure.
