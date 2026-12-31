---
# savehalla-psvm
title: Tell Switch updates and DLC from games by what's in the file
status: completed
type: bug
priority: normal
created_at: 2026-12-31T10:21:47Z
updated_at: 2026-12-31T10:55:26Z
parent: savehalla-s4gj
---

On the player's Thor, 40 Switch files are listed as games that can't be backed up. 33 are updates and DLC without an ID in their name. 7 are real games: 6 cartridge files (.xci) and one .nsp, for which sigil gives no ID, also with the header key.

- [x] Read the ID from the name of the ticket in an NSP. It needs no key
- [x] Read the ID from the headers of the NCA files in an XCI or NSP, with the header key
- [x] A file with a game and its update counts as the game
- [x] Check the reader with the real files on the Thor: 41 games and 126 updates and DLC, all right

## Summary of Changes

`SwitchFiles` reads the ID from the names of tickets, and from the headers of the content lists with the header key.
