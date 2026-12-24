---
# savehalla-ff1b
title: runCatching around suspend calls swallows cancellation
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:41:45Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures M9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M9: Silent failure review

`app/ui/versions/VersionsViewModel.kt:138` and `app/ui/setup/SetupSignIn.kt:52`: `runCatching` around suspend calls swallows `CancellationException`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

runCancellable (core) is runCatching that rethrows CancellationException; VersionsViewModel's device-name lookup and SetupSignIn's server check use it. LaunchGuard, TwoWaySync and PullRunner already rethrew it. Test: CancellableTest.cancellationGoesThrough, otherFailuresAreCaught.
