---
# savehalla-i4w7
title: Games and emulators share one sigil state
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:56Z
parent: savehalla-u6vv
---

Key sigil's state by package, and hakuX's by game too.

PR 2: Use all of what sigil reports. Found by: Core code review, Type design review (types:T1, core:I6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T1: Sigil's state is keyed by platform and layout, not by package, and not by game for hakuX

- `C/backup/RecordUpdates.kt:24-27`, field at `C/backup/SyncRecords.kt:16`; `A/xbox/XboxFolderCollector.kt:26-27`, `A/xbox/XboxFolderRestorer.kt:34-36`
- `sigilState: Map<String, String>` has the key `<platform>/<layout>`. Sigil's blob holds one `synced <game> <identity>` line per game (`S/src/sync_state.c`), so it needs one blob per emulator install.
- hakuX: SaveHalla's own Xbox collector stores one bare content hash as the whole state. All Xbox games share the key `xbox/hakux`. Once game B syncs, an unchanged game A no longer matches the state: `changedHere` is true and an ordinary pull returns `Conflict`. Pressing A on the launch popup fails too, since `overwriteLocal = game.conflict` is false. Collect also reports `changed = true` for unchanged saves.
- Two packages with one layout (Eden and Eden Duo, Azahar and Azahar RF, Peanuts/Asterwake/Banana, the PPSSPPs): after package 1 pulls save N, the shared state says N. Package 2 still holds the old save, so `sigil_sync_blocks_restore` (`S/src/sync.c`) sees "changed since last sync" and refuses with CONFLICT. The iy9e fix moved GameRecord to package keys but left this map.
- Tests miss it: XboxFoldersTest passes each game its own state; the two-package tests use a fake restorer.
- Fix: key by package, platform and layout, and for `XboxSaveUnit.LAYOUT` also by save ID, through one `SigilStateKey` type. For migration, copy an old blob to each package that has a record with that platform and layout; drop old hakux entries.

### Core code review I6: Xbox pulls always conflict when more than one Xbox game is synced

Confirmed from the code.

- `backup/RecordUpdates.kt:24-27` stores one state per `<platform>/<layout>`. Sigil's state holds many games, but `app/xbox/XboxFolderCollector.kt` stores one bare hash, so all hakuX games share it.
- `app/xbox/XboxFolderRestorer.kt` treats the local save as changed when its hash differs from that state, so any game except the one last synced returns `Conflict`.
- Scenario: Halo and Fable are both synced, Fable last. RomM has a newer Halo save and the device's is untouched. The pull asks "Both saves changed". A touched but unchanged save also uploads again as a new version.
- Fix: make the hakuX state a map from save ID to hash.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SigilStateKey keys sigil's state by package, platform and layout, and by game for hakuX. A state from alpha.2 counts for the packages that had synced until they have their own.
