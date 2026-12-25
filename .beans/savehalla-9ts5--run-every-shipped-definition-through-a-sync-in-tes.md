---
# savehalla-9ts5
title: Run every shipped definition through a sync in tests
status: completed
type: task
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

One sync per definition over a fixture tree, and a placeholder check that covers every field.

PR 6: Emulator save locations. Found by: Test coverage review (tests:T11, tests:S4).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review T11: No shipped definition but DuckStation's and PCSX2's runs through a sync (gap)

`coreTest/sync/*`
Dolphin, RetroArch, WatermelonDS and Peanuts sync tests use hand-written copies of the definition. Eden, Azahar, PPSSPP, Vita3K, Cemu, aPS3e, ARMSX1, ARMSX3, XenDroid and hakuX have none. A shipped JSON can drift from the copy the tests use.
Add: one parameterised sync per definition that lays out a fixture tree and checks the `CollectRequest` (root, listing, options, redirects).

### Test coverage review S4

- **S4. Placeholder check is partial.** `DefinitionLoaderTest.pathsUseOnlyKnownPlaceholders` skips `saveFolders`, `options`, `ownCards` and `melonSaves`. A typo there means "setting absent" and the default folder is used.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

ShippedDefinitionsTest syncs every definition as it ships over a device's folders and checks the root, listing and layout, and fails when a new definition has no case. The placeholder check reads every string of a definition.
