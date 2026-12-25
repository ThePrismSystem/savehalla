---
# savehalla-qm2w
title: Resume and ack of a held emulator are written twice
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B10).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B10: Resume and ack of a held emulator are written twice

- `app/launch/LaunchGuard.kt:121-127` and `app/launch/LaunchPrompt.kt:109-115` are identical `resume(held)` functions (call `Resume`, catch `HelperGone`). `LaunchGuard.acked` (`:114-119`) is the same pattern.
- `LaunchPrompt.ask` calls `resume(held)` at the end of all three branches (`:58`, `:63`, `:67`).
- **Change:**
  - Make `resume()` and `ack()` members of `Held` (`app/launch/LaunchPrompt.kt:30`).
  - In `ask`, call `held.resume()` once after the `when`.
- **Do together with:** code-app I5, which wants resume in a `finally`. One `held.resume()` in a `finally` covers it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Held.ack() and Held.resume() replace the copies in LaunchGuard and LaunchPrompt; ask already resumed once in a finally.
