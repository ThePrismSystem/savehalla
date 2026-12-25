---
# savehalla-05q6
title: Definition sources allow field combinations that fail at sync time instead of load time
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S3).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S3: Definition source types allow field combinations that fail at sync time, not at load time

- **Where:** `SaveRootSource`/`GameFolderSource` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/definitions/SaveRootSource.kt:41-66`, `GameFolderSource.kt:15-31`)
- `key`, `section`, `keyPattern` and `element` are optional, but required depending on `format`. `format: ini` as a `saveRootFrom` hits `error(...)`, and a `prefs-xml` without a key hits `requireNotNull`. Both throw out of `EmulatorSync.saveRoot`, which only catches `HelperGone`. `DefinitionLoaderTest` doesn't cover these combinations. `PathTemplate` placeholders are unchecked too: a typo such as `{app-data}` stays literal and the emulator silently gets `NO_SAVE_ROOT`.
- **Change:** Use a sealed per-format source, polymorphic on `"format"`, or add a loader test that calls `read("")` and checks for unknown placeholders.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SaveRootSource and GameFolderSource check their format's fields in init, so a broken definition fails at load (sourceMissingItsKeyFailsAtLoad, gameFolderListMissingItsElementFailsAtLoad); pathsUseOnlyKnownPlaceholders checks the shipped paths' placeholders.
