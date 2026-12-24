---
# savehalla-6b6n
title: The event follower gives up after three logcat restarts over the helper's whole life
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:50:19Z
parent: savehalla-i33f
---

Its missed-death check and /proc fallback also have no tests.

PR 2: Security and the root helper. Found by: App code review, Test coverage review (code-app S1, tests S4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S1: `P/helper/EventFollower.kt:50-62`

`repeat(LOG_ATTEMPTS)` counts logcat exits over the helper's whole lifetime, so three logd/logcat restarts over days switch it to /proc-only mode for good. /proc can't produce `BOUND`/`CREATED`/`PAUSED`, so holds and background detection stop silently. The phase-1 plan says to fall back only after 60 s with nothing parsable. Fix: reset the counter after a run that lasted longer than a minute.

### Test coverage review S4: Test coverage review

`EventFollower`'s missed-death check and its /proc-only fallback (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/helper/EventFollower.kt:75,81`) are untested, though `proc` can already be injected. A regression here means closes go unseen until the 6-hour check.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LogRestarts counts logcat runs that ended within a minute in a row and gives up after three; a longer run starts the count again. EventFollower uses it, and checkKnownProcesses is now reachable from tests. Tests: EventFollowerTest.restartsResetAfterALongRun, missedDeathIsFound.
