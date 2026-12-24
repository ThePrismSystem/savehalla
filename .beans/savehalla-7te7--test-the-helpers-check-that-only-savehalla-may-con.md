---
# savehalla-7te7
title: Test the helper's check that only SaveHalla may connect
status: completed
type: task
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T16:58:05Z
parent: savehalla-0wo0
---

The UID check on the helper's socket is the main boundary and no test exercises it.

PR 2: Security and the root helper. Found by: Test coverage review (tests I5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test coverage review I5: The helper's peer-UID gate has no test.

- Code: `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/helper/HelperServer.kt:114`. This check is all that stops any app from reading and writing emulator data as root and SIGSTOPping or resuming processes.
- Device tests connect only as the app's own UID.
- Test to add: have the fake-emulator APK, which runs under another UID, connect to the socket and assert the connection is closed with no answer. Alternatively, extract `accepts(uid)` and unit-test it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The peer check moved into accepts(peerUid, appUid) (helper/PeerCheck.kt), covered by PeerCheckTest. The fake emulator gained KnockActivity, which connects to the helper's socket from its own UID, sends a Hello the helper would answer, and records whether it was answered. HelperDeviceTest.otherAppsAreDisconnected expects "closed"; with accepts() returning true it saw "answered" and failed, so the test catches a broken check.
