---
# savehalla-c61q
title: Ask before a save replaces one that it was not made from
status: completed
type: bug
created_at: 2027-01-02T17:52:27Z
updated_at: 2027-01-02T17:52:27Z
parent: savehalla-zlpp
---

An old save in one emulator, or on one device, could replace newer progress from another one without a question.

- [x] Label each upload with the save in RomM that it was made from
- [x] Replace a save without a question only if the newer one was made from it
- [x] Ask after RomM lost saves, as after a restore from a backup
- [x] Look at RomM again just before an upload, so two emulators cannot replace each other's save

## Summary of Changes

Each save that goes to RomM now has a label that names the save it was made from. A device follows these labels from the newest save back to its own. If it gets there, the save downloads. If not, SaveHalla asks. Saves without a label, and saves that RomM deleted, lead to a question when the order is not certain.
