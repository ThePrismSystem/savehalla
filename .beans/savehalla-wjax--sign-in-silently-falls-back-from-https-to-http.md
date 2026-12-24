---
# savehalla-wjax
title: Sign-in silently falls back from https to http
status: todo
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T14:29:02Z
parent: savehalla-i33f
---

An address typed without a scheme that fails over https is tried over http without telling the player, so the token can travel unencrypted.

PR 2: Security and the root helper. Found by: App code review (code-app S10).

## Checklist

- [ ] Write a test that fails because of this
- [ ] Fix it and see the test pass
- [ ] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S10: `P/ui/setup/SetupSignIn.kt:51-56`

When the address has no scheme, an `https` failure silently falls back to `http`. Someone on the network who blocks 443 then gets the device sign-in and the token over cleartext. Fix: tell the player that http is being used, or ask first.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.
