---
# savehalla-jo27
title: No sync runs after the helper returns
status: completed
type: bug
priority: low
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:05Z
parent: savehalla-6o2i
---

Closes that occurred without the helper are not checked for up to 6 hours.

## Correction

Queue a check of each emulator when the helper runs again.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

When SaveHalla connects to a new helper, it queues a check of each watched emulator.
