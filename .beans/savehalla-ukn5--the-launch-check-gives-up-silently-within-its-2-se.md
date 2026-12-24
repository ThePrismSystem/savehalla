---
# savehalla-ukn5
title: The launch check gives up silently within its 2-second budget
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:10:47Z
parent: savehalla-03b8
---

The budget includes the folder walk, so the question may almost never be asked.

PR 3: Two-way sync and the launch check. Found by: Silent failure review (silent-failures M15).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M15: Silent failure review

`core/launch/LaunchCheck.kt:52-59`: a check that times out or errors resumes silently, without even a debug log. That is by design, but with a 2 s budget that includes the walk, the question may in practice almost never be asked, and nothing shows how often.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LaunchCheck takes a log and a clock: a check past its budget logs how long the walk took (or that it hadn't finished), and a RomM or I/O error logs its message; LaunchGuard sends these to logcat. Test: LaunchCheckTest.slowCheckSaysHowLongTheWalkTook.
