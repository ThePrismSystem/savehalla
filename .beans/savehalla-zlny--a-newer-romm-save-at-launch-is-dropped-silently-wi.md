---
# savehalla-zlny
title: A newer RomM save at launch is dropped silently without the overlay permission
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:10:47Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: Silent failure review (silent-failures I5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I5: A newer RomM save at launch is dropped silently when the overlay isn't allowed

- `app/launch/LaunchGuard.kt:65,103-112`, `app/helper/AppOps.kt:17-21` (the helper answers `Ok` even when `cmd appops` fails)
- Scenario: `canDrawOverlays` stays false (the appops call failed, or the OEM blocks it). The Offer is thrown away: no conflict, no NEWER_IN_ROMM notification. The game starts on the older save every time, and the player never learns why the launch question never appears.
- Fix: in that branch, record the offers as conflicts (as the timeout path does) and notify. Have `AllowOverlay` return a Failure when appops exits non-zero.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

AppOps.allowOverlay returns false when appops fails and the helper answers AllowOverlay with a Failure; without the overlay, LaunchGuard leaves the offers as conflicts (LaunchAnswer.leave) and posts a NEWER_IN_ROMM notification per game. Tests: HelperRequestHandlerTest.overlayRefusedIsAFailure, LaunchAnswerTest.unansweredOffersWaitAsConflicts.
