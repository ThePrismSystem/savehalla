---
# savehalla-v646
title: Banana Native shows 0 games because two screens compare platforms with ==
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:13:04Z
parent: savehalla-9d3c
---

One platform check replaces the six copies. Syncing already uses the alias check and works.

PR 4: Background work, sign-in and stored state. Found by: Simplification review, Type design review (types 2, simplify A2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review 2: Platform slugs are bare Strings, and two places compare them with `==` even though an alias table exists

- **Where:**
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/emulators/InstalledEmulators.kt:77` (`it.platform in definition.platforms`)
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/games/GameList.kt:39,57-59` (`names[platform]` map lookup)
- **Risk:** `banana-native.json` declares `platforms: ["switch-2"]` but `extensions: {"switch": …}`. `LibraryScanner` therefore gives its games the platform `"switch"`. Sync matches them through `PlatformSlugs.same` (`EmulatorSync.kt` targets, `CoreRun`, `UploadGamesWorker`), but:
  - the Emulators screen always shows **0 games** for Banana Native;
  - the Games screen groups its games under another Switch definition's name (Asterwake or Eden), even when Banana Native is the only one watched.
  Every new alias in `PlatformSlugs` can cause the same drift.
- **Change:** Add `@JvmInline value class PlatformSlug` that canonicalizes in its constructor, used by `LocalGame.platform`, `EmulatorDefinition.platforms/extensions`, `CatalogRom.platformSlug` and `GameIdentity.platform`. Lookups and `in` then compare canonical forms. The minimum fix is `PlatformSlugs.same` in `gameCounts` and keying `emulatorNames` by `PlatformSlugs.canonical`.

### Simplification review A2: "Does this definition play this game's platform" is written five ways, two of them wrong

- With `PlatformSlugs.same`:
  - `core/sync/EmulatorSync.kt:364-366` and `:477-479` (the same 3-line lambda)
  - `app/work/UploadGamesWorker.kt:65-68`
  - `app/ui/versions/VersionsViewModel.kt:118-120`
- With raw equality:
  - `core/emulators/InstalledEmulators.kt:77` (`it.platform in definition.platforms`)
  - `core/games/GameList.kt:32-41` (a map keyed by raw slug)
- **Change:** add one helper in `PlatformSlugs`, for example `fun PlatformSlugs.anyOf(platforms: Collection<String>, slug: String?): Boolean`. Optionally add `EmulatorDefinition.plays(game)` on top of it. Use it at all six sites, and key `emulatorNames` by `PlatformSlugs.canonical`.
- **Overlap:** types #2 found the two `==` bugs. This change fixes them and removes the four copies that could drift next.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PlatformSlugs.anyOf(platforms, slug) and EmulatorDefinition.plays(game) compare platforms with aliases at all six sites (InstalledEmulators.gameCounts, GameList, EmulatorSync twice, VersionsViewModel, UploadGamesWorker). GameList keys emulator names by the canonical slug. Tests: InstalledEmulatorsTest.bananaNativeCountsSwitchTwoGames, GameListTest.switchTwoGroupsWithSwitch.
