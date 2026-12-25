---
# savehalla-hii1
title: Two files matched to one RomM game replace each other's saves
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Two local files that match one RomM game share its save slot, so one file's save comes down over the other's. Sync only one of them and ask about the rest.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:C1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review C1: Two local files matched to one RomM game overwrite each other's saves in two-way sync

Confirmed (code path traced; the unguarded restore reproduced).

- `sync/EmulatorSync.kt:546-577` (`targets`) makes a target per local file and never checks whether two share a `romId`. `match/Matcher.kt:66` with `match/TitleKey.kt:10,38` drops every tag in brackets, so `Emerald (USA).gba`, `Emerald (USA) (Hack).gba` and `Emerald (USA) (Rev 1).gba` all match the one Emerald RomM has.
- `sync/TwoWayPlanner.kt:71-97` decides each target against the single newest save of that `romId` (`RemoteView.of`, line 29).
- Scenario (RetroArch, two-way): A and B have their own `.srm`.
  1. Both upload to slot `autosave`. RomM's newest is B's save.
  2. Next sync, including the 6-hour check: A is unchanged (local = synced = hash A) and RomM has hash B, so the action is DOWNLOAD.
  3. Sigil's local-change guard doesn't help. GB, GBC and GBA games have no title ID, so its state is keyed by file stem, and A equals its own last sync. B's save is written over `A.srm`, with no question.
- Reproduced: collect A, collect B, restore B's unit onto A without `overwrite_local` returns success and A's file holds B's bytes.
- For platforms with title IDs the two files share a state key, so the player gets a "Both saves changed" question about another file's save instead.
- In Back up only nothing is overwritten on the device, but both files' saves mix as versions of one slot, and Restore offers either.
- Fix: when several local files of one emulator resolve to one RomM game and don't share the same save files, don't sync them silently. Ask which file is that game (as for `Several`), or sync only the hash or ID match. At the least, never DOWNLOAD a save whose hash another local target of the same `romId` last uploaded.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

`OneFilePerRom` settles which local file syncs when several match one RomM game: the surest match, else the only one with saves, else none until the player picks. The Status screen asks about the files left out. Files that share their saves, such as discs, all sync. RetroArch's core groups are settled together.
