---
# savehalla-qz17
title: The helper gives up on logcat for good
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Try logcat again now and then.

PR 4: Background work, sign-in and screens. Found by: Silent failure review (silent:M6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M6

- **M6. The helper gives up on logcat for good, telling only the log.** `app/helper/EventFollower.kt:52-70`. With /proc alone there are no PAUSED, BOUND or CREATED events: an emulator left in the background isn't seen as closed, the six-hour check skips it as running, and launch checks stop. Confirmed in code, trigger uncommon. Fix: retry logcat now and then, and report the state to the app.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

After three short runs logcat is tried again every 5 minutes, with /proc read until it works. The app isn't told: launch checks come back by themselves once logcat does.
