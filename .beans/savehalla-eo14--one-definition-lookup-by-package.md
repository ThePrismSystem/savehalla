---
# savehalla-eo14
title: One definition lookup by package
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B3).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B3: Definition lookup by package is copied, and the shared one is test-only

- Copies:
  - `core/sync/EmulatorSync.kt:142`, `:160`
  - `core/emulators/InstalledEmulators.kt:44`
  - `app/work/SyncGraph.kt:152` (`nameOf`)
  - `app/ui/versions/VersionsViewModel.kt:90`, which is `graph.nameOf(found.pkg)` written out again
  - `app/ui/settings/SettingsViewModel.kt:153`, which builds a name map instead of calling `nameOf`
- `DefinitionLoader.forPackage` (`core/definitions/DefinitionLoader.kt:44-47`) is used only by `DefinitionLoaderTest`, and it parses every JSON file on each call.
- **Change:**
  - Replace it with `fun List<EmulatorDefinition>.forPackage(pkg)` and use that everywhere.
  - In app, `VersionsViewModel:90` and `emulatorFolders` call `graph.nameOf`.
  - Retarget the three `DefinitionLoaderTest` assertions.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

List<EmulatorDefinition>.forPackage(pkg) is the one lookup; DefinitionLoader.forPackage is gone and SettingsViewModel takes graph::nameOf.
