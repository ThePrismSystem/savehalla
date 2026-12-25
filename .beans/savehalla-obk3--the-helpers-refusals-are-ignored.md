---
# savehalla-obk3
title: The helper's refusals are ignored
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Report a refused Watch or boot line change.

PR 3: Say what isn't backed up. Found by: Comment and docs review, Silent failure review (silent:M5, comments:S9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M5

- **M5. Helper refusals are ignored.** `app/work/StartHelperWorker.kt:35-41` and `app/service/SyncStatusService.kt:144-147` drop the answers to Watch and SetBootLine. An IO failure while turning Start at boot off leaves the root boot line in place while Settings shows it off. NOT_FOUND is meant to be ignored; other failures aren't. Confirmed. Fix: accept Ok or NOT_FOUND and report the rest.

### Comment and docs review S9

- S9. `docs/how-it-works.md:142-143` "takes it out when you turn Start at boot off": only if the helper is running (`app/work/StartHelperWorker.kt:32-47`). Otherwise the root boot line stays until the helper next runs and SaveHalla connects.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The answers to Watch and SetBootLine are checked. Anything but Ok or NOT_FOUND gives a notification. how-it-works says the boot line stays until the helper next starts.
