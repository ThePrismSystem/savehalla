---
# savehalla-8pv9
title: Resolve folder templates in one place
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify C2).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review C2: Simplification review

**Template resolution:** `{root}` is resolved only through `EmulatorFolders.file` (`core/sync/EmulatorFolders.kt:94-98`). `saveRootFrom`, `saveFolders` and `melonSaves` use `PathTemplate.resolve` (`EmulatorSync.kt:287,371`, `Redirects.kt:50,52`). Give `PathTemplate.resolve` an optional `root` and delete `EmulatorFolders.file`, so every definition path is filled the same way.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PathTemplate.resolve(template, pkg, shared, root) fills every folder template; EmulatorFolders.file is gone.
