---
# savehalla-sn4n
title: Versions hides the backups of the other sync mode
status: todo
type: bug
priority: high
created_at: 2026-12-30T17:58:46Z
updated_at: 2026-12-30T17:58:46Z
parent: savehalla-oj4d
---

Back up only keeps saves in the slot of the device. Two-way sync keeps them in the shared slot. The Versions screen lists only the slot of the mode in use. After a change to Two-way sync, a game whose save is missing on the device shows 'RomM has no saves of this game in this device's slot', but RomM still has its backups. The text is also wrong for the shared slot.

## Tasks

- [ ] List the versions of both slots, and say which slot each one is from
- [ ] Restore a version from each slot in each mode
- [ ] Correct the text for an empty list
