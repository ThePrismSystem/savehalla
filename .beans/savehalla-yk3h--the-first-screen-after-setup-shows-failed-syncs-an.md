---
# savehalla-yk3h
title: The first screen after setup shows failed syncs and no progress
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

During the first scan, the Status screen shows only '3 syncs failed' for emulators that the player never started. It does not show that the first scan is in progress. The scan can take some minutes.

## Tasks

- [x] Show that SaveHalla scans the games, with the number of games so far
- [x] Show an emulator that was never started as not set up, not as a failed sync

## Summary of changes

During the first scan, the Status screen shows "Scanning your game folders" with the number of games so far. An emulator whose save folder was never there is not a failed sync any more. The Emulators screen says that SaveHalla cannot find its saves, and to start a game in it if it is new. If a save folder was there before and is gone, that is still a problem.
