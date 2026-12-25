---
# savehalla-80yx
title: pullSave and restoreVersion are the same function
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify A9).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review A9: `pullSave` and `restoreVersion` are the same function twice

- `core/sync/PullRunner.kt:69-99` and `:106-125` both:
  - make a temp file;
  - fail when there's no identity (written as `when { identity == null -> }` in one and `when (identity) { null -> }` in the other);
  - call `fetch(downloadSave)`, then `restore(SaveRestore(…))`, then delete in `finally`.
- **Change:** give both one private `downloadAndRestore(pass, target, saveId, located, overwrite, token, prefix)`. Each public function becomes one line.
- With A8 removing `sha256`, the class stays at 10 functions.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

pullSave and restoreVersion share one private downloadAndRestore.
