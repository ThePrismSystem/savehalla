---
# savehalla-vuq4
title: A failed restore says the save is unchanged when it may not be
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Give a restore that stopped partway its own message and queue the sync that puts the save back.

PR 1: Answers, restores and writes under a running game. Found by: App code review, Comment and docs review, Silent failure review (app:S6, silent:M3, comments:I5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S6: "The save on this device is unchanged" is shown when it isn't

`versions_failed` in `strings.xml`, with `PullRunner.INCOMPLETE`. When a restore stops partway and the copy can't go back, the message says both that the save is unchanged and that the restore stopped partway. No sync is queued to put the copy back, as only `Restored` enqueues one. Confirmed. Fix: separate text for this case, and enqueue a sync.

### Silent failure review M3

- **M3. A failed version restore always claims the save is unchanged.** `strings.xml` `versions_failed` wraps every failure, including `PullRunner.INCOMPLETE` ("The restore stopped partway"). Confirmed. Fix: a separate message for INCOMPLETE.

### Comment and docs review I5: A failed restore can say the save is "unchanged" when it is half written

- Claim: `strings.xml:80` ("so the save on this device is unchanged. %1$s").
- Code: `PullRunner.kt:249-252,310` returns `Failed("The restore stopped partway, so the save from before it goes back in place on the next sync")` when the put-back also failed. `Versions.kt:58` and `app/ui/versions/VersionsScreen.kt:165` put that inside the "unchanged" sentence, so the message contradicts itself and the player may start the game on a half-restored save.
- Correction: a separate string for this case that says not to play until the next sync.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A restore that stopped partway has its own message and queues the sync that puts the save back.
