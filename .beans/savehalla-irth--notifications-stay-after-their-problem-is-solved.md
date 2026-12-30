---
# savehalla-irth
title: Notifications stay after their problem is solved
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:34:09Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

The notification 'Which game is this?' stays after the player answers the question in the app. The notification 'Couldn't sync <game>' stays after the next sync of the game succeeds.

## Tasks

- [x] Remove the question notification when no question is open
- [x] Remove the error notification of a game when its sync succeeds
- [x] Device test

## Summary of changes

Each notification keeps the game or the emulator that it is about. SaveHalla removes it when that problem is solved: after each sync, on the Status screen, and every 5 seconds while the status service runs. The same applies to the notifications about the helper and the sign-in. A new notification that takes the place of an old one at that moment stays.
