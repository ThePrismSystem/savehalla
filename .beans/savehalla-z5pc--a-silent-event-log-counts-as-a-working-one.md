---
# savehalla-z5pc
title: A silent event log counts as a working one
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:32Z
parent: savehalla-o3hw
---

If Android stops the event log but logcat continues, the helper does not see starts and closes.

## Correction

Read the process list when no line arrives for 60 seconds.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

If the event log prints no line for 60 seconds, the helper reads /proc for starts and ends.
