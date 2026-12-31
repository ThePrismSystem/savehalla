---
# savehalla-vngv
title: Back up all saves to a local folder, without RomM
status: draft
type: feature
priority: normal
created_at: 2026-12-31T19:39:52Z
updated_at: 2026-12-31T21:12:24Z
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

## First brainstorming round (2026-12-31)

The user found this bigger than expected and put it off to a later version. It is not part of 0.1.0-alpha.13.

- RomM is built in deeply: setup needs a sign-in, nothing is backed up while signed out, games that RomM does not have are skipped, and older saves are on the server.
- The part that watches emulators, finds saves and splits shared memory cards does not need a server and can be used again.
- Without RomM, the name of a game comes from its file.
- Open question: copy only, copy and restore from the folder (the suggestion, with a folder layout that lets two-way sync come later), or two-way sync through the folder.
