---
# savehalla-nqud
title: Leaving the app stops a safety copy restore halfway
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:28:12Z
parent: savehalla-0fw8
---

The restore belongs to the Versions screen. If the player closes the app, the restore stops between two files and no sync is queued.

## Correction

Run the restore outside the screen, and queue a sync when a put-back is pending.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Restores from the Versions screen run in the app's own scope. When SaveHalla opens, it queues a sync for each restore that was cut off.
