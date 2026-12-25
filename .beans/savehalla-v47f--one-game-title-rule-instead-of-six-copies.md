---
# savehalla-v47f
title: One game title rule instead of six copies
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B1).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B1: Game display title is computed in six places

- The rule is `rom.name ?: rom.fsName`, else the file's stem. Sites:
  - `core/status/StatusRows.kt:156`, which also has its own `stem()` at `:158` duplicating `stemOf`
  - `core/games/GameList.kt:56`
  - `app/ui/conflict/ConflictViewModel.kt:88`
  - `app/launch/LaunchGuard.kt:90-91`
  - `app/ui/versions/VersionsViewModel.kt:53` and `:83`
  - `app/ui/status/StatusViewModel.kt:58`
- **Change:** add `val CatalogRom.title get() = name ?: fsName` and one `gameTitle(rom: CatalogRom?, path: String)` beside `stemOf`. Use it everywhere and delete `StatusRows.stem`.
- **Why:** the same game shouldn't be able to show different names on Status, Conflict, the launch popup and Versions.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

CatalogRom.title and gameTitle(rom, path) beside stemOf name a game the same way on every screen.
