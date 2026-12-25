---
# savehalla-q59h
title: Cancelled sign-ins and closed screens still act
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Hold each job and cancel it when its screen or address goes.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S3, app:S4, app:S5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S3: Sign-in can check a different address from the one on screen

`P/ui/setup/SetupSignIn.kt` `attempt`, `P/ui/setup/SignInStep.kt` `Address`. Editing the field while a check runs re-enables Continue, but the old check still finishes and sets state to the old address. The field shows B, the error names B, and Continue tries A; if A answers, sign-in starts on A. Two attempts can also run at once. Confirmed. Fix: keep the Job and cancel it in `address`, `check`, `useHttp` and `prefill`.

### App code review S4: Cancelling the "Upload games" sign-in doesn't cancel it

`P/ui/settings/UploadGamesViewModel.kt` `close`. Only `asking` changes; polling goes on. If the code is approved later, `signedIn()` turns uploads on, though the comment says the setting stays off. Confirmed. Fix: cancel the sign-in job in `close`.

### App code review S5: A closed Versions screen can reopen

`P/ui/versions/VersionsViewModel.kt` `open`/`load`. `load` writes `current.value` when RomM answers, even after `close()` or after another game was opened. A restore's result message can also land on another game's screen. Confirmed. Fix: keep and cancel the load job, and check the path before publishing.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SetupSignIn and VersionsViewModel hold their job, cancel it when the address, game or screen changes, and drop what a cancelled one still answers.
