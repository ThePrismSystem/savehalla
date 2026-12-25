---
# savehalla-hr9e
title: A notification tap can stack a second screen
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Bring the open screen forward instead.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S14).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S14: Tapping a notification can stack a second MainActivity

`AndroidManifest.xml` (no launchMode), `P/service/Notifier.kt:143-148`. The intent differs from the launcher's, so with the app open Android puts a new instance, with its own view models, on top. Plausible. Fix: `launchMode="singleTop"` plus `FLAG_ACTIVITY_CLEAR_TOP`, or `singleTask`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

MainActivity is singleTop and the notification clears what's above it.
