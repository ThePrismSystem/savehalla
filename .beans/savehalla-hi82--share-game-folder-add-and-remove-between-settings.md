---
# savehalla-hi82
title: Share game folder add and remove between Settings and Setup
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B8).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B8: Game-folder add and remove are copied between Settings and Setup

- `app/ui/settings/SettingsViewModel.kt:105-116` and `app/ui/setup/SetupViewModel.kt:123-136` both:
  - turn the link into a path with `DocumentTree.toPath`;
  - add it to `gameFolders` with `distinct()`, or remove it;
  - reset `times.libraryMs = 0`.
- **Change:** move this into one place, for example `AccountRepository`-style `GameFolders(settings, times)` in app, or a core function over `SyncStores`.
- **Why:** if either copy forgets the `libraryMs` reset, a folder change waits a day for its rescan.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

core/sync/GameFolders (add and remove, both set libraryMs to 0 so the next sync rescans) with GameFoldersTest; Settings and Setup use it.
