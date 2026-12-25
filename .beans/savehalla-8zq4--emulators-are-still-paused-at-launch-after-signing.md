---
# savehalla-8zq4
title: Emulators are still paused at launch after signing out
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Tell the helper to stop watching.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S2: After signing out in two-way sync the helper still pauses emulators at launch

`P/ui/settings/SettingsViewModel.kt` `signOut`, `P/helper/HelperServer.kt:216`. Sign-out stops the service but sends no empty Watch. Each launch is paused, the app is woken, and it resumes the emulator; up to 3 s each time until the helper restarts. Confirmed. Fix: enqueue `StartHelperWorker` after sign-out, and when RomM refuses the token.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Signing out and a refused token both send the helper the current hold list, which is empty then, if it runs. Signing in sends it again.
