---
# savehalla-nenh
title: Keep SaveHalla's settings and save backups in a folder of the player's choice
status: completed
type: feature
priority: high
created_at: 2026-12-31T02:49:01Z
updated_at: 2026-12-31T03:51:20Z
parent: savehalla-pkrb
---

Design: docs/superpowers/specs/2026-12-30-data-folder-design.md

## Summary of Changes

- The setup asks first where SaveHalla keeps its settings and save backups: in its private folder, or in a folder of the player's own. Settings has the same choice.
- SaveHalla works from its private folder. It copies its files to the chosen folder after each change, and moves finished save backups there after about one minute.
- After a reset, the same folder offers to restore the settings. SaveHalla shows the RomM server first, and the player signs in again.
- SaveHalla checks a backup from the folder in its private storage before it restores it. If it did not make that backup itself since the last reset, it restores only files of that game.
- Save backups stay for 30 days, or forever.

After the review:

- SaveHalla decides whether a backup is its own from the private copy, not from the one in the chosen folder.
- It never deletes backups from before a reset.
- A restore that stops partway is offered again, and very large files in the folder are not read.
- A backup that SaveHalla did not make can only go to the emulator's save folders.
