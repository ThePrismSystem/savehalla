---
# savehalla-piqn
title: Save states in the save folder itself, and one reader for game IDs
status: completed
type: bug
priority: normal
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:21:34Z
parent: savehalla-yugg
---

- [x] 1: Flycast states are listed twice and uploaded at each sync
- [x] 3: the game uploader sends PS3 updates, as it has its own chain of identifiers
- [x] Cleanup 3 and 4

## Summary of Changes

One rule tells which files are states, also for states directly in the save root. A walk lists each of these once, so a state has one record and goes to RomM only when it changed. The sync and the game uploader read games with the same scanner.
