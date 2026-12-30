---
# savehalla-sn4n
title: Versions hides the backups of the other sync mode
status: completed
type: bug
priority: high
created_at: 2026-12-30T17:58:46Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

Back up only keeps saves in the slot of the device. Two-way sync keeps them in the shared slot. The Versions screen lists only the slot of the mode in use. After a change to Two-way sync, a game whose save is missing on the device shows 'RomM has no saves of this game in this device's slot', but RomM still has its backups. The text is also wrong for the shared slot.

## Tasks

- [x] List the versions of both slots, and say which slot each one is from
- [x] Restore a version from each slot in each mode
- [x] Correct the text for an empty list

## Summary of changes

Versions lists the slots of both modes, and each row shows "Two-way sync" or "Backup". Restore works for each row in each mode, because it does not depend on the slot. After a restore from the slot of the other mode, the next sync sends the save. The text for an empty list names both.
