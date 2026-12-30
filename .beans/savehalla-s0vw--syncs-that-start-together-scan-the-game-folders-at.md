---
# savehalla-s0vw
title: Syncs that start together scan the game folders at the same time
status: completed
type: bug
priority: normal
created_at: 2026-12-30T21:24:16Z
updated_at: 2026-12-30T21:44:44Z
parent: savehalla-oj4d
---

After setup, each emulator's sync scanned all game folders itself. On the Thor, three scans competed for the SD card and took 1 to 2 minutes each. RefreshTimes had 5 writes of libraryMs.

## Tasks

- [x] One scan at a time. A sync that waited for a scan uses its result
- [x] Test

## Summary of Changes

EmulatorSync scans behind one lock. A sync that waited reads RefreshTimes again and uses the new list.
