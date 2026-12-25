---
# savehalla-juiq
title: The helper outlives the app
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Exit when the app is uninstalled.

PR 5: Root helper security. Found by: Root helper security review (helper:L1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review L1: L1 (low) The helper outlives the app

- Where: app/helper/HelperMain.kt:32-43 (UID read once); app/helper/HelperServer.kt:118, 129-130
- Attacker: an app installed after SaveHalla is removed.
- Path: nothing stops the helper on uninstall; it runs as root until reboot. It keeps accepting the old UID. Android does not reuse a freed app ID until system_server restarts (AOSP AppIdSettingMap), but a framework restart without a reboot leaves the helper alive, and the next app installed could get that ID and with it read/write access to every supported emulator's data.
- Confidence: outliving is confirmed; UID reuse is plausible and needs an unusual sequence.
- Fix: watch the APK's folder and exit when it goes, as libsu's RootServiceServer does, and look the UID up again on each accept.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

AppPresence looks the app's UID up at each connection and once a minute. The helper lets held emulators run and ends once the app is uninstalled.
