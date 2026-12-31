---
# savehalla-oose
title: Switch updates and DLC still count as games on a real device
status: completed
type: bug
priority: critical
created_at: 2026-12-30T21:24:16Z
updated_at: 2026-12-30T23:44:42Z
parent: savehalla-oj4d
---

Status asked "Which game is this?" about the update and the DLC file of Mario Kart 8 Deluxe on the Thor, with 0.1.0-alpha.5.

SigilGameIdentifier sets addOn from sigil's switchContentType. Sigil cannot read this type without the Switch keys, so it is Unknown and addOn is always false: 126 of 126 files on the Thor. The unit tests set addOn by hand.

The serial that sigil gives does show it. An update has the ID of its game + 0x800, and a DLC has + 0x1000 or more. This separates all 126 files from the 39 games.

## Tasks

- [x] Find updates and DLC by the serial, also for games that the library already has
- [x] Do the same for an ID in a file name, also one such as [010015200002300x]
- [x] Test on the Thor

An effect of this: the save of Mario Kart 8 Deluxe is not backed up. The .xci gives no ID, but its update file has the ID of the game, so the save counts as the save of the update file. The answer to the question for the .xci changes nothing.

- [x] A game file without an ID gets the ID of an update or DLC with the same title, on the device or in RomM

## Summary of Changes

PR 53 finds updates and DLC by their ID. On the Thor, 0.1.0-alpha.6 matched Mario Kart 8 Deluxe, Kirby and Tomodachi Life to the entries of the games, and asked no questions about updates or DLC.
