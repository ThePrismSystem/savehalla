---
# savehalla-56ar
title: Build RommCatalog from the cache in one place
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B2).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B2: `RommCatalog` from the cache is built six times in app

- `graph.catalog.read().let { RommCatalog(it.roms, it.platforms) }` appears at:
  - `app/ui/status/StatusViewModel.kt:75`
  - `app/launch/LaunchGuard.kt:85`
  - `app/ui/versions/VersionsViewModel.kt:104`
  - `app/ui/games/WhichGameViewModel.kt:58`
  - `app/ui/conflict/ConflictViewModel.kt:84`
  - `app/ui/games/GamesViewModel.kt:41`
- `CatalogSync.cached()` (`core/match/CatalogSync.kt:42`) does the same thing.
- **Change:** add `fun CatalogCache.catalog() = RommCatalog(roms, platforms)` in `CatalogSync.kt` and use it at all seven sites.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

CatalogCache.catalog() builds RomM's game list from the cache in one place.
