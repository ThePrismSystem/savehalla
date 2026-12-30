---
# savehalla-mi28
title: Empty lock files count as saves and add games that have none
status: completed
type: bug
priority: high
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

Peanuts, Asterwake and Banana Native keep an empty `<title id>.lock` file for each game in the save folder. SaveHalla takes this file for a save. When no known game has that ID, SaveHalla lists each Switch game without a readable ID as a game with a save in that emulator. On the Thor, Asterwake had no saves, but the Emulators screen showed 58 games with saves.

No wrong save went to RomM in the test.

## Tasks

- [x] A test with a lock file only
- [x] Leave out `<title id>.lock` and `<title id>.work` when SaveHalla looks for games with saves
- [x] Check the counts on the Emulators screen

## Summary of changes

The listing of a save folder leaves out the lock file and the work copy (sync/SaveSnapshots.kt), so no part of a sync takes them for a save.
