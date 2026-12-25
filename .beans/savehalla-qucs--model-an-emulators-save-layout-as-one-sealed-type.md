---
# savehalla-qucs
title: Model an emulator's save layout as one sealed type
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S4).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S4: Emulator save model as flag plus nullable

- **Where:** `EmulatorDefinition.kt:37-40`
- `perCore: Boolean` and `melonSaves: MelonSaves?` are checked as `perCore || melonSaves != null` in four places in `EmulatorSync.kt` (`glance`, `withRoot`, `CoreRun`). If both are set, melonDS wins silently.
- **Change:** A sealed `saveModel`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

EmulatorDefinition.saveModel (sealed SaveModel: Plain, PerCore, Melon) over the stored perCore and melonSaves, which can't both be set (checked at load); EmulatorSync branches on it. The definition files don't change.
