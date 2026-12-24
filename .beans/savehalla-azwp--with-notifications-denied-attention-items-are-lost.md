---
# savehalla-azwp
title: With notifications denied, attention items are lost silently
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:41:00Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures M11).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M11: Silent failure review

`app/service/Notifier.kt:139-145`: with POST_NOTIFICATIONS denied after setup, every attention notification is dropped and the app shows no hint.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Status shows a line when Android won't show SaveHalla's notifications (NotificationManagerCompat.areNotificationsEnabled), with a button to the app's notification settings. Tests: StatusScreenDeviceTest.notificationsOffSaysSoAndOffersTheSetting, notificationsOnSaysNothingAboutThem.
