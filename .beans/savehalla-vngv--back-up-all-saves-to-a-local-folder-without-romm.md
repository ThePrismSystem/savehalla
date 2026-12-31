---
# savehalla-vngv
title: Back up all saves to a local folder, without RomM
status: draft
type: feature
created_at: 2026-12-31T19:39:52Z
updated_at: 2026-12-31T19:39:52Z
parent: savehalla-c0fr
---

The player selects a folder, and SaveHalla keeps a copy of all saves in it. Then a player without a RomM server can back up saves with Syncthing or a similar app.

This needs a brainstorming round and an approved design before the work starts. The folder must be well organized.

## Questions for the design

- How is the folder organized: by platform, then game, then emulator? Which names stay the same on all devices and are safe on each file system?
- Does it hold the emulator's own files, or sigil's neutral units? A player can put raw files back by hand. Neutral units work across emulators.
- Does it include save states, and how many older versions does it keep?
- Is it backup only, or can SaveHalla also restore from the folder? Two-way sync must handle Syncthing's conflict files and files that are not complete yet.
- How does SaveHalla name and match games without RomM's catalog?
- Setup needs RomM now. How does a player start without it, and can a player use RomM and the folder together?
- How does SaveHalla write each file in one step, so that Syncthing does not send a half-written one?
- What about SD cards and folders with limited access?
- Keep it apart from the folder for SaveHalla's own data.

## Tasks

- [ ] Brainstorm with the user
- [ ] Write the design and get the user's approval
- [ ] Build it
