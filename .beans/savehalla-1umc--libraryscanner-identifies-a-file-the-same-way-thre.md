---
# savehalla-1umc
title: LibraryScanner identifies a file the same way three times
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B7).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B7: `LibraryScanner` identifies a file the same way three times

- `core/library/LibraryScanner.kt:84-91`, `:97-105`, `:115-123` each run `candidates.firstNotNullOfOrNull { identify(path, it)?.let { p -> p to it } }`, then `found?.first ?: candidates.singleOrNull()`.
- **Change:** add an extension in `GameIdentifier.kt`, for example `fun GameIdentifier.firstMatch(path, candidates): Pair<String?, GameIdentity?>`. It lives outside the class because `LibraryScanner` is at 10 functions.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

GameIdentifier.firstMatch(path, candidates) identifies a library file once.
