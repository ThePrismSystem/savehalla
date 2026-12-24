---
# savehalla-x2uh
title: The exit code of the helper's am broadcast is ignored
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:50:19Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: Silent failure review (silent-failures M4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M4: Silent failure review

`app/helper/AppWaker.kt:43-47`: the exit code of `am broadcast` is ignored and IOException is only logged. A failed wake is a close missed for up to 6 h.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

AppWaker runs am broadcast through runTwice: a non-zero exit code is logged and the broadcast tried once more; two failures log an error. Test: AppWakerTest (3 tests).
