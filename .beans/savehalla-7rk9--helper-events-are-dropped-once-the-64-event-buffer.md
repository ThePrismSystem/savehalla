---
# savehalla-7rk9
title: Helper events are dropped once the 64-event buffer is full
status: todo
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T14:29:03Z
parent: savehalla-i33f
---

A lost death event means a close is never backed up.

PR 2: Security and the root helper. Found by: Core code review, Silent failure review (code-core S4, silent-failures M3).

## Checklist

- [ ] Write a test that fails because of this
- [ ] Fix it and see the test pass
- [ ] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S4: Core code review

`core/helper/HelperSession.kt:97`: `tryEmit` silently drops events once the 64-event buffer is full. A dropped DIED means a missed close, because the helper only wakes the app when no client watches. Use `BufferOverflow.DROP_OLDEST` with a larger buffer, or log drops.

### Silent failure review M3: Silent failure review

`core/helper/HelperSession.kt:97`: the result of `tryEmit` is ignored, so events are dropped once the 64-event buffer is full. A lost DIED or PAUSED means the close goes unseen until the 6-hourly check.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.
