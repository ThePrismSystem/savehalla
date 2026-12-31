---
# savehalla-psvm
title: Tell Switch updates and DLC from games by what's in the file
status: in-progress
type: bug
priority: normal
created_at: 2026-12-31T10:21:47Z
updated_at: 2026-12-31T10:26:17Z
parent: savehalla-s4gj
---

On the player's Thor, 40 Switch files are listed as games that can't be backed up. 33 are updates and DLC without an ID in their name. 7 are real games: 6 cartridge files (.xci) and one .nsp, for which sigil gives no ID, also with the header key.

- [ ] Read the ID from the name of the ticket in an NSP. It needs no key
- [ ] Read the ID from the headers of the NCA files in an XCI or NSP, with the header key
- [ ] A file with a game and its update counts as the game
- [x] Check the reader with the real files on the Thor: 41 games and 126 updates and DLC, all right
