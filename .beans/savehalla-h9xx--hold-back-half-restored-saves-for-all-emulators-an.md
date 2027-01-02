---
# savehalla-h9xx
title: Hold back half-restored saves for all emulators, and never write under a running game
status: completed
type: bug
priority: high
created_at: 2027-01-02T10:58:25Z
updated_at: 2027-01-02T10:58:25Z
parent: savehalla-zlpp
---

- [x] A save that waits to be put back is held back for every emulator that uses the same file
- [x] A put-back that wrote nothing puts nothing back, and one that a stopped sync left runs soon after
- [x] The check at the start of an emulator writes nothing while another process of that emulator runs
- [x] RetroArch's automatic state moves to Older saves when it would hide a save that SaveHalla puts in place
- [x] Folder memory cards with fewer save folders can be restored
- [x] The cleanup of old backups leaves new ones alone

## Summary of Changes

PlacesOfCopies and PutBackSharers find the games by file and not by emulator. The helper's protocol is version 13.
