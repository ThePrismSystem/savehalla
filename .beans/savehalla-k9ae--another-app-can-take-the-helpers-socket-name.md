---
# savehalla-k9ae
title: Another app can take the helper's socket name
status: completed
type: bug
priority: low
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Tell the player what is in the way.

PR 5: Root helper security. Found by: Root helper security review (helper:L2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review L2: L2 (low) Any app can keep the helper from starting by taking its socket name

- Where: app/helper/HelperMain.kt:44-50; app/helper/HelperNames.kt:18
- Attacker: any app. Abstract names have no owner or permissions.
- Impact: denial of service only. The app checks that the peer is UID 0 (app/helper/HelperClient.kt:25), so a squatter is never trusted, but the player only sees "no reply". Confirmed.
- Fix: detect a non-root listener and tell the player, or hand over a random socket name or a binder at start.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperClient notes who listens at the helper's name without being root, and the setup screen and the notification name that app. A random socket name wasn't used: the helper started from the boot script would have no way to tell the app.
