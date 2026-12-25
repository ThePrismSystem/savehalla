---
# savehalla-fut1
title: Any app can forge event log lines with a carriage return
status: completed
type: bug
priority: high
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Split lines on \n only and drop those with \r.

PR 5: Root helper security. Found by: Root helper security review (helper:M2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review M2: M2 (medium) Any app can forge the event-log lines the helper trusts, with a carriage return

- Where: app/helper/EventFollower.kt:57 (`forEachLine`); core/watch/EventLogParser.kt:36-37, 125-128
- Attacker: any app, no permission.
- Path: the parser trusts process lines only when the line's PID is system_server's. logcat repeats that prefix after `\n` only and copies event strings unescaped (AOSP logprint.cpp, EVENT_TYPE_STRING and FORMAT_BRIEF). Java's line reader also splits on `\r`. A string event holding `\r` and a made-up line therefore arrives as a separate line with any PID the app writes. system_server's PID must be guessed, but many guesses fit.
- Checked: a small Java program with the parser's regex accepted such a line as `am_proc_died` from the chosen PID. Not run on a device.
- Impact: a forged death makes the helper report a running emulator as closed, so a two-way pull (core/sync/TwoWayPulls.kt:97) or a restore can write under an open game; safety copies limit the loss. A forged start with a long-lived PID keeps an emulator "running", so its close is never reported. A forged bind pauses a real emulator (the owner check limits this to real emulator processes) for 3 seconds, or up to 60 if the app acknowledges.
- Fix: read with a splitter that breaks on `\n` only and drop lines containing `\r`; or use `logcat -B` and parse binary entries. Confirm deaths against /proc before acting. The existing forgery test has no `\r` case.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LogLines ends lines at \n alone and drops any with a \r or over 16 KB. A death in the log counts only once the process is gone; the look at /proc every 2 seconds catches the real end.
