---
# savehalla-332b
title: Every sign-in error from RomM is shown as can't reach the server
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:51:52Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures M12).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M12: Silent failure review

`app/ui/setup/SetupSignIn.kt:84`: every `RommException` during device sign-in (4xx, Unauthorized) is shown as "Unreachable".

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

ServerCheck.signInFailure maps a device sign-in failure: Unreachable stays unreachable, anything RomM answered is ServerCheckResult.Refused with RomM's message, shown as err_refused. Tests: ServerCheckTest.rommRefusalIsNotUnreachable, SetupDeviceTest.addressErrorsUseCopy (refusal case).
