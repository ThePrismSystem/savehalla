---
# savehalla-t6me
title: Keep saves of two games with one ID and of shared memory cards right
status: completed
type: bug
priority: high
created_at: 2027-01-02T10:24:59Z
updated_at: 2027-01-02T10:24:59Z
parent: savehalla-zlpp
---

Two games in RomM can have one game ID and one save, such as the two discs of a GameCube game.

- [x] Both games in RomM get each new save
- [x] An older save never goes over a newer one of the other game without a question
- [x] A base counts only for the slot that it was made for
- [x] A save on a shared memory card that did not change downloads without a question
- [x] sigil's state of a shared card is kept also when nothing is uploaded

## Summary of Changes

CommonSaves decides which games share a save and which one is behind. A refused restore is tried once more after a new look at the card. The question for a shared card no longer shows a date, as the card's date is not the game's.
