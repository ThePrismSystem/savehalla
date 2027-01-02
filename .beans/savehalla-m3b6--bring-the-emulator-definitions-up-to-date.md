---
# savehalla-m3b6
title: Bring the emulator definitions up to date
status: completed
type: task
created_at: 2027-01-02T04:39:29Z
updated_at: 2027-01-02T12:00:00Z
parent: savehalla-uo05
---

Newer packages and save folders, sigil 2.3.0, fixtures, restore tests.

## Summary of Changes

- Sigil is 2.3.0. SaveHalla itself refuses a PlayStation, PlayStation 2 or GameCube backup without a save of the game, as sigil no longer does.
- An Xbox save that is signed for no console is refused with a message, on a drive image and in folders.
- Alpine and Banana Native use the folder for all games. Citron Neo moves only its saves. DolphinCS uses a chosen folder only with access to all files.
- New packages: Iron Lemon, aPS3e Premium, two nightly builds of Eden and the new Banana Native.
- New file types for Azahar, PokeDaisy, Asterwake and DuckStation, and the game folders of hakuX and XenDroid.
- Pocket Native games wait until the app has moved its older saves.
- Every package has a record in the tests. The restore tests have more layouts, but did not run on a device yet.
- docs/emulators.md says which files and saves SaveHalla cannot read.
