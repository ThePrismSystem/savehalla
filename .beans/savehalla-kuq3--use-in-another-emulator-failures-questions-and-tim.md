---
# savehalla-kuq3
title: 'Use in another emulator: failures, questions and timing'
status: completed
type: bug
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:20:17Z
parent: savehalla-yugg
---

- [x] 6, 7, 8: failed copies, keep separate, saves made during a run
- [x] 24 to 31: network, launch downloads, emulators that are off, the question screen, choices, advice, shared cards
- [x] 17: test a kill during a copy
- [x] 49: an Xbox case, in XboxDriveDeviceTest
- [x] Cleanup 10

## Summary of Changes

The share records keep why a copy last failed for each emulator, and the Status screen and "Use in another emulator"
show it until a copy works. A copy leaves a save alone that changed since the run looked at it. One run can copy more
than one game to a memory card. The question has "Keep them separate", and it opens only on the screen that asked. A
save that came from RomM counts as the shared one when another emulator has the same save of RomM. Emulators that are
off no longer hold up a run. One function opens an emulator's folders for copies and restores.

The question row of the Status screen has no "Use in another emulator" button. "Keep them separate" is the way out of
the question now, so the button isn't needed there.
