---
# savehalla-gide
title: A late put-back rolls back progress without a message
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:08Z
parent: savehalla-0fw8
---

The app stops during a restore, and the player then plays and saves. The next sync puts the old files back. It keeps a copy of the new progress but does not tell the player.

## Correction

Tell the player when a put-back replaces files that changed after the restore.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The sync tells the player when a put-back replaced files that can be newer, and names the Versions screen.
