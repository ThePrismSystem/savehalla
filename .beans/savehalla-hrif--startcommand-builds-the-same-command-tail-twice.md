---
# savehalla-hrif
title: StartCommand builds the same command tail twice
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B13).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B13: `StartCommand` builds the same command tail twice; the process name is a dead constant

- `core/start/StartCommand.kt:24-25` and `:42-43` both spell out `setsid app_process /system/bin --nice-name=savehalla-helper $HELPER_MAIN --starter $starter`. `startsHelper` (`:47-50`) depends on both keeping `"$HELPER_MAIN --starter $starter "`.
- `app/helper/HelperNames.kt:10` (`PROCESS_NAME = "savehalla-helper"`) is unused.
- **Change:** build both commands from one private `launch(classpath, starter, extra)` with a `PROCESS_NAME` const in `StartCommand`, and delete `HelperNames.PROCESS_NAME`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

StartCommand builds both commands through one private launch(classpath, starter, extra) and owns PROCESS_NAME.
