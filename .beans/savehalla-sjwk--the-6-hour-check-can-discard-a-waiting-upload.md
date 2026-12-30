---
# savehalla-sjwk
title: The 6-hour check can discard a waiting upload
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:04Z
parent: savehalla-6o2i
---

The check replaces the job that waits to try again, and then stops because the emulator is open.

## Correction

Keep the waiting job.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A check does not replace a sync that waits to try again. That sync stays in the queue.
