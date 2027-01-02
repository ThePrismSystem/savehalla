---
# savehalla-sehl
title: Make put-backs, pulls and safety copies safer
status: completed
type: task
created_at: 2027-01-02T04:39:29Z
updated_at: 2027-01-02T04:39:29Z
parent: savehalla-uo05
---

Put-backs that stop partway, clock changes, restores of states, empty card slots.

## Summary of Changes

- A put-back that stops partway goes on at the next sync, and one that has to wait says why. If the player saved over only some of the files, a note says that the save can be a mix. Another game's save on a card that went back is named too.
- The age of backups counts the time that the device is on (CopyAges), so no change of the clock deletes them. Backups from before file hashes get them before they move to the player's folder.
- Pulls look again for new files, changed files and a started emulator before they write. A question is about the files as they are then, so the first answer holds.
- A restored save state says nothing of the save. A game that waits for a put-back says so in Older saves and in copies between emulators.
- EmuCoreX without a card in use gets no download, and the player is told of the unused card that 0.1.0-beta.1 could make.
- An answer given during a comparison of saves is kept. Copies of saves without a hash are told apart by RomM's ID.
