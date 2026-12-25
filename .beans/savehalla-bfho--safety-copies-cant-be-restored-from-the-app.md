---
# savehalla-bfho
title: Safety copies can't be restored from the app
status: completed
type: feature
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

List a game's safety copies on its Versions screen and put one back from there.

PR 1: Answers, restores and writes under a running game. Found by: App code review, Comment and docs review (app:S12, comments:I6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S12: No screen restores a safety copy

The conflict and restore texts say a copy is kept for 30 days, but it is in private storage and no UI reads it. The player needs root and a file manager. Confirmed. Fix: list safety copies on the Versions screen, or say in the text where they are.

### Comment and docs review I6: Safety copies are promised, but the player has no way to get one back

- Claim: `strings.xml:77,105,106`; `docs/how-it-works.md:60-64,78`; `README.md:24-25`; `PRODUCT.md:111` ("anything the app replaces can be brought back").
- Code: copies go to the app's private `files/safety` (`app/work/SyncGraph.kt:124`). Only `core/sync/PutBacks.kt` reads them, and only after a failed restore. No screen lists or restores them, and uninstalling or clearing data deletes them.
- Correction: state that getting one back needs a root file manager and give the path, or add a restore screen.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The Versions screen lists a game's safety copies and restores one, also while RomM is unreachable.
