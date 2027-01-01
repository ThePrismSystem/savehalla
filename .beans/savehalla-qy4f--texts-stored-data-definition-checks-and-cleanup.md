---
# savehalla-qy4f
title: Texts, stored data, definition checks and cleanup
status: completed
type: bug
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:20:17Z
parent: savehalla-yugg
---

- [x] 12, 46, 47, 48, 50: texts and comments
- [x] 42, 44, 45: unknown stored values, contradictory definitions, path types
- [x] 52, 53, 54: view model tests, flaky device tests, inherited tests
- [x] Cleanup 8, 9, 11, 12 and 13

## Summary of Changes

- The texts on Back up only, a copy to an open emulator, shared save states, and Banana Native and Alpine now say what
  SaveHalla does. Both emulators also play Switch games, as their source has folders for games with Switch IDs.
- A stored map leaves out an entry whose value a newer version added. Before, one such entry reset the whole file.
- A definition with facts that contradict each other, or with a path outside the save root, fails when it loads.
- Device tests cover the view models of the updates and of a save in another emulator. The helper test no longer fails
  when Android ends the process first. Three tests ran again in each class that used their fixture, and now run once.
- EmulatorSync has its places, its plan of one place and its grouped runs in files of their own. Code that was there
  twice is there once.
