---
# savehalla-r35m
title: Fix how RetroArch, Dolphin and memory card saves are found
status: completed
type: task
created_at: 2027-01-02T04:39:29Z
updated_at: 2027-01-02T12:00:00Z
parent: savehalla-uo05
---

Shared file names, card names in another letter case, settings files.

## Summary of Changes

- Memory cards are found in another letter case where the storage takes both names for one file. A pull refuses to write over a file that goes by another spelling.
- RetroArch games with one save file are left alone. The files of one disc, and one file under two names, count as one game. Saves of systems that don't sync are noted apart from saves without a game file.
- RetroArch's settings, history and play time logs are read as RetroArch reads them, and a save in the folder of another core is found.
- A GameCube game and a mod with its ID have saves, states, settings and sync states of their own.
- hakuX and X1 BOX no longer share saves, and the player is told. Other emulators that shared saves still do.
- Game folders keep their real names, and folders are compared by them.
