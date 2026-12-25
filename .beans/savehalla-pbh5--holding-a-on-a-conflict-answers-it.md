---
# savehalla-pbh5
title: Holding A on a conflict answers it
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Ignore repeats of a held button on the Status and conflict screens.

PR 1: Answers, restores and writes under a running game. Found by: App code review (app:I3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I3: Holding A on a conflict row answers "Keep RomM's"

- Where: `P/ui/conflict/ConflictScreen.kt` `onPreviewKeyEvent`/`faceButton`; opened from `P/ui/status/StatusScreen.kt` `faceButton`.
- Path: Status opens the choice on A key-down. ConflictScreen then takes focus and treats any A key-down as an answer, without checking the repeat count. Android repeats held gamepad keys (InputDispatcher repeats unless the device sets `keyboard.handlesKeyRepeat`). `LaunchPopup.Keys` does check `event.repeatCount == 0`.
- Failure: the player holds A about half a second too long on a "both changed" row. The question opens and is answered at once, and the queued sync replaces this device's save (`overwriteLocal = true`). The only copy left is the private safety copy, which the app has no screen to restore.
- Confidence: confirmed in code and AOSP source; not tried on a device.
- Fix: ignore events with `nativeKeyEvent.repeatCount != 0` in both screens, and require a fresh key-down after the screen opens.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

`onButtonPress` ignores repeats of a held face button on the Status, conflict and Which game screens.
