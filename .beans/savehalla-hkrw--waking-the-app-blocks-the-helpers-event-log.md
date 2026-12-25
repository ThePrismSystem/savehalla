---
# savehalla-hkrw
title: Waking the app blocks the helper's event log
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Wake the app from its own thread and ignore starts that are already old.

PR 4: Background work, sign-in and screens. Found by: App code review (app:I8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I8: While the app answers a launch hold through the wake broadcast, the helper stops reading the event log

- Where: `P/helper/AppWaker.kt:57-66`, called from `P/helper/HelperServer.kt:154-162` on the `event-log` thread of `P/helper/EventFollower.kt:51-60`.
- Path: `am broadcast` waits for the receiver to finish (AOSP `ActivityManagerShellCommand`: `if (!mAsync) receiver.waitForFinish()`). `WakeReceiver.held` finishes only after the popup and pull, up to 55 s. This path runs when no client is connected, such as with "Only when needed" notifications.
- Failure: log lines from that time are read late and stamped with the current time. If the player closes the held emulator and opens it or another one meanwhile, its start is handled late: it is paused mid-game and may be offered RomM's save after it has loaded its own. The time check in `mayWrite` passes because the hold's start time is wrong too.
- Confidence: the blocking is confirmed; the late hold is plausible and needs that sequence.
- Fix: send the wake from its own thread, and don't start holds for log lines older than a second or two (read logcat with timestamps).

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

am broadcast runs on a thread of its own. The event log is read with its times, and a start more than 2 seconds old isn't held.
