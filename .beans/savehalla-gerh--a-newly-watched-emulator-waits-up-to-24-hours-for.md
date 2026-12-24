---
# savehalla-gerh
title: A newly watched emulator waits up to 24 hours for RomM's game list
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:15:05Z
parent: savehalla-9d3c
---

Watching it doesn't refresh the catalog for its platforms. One catalog refresh replaces the two.

PR 4: Background work, sign-in and stored state. Found by: Core code review, Simplification review (code-core 6, simplify A3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 6: Watching a new emulator doesn't refresh RomM's catalog for its platforms, so its games match nothing for up to a day

`core/sync/EmulatorSync.kt:445`

`refresh()` re-reads RomM only when `catalogMs` is a day old. `CatalogSync.refresh` stores ROMs only for the platforms watched *then*. If the player watches another emulator (for example DuckStation after Dolphin), nothing resets `catalogMs` (`EmulatorsViewModel.watch` doesn't). For up to 24 h every game on the new platform matches `NotInRomm`, so those first play sessions aren't backed up or pulled.
Fix: also refresh when the wanted platform set isn't covered by the cache. Store the requested slugs in `CatalogCache` and compare. Alternatively, reset `catalogMs` when `watched` gains a platform.

### Simplification review A3: Watched-platform set and catalog refresh are built in two places

- `core/sync/EmulatorSync.kt:445-457` (`refresh()`): platforms of definitions with a watched package, then `catalog.refresh`, set `catalogMs`, and keep the cache on `RommException`.
- `app/work/UploadGamesWorker.kt:37-53`: the same platform set, the same refresh, `catalogMs` update and fallback to `cached()`.
- **Change:**
  - Add `fun Settings.watchedPlatforms(definitions): Set<String>` (in `Settings.kt` or the definitions package).
  - Add `suspend fun CatalogSync.refreshOrCached(platforms, onRefreshed)` (or move the `times` write into `CatalogSync`).
  - Both callers use them.
- **Why:** both write `catalog.json` and `catalogMs`. code-core #6's fix (refresh when the watched platforms aren't covered) has to land in both, or the upload worker overwrites the cache with a different platform set.
- **Do together with:** code-core #6.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

CatalogCache stores the platforms it was read for (wanted); CatalogSync.covers checks them, aliases counted. One function, CatalogSync.upToDate (core/sync/CatalogRefresh.kt), reads RomM again when the copy is a day old or doesn't cover the watched platforms, and falls back to the copy when RomM can't be reached; EmulatorSync and UploadGamesWorker (maxAgeMs = 0) both use it with Settings.watchedPlatforms. Test: CatalogSyncTest.newlyWatchedPlatformRefreshesTheCatalog.
