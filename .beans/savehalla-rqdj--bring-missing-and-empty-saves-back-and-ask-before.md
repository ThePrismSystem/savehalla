---
# savehalla-rqdj
title: Bring missing and empty saves back, and ask before a new game replaces a save
status: completed
type: bug
priority: high
created_at: 2027-01-02T10:51:36Z
updated_at: 2027-01-02T10:51:36Z
parent: savehalla-zlpp
---

A save could be missing without SaveHalla noting it. Then a new game went over the save in RomM without a question.

- [x] A missing save is noted also when RomM is out of reach, and after an emulator is installed again
- [x] An empty save file and a blank memory card count as no save
- [x] A save that SaveHalla can't read is never replaced without a question
- [x] An empty save state is not uploaded
- [x] An older save state in RomM asks, as an older save does
- [x] Games that RomM gave new IDs are read again before a save moves

## Summary of Changes

NoSave and MissingSaves decide whether a game has a save here. Syncs and the check at the start of an emulator look at the files before they ask RomM.
