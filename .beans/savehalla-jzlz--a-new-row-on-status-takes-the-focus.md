---
# savehalla-jzlz
title: A new row on Status takes the focus
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Ask for focus once per visit.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S7: New rows on Status take the focus

`P/ui/status/GameList.kt`, last line of `GameRow`: `if (first) LaunchedEffect(Unit) { requester.requestFocus() }`. When another game becomes the first row, as when an upload finishes, its effect runs, focus jumps there and the selection changes. A press of A or Y then acts on the wrong game. Confirmed by reading. Fix: request focus once per screen visit, only if nothing is selected.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The Status list asks for focus once per visit.
